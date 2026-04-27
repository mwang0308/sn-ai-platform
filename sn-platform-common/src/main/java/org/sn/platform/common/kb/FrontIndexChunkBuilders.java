package org.sn.platform.common.kb;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.splitter.DocumentBySentenceSplitter;
import dev.langchain4j.data.segment.TextSegment;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;

/**
 * 高级 RAG 前索引构建器。
 * <p>
 * 约定：
 * - system-server 持久化的是“源块(source chunks)”与父子关系
 * - ai-agent-service 再根据前索引策略，把源块转换成真正入向量库的索引入口
 * - preview 展示的是“前索引入口效果”，不是最终持久化结构
 */
public final class FrontIndexChunkBuilders {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#+\\s+.+|第[一二三四五六七八九十百千万0-9]+[章节篇条款].*)$");
    private static final Pattern YEAR_PATTERN = Pattern.compile("(20\\d{2})");
    private static final Pattern AUTHOR_PATTERN = Pattern.compile("(作者[:：]?\\s*[A-Za-z\\u4e00-\\u9fa5]{2,20})");
    private static final Pattern KEYWORD_PATTERN = Pattern.compile("[A-Za-z]{4,}|[\\u4e00-\\u9fa5]{2,8}");

    private FrontIndexChunkBuilders() {
    }

    public static List<FrontIndexChunk> buildSourceChunks(FrontIndexRuleType ruleType, List<String> segments, Map<String, Integer> config) {
        FrontIndexRuleType actualType = actualType(ruleType);
        Map<String, Integer> safeConfig = config == null ? Map.of() : config;
        return switch (actualType) {
            case SUMMARY, HYPOTHETICAL_QUESTION, METADATA -> sourceChunks(segments, safeConfig, "source");
            case PARENT_CHILD -> parentChildSourceChunks(segments, safeConfig);
        };
    }

    public static List<FrontIndexChunk> buildPreviewChunks(FrontIndexRuleType ruleType, List<String> segments, Map<String, Integer> config) {
        FrontIndexRuleType actualType = actualType(ruleType);
        Map<String, Integer> safeConfig = config == null ? Map.of() : config;
        return switch (actualType) {
            case SUMMARY -> summaryPreview(segments, safeConfig);
            case PARENT_CHILD -> parentChildSourceChunks(segments, safeConfig);
            case HYPOTHETICAL_QUESTION -> hypotheticalPreview(segments, safeConfig);
            case METADATA -> metadataPreview(segments, safeConfig);
        };
    }

    public static String summarizeExtractively(String text, int sentenceCount) {
        List<String> sentences = splitSentences(text);
        if (sentences.isEmpty()) {
            return trimLength(text, 220);
        }
        List<String> selected = new ArrayList<>();
        for (String sentence : sentences) {
            if (selected.size() >= Math.max(1, sentenceCount)) {
                break;
            }
            selected.add(sentence);
        }
        return trimLength(String.join(" ", selected), 220);
    }

    public static List<String> buildHypotheticalQuestions(String text, int questionCount) {
        String summary = summarizeExtractively(text, Math.max(1, Math.min(3, questionCount)));
        List<String> keywords = extractKeywords(text, Math.max(2, questionCount));
        List<String> questions = new ArrayList<>();
        if (!summary.isBlank()) {
            questions.add("这段内容的核心结论是什么？");
            questions.add("文中提到的关键流程或规则有哪些？");
        }
        if (!keywords.isEmpty()) {
            questions.add("关于“" + keywords.get(0) + "”有哪些具体要求？");
        }
        if (keywords.size() > 1) {
            questions.add("“" + keywords.get(0) + "”与“" + keywords.get(1) + "”之间有什么关系？");
        }
        if (questions.isEmpty()) {
            questions.add("这段文档主要讲了什么？");
        }
        return questions.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .distinct()
                .limit(Math.max(1, questionCount))
                .toList();
    }

    public static Map<String, String> extractMetadata(String documentName, String text, int keywordCount) {
        Map<String, String> out = new LinkedHashMap<>();
        String title = normalizeDocName(documentName);
        if (!title.isBlank()) {
            out.put("title", title);
        }
        String topic = firstKeyword(text, 1);
        if (!topic.isBlank()) {
            out.put("topic", topic);
        }
        String author = firstMatch(text, AUTHOR_PATTERN);
        if (!author.isBlank()) {
            out.put("author", author.replace("作者", "").replace("：", "").replace(":", "").trim());
        }
        String year = firstMatch(text, YEAR_PATTERN);
        if (!year.isBlank()) {
            out.put("year", year);
        }
        List<String> keywords = extractKeywords(text, keywordCount);
        if (!keywords.isEmpty()) {
            out.put("keywords", String.join(", ", keywords));
        }
        String summary = summarizeExtractively(text, 2);
        if (!summary.isBlank()) {
            out.put("summary", summary);
        }
        return out;
    }

