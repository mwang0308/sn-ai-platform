package org.sn.platform.ai.internal.service.index;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.config.FrontIndexProperties;
import org.sn.platform.common.kb.FrontIndexChunkBuilders;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

@Component
class FrontIndexGenerationSupport {

    private static final Logger log = LoggerFactory.getLogger(FrontIndexGenerationSupport.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final Optional<ChatModel> chatModel;
    private final ObjectMapper objectMapper;
    private final FrontIndexProperties properties;
    private volatile boolean warnedUnavailable;

    FrontIndexGenerationSupport(Optional<ChatModel> chatModel, ObjectMapper objectMapper, FrontIndexProperties properties) {
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    String summarize(String text, int sentenceCount) {
        String fallback = FrontIndexChunkBuilders.summarizeExtractively(text, sentenceCount);
        return generateText(
                "请将下面文档片段压缩成" + Math.max(1, sentenceCount) + "句话以内的中文摘要，不要输出标题，只输出摘要正文：\n" + text,
                fallback
        );
    }

    List<String> hypotheticalQuestions(String text, int questionCount) {
        List<String> fallback = FrontIndexChunkBuilders.buildHypotheticalQuestions(text, questionCount);
        String raw = generateText(
                "请基于下面文档片段生成" + Math.max(1, questionCount) + "个中文问题，每行一个问题，不要编号，不要解释：\n" + text,
                null
        );
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        List<String> out = new ArrayList<>();
        for (String line : raw.split("\\R")) {
            String normalized = line.replaceFirst("^[\\-\\d\\.\\s]+", "").trim();
            if (!normalized.isBlank()) {
                out.add(normalized);
            }
        }
        return out.isEmpty() ? fallback : out.stream().distinct().limit(Math.max(1, questionCount)).toList();
    }

    Map<String, Object> metadata(String documentName, String text, int keywordCount) {
        Map<String, String> fallback = FrontIndexChunkBuilders.extractMetadata(documentName, text, keywordCount);
        Map<String, Object> out = new LinkedHashMap<>(fallback);
        String raw = generateText(
                "请从下面文档片段提取 metadata，并仅输出 JSON 对象，字段包含 title、topic、author、year、keywords、summary；如果没有就返回空字符串或空数组：\n"
                        + text,
                null
        );
        if (raw == null || raw.isBlank()) {
            return out;
        }
        try {
            Map<String, Object> generated = objectMapper.readValue(extractJson(raw), MAP_TYPE);
            generated.forEach((key, value) -> {
                if (value == null) {
                    return;
                }
                if (value instanceof String str && !str.isBlank()) {
                    out.put(key, str.trim());
                } else if (value instanceof List<?> list && !list.isEmpty()) {
                    out.put(key, list);
                }
            });
        } catch (Exception ignored) {
            // Fall back to heuristic metadata.
        }
        return out;
    }

    private String generateText(String prompt, String fallback) {
        if (!properties.llmEnabled()) {
            return fallback;
        }
        if (chatModel.isEmpty()) {
            warnOnce("front-index llm generation disabled because ChatModel is unavailable");
            return fallback;
        }
        try {
            String response = chatModel.get().call(prompt);
            if (response == null || response.isBlank()) {
                return fallback;
            }
            return response.trim();
        } catch (Exception ex) {
            warnOnce("front-index llm generation fallback due to model call failure: " + ex.getClass().getSimpleName());
            return fallback;
        }
    }

    private void warnOnce(String message) {
        if (warnedUnavailable) {
            return;
        }
        warnedUnavailable = true;
        log.warn(message);
    }

    private static String extractJson(String raw) {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return raw.substring(start, end + 1);
        }
        return raw;
    }
}
