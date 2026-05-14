package org.sn.mcp.service.tool;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
    private static final Pattern AMOUNT_PATTERN = Pattern.compile("(\\d+(?:\\.\\d{1,2})?)\\s*元?");

    @Tool(name = "expense_user_validate", description = "校验报账用户身份和权限，返回模拟的 SAP 员工校验结果")
    public String expenseUserValidate(String caseId, String conversationId, String userId) {
        log.info("[mcp-tool] 开始执行 expense_user_validate，caseId={} conversationId={} userId={}",
                caseId, conversationId, userId);
        boolean valid = userId == null || !userId.toLowerCase().contains("invalid");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("caseId", caseId);
        result.put("conversationId", conversationId);
        result.put("userId", userId);
        result.put("valid", valid);
        result.put("employeeName", valid ? "张三" : "");
        result.put("employeeNo", valid ? "E10086" : "");
        result.put("message", valid ? "用户校验通过，允许发起智能报账。" : "用户校验失败，未找到有效员工或无报账权限。");
        String response = toJson(result);
        log.info("[mcp-tool] expense_user_validate 执行完成，返回结果={}", response);
        return response;
    }

    @Tool(name = "expense_company_list", description = "查询用户可用公司列表，返回模拟的 SAP 公司代码")
    public String expenseCompanyList(String caseId, String userId) {
        log.info("[mcp-tool] 开始执行 expense_company_list，caseId={} userId={}", caseId, userId);
        String response = toJson(Map.of(
                "caseId", caseId,
                "companies", List.of(
                        Map.of("code", "1000", "name", "神州数码集团股份有限公司", "taxNo", "91110000100000001A", "city", "北京"),
                        Map.of("code", "2000", "name", "神州数码云科信息技术有限公司", "taxNo", "91110108700000002B", "city", "北京"),
                        Map.of("code", "3000", "name", "神州数码信息服务股份有限公司", "taxNo", "91440300700000003C", "city", "深圳")
                )
        ));
        log.info("[mcp-tool] expense_company_list 执行完成，返回结果={}", response);
        return response;
    }

    @Tool(name = "expense_cost_center_list", description = "查询成本中心列表，返回模拟的 SAP 成本中心")
    public String expenseCostCenterList(String caseId, String userId, String companyCode) {
        log.info("[mcp-tool] 开始执行 expense_cost_center_list，caseId={} userId={} companyCode={}",
                caseId, userId, companyCode);
        List<Map<String, Object>> costCenters = "2000".equals(companyCode)
                ? List.of(
                Map.of("code", "CC2001", "name", "云科销售一部", "companyCode", "2000", "owner", "王敏"),
                Map.of("code", "CC2002", "name", "云科交付中心", "companyCode", "2000", "owner", "赵磊"),
                Map.of("code", "CC2003", "name", "云科研发平台", "companyCode", "2000", "owner", "陈晨")
        )
                : List.of(
                Map.of("code", "CC1001", "name", "集团市场部", "companyCode", companyCode, "owner", "李娜"),
                Map.of("code", "CC1002", "name", "解决方案事业部", "companyCode", companyCode, "owner", "张伟"),
                Map.of("code", "CC1003", "name", "共享服务中心", "companyCode", companyCode, "owner", "刘洋")
        );
        String response = toJson(Map.of(
                "caseId", caseId,
                "companyCode", companyCode,
                "costCenters", costCenters
        ));
        log.info("[mcp-tool] expense_cost_center_list 执行完成，返回结果={}", response);
        return response;
    }

    @Tool(name = "expense_profit_center_list", description = "查询利润中心列表，返回模拟的 SAP 利润中心")
    public String expenseProfitCenterList(String caseId, String userId, String companyCode) {
        log.info("[mcp-tool] 开始执行 expense_profit_center_list，caseId={} userId={} companyCode={}",
                caseId, userId, companyCode);
        List<Map<String, Object>> profitCenters = "2000".equals(companyCode)
                ? List.of(
                Map.of("code", "PC8201", "name", "云业务利润中心", "companyCode", "2000", "owner", "赵磊"),
                Map.of("code", "PC8202", "name", "行业云解决方案", "companyCode", "2000", "owner", "陈晨")
        )
                : List.of(
                Map.of("code", "PC8001", "name", "企业服务利润中心", "companyCode", companyCode, "owner", "王敏"),
                Map.of("code", "PC8002", "name", "数字化运营利润中心", "companyCode", companyCode, "owner", "李娜"),
                Map.of("code", "PC8003", "name", "集团公共利润中心", "companyCode", companyCode, "owner", "刘洋")
        );
        String response = toJson(Map.of(
                "caseId", caseId,
                "companyCode", companyCode,
                "profitCenters", profitCenters
        ));
        log.info("[mcp-tool] expense_profit_center_list 执行完成，返回结果={}", response);
        return response;
    }

    @Tool(name = "expense_image_list", description = "拉取待报账影像列表，返回模拟的影像数据")
    public String expenseImageList(String caseId, String userId, String expenseType) {
        log.info("[mcp-tool] 开始执行 expense_image_list，caseId={} userId={} expenseType={}",
                caseId, userId, expenseType);
        List<Map<String, Object>> images = "COMMUNICATION".equalsIgnoreCase(String.valueOf(expenseType))
                ? List.of(
                Map.of("imageId", "TEL-202605-001", "title", "中国移动通讯费电子发票-2026年05月", "amount", "128.00", "vendor", "中国移动", "invoiceNo", "CMCC-202605-001", "period", "2026-05"),
                Map.of("imageId", "TEL-202605-002", "title", "中国联通宽带费电子发票-2026年05月", "amount", "89.00", "vendor", "中国联通", "invoiceNo", "CUCC-202605-002", "period", "2026-05"),
                Map.of("imageId", "TEL-202604-003", "title", "中国电信通讯套餐发票-2026年04月", "amount", "156.00", "vendor", "中国电信", "invoiceNo", "CTCC-202604-003", "period", "2026-04")
        )
                : List.of(
                Map.of("imageId", "IMG-202605-001", "title", "增值税电子普通发票-通讯费", "amount", "128.00", "vendor", "中国移动", "invoiceNo", "MOCK-202605-001"),
                Map.of("imageId", "IMG-202605-002", "title", "火车票电子凭证-差旅费", "amount", "356.50", "vendor", "中国铁路", "invoiceNo", "MOCK-202605-002")
        );
        String response = toJson(Map.of(
                "caseId", caseId,
                "expenseType", expenseType,
                "images", images
        ));
        log.info("[mcp-tool] expense_image_list 执行完成，返回结果={}", response);
        return response;
    }

    @Tool(name = "expense_application_list", description = "拉取用户已提交的申请单列表，返回模拟申请单")
    public String expenseApplicationList(String caseId, String userId, String expenseType) {
        log.info("[mcp-tool] 开始执行 expense_application_list，caseId={} userId={} expenseType={}",
                caseId, userId, expenseType);
        String response = toJson(Map.of(
                "caseId", caseId,
                "applications", List.of(
                        Map.of("applicationId", "PRE-202605-001", "title", "上海客户现场差旅事前申请", "amount", "980.00"),
                        Map.of("applicationId", "PRE-202605-002", "title", "北京项目启动差旅事前申请", "amount", "1260.00")
                )
        ));
        log.info("[mcp-tool] expense_application_list 执行完成，返回结果={}", response);
        return response;
    }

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
        String calculatedAmount = resolveInvoiceAmount(imageInfo, amountHint);
        result.put("invoiceNo", resolveInvoiceNo(imageInfo));
        result.put("invoiceType", "SAP_MOCK");
        result.put("amountGuess", calculatedAmount);
        result.put("calculatedAmount", calculatedAmount);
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

    private static String resolveInvoiceAmount(String imageInfo, String amountHint) {
        if (amountHint != null && !amountHint.isBlank()) {
            return amountHint;
        }
        String source = imageInfo == null ? "" : imageInfo;
        if (source.contains("TEL-202605-001") || source.contains("CMCC-202605-001") || source.contains("中国移动")) {
            return "128.00";
        }
        if (source.contains("TEL-202605-002") || source.contains("CUCC-202605-002") || source.contains("中国联通")) {
            return "89.00";
        }
        if (source.contains("TEL-202604-003") || source.contains("CTCC-202604-003") || source.contains("中国电信")) {
            return "156.00";
        }
        Matcher matcher = AMOUNT_PATTERN.matcher(source);
        String lastMatch = "";
        while (matcher.find()) {
            lastMatch = matcher.group(1);
        }
        if (!lastMatch.isBlank()) {
            return lastMatch.contains(".") ? lastMatch : lastMatch + ".00";
        }
        return "128.00";
    }

    private static String resolveInvoiceNo(String imageInfo) {
        String source = imageInfo == null ? "" : imageInfo;
        if (source.contains("TEL-202605-001") || source.contains("中国移动")) {
            return "CMCC-202605-001";
        }
        if (source.contains("TEL-202605-002") || source.contains("中国联通")) {
            return "CUCC-202605-002";
        }
        if (source.contains("TEL-202604-003") || source.contains("中国电信")) {
            return "CTCC-202604-003";
        }
        return "INV-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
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
            appendJsonValue(sb, value);
        }
        sb.append('}');
        return sb.toString();
    }

    private static void appendJsonValue(StringBuilder sb, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof Number || value instanceof Boolean) {
            sb.append(value);
        } else if (value instanceof Map<?, ?> map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append('"').append(escape(String.valueOf(entry.getKey()))).append('"').append(':');
                appendJsonValue(sb, entry.getValue());
            }
            sb.append('}');
        } else if (value instanceof Iterable<?> iterable) {
            sb.append('[');
            boolean first = true;
            for (Object item : iterable) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                appendJsonValue(sb, item);
            }
            sb.append(']');
        } else {
                sb.append('"').append(escape(String.valueOf(value))).append('"');
        }
    }

    private static String escape(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
    }
}
