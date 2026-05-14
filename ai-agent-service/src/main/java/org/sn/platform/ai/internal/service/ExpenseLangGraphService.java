package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncEdgeAction;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.serializer.plain_text.jackson.JacksonStateSerializer;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ExpenseLangGraphService {

    private static final Logger log = LoggerFactory.getLogger(ExpenseLangGraphService.class);
    /*
     * LangGraph4J 的 StateGraph 本质上维护的是一个 Map<String, Object> 状态。
     *
     * 这里没有把 caseId、companyCode、currentStep 等字段都平铺到 schema 里，
     * 而是只放一个 context 通道。好处是：
     * 1. 报账流程上下文有一个明确的领域对象，后续加字段不需要改一堆 schema key。
     * 2. checkpoint 保存的是完整 ExpenseWorkflowContext，恢复时更接近“业务流程快照”。
     * 3. 节点之间传递的是同一个上下文对象，代码更容易看出流程进行到了哪一步。
     */
    private static final String CONTEXT = "context";
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final McpToolExecutorService mcpToolExecutorService;
    private final ObjectMapper objectMapper;
    private final MysqlLangGraphCheckpointSaver checkpointSaver;
    private final CompiledGraph<AgentState> graph;

    public ExpenseLangGraphService(
            McpToolExecutorService mcpToolExecutorService,
            ObjectMapper objectMapper,
            MysqlLangGraphCheckpointSaver checkpointSaver
    ) throws Exception {
        this.mcpToolExecutorService = mcpToolExecutorService;
        this.objectMapper = objectMapper;
        this.checkpointSaver = checkpointSaver;
        this.graph = buildGraph();
    }

    public GraphRunResult run(ExpenseGraphRequest request) {
        /*
         * threadId 是 LangGraph4J checkpoint 的关键索引。
         *
         * 我们用 caseId 作为 threadId，含义是：
         * 同一个报账 case 的每一轮用户输入，都能找到同一份图状态快照。
         * 服务重启后，只要 MySQL 中的 checkpoint 记录还在，graph.invoke(GraphInput.resume(), config)
         * 就能从上次中断的位置继续。
         */
        RunnableConfig config = RunnableConfig.builder().threadId(request.caseId()).build();
        if (request.resume()) {
            try {
                /*
                 * 用户第二轮、第三轮补充的信息先由 ExpenseFlowService 合并到 slotValues。
                 * 这里用 graph.updateState(...) 把最新上下文写回 checkpoint 对应的图状态。
                 *
                 * 注意：updateState 不是执行节点，它只是更新图状态；
                 * 真正继续执行发生在下面的 graph.invoke(GraphInput.resume(), resumedConfig)。
                 */
                ExpenseWorkflowContext resumed = fromRequest(request);
                resumed.waitingUserInput = false;
                resumed.missingFields = new ArrayList<>();
                resumed.promptPayload = new LinkedHashMap<>();
                RunnableConfig resumedConfig = graph.updateState(config, Map.of(CONTEXT, resumed));
                /*
                 * GraphInput.resume() 表示“从上次 interrupt 的位置继续跑”。
                 * 由于 buildGraph() 里配置了 interruptBefore("await_user_input")，
                 * 上次流程会停在 await_user_input 之前；本次 resume 后会继续进入等待节点，
                 * 再通过 await_user_input -> prepare_type 这条边重新校验上下文并推进后续步骤。
                 */
                GraphRunResult result = toResult(graph.invoke(GraphInput.resume(), resumedConfig).orElseThrow(), true);
                cleanupCheckpointIfDone(config, result);
                return result;
            } catch (Exception ex) {
                log.warn("[ExpenseLangGraph] checkpoint resume 失败，降级为重建图 caseId={} conversationId={}",
                        request.caseId(), request.conversationId(), ex);
                // checkpoint 可能被清理或迁移，直接用当前落库状态重建图。
            }
        }

        GraphRunResult result = toResult(graph.invoke(Map.of(CONTEXT, fromRequest(request)), config).orElseThrow(), false);
        cleanupCheckpointIfDone(config, result);
        return result;
    }
    private CompiledGraph<AgentState> buildGraph() throws Exception {
        Map<String, org.bsc.langgraph4j.state.Channel<?>> schema = new LinkedHashMap<>();
        /*
         * schema 定义“图状态里有哪些通道，以及每个通道的默认值和合并策略”。
         *
         * Channels.base(...) 表示普通覆盖语义：节点返回新的 context 时，
         * 新 context 会覆盖旧 context。这里没有使用 appender，是因为报账上下文不是追加日志，
         * 而是一份不断被更新的流程快照；toolTrace 这种列表追加逻辑由业务代码 addTrace 负责。
         */
        schema.put(CONTEXT, Channels.base(ExpenseWorkflowContext::new));

        /*
         * StateGraph 的三个核心概念：
         *
         * 1. Node：一个业务步骤，比如选择公司、选择成本中心、解析发票。
         *    节点函数入参是当前 AgentState，返回 Map<String,Object> 作为状态增量。
         *
         * 2. Edge：固定下一步，比如 parse_invoice_amount 后一定进入 confirm_amount。
         *
         * 3. ConditionalEdge：根据当前状态动态决定下一步。
         *    例如 routeWaitOrNext 看到 ctx.waitingUserInput=true，就走 await_user_input；
         *    否则继续走下一业务节点。
         */
        StateGraph<AgentState> stateGraph = new StateGraph<>(schema, new ExpenseStateSerializer(objectMapper))
                .addNode("prepare_type", AsyncNodeAction.node_async(this::prepareType))
                .addNode("validate_user", AsyncNodeAction.node_async(this::validateUser))
                .addNode("choose_company", AsyncNodeAction.node_async(this::chooseCompany))
                .addNode("choose_cost_center", AsyncNodeAction.node_async(this::chooseCostCenter))
                .addNode("choose_profit_center", AsyncNodeAction.node_async(this::chooseProfitCenter))
                .addNode("special_process", AsyncNodeAction.node_async(this::specialProcess))
                .addNode("parse_invoice_amount", AsyncNodeAction.node_async(this::parseInvoiceAmount))
                .addNode("confirm_amount", AsyncNodeAction.node_async(this::confirmAmount))
                .addNode("create_document", AsyncNodeAction.node_async(this::createDocument))
                .addNode("await_user_input", AsyncNodeAction.node_async(this::awaitUserInput))
                .addNode("finish", AsyncNodeAction.node_async(this::finish))
                .addEdge(GraphDefinition.START, "prepare_type")
                .addConditionalEdges("prepare_type", AsyncEdgeAction.edge_async(this::routeWaitOrNext), Map.of("wait", "await_user_input", "next", "validate_user"))
                .addConditionalEdges("validate_user", AsyncEdgeAction.edge_async(this::routeValidateUser), Map.of("stop", "finish", "next", "choose_company"))
                .addConditionalEdges("choose_company", AsyncEdgeAction.edge_async(this::routeWaitOrNext), Map.of("wait", "await_user_input", "next", "choose_cost_center"))
                .addConditionalEdges("choose_cost_center", AsyncEdgeAction.edge_async(this::routeWaitOrNext), Map.of("wait", "await_user_input", "next", "choose_profit_center"))
                .addConditionalEdges("choose_profit_center", AsyncEdgeAction.edge_async(this::routeWaitOrNext), Map.of("wait", "await_user_input", "next", "special_process"))
                .addConditionalEdges("special_process", AsyncEdgeAction.edge_async(this::routeAfterSpecial), Map.of("wait", "await_user_input", "invoice", "parse_invoice_amount", "confirm", "confirm_amount"))
                .addEdge("parse_invoice_amount", "confirm_amount")
                .addConditionalEdges("confirm_amount", AsyncEdgeAction.edge_async(this::routeWaitOrNext), Map.of("wait", "await_user_input", "next", "create_document"))
                .addEdge("create_document", "finish")
                .addConditionalEdges("await_user_input", AsyncEdgeAction.edge_async(this::routeAfterUserInput), Map.of(
                        "prepare_type", "prepare_type",
                        "choose_company", "choose_company",
                        "choose_cost_center", "choose_cost_center",
                        "choose_profit_center", "choose_profit_center",
                        "special_process", "special_process",
                        "confirm_amount", "confirm_amount"
                ))
                .addEdge("finish", GraphDefinition.END);

        return stateGraph.compile(CompileConfig.builder()
                /*
                 * checkpointSaver 负责把每次图执行后的状态保存到 MySQL。
                 * 这就是“项目重启后还能恢复”的基础。
                 */
                .checkpointSaver(checkpointSaver)
                /*
                 * 交互式流程的关键点在这里：interruptBefore("await_user_input")。
                 *
                 * 当某个业务节点发现缺少用户输入，会调用 waitFor(...)：
                 * - 设置 ctx.waitingUserInput=true
                 * - 设置缺失字段 missingFields
                 * - 设置前端要渲染的 promptPayload
                 *
                 * 条件边 routeWaitOrNext 随后会把流程路由到 await_user_input。
                 * 但因为这里配置的是 interruptBefore，图会在真正执行 await_user_input 前暂停，
                 * 把当前状态写入 checkpoint，然后本次 invoke 返回给调用方。
                 *
                 * 调用方再把 promptPayload 返回给前端，前端渲染卡片/下拉/确认按钮。
                 * 用户下一条消息回来后，run(... resume=true) 会把补充字段写回状态并 resume。
                 */
                .interruptBefore("await_user_input")
                .build());
    }

    private Map<String, Object> prepareType(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (isBlank(ctx.slotValues.get("expenseType"))) {
            /*
             * waitFor 是本类封装的“请求用户交互”方法。
             * 它不会直接阻塞线程，而是把“需要用户选择什么”写进上下文。
             * 后续条件边看到 waitingUserInput=true，就会进入 interrupt 流程。
             */
            return waitFor(ctx, "expenseType", "请选择要进入的报账类型。", Map.of(
                    "mode", "expense_type_cards",
                    "cards", expenseTypeCards(ctx.slotValues.get("detectedExpenseType"))
            ), WorkflowStep.CHOOSE_EXPENSE_TYPE);
        }
        normalizeExpenseType(ctx.slotValues);
        ctx.waitingUserInput = false;
        ctx.currentStep = WorkflowStep.VALIDATE_USER;
        return update(ctx);
    }

    private Map<String, Object> validateUser(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (ctx.userValidated) {
            ctx.currentStep = WorkflowStep.CHOOSE_COMPANY;
            return update(ctx);
        }
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_user_validate", baseReq(ctx));
        Map<String, Object> parsed = readMap(result.responseText());
        addTrace(ctx, result);
        if (!Boolean.TRUE.equals(parsed.get("valid"))) {
            ctx.terminated = true;
            ctx.currentStep = WorkflowStep.USER_VALIDATE_FAILED;
            ctx.finalMessage = String.valueOf(parsed.getOrDefault("message", "用户校验失败，报账流程已终止。"));
            return update(ctx);
        }
        ctx.userValidated = true;
        ctx.currentStep = WorkflowStep.CHOOSE_COMPANY;
        return update(ctx);
    }

    private Map<String, Object> chooseCompany(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (hasText(ctx.slotValues.get("companyCode"))) {
            ctx.waitingUserInput = false;
            ctx.currentStep = WorkflowStep.CHOOSE_COST_CENTER;
            return update(ctx);
        }
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_company_list", baseReq(ctx));
        addTrace(ctx, result);
        List<Map<String, Object>> companies = listFrom(readMap(result.responseText()), "companies");
        if (companies.size() == 1) {
            Map<String, Object> company = companies.get(0);
            ctx.slotValues.put("companyCode", company.get("code"));
            ctx.slotValues.put("companyName", company.get("name"));
            ctx.currentStep = WorkflowStep.CHOOSE_COST_CENTER;
            return update(ctx);
        }
        return waitFor(ctx, "companyCode", "请选择报账公司。", Map.of(
                "mode", "single_select",
                "field", "companyCode",
                "title", "选择公司",
                "options", toOptions(companies, "code", "name")
        ), WorkflowStep.CHOOSE_COMPANY);
    }

    private Map<String, Object> chooseCostCenter(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (hasText(ctx.slotValues.get("costCenter"))) {
            ctx.waitingUserInput = false;
            ctx.currentStep = WorkflowStep.CHOOSE_PROFIT_CENTER;
            return update(ctx);
        }
        Map<String, Object> req = baseReq(ctx);
        req.put("companyCode", ctx.slotValues.get("companyCode"));
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_cost_center_list", req);
        addTrace(ctx, result);
        List<Map<String, Object>> items = listFrom(readMap(result.responseText()), "costCenters");
        return waitFor(ctx, "costCenter", "请选择成本中心。", Map.of(
                "mode", "single_select",
                "field", "costCenter",
                "title", "选择成本中心",
                "options", toOptions(items, "code", "name")
        ), WorkflowStep.CHOOSE_COST_CENTER);
    }

    private Map<String, Object> chooseProfitCenter(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (hasText(ctx.slotValues.get("profitCenter"))) {
            ctx.waitingUserInput = false;
            ctx.currentStep = WorkflowStep.SPECIAL_PROCESS;
            return update(ctx);
        }
        Map<String, Object> req = baseReq(ctx);
        req.put("companyCode", ctx.slotValues.get("companyCode"));
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_profit_center_list", req);
        addTrace(ctx, result);
        List<Map<String, Object>> items = listFrom(readMap(result.responseText()), "profitCenters");
        return waitFor(ctx, "profitCenter", "请选择利润中心。", Map.of(
                "mode", "single_select",
                "field", "profitCenter",
                "title", "选择利润中心",
                "options", toOptions(items, "code", "name")
        ), WorkflowStep.CHOOSE_PROFIT_CENTER);
    }

    private Map<String, Object> specialProcess(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        ExpenseKind kind = expenseKind(ctx.slotValues.get("expenseType"));
        if (kind.requiresApplication() && isBlank(ctx.slotValues.get("applicationId"))) {
            Map<String, Object> req = baseReq(ctx);
            req.put("expenseType", ctx.slotValues.get("expenseType"));
            McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_application_list", req);
            addTrace(ctx, result);
            List<Map<String, Object>> items = listFrom(readMap(result.responseText()), "applications");
            return waitFor(ctx, "applicationId", "请选择要关联的申请单。", Map.of(
                    "mode", "single_select",
                    "field", "applicationId",
                    "title", "选择申请单",
                    "options", toOptions(items, "applicationId", "title")
            ), WorkflowStep.CHOOSE_APPLICATION);
        }
        if (kind.requiresImage() && isBlank(ctx.slotValues.get("selectedImageId")) && isBlank(ctx.slotValues.get("imageInfo"))) {
            Map<String, Object> req = baseReq(ctx);
            req.put("expenseType", ctx.slotValues.get("expenseType"));
            McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_image_list", req);
            addTrace(ctx, result);
            List<Map<String, Object>> items = listFrom(readMap(result.responseText()), "images");
            return waitFor(ctx, "selectedImageId", "请选择影像，或上传影像后提交 imageInfo。", Map.of(
                    "mode", "image_select_or_upload",
                    "field", "selectedImageId",
                    "uploadField", "imageInfo",
                    "title", "选择或上传影像",
                    "options", toOptions(items, "imageId", "title")
            ), WorkflowStep.CHOOSE_IMAGE);
        }
        ctx.waitingUserInput = false;
        ctx.currentStep = WorkflowStep.PARSE_OR_CONFIRM_AMOUNT;
        return update(ctx);
    }

    private Map<String, Object> parseInvoiceAmount(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (ctx.invoiceParsed) {
            ctx.currentStep = WorkflowStep.CONFIRM_AMOUNT;
            return update(ctx);
        }
        Map<String, Object> req = baseReq(ctx);
        req.put("costCenter", ctx.slotValues.get("costCenter"));
        req.put("imageInfo", firstNonBlank(ctx.slotValues.get("imageInfo"), ctx.slotValues.get("selectedImageId")));
        req.put("expenseContent", ctx.slotValues.get("expenseContent"));
        req.put("amountHint", ctx.slotValues.get("amount"));
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_invoice_parse", req);
        addTrace(ctx, result);
        Map<String, Object> parsed = readMap(result.responseText());
        if (isBlank(ctx.slotValues.get("amount")) && hasText(parsed.get("calculatedAmount"))) {
            ctx.slotValues.put("amount", parsed.get("calculatedAmount"));
        }
        ctx.invoiceParsed = true;
        ctx.currentStep = WorkflowStep.CONFIRM_AMOUNT;
        return update(ctx);
    }

    private Map<String, Object> confirmAmount(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (Boolean.TRUE.equals(toBoolean(ctx.slotValues.get("amountConfirmed")))) {
            ctx.waitingUserInput = false;
            ctx.currentStep = WorkflowStep.CREATE_DOCUMENT;
            return update(ctx);
        }
        if (isBlank(ctx.slotValues.get("amount"))) {
            return waitFor(ctx, "amount", "未计算到报账金额，请输入金额。", Map.of(
                    "mode", "amount_input",
                    "field", "amount"
            ), WorkflowStep.CONFIRM_AMOUNT);
        }
        return waitFor(ctx, "amountConfirmed", "请确认报账金额：" + ctx.slotValues.get("amount"), Map.of(
                "mode", "amount_confirm",
                "field", "amountConfirmed",
                "amount", ctx.slotValues.get("amount"),
                "currency", "CNY"
        ), WorkflowStep.CONFIRM_AMOUNT);
    }

    private Map<String, Object> createDocument(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (ctx.expenseCreated) {
            ctx.currentStep = WorkflowStep.DONE;
            return update(ctx);
        }
        Map<String, Object> req = baseReq(ctx);
        req.put("costCenter", ctx.slotValues.get("costCenter"));
        req.put("amount", ctx.slotValues.get("amount"));
        req.put("imageInfo", firstNonBlank(ctx.slotValues.get("imageInfo"), ctx.slotValues.get("selectedImageId"), ctx.slotValues.get("applicationId")));
        req.put("content", firstNonBlank(ctx.slotValues.get("expenseContent"), ctx.slotValues.get("expenseTypeName")));
        McpToolExecutorService.ToolExecutionResult result = mcpToolExecutorService.execute("expense_create", req);
        addTrace(ctx, result);
        ctx.expenseCreated = true;
        ctx.currentStep = WorkflowStep.DONE;
        ctx.finalMessage = "报账单已创建完成，金额 " + ctx.slotValues.get("amount") + " 元。MCP 返回：" + result.responseText();
        return update(ctx);
    }

    private Map<String, Object> awaitUserInput(AgentState state) {
        return update(context(state));
    }

    private Map<String, Object> finish(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        ctx.waitingUserInput = false;
        if (isBlank(ctx.finalMessage)) {
            ctx.finalMessage = "报账流程已结束。";
        }
        return update(ctx);
    }

    private String routeValidateUser(AgentState state) {
        /*
         * 条件边函数只负责返回路由 key，不做业务副作用。
         * validate_user 节点如果发现用户无权限，会设置 ctx.terminated=true；
         * 这里看到 terminated 后返回 stop，图就进入 finish 并结束。
         */
        return context(state).terminated ? "stop" : "next";
    }

    private String routeWaitOrNext(AgentState state) {
        /*
         * 这是大部分交互式节点复用的路由逻辑：
         * - waitingUserInput=true：说明节点已经准备好了 promptPayload，需要暂停等用户。
         * - waitingUserInput=false：说明当前信息足够，可以继续跑后续节点。
         */
        return context(state).waitingUserInput ? "wait" : "next";
    }

    private String routeAfterSpecial(AgentState state) {
        ExpenseWorkflowContext ctx = context(state);
        if (ctx.waitingUserInput) {
            return "wait";
        }
        return expenseKind(ctx.slotValues.get("expenseType")).requiresInvoiceAmount() ? "invoice" : "confirm";
    }

    private String routeAfterUserInput(AgentState state) {
        return switch (context(state).currentStep) {
            case CHOOSE_EXPENSE_TYPE, START, VALIDATE_USER, USER_VALIDATE_FAILED -> "prepare_type";
            case CHOOSE_COMPANY -> "choose_company";
            case CHOOSE_COST_CENTER -> "choose_cost_center";
            case CHOOSE_PROFIT_CENTER -> "choose_profit_center";
            case SPECIAL_PROCESS, CHOOSE_APPLICATION, CHOOSE_IMAGE, PARSE_OR_CONFIRM_AMOUNT -> "special_process";
            case CONFIRM_AMOUNT -> "confirm_amount";
            case CREATE_DOCUMENT, DONE -> "confirm_amount";
        };
    }

    private void cleanupCheckpointIfDone(RunnableConfig config, GraphRunResult result) {
        if (result != null && (result.expenseCreated() || result.terminated())) {
            checkpointSaver.delete(config);
        }
    }

    private ExpenseWorkflowContext fromRequest(ExpenseGraphRequest request) {
        ExpenseWorkflowContext ctx = new ExpenseWorkflowContext();
        ctx.caseId = request.caseId();
        ctx.conversationId = request.conversationId();
        ctx.userId = request.userId();
        ctx.slotValues = new LinkedHashMap<>(request.slotValues() == null ? Map.of() : request.slotValues());
        ctx.currentStep = WorkflowStep.fromCode(request.currentStep());
        ctx.userValidated = request.userValidated();
        ctx.invoiceParsed = request.invoiceParsed();
        ctx.expenseCreated = request.expenseCreated();
        return ctx;
    }

    private GraphRunResult toResult(AgentState state, boolean resumed) {
        ExpenseWorkflowContext ctx = context(state);
        return new GraphRunResult(
                resumed,
                ctx.waitingUserInput,
                ctx.terminated,
                ctx.missingFields,
                ctx.slotValues,
                ctx.currentStep.code(),
                ctx.promptMessage,
                ctx.promptPayload,
                ctx.toolTrace,
                ctx.userValidated,
                ctx.invoiceParsed,
                ctx.expenseCreated,
                ctx.finalMessage
        );
    }

    private Map<String, Object> waitFor(ExpenseWorkflowContext ctx, String field, String message, Map<String, Object> payload, WorkflowStep currentStep) {
        /*
         * 这里就是“交互式”的业务协议：
         *
         * missingFields：告诉调用方缺哪个字段，例如 companyCode、costCenter。
         * promptMessage：给用户看的提示语。
         * promptPayload：给前端渲染交互控件的数据，例如单选列表、影像列表、金额确认。
         * currentStep：把流程停在哪一步落入上下文，方便落库、排查和恢复。
         * waitingUserInput：条件边会根据它把流程送到 await_user_input，并触发 interrupt。
         */
        ctx.missingFields = new ArrayList<>(List.of(field));
        ctx.waitingUserInput = true;
        ctx.promptMessage = message;
        ctx.promptPayload = new LinkedHashMap<>(payload);
        ctx.currentStep = currentStep;
        return update(ctx);
    }

    private Map<String, Object> update(ExpenseWorkflowContext ctx) {
        return Map.of(CONTEXT, ctx);
    }

    private ExpenseWorkflowContext context(AgentState state) {
        /*
         * checkpoint 经过 Jackson 序列化/反序列化后，context 有时可能不是
         * ExpenseWorkflowContext 实例，而是 LinkedHashMap。
         * 所以这里做一次兼容转换，确保节点内部始终拿到强类型上下文对象。
         */
        Object value = state.value(CONTEXT).orElseGet(ExpenseWorkflowContext::new);
        if (value instanceof ExpenseWorkflowContext ctx) {
            return ctx;
        }
        return objectMapper.convertValue(value, ExpenseWorkflowContext.class);
    }

    private void addTrace(ExpenseWorkflowContext ctx, McpToolExecutorService.ToolExecutionResult result) {
        ctx.toolTrace.add(Map.of(
                "tool", result.displayToolName(),
                "requestJson", result.requestJson(),
                "responseText", result.responseText()
        ));
    }

    private Map<String, Object> baseReq(ExpenseWorkflowContext ctx) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("caseId", ctx.caseId);
        req.put("conversationId", ctx.conversationId);
        req.put("sessionId", ctx.conversationId);
        req.put("userId", ctx.userId);
        return req;
    }

    private void normalizeExpenseType(Map<String, Object> slots) {
        ExpenseKind kind = expenseKind(slots.get("expenseType"));
        slots.put("expenseType", kind.code());
        slots.put("expenseTypeName", kind.displayName());
    }

    private List<Map<String, Object>> expenseTypeCards(Object detected) {
        String detectedCode = String.valueOf(detected == null ? "" : detected);
        List<Map<String, Object>> cards = new ArrayList<>();
        for (ExpenseKind kind : ExpenseKind.values()) {
            cards.add(Map.of(
                    "code", kind.code(),
                    "title", kind.displayName(),
                    "description", kind.description(),
                    "requiresImage", kind.requiresImage(),
                    "requiresInvoiceAmount", kind.requiresInvoiceAmount(),
                    "requiresApplication", kind.requiresApplication(),
                    "highlight", kind.code().equalsIgnoreCase(detectedCode)
            ));
        }
        return cards;
    }

    private ExpenseKind expenseKind(Object value) {
        String code = value == null ? "" : String.valueOf(value).trim();
        for (ExpenseKind kind : ExpenseKind.values()) {
            if (kind.code().equalsIgnoreCase(code) || kind.displayName().contains(code) || code.contains(kind.displayName())) {
                return kind;
            }
        }
        return ExpenseKind.COMMUNICATION;
    }

    private Map<String, Object> readMap(String json) {
        try {
            return objectMapper.readValue(json, MAP_TYPE);
        } catch (Exception ex) {
            log.warn("[ExpenseLangGraph] MCP 返回结果 JSON 解析失败 responseText={}", trim(json, 500), ex);
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> listFrom(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof List<?> list) {
            return list.stream()
                    .filter(Map.class::isInstance)
                    .map(item -> (Map<String, Object>) item)
                    .toList();
        }
        return List.of();
    }

    private List<Map<String, Object>> toOptions(List<Map<String, Object>> rows, String valueKey, String labelKey) {
        return rows.stream()
                .map(row -> Map.of(
                        "value", String.valueOf(row.get(valueKey)),
                        "label", String.valueOf(row.get(labelKey)),
                        "raw", row
                ))
                .toList();
    }

    private static boolean hasText(Object value) {
        return value != null && !String.valueOf(value).trim().isBlank();
    }

    private static boolean isBlank(Object value) {
        return !hasText(value);
    }

    private static Object firstNonBlank(Object... values) {
        for (Object value : values) {
            if (hasText(value)) {
                return String.valueOf(value).trim();
            }
        }
        return "";
    }

    private static Boolean toBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value == null) {
            return false;
        }
        String text = String.valueOf(value).trim();
        return "true".equalsIgnoreCase(text) || "yes".equalsIgnoreCase(text) || "确认".equals(text) || "1".equals(text);
    }

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }

    public record ExpenseGraphRequest(
            String caseId,
            String conversationId,
            String userId,
            Map<String, Object> slotValues,
            String currentStep,
            boolean userValidated,
            boolean invoiceParsed,
            boolean expenseCreated,
            boolean resume
    ) {
    }

    public record GraphRunResult(
            boolean resumed,
            boolean waitingUserInput,
            boolean terminated,
            List<String> missingFields,
            Map<String, Object> slotValues,
            String currentStep,
            String promptMessage,
            Map<String, Object> promptPayload,
            List<Map<String, Object>> toolTrace,
            boolean userValidated,
            boolean invoiceParsed,
            boolean expenseCreated,
            String finalMessage
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExpenseWorkflowContext {
        /*
         * 报账工作流上下文。
         *
         * 这份对象就是 LangGraph checkpoint 里最重要的数据：
         * - 用户已经选了什么：slotValues
         * - 流程现在停在哪：currentStep
         * - 是否需要用户补充：waitingUserInput / missingFields / promptPayload
         * - 哪些业务动作已经做过：userValidated / invoiceParsed / expenseCreated
         * - 调过哪些 MCP 工具：toolTrace
         *
         * 一句话：节点只负责读写这个对象，边只负责根据这个对象决定下一步。
         */
        public String caseId = "";
        public String conversationId = "";
        public String userId = "";
        public Map<String, Object> slotValues = new LinkedHashMap<>();
        public List<String> missingFields = new ArrayList<>();
        public boolean waitingUserInput;
        public boolean terminated;
        public WorkflowStep currentStep = WorkflowStep.START;
        public String promptMessage = "";
        public Map<String, Object> promptPayload = new LinkedHashMap<>();
        public List<Map<String, Object>> toolTrace = new ArrayList<>();
        public boolean userValidated;
        public boolean invoiceParsed;
        public boolean expenseCreated;
        public String finalMessage = "";
    }

    public enum WorkflowStep {
        START("START"),
        CHOOSE_EXPENSE_TYPE("CHOOSE_EXPENSE_TYPE"),
        VALIDATE_USER("VALIDATE_USER"),
        USER_VALIDATE_FAILED("USER_VALIDATE_FAILED"),
        CHOOSE_COMPANY("CHOOSE_COMPANY"),
        CHOOSE_COST_CENTER("CHOOSE_COST_CENTER"),
        CHOOSE_PROFIT_CENTER("CHOOSE_PROFIT_CENTER"),
        SPECIAL_PROCESS("SPECIAL_PROCESS"),
        CHOOSE_APPLICATION("CHOOSE_APPLICATION"),
        CHOOSE_IMAGE("CHOOSE_IMAGE"),
        PARSE_OR_CONFIRM_AMOUNT("PARSE_OR_CONFIRM_AMOUNT"),
        CONFIRM_AMOUNT("CONFIRM_AMOUNT"),
        CREATE_DOCUMENT("CREATE_DOCUMENT"),
        DONE("DONE");

        private final String code;

        WorkflowStep(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }

        public static WorkflowStep fromCode(String code) {
            if (code == null || code.isBlank()) {
                return START;
            }
            for (WorkflowStep step : values()) {
                if (step.code.equalsIgnoreCase(code.trim()) || step.name().equalsIgnoreCase(code.trim())) {
                    return step;
                }
            }
            return START;
        }
    }

    private enum ExpenseKind {
        COMMUNICATION("COMMUNICATION", "通讯费", "手机话费、网络通讯等日常通讯费用，可通过发票影像计算报账金额。", true, true, false),
        CHILDCARE("CHILDCARE", "入托费", "员工子女入托相关费用，需选择或上传票据影像后确认金额。", true, true, false),
        TRAVEL("TRAVEL", "差旅费", "交通、住宿、出差补贴等差旅费用，需关联影像并按票据计算金额。", true, true, false),
        PRE_APPLICATION("PRE_APPLICATION", "事前申请单", "无需影像流程，先拉取用户已提交申请单，选择后创建申请类单据。", false, false, true);

        private final String code;
        private final String displayName;
        private final String description;
        private final boolean requiresImage;
        private final boolean requiresInvoiceAmount;
        private final boolean requiresApplication;

        ExpenseKind(String code, String name, String description, boolean requiresImage, boolean requiresInvoiceAmount, boolean requiresApplication) {
            this.code = code;
            this.displayName = name;
            this.description = description;
            this.requiresImage = requiresImage;
            this.requiresInvoiceAmount = requiresInvoiceAmount;
            this.requiresApplication = requiresApplication;
        }

        public String code() {
            return code;
        }

        public String displayName() {
            return displayName;
        }

        public String description() {
            return description;
        }

        public boolean requiresImage() {
            return requiresImage;
        }

        public boolean requiresInvoiceAmount() {
            return requiresInvoiceAmount;
        }

        public boolean requiresApplication() {
            return requiresApplication;
        }
    }

    public static final class ExpenseStateSerializer extends JacksonStateSerializer<AgentState> {
        public ExpenseStateSerializer(ObjectMapper objectMapper) {
            super(AgentState::new, objectMapper.copy());
        }
    }
}
