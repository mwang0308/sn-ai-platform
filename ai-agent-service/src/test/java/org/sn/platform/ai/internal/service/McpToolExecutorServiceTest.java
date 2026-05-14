package org.sn.platform.ai.internal.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;

class McpToolExecutorServiceTest {

    private final McpToolExecutorService service = new McpToolExecutorService(
            new EmptyToolCallbackProvider(),
            new ObjectMapper()
    );

    @Test
    void normalizesMcpTextContentArray() {
        String responseText = """
                [{"text":"{\\"valid\\":true,\\"message\\":\\"ok\\"}"}]
                """;

        assertThat(service.normalizeMcpResponseText(responseText))
                .isEqualTo("{\"valid\":true,\"message\":\"ok\"}");
    }

    @Test
    void keepsPlainBusinessJsonUnchanged() {
        String responseText = "{\"valid\":true,\"message\":\"ok\"}";

        assertThat(service.normalizeMcpResponseText(responseText))
                .isEqualTo(responseText);
    }

    @Test
    void normalizesMcpContentObject() {
        String responseText = """
                {"content":[{"text":"{\\"valid\\":true,\\"message\\":\\"ok\\"}"}]}
                """;

        assertThat(service.normalizeMcpResponseText(responseText))
                .isEqualTo("{\"valid\":true,\"message\":\"ok\"}");
    }

    @Test
    void keepsNonJsonTextContentWrapped() {
        String responseText = """
                [{"text":"plain message"}]
                """;

        assertThat(service.normalizeMcpResponseText(responseText))
                .isEqualTo(responseText);
    }

    @Test
    void executeAllowsNullArgumentValues() {
        CapturingToolCallback callback = new CapturingToolCallback();
        McpToolExecutorService service = new McpToolExecutorService(
                () -> new ToolCallback[]{callback},
                new ObjectMapper()
        );

        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("caseId", "case-001");
        arguments.put("amountHint", null);
        arguments.put("expenseContent", null);

        McpToolExecutorService.ToolExecutionResult result = service.execute("expense_invoice_parse", arguments);

        assertThat(callback.requestJson).contains("\"amountHint\":null");
        assertThat(result.responseText()).isEqualTo("{\"ok\":true}");
    }

    private static class EmptyToolCallbackProvider implements ToolCallbackProvider {

        @Override
        public ToolCallback[] getToolCallbacks() {
            return new ToolCallback[0];
        }
    }

    private static class CapturingToolCallback implements ToolCallback {

        private String requestJson;

        @Override
        public ToolDefinition getToolDefinition() {
            return ToolDefinition.builder()
                    .name("shared-server_expense_invoice_parse")
                    .description("test")
                    .inputSchema("{}")
                    .build();
        }

        @Override
        public String call(String toolInput) {
            this.requestJson = toolInput;
            return """
                    [{"text":"{\\"ok\\":true}"}]
                    """;
        }
    }
}
