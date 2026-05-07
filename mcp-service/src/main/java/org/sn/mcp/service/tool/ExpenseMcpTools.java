package org.sn.mcp.service.tool;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

/**
 * 报账流程相关的 MCP 工具。
 *
 * 当前阶段仍然返回 mock 数据，但调用入口统一收敛到独立的 mcp-service，
 * 这样业务服务不再直接在本地拼装工具结果，后续替换为真实集成时只需改这里。
 */
@Service
public class ExpenseMcpTools {

    private static final Logger log = LoggerFactory.getLogger(ExpenseMcpTools.class);
    private static final DateTimeFormatter DATETIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Tool(name = "expense_invoice_parse", description = "解析报账发票内容，返回模拟的发票识别结果")
    public String expenseInvoiceParse(
            String caseId,
            String sessionId,
            String userId,
            String costCenter,
            String imageInfo,
            String expenseContent,
            String amountHint
    ) {
        log.info("[mcp-tool] 开始执行 expense_invoice_parse，caseId={} sessionId={} userId={} costCenter={} amountHint={}",
                caseId, sessionId, userId, costCenter, amountHint);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("caseId", caseId);
        result.put("sessionId", sessionId);
        result.put("userId", userId);
        result.put("costCenter", costCenter);
        result.put("invoiceNo", "INV-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        result.put("invoiceType", "TRAINING_MOCK");
        result.put("amountGuess", amountHint);
        result.put("imageInfoPreview", preview(imageInfo));
        result.put("expenseContentPreview", preview(expenseContent));
        result.put("parsedAt", LocalDateTime.now().format(DATETIME_FORMATTER));
        result.put("status", "PARSED");
        String response = toJson(result);
        log.info("[mcp-tool] expense_invoice_parse 执行完成，返回结果={}", response);
        return response;
    }

    @Tool(name = "expense_create", description = "创建报销单，返回模拟的报销单提交结果")
    public String expenseCreate(
            String caseId,
            String sessionId,
            String userId,
            String costCenter,
            String amount,
            String imageInfo,
            String content
    ) {
        log.info("[mcp-tool] 开始执行 expense_create，caseId={} sessionId={} userId={} costCenter={} amount={}",
                caseId, sessionId, userId, costCenter, amount);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("caseId", caseId);
        result.put("sessionId", sessionId);
        result.put("userId", userId);
        result.put("costCenter", costCenter);
        result.put("expenseId", "EXP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        result.put("amount", amount);
        result.put("imageInfoPreview", preview(imageInfo));
        result.put("contentPreview", preview(content));
        result.put("submittedAt", LocalDateTime.now().format(DATETIME_FORMATTER));
        result.put("status", "SUBMITTED");
        String response = toJson(result);
        log.info("[mcp-tool] expense_create 执行完成，返回结果={}", response);
        return response;
    }

    private static String preview(String content) {
        if (content == null) {
            return "";
        }
        String normalized = content.trim();
        if (normalized.length() <= 80) {
            return normalized;
        }
        return normalized.substring(0, 80) + "...";
    }

    private static String toJson(Map<String, Object> values) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escape(entry.getKey())).append('"').append(':');
            Object value = entry.getValue();
            if (value == null) {
                sb.append("null");
            } else {
                sb.append('"').append(escape(String.valueOf(value))).append('"');
            }
        }
        sb.append('}');
        return sb.toString();
    }

    private static String escape(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
    }
}