    public static Map<String, Integer> defaultConfig(FrontIndexRuleType type) {
        Map<String, Integer> config = new LinkedHashMap<>();
        FrontIndexRuleType actualType = actualType(type);
        switch (actualType) {
            case SUMMARY -> {
                config.put(FrontIndexConfigKeys.SOURCE_CHUNK_SIZE, 1200);
                config.put(FrontIndexConfigKeys.SOURCE_CHUNK_OVERLAP, 160);
                config.put(FrontIndexConfigKeys.MIN_CHUNK_LENGTH, 120);
                config.put(FrontIndexConfigKeys.SUMMARY_SENTENCE_COUNT, 3);
            }
            case PARENT_CHILD -> {
                config.put(FrontIndexConfigKeys.PARENT_CHUNK_SIZE, 1600);
                config.put(FrontIndexConfigKeys.PARENT_OVERLAP, 180);
                config.put(FrontIndexConfigKeys.CHILD_CHUNK_SIZE, 480);
                config.put(FrontIndexConfigKeys.CHILD_OVERLAP, 60);
            }
            case HYPOTHETICAL_QUESTION -> {
                config.put(FrontIndexConfigKeys.SOURCE_CHUNK_SIZE, 900);
                config.put(FrontIndexConfigKeys.SOURCE_CHUNK_OVERLAP, 120);
                config.put(FrontIndexConfigKeys.MIN_CHUNK_LENGTH, 120);
                config.put(FrontIndexConfigKeys.HYPOTHETICAL_QUESTION_COUNT, 3);
            }
            case METADATA -> {
                config.put(FrontIndexConfigKeys.SOURCE_CHUNK_SIZE, 1000);
                config.put(FrontIndexConfigKeys.SOURCE_CHUNK_OVERLAP, 120);
                config.put(FrontIndexConfigKeys.MIN_CHUNK_LENGTH, 120);
                config.put(FrontIndexConfigKeys.METADATA_KEYWORD_COUNT, 4);
            }
        }
        return config;
    }

    private static List<FrontIndexChunk> sourceChunks(List<String> segments, Map<String, Integer> config, String role) {
        String text = mergeSegments(segments);
        if (text.isBlank()) {
            return List.of();
        }
        int chunkSize = positive(config, FrontIndexConfigKeys.SOURCE_CHUNK_SIZE, 1000);
        int minChunkLength = positive(config, FrontIndexConfigKeys.MIN_CHUNK_LENGTH, 120);
        int overlap = nonNegative(config, FrontIndexConfigKeys.SOURCE_CHUNK_OVERLAP, 120);

        TokenTextSplitter splitter = TokenTextSplitter.builder()
                .withChunkSize(chunkSize)
                .withMinChunkSizeChars(Math.max(100, minChunkLength))
                .withMinChunkLengthToEmbed(Math.max(20, minChunkLength / 4))
                .build();
        List<String> baseChunks = splitter.split(new org.springframework.ai.document.Document(text)).stream()
                .map(org.springframework.ai.document.Document::getText)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        return withOverlap(baseChunks, overlap, role, null, null);
    }

    private static List<FrontIndexChunk> summaryPreview(List<String> segments, Map<String, Integer> config) {
        int summarySentenceCount = positive(config, FrontIndexConfigKeys.SUMMARY_SENTENCE_COUNT, 3);
        return buildSourceChunks(FrontIndexRuleType.SUMMARY, segments, config).stream()
                .map(chunk -> new FrontIndexChunk(
                        "摘要：" + summarizeExtractively(chunk.text(), summarySentenceCount) + "\n原文片段：" + trimLength(chunk.text(), 260),
                        "summary",
                        null,
                        chunk.orderNo()))
                .toList();
    }

    private static List<FrontIndexChunk> hypotheticalPreview(List<String> segments, Map<String, Integer> config) {
        int questionCount = positive(config, FrontIndexConfigKeys.HYPOTHETICAL_QUESTION_COUNT, 3);
        return buildSourceChunks(FrontIndexRuleType.HYPOTHETICAL_QUESTION, segments, config).stream()
                .map(chunk -> new FrontIndexChunk(
                        String.join("\n", buildHypotheticalQuestions(chunk.text(), questionCount)),
                        "hypothetical-question",
                        null,
                        chunk.orderNo()))
                .toList();
    }

