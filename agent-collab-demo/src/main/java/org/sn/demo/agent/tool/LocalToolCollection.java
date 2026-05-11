package org.sn.demo.agent.tool;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.sn.demo.agent.model.Observation;
import org.sn.demo.agent.model.ToolCall;

/**
 * 本地工具集合。
 *
 * 在真实项目里，这里可以接数据库、HTTP 接口、MCP 工具、文件系统等。
 * 这个 demo 只放几个简单工具，方便看清 ReAct 的 Action/Observation 流程。
 */
public final class LocalToolCollection implements ToolCollection {

    private final Map<String, LocalTool> tools = new LinkedHashMap<>();

    public LocalToolCollection() {
        // 工具 1：获取今天日期。
        tools.put("today", input -> new Observation(LocalDate.now().toString()));

        // 工具 2：返回一段固定的差旅制度示例文本。
        tools.put("travel_policy", input -> new Observation("""
                差旅报销规则摘要：
                1. 机票、火车票、住宿费需要合法票据。
                2. 市内交通和餐补按公司标准执行。
                3. 超标费用需要主管审批。
                4. 出差结束后 7 天内提交报销。
                """.trim()));

        // 工具 3：根据模型传入的参数生成会议通知。
        tools.put("create_meeting_notice", input -> {
            String topic = valueOf(input, "topic", "项目复盘会");
            String time = valueOf(input, "time", LocalDate.now() + " 15:00");
            String participants = valueOf(input, "participants", "项目组全体成员");
            return new Observation("会议通知：请" + participants + "于" + time + "参加“" + topic
                    + "”，请提前准备复盘材料并准时参会。");
        });
    }

    @Override
    public Observation execute(ToolCall call) {
        // 这里是 Action 真正落地的地方：根据工具名找到工具，然后执行。
        if (call == null || call.toolName() == null || call.toolName().isBlank()) {
            return new Observation("工具执行失败：toolName 为空。");
        }
        LocalTool tool = tools.get(call.toolName());
        if (tool == null) {
            return new Observation("工具执行失败：未知工具 " + call.toolName());
        }
        try {
            return tool.execute(call.toolInput() == null ? Map.of() : call.toolInput());
        } catch (Exception e) {
            return new Observation("工具执行异常：" + e.getClass().getSimpleName() + "：" + e.getMessage());
        }
    }

    /**
     * 把工具能力描述给模型。模型只知道这些文字，不会直接看到 Java 方法。
     */
    @Override
    public String describe() {
        return """
                1. today
                   - 用途: 获取今天日期
                   - 输入: {}
                2. travel_policy
                   - 用途: 查询差旅报销制度摘要
                   - 输入: {}
                3. create_meeting_notice
                   - 用途: 生成会议通知文案
                   - 输入: {"topic":"会议主题","time":"会议时间","participants":"参会对象"}
                """.trim();
    }

    private static String valueOf(Map<String, Object> input, String key, String fallback) {
        Object value = input.get(key);
        if (value == null) {
            return fallback;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? fallback : text;
    }
}
