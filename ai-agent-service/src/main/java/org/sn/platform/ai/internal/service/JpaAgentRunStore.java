package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;
import org.sn.platform.ai.internal.persistence.AgentRunEntity;
import org.sn.platform.ai.internal.persistence.AgentRunRepository;
import org.sn.platform.ai.internal.persistence.AgentStepLogEntity;
import org.sn.platform.ai.internal.persistence.AgentStepLogRepository;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Primary
public class JpaAgentRunStore implements AgentRunStore {

    private static final Logger log = LoggerFactory.getLogger(JpaAgentRunStore.class);

    private final AgentRunRepository runRepo;
    private final AgentStepLogRepository stepRepo;
    private final ObjectMapper objectMapper;

    public JpaAgentRunStore(AgentRunRepository runRepo, AgentStepLogRepository stepRepo, ObjectMapper objectMapper) {
        this.runRepo = runRepo;
        this.stepRepo = stepRepo;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void save(AgentExecuteRequest request, AgentExecuteResponse response) {
        if (response == null || response.runId() == null || response.runId().isBlank()) {
            return;
        }
        String runId = response.runId().trim();

        AgentRunEntity e = new AgentRunEntity();
        e.setRunId(runId);
        if (request != null && request.input() != null) {
            e.setConversationId(request.input().conversationId());
            e.setUserId(request.input().userId());
            e.setKnowledgeBaseId(request.input().knowledgeBaseId());
            e.setTraceId(request.input().traceId());
            e.setInputType(request.input().inputType());
            e.setInputContent(request.input().content());
        }
        e.setIntent(response.intent() == null ? null : response.intent().name());
        e.setNextAction(response.nextAction() == null ? null : response.nextAction().name());
        e.setConfidence(response.confidence());
        e.setNeedHuman(response.needHuman());
        e.setMessage(response.message());
        e.setFollowUpSuggestion(response.followUpSuggestion());
        e.setRequiredSlotsJson(writeJson(response.requiredSlots()));
        e.setRequestJson(writeJson(request));
        e.setResponseJson(writeJson(response));
        e.setCreatedAt(Instant.now());

        runRepo.save(e);

        // steps 单独落表（便于检索与展示）
        if (response.steps() != null) {
            int i = 0;
            for (AgentStepLogDto step : response.steps()) {
                if (step == null) continue;
                AgentStepLogEntity s = new AgentStepLogEntity();
                s.setRunId(runId);
                s.setStepNo(++i);
                s.setStage(step.step());
                s.setMessage(safeLen(step.message(), 255));
                s.setAtTime(step.ts());
                s.setMetaJson(writeJson(step.data()));
                stepRepo.save(s);
            }
        }
    }

    @Override
    public Optional<AgentRunSnapshot> get(String runId) {
        if (runId == null || runId.isBlank()) {
            return Optional.empty();
        }
        return runRepo.findByRunId(runId.trim()).map(e -> new AgentRunSnapshot(
                e.getRunId(),
                e.getCreatedAt(),
                readJson(e.getRequestJson(), AgentExecuteRequest.class),
                readJson(e.getResponseJson(), AgentExecuteResponse.class)
        ));
    }

    @Override
    public List<AgentRunSnapshot> latest(int limit) {
        int n = Math.max(1, Math.min(limit, 100));
        return runRepo.findTop100ByOrderByCreatedAtDesc().stream()
                .limit(n)
                .map(e -> new AgentRunSnapshot(
                        e.getRunId(),
                        e.getCreatedAt(),
                        readJson(e.getRequestJson(), AgentExecuteRequest.class),
                        readJson(e.getResponseJson(), AgentExecuteResponse.class)
                ))
                .toList();
    }

    private String writeJson(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(o);
        } catch (Exception ex) {
            log.warn("[JpaAgentRunStore] JSON 序列化失败 valueType={}", o.getClass().getName(), ex);
            return null;
        }
    }

    private <T> T readJson(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            log.warn("[JpaAgentRunStore] JSON 反序列化失败 type={} json={}",
                    type == null ? null : type.getName(), trim(json, 500), ex);
            return null;
        }
    }

    private static String safeLen(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max);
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
}