    private static List<FrontIndexChunk> metadataPreview(List<String> segments, Map<String, Integer> config) {
        int keywordCount = positive(config, FrontIndexConfigKeys.METADATA_KEYWORD_COUNT, 4);
        return buildSourceChunks(FrontIndexRuleType.METADATA, segments, config).stream()
                .map(chunk -> {
                    Map<String, String> metadata = extractMetadata(null, chunk.text(), keywordCount);
                    List<String> lines = new ArrayList<>();
                    metadata.forEach((key, value) -> lines.add(key + ": " + value));
                    if (lines.isEmpty()) {
                        lines.add("summary: " + summarizeExtractively(chunk.text(), 2));
                    }
                    return new FrontIndexChunk(String.join("\n", lines), "metadata", null, chunk.orderNo());
                })
                .toList();
    }

    private static List<FrontIndexChunk> parentChildSourceChunks(List<String> segments, Map<String, Integer> config) {
        String text = mergeSegments(segments);
        if (text.isBlank()) {
            return List.of();
        }
        int parentChunkSize = positive(config, FrontIndexConfigKeys.PARENT_CHUNK_SIZE, 1600);
        int parentOverlap = nonNegative(config, FrontIndexConfigKeys.PARENT_OVERLAP, 180);
        int childChunkSize = positive(config, FrontIndexConfigKeys.CHILD_CHUNK_SIZE, 480);
        int childOverlap = nonNegative(config, FrontIndexConfigKeys.CHILD_OVERLAP, 60);

        List<String> parentBlocks = parentBlocks(text, parentChunkSize, parentOverlap);
        List<FrontIndexChunk> out = new ArrayList<>();
        int order = 1;
        for (int i = 0; i < parentBlocks.size(); i++) {
            String parent = parentBlocks.get(i);
            String parentRef = "parent-" + (i + 1);
            out.add(new FrontIndexChunk(parent, "parent", parentRef, order++));

            List<String> childBlocks = tokenThenSentenceChunks(parent, childChunkSize, childOverlap);
            if (childBlocks.isEmpty()) {
                childBlocks = List.of(parent);
            }
            for (String child : childBlocks) {
                out.add(new FrontIndexChunk(child, "child", parentRef, order++));
            }
        }
        return out;
    }

    private static List<FrontIndexChunk> withOverlap(List<String> baseChunks, int overlap, String role, String parentRef, Integer startOrder) {
        if (baseChunks.isEmpty()) {
            return List.of();
        }
        List<FrontIndexChunk> out = new ArrayList<>();
        String previous = null;
        int order = startOrder == null ? 1 : startOrder;
        for (String raw : baseChunks) {
            String text = raw;
            if (previous != null && overlap > 0) {
                String prefix = tail(previous, overlap);
                if (!prefix.isBlank() && !text.startsWith(prefix)) {
                    text = prefix + "\n" + text;
                }
            }
            out.add(new FrontIndexChunk(text, role, parentRef, order++));
            previous = raw;
        }
        return out;
    }

    private static List<String> parentBlocks(String text, int maxChars, int overlap) {
        List<String> blocks = new ArrayList<>();
        List<String> sections = splitByHeading(text);
        if (sections.isEmpty()) {
            sections = splitByParagraph(text);
        }
        StringBuilder current = new StringBuilder();
        String previous = null;
        for (String section : sections) {
            if (section.length() > maxChars) {
                if (current.length() > 0) {
                    blocks.add(current.toString().trim());
                    previous = current.toString();
                    current.setLength(0);
                }
                for (String nested : regexSentenceChunks(section, maxChars, overlap)) {
                    blocks.add(nested);
                    previous = nested;
                }
                continue;
            }
            if (!current.isEmpty() && current.length() + section.length() + 2 > maxChars) {
                blocks.add(current.toString().trim());
                previous = current.toString();
                current.setLength(0);
                if (previous != null && overlap > 0) {
                    current.append(tail(previous, overlap)).append("\n");
                }
            }
            if (!current.isEmpty()) {
                current.append("\n\n");
            }
            current.append(section);
        }
        if (!current.isEmpty()) {
            blocks.add(current.toString().trim());
        }
        return blocks.stream().filter(s -> !s.isBlank()).toList();
    }

    private static List<String> tokenThenSentenceChunks(String text, int maxChars, int overlap) {
        List<String> chunks = langchainSentenceChunks(text, maxChars, overlap);
        if (chunks.size() <= 1 && containsSentenceMarkers(text)) {
            chunks = regexSentenceChunks(text, maxChars, overlap);
        }
        if (chunks.isEmpty()) {
            chunks = List.of(text);
        }
        return chunks;
    }

