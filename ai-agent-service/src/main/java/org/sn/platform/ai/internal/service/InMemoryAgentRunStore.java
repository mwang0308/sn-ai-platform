package org.sn.platform.ai.internal.service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;
import org.springframework.stereotype.Service;

@Service
public class InMemoryAgentRunStore implements AgentRunStore {

    private static final int MAX_RUNS = 500;

    private final ConcurrentMap<String, AgentRunSnapshot> byRunId = new ConcurrentHashMap<>();
    private final Deque<String> order = new ArrayDeque<>();
    private final Object lock = new Object();

    @Override
    public void save(AgentExecuteRequest request, AgentExecuteResponse response) {
        if (response == null || response.runId() == null || response.runId().isBlank()) {
            return;
        }
        String runId = response.runId().trim();
        byRunId.put(runId, new AgentRunSnapshot(runId, Instant.now(), request, response));

        synchronized (lock) {
            order.addFirst(runId);
            while (order.size() > MAX_RUNS) {
                String evicted = order.removeLast();
                byRunId.remove(evicted);
            }
        }
    }

    @Override
    public Optional<AgentRunSnapshot> get(String runId) {
        if (runId == null || runId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byRunId.get(runId.trim()));
    }

    @Override
    public List<AgentRunSnapshot> latest(int limit) {
        int n = Math.max(1, Math.min(limit, 100));
        List<String> ids = new ArrayList<>(n);
        synchronized (lock) {
            int i = 0;
            for (String id : order) {
                ids.add(id);
                if (++i >= n) break;
            }
        }
        List<AgentRunSnapshot> out = new ArrayList<>(ids.size());
        for (String id : ids) {
            AgentRunSnapshot s = byRunId.get(id);
            if (s != null) out.add(s);
        }
        return out;
    }
}

