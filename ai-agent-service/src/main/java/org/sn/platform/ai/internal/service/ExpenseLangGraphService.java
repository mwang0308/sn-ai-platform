package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncEdgeAction;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.checkpoint.FileSystemSaver;
import org.bsc.langgraph4j.serializer.plain_text.jackson.JacksonStateSerializer;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channels;
import org.sn.platform.ai.internal.config.ExpenseGraphProperties;
import org.springframework.stereotype.Service;

@Service
public class ExpenseLangGraphService {

    public static final List<String> REQUIRED_FIELDS = List.of("costCenter", "imageInfo", "amount", "expenseContent");

    private final McpToolExecutorService mcpToolExecutorService;
    private final FileSystemSaver checkpointSaver;
    private final CompiledGraph<AgentState> graph;

    public ExpenseLangGraphService(
            McpToolExecutorService mcpToolExecutorService,
            ExpenseGraphProperties expenseGraphProperties,
            ObjectMapper objectMapper
    ) throws Exception {
        this.mcpToolExecutorService = mcpToolExecutorService;
        this.checkpointSaver = new FileSystemSaver(
                Path.of(expenseGraphProperties.getCheckpointDir()),
                new ExpenseStateSerializer(objectMapper)
        );
        this.graph = buildGraph();
    }

    public GraphRunResult run(ExpenseGraphRequest request) {
        RunnableConfig config = RunnableConfig.builder()
                .threadId(request.caseId())
                .build();

        if (request.resume()) {
            try {
                // 用同一个 caseId/threadId 命中上次中断的 checkpoint，
                // 先把用户本轮补齐的槽位写回 state，再从 await_user_input 后继续执行。
                RunnableConfig resumedConfig = graph.updateState(config, Map.of(
                        "slotValues", buildSlotValues(request),
                        "waitingUserInput", false,
                        "missingFields", List.of()
                ));
                GraphRunResult result = toResult(graph.invoke(GraphInput.resume(), resumedConfig).orElseThrow(), true);
                cleanupCheckpointIfDone(config, result);
                return result;
            } catch (Exception ignored) {
                // checkpoint 丢失时回退到 fresh invoke，仍然复用同一组 slot 值重建流程。
            }
        }

        GraphRunResult result = toResult(graph.invoke(buildInitialInput(request), config).orElseThrow(), false);
        cleanupCheckpointIfDone(config, result);
        return result;
    }

    private CompiledGraph<AgentState> buildGraph() throws Exception {
        Map<String, org.bsc.langgraph4j.state.Channel<?>> schema = new LinkedHashMap<>();
        schema.put("caseId", Channels.base(() -> ""));
        schema.put("conversationId", Channels.base(() -> ""));
        schema.put("userId", Channels.base(() -> ""));
        schema.put("requiredFields", Channels.base(() -> new ArrayList<String>()));
        schema.put("slotValues", Channels.base(() -> new LinkedHashMap<String, Object>()));
        schema.put("missingFields", Channels.base(() -> new ArrayList<String>()));
        schema.put("invoiceParsed", Channels.base(() -> false));
        schema.put("expenseCreated", Channels.base(() -> false));
        schema.put("waitingUserInput", Channels.base(() -> false));
        schema.put("parseToolName", Channels.base(() -> ""));
        schema.put("parseToolRequest", Channels.base(() -> ""));
        schema.put("parseToolResponse", Channels.base(() -> ""));
        schema.put("createToolName", Channels.base(() -> ""));
        schema.put("createToolRequest", Channels.base(() -> ""));
        schema.put("createToolResponse", Channels.base(() -> ""));
        schema.put("finalMessage", Channels.base(() -> ""));

        StateGraph<AgentState> stateGraph = new StateGraph<>(schema, AgentState::new)
                .addNode("validate_slots", AsyncNodeAction.node_async(this::validateSlots))
                .addNode("await_user_input", AsyncNodeAction.node_async(this::awaitUserInput))
                .addNode("execute_invoice_parse", AsyncNodeAction.node_async(this::executeInvoiceParse))
                .addNode("execute_expense_create", AsyncNodeAction.node_async(this::executeExpenseCreate))
                .addNode("finish", AsyncNodeAction.node_async(this::finish))
                .addEdge(GraphDefinition.START, "validate_slots")
                .addConditionalEdges(
                        "validate_slots",
                        AsyncEdgeAction.edge_async(this::routeAfterValidation),
                        Map.of(
                                "need_input", "await_user_input",
                                "parse", "execute_invoice_parse",
                                "create", "execute_expense_create",
                                "finish", "finish"
                        ))
                .addEdge("await_user_input", "validate_slots")
                .addEdge("execute_invoice_parse", "execute_expense_create")
                .addEdge("execute_expense_create", "finish")
                .addEdge("finish", GraphDefinition.END);

        return stateGraph.compile(CompileConfig.builder()
                // checkpoint 持久化到磁盘：服务重启后，仍可按 caseId 恢复 interrupt/resume。
                .checkpointSaver(checkpointSaver)
                .interruptBefore("await_user_input")
                .build());
    }