    private static List<String> splitByHeading(String text) {
        List<String> sections = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            Matcher matcher = HEADING_PATTERN.matcher(trimmed);
            if (matcher.matches() && !current.isEmpty()) {
                sections.add(current.toString().trim());
                current.setLength(0);
            }
            if (!trimmed.isBlank()) {
                if (!current.isEmpty()) {
                    current.append('\n');
                }
                current.append(trimmed);
            }
        }
        if (!current.isEmpty()) {
            sections.add(current.toString().trim());
        }
        return sections;
    }

    private static List<String> splitByParagraph(String text) {
        List<String> out = new ArrayList<>();
        for (String part : text.split("\\n\\s*\\n")) {
            String trimmed = part.trim();
            if (!trimmed.isBlank()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    private static List<String> langchainSentenceChunks(String text, int maxChars, int overlap) {
        DocumentBySentenceSplitter splitter = new DocumentBySentenceSplitter(maxChars, overlap);
        List<TextSegment> segments = splitter.split(Document.from(text));
        return segments.stream()
                .map(TextSegment::text)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
    }

    private static List<String> regexSentenceChunks(String text, int maxChars, int overlap) {
        List<String> sentences = splitSentences(text);
        if (sentences.isEmpty()) {
            return List.of(text);
        }
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        String previous = null;
        for (String sentence : sentences) {
            if (!current.isEmpty() && current.length() + sentence.length() + 1 > maxChars) {
                out.add(current.toString().trim());
                previous = current.toString();
                current.setLength(0);
                if (previous != null && overlap > 0) {
                    current.append(tail(previous, overlap)).append(' ');
                }
            }
            if (!current.isEmpty()) {
                current.append(' ');
            }
            current.append(sentence);
        }
        if (!current.isEmpty()) {
            out.add(current.toString().trim());
        }
        return out;
    }

    private static List<String> splitSentences(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            current.append(ch);
            if ("。！？!?；;\n".indexOf(ch) >= 0) {
                String sentence = current.toString().trim();
                if (!sentence.isBlank()) {
                    out.add(sentence);
                }
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            String sentence = current.toString().trim();
            if (!sentence.isBlank()) {
                out.add(sentence);
            }
        }
        return out;
    }

    private static List<String> extractKeywords(String text, int limit) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        Matcher matcher = KEYWORD_PATTERN.matcher(text);
        while (matcher.find() && out.size() < Math.max(1, limit)) {
            String keyword = matcher.group().trim();
            if (keyword.length() < 2 || isNoiseKeyword(keyword)) {
                continue;
            }
            out.add(keyword);
        }
        return new ArrayList<>(out);
    }

    private static String firstKeyword(String text, int limit) {
        List<String> keywords = extractKeywords(text, limit);
        return keywords.isEmpty() ? "" : keywords.get(0);
    }

    private static boolean isNoiseKeyword(String keyword) {
        return switch (keyword) {
            case "我们", "你们", "他们", "以及", "这个", "那个", "进行", "可以", "需要", "其中" -> true;
            default -> false;
        };
    }

    private static String normalizeDocName(String documentName) {
        if (documentName == null || documentName.isBlank()) {
            return "";
        }
        int dot = documentName.lastIndexOf('.');
        return dot > 0 ? documentName.substring(0, dot).trim() : documentName.trim();
    }

    private static String firstMatch(String text, Pattern pattern) {
        if (text == null || text.isBlank()) {
            return "";
        }
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static FrontIndexRuleType actualType(FrontIndexRuleType ruleType) {
        return ruleType == null ? FrontIndexRuleType.SUMMARY : ruleType;
    }

    private static boolean containsSentenceMarkers(String text) {
        return text != null && (text.contains("。") || text.contains("！") || text.contains("？") || text.contains("；"));
    }

    private static String mergeSegments(List<String> segments) {
        if (segments == null || segments.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String segment : segments) {
            String text = segment == null ? "" : segment.trim();
            if (text.isBlank()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append("\n\n");
            }
            builder.append(text);
        }
        return builder.toString().trim();
    }

    private static int positive(Map<String, Integer> config, String key, int defaultValue) {
        Integer value = config.get(key);
        return value == null || value <= 0 ? defaultValue : value;
    }

    private static int nonNegative(Map<String, Integer> config, String key, int defaultValue) {
        Integer value = config.get(key);
        return value == null || value < 0 ? defaultValue : value;
    }

    private static String tail(String text, int maxChars) {
        if (text == null || text.isBlank() || maxChars <= 0) {
            return "";
        }
        String normalized = text.trim();
        return normalized.length() <= maxChars ? normalized : normalized.substring(normalized.length() - maxChars);
    }

    private static String trimLength(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        String normalized = text.trim();
        return normalized.length() <= maxChars ? normalized : normalized.substring(0, maxChars) + "...";
    }
}
