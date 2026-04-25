package org.sn.demo.toy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channels;

/**
 * LangGraph4j 教学用最小示例（不引入 LLM，仅演示：State -> Nodes -> Edges -> Compile -> Invoke）。
 *
 * LangGraph (Python/TS) 概念对应：
 * - State：贯穿整个图的状态（这里用 Map-backed 的 AgentState）
 * - Node：对 State 产生一次 patch（返回 Map<String,Object>）
 * - Edge：节点之间的流转（可做 conditional edge，这里用线性流转）
 */
public final class LangGraph4jToy {

    private static final boolean VERBOSE = true;

    private LangGraph4jToy() {}

    public static void main(String[] args) throws Exception {
        run();
    }

    public static void run() throws Exception {
        log("构建 LangGraph4j StateGraph");

        Map<String, org.bsc.langgraph4j.state.Channel<?>> schema = Map.of(
                "topic", Channels.base(() -> ""),
                "participants", Channels.base(() -> ""),
                "time", Channels.base(() -> ""),
                "today", Channels.base(() -> ""),
                "notice", Channels.base(() -> "")
        );

        StateGraph<AgentState> graph = new StateGraph<>(schema, AgentState::new)
                .addNode("today", AsyncNodeAction.node_async(LangGraph4jToy::todayNode))
                .addNode("notice", AsyncNodeAction.node_async(LangGraph4jToy::noticeNode))
                .addEdge(GraphDefinition.START, "today")
                .addEdge("today", "notice")
                .addEdge("notice", GraphDefinition.END);

        CompiledGraph<AgentState> compiled = graph.compile();

        Map<String, Object> input = Map.of(
                "topic", "项目A复盘会",
                "participants", "项目组成员、产品经理、技术负责人",
                "time", "2026-04-25 10:00-11:30"
        );

        log("开始执行图");
        Optional<AgentState> out = compiled.invoke(input);
        log("执行结束");

        String notice = out.map(s -> s.value("notice", "")).orElse("");
        log("结果 notice：\n" + notice);
    }

    private static Map<String, Object> todayNode(AgentState state) {
        String today = LocalDate.now().toString();
        log("node=today -> today=" + today);
        return Map.of("today", today);
    }

    private static Map<String, Object> noticeNode(AgentState state) {
        String topic = state.value("topic", "");
        String participants = state.value("participants", "");
        String time = state.value("time", "");
        String today = state.value("today", "");

        String notice = "会议通知：请" + participants
                + "于" + time
                + "参加“" + topic + "”会议，请准时参加。（生成日期：" + today + "）";

        log("node=notice -> 生成通知");
        return Map.of("notice", notice);
    }

    private static void log(String msg) {
        if (!VERBOSE) {
            return;
        }
        System.out.println("[" + Instant.now() + "] " + msg);
    }
}