    private void cleanupCheckpointIfDone(RunnableConfig config, GraphRunResult result) {
        if (result != null && result.expenseCreated()) {
            // 报账流程已完成，删除该 case 的 checkpoint，避免后续误 resume 到旧流程。
            checkpointSaver.deleteFile(config);
        }
    }

    private Map<String, Object> validateSlots(AgentState state) {
        List<String> requiredFields = toStringList(state.value("requiredFields").orElse(List.of()));
        Map<String, Object> slotValues = castMap(state.value("slotValues").orElse(Map.of()));
        List<String> missingFields = requiredFields.stream()
                .filter(field -> isMissing(slotValues.get(field)))
                .toList();
        return Map.of(
                "missingFields", missingFields,
                "waitingUserInput", !missingFields.isEmpty()
        );
    }

    private Map<String, Object> awaitUserInput(AgentState state) {
        return Map.of();
    }

    private Map<String, Object> executeInvoiceParse(AgentState state) {
        if (Boolean.TRUE.equals(state.<Boolean>value("invoiceParsed").orElse(false))) {
            return Map.of();
        }
        Map<String, Object> slotValues = castMap(state.value("slotValues").orElse(Map.of()));
        Map<String, Object> toolReq = new LinkedHashMap<>();
        toolReq.put("caseId", state.value("caseId").orElse(""));
        toolReq.put("conversationId", state.value("conversationId").orElse(""));
        toolReq.put("userId", state.value("userId").orElse(""));
        toolReq.put("costCenter", slotValues.get("costCenter"));
        toolReq.put("imageInfo", slotValues.get("imageInfo"));
        toolReq.put("expenseContent", slotValues.get("expenseContent"));
        toolReq.put("amountHint", String.valueOf(slotValues.get("amount")));
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_invoice_parse", toolReq);
        return Map.of(
                "invoiceParsed", true,
                "parseToolName", result.displayToolName(),
                "parseToolRequest", result.requestJson(),
                "parseToolResponse", result.responseText()
        );
    }

    private Map<String, Object> executeExpenseCreate(AgentState state) {
        if (Boolean.TRUE.equals(state.<Boolean>value("expenseCreated").orElse(false))) {
            return Map.of();
        }
        Map<String, Object> slotValues = castMap(state.value("slotValues").orElse(Map.of()));
        Map<String, Object> toolReq = new LinkedHashMap<>();
        toolReq.put("caseId", state.value("caseId").orElse(""));
        toolReq.put("conversationId", state.value("conversationId").orElse(""));
        toolReq.put("userId", state.value("userId").orElse(""));
        toolReq.put("costCenter", slotValues.get("costCenter"));
        toolReq.put("amount", String.valueOf(slotValues.get("amount")));
        toolReq.put("imageInfo", slotValues.get("imageInfo"));
        toolReq.put("content", slotValues.get("expenseContent"));
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_create", toolReq);
        return Map.of(
                "expenseCreated", true,
                "createToolName", result.displayToolName(),
                "createToolRequest", result.requestJson(),
                "createToolResponse", result.responseText()
        );
    }

    private Map<String, Object> finish(AgentState state) {
        Map<String, Object> slotValues = castMap(state.value("slotValues").orElse(Map.of()));
        Object amount = slotValues.get("amount");
        String finalMessage = Boolean.TRUE.equals(state.<Boolean>value("expenseCreated").orElse(false))
                ? "报销流程已完成：已通过 MCP 工具提交报销单，申报金额为 " + amount + "。"
                : "报销流程待继续。";
        return Map.of(
                "waitingUserInput", false,
                "finalMessage", finalMessage
        );
    }

    private String routeAfterValidation(AgentState state) {
        if (Boolean.TRUE.equals(state.<Boolean>value("waitingUserInput").orElse(false))) {
            return "need_input";
        }
        if (!Boolean.TRUE.equals(state.<Boolean>value("invoiceParsed").orElse(false))) {
            return "parse";
        }
        if (!Boolean.TRUE.equals(state.<Boolean>value("expenseCreated").orElse(false))) {
            return "create";
        }
        return "finish";
    }

    private Map<String, Object> buildInitialInput(ExpenseGraphRequest request) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("caseId", request.caseId());
        input.put("conversationId", request.conversationId());
        input.put("userId", request.userId());
        input.put("requiredFields", REQUIRED_FIELDS);
        input.put("slotValues", buildSlotValues(request));
        input.put("missingFields", List.of());
        input.put("invoiceParsed", request.invoiceParsed());
        input.put("expenseCreated", request.expenseCreated());
        input.put("waitingUserInput", false);
        input.put("parseToolName", "");
        input.put("parseToolRequest", "");
        input.put("parseToolResponse", "");
        input.put("createToolName", "");
        input.put("createToolRequest", "");
        input.put("createToolResponse", "");
        input.put("finalMessage", "");
        return input;
    }

    private Map<String, Object> buildSlotValues(ExpenseGraphRequest request) {
        Map<String, Object> slotValues = new LinkedHashMap<>();
        putIfPresent(slotValues, "costCenter", request.costCenter());
        putIfPresent(slotValues, "imageInfo", request.imageInfo());
        if (request.amount() != null) {
            slotValues.put("amount", request.amount().toPlainString());
        }
        putIfPresent(slotValues, "expenseContent", request.expenseContent());
        return slotValues;
    }

    private GraphRunResult toResult(AgentState state, boolean resumed) {
        return new GraphRunResult(
                resumed,
                Boolean.TRUE.equals(state.<Boolean>value("waitingUserInput").orElse(false)),
                toStringList(state.value("missingFields").orElse(List.of())),
                castMap(state.value("slotValues").orElse(Map.of())),
                state.<Boolean>value("invoiceParsed").orElse(false),
                state.<Boolean>value("expenseCreated").orElse(false),
                state.<String>value("parseToolName").orElse(""),
                state.<String>value("parseToolRequest").orElse(""),
                state.<String>value("parseToolResponse").orElse(""),
                state.<String>value("createToolName").orElse(""),
                state.<String>value("createToolRequest").orElse(""),
                state.<String>value("createToolResponse").orElse(""),
                state.<String>value("finalMessage").orElse("")
        );
    }

    private static void putIfPresent(Map<String, Object> slotValues, String key, String value) {
        if (value != null && !value.isBlank()) {
            slotValues.put(key, value.trim());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<String> toStringList(Object value) {
        if (value instanceof List<?> list) {
            return ((List<Object>) list).stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    private static boolean isMissing(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String s) {
            return s.isBlank();
        }
        if (value instanceof BigDecimal amount) {
            return amount.signum() < 0;
        }
        return false;
    }

    public record ExpenseGraphRequest(
            String caseId,
            String conversationId,
            String userId,
            String costCenter,
            String imageInfo,
            BigDecimal amount,
            String expenseContent,
            boolean invoiceParsed,
            boolean expenseCreated,
            boolean resume
    ) {
    }

    public record GraphRunResult(
            boolean resumed,
            boolean waitingUserInput,
            List<String> missingFields,
            Map<String, Object> slotValues,
            boolean invoiceParsed,
            boolean expenseCreated,
            String parseToolName,
            String parseToolRequest,
            String parseToolResponse,
            String createToolName,
            String createToolRequest,
            String createToolResponse,
            String finalMessage
    ) {
    }

    private static final class ExpenseStateSerializer extends JacksonStateSerializer<AgentState> {
        private ExpenseStateSerializer(ObjectMapper objectMapper) {
            super(AgentState::new, objectMapper.copy());
        }
    }
}
