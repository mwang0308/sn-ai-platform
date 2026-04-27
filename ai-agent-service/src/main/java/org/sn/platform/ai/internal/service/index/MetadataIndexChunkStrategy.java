package org.sn.platform.ai.internal.service.index;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.common.kb.FrontIndexConfigKeys;
import org.sn.platform.common.kb.FrontIndexRuleType;
import org.springframework.stereotype.Component;

@Component
public class MetadataIndexChunkStrategy extends AbstractFrontIndexStrategy {

    public MetadataIndexChunkStrategy(FrontIndexGenerationSupport generationSupport) {
        super(FrontIndexRuleType.METADATA, generationSupport);
    }

    @Override
    public List<IndexChunkDto> buildChunks(PublishTaskIndexRequest request) {
        int keywordCount = positive(request.chunkConfig(), FrontIndexConfigKeys.METADATA_KEYWORD_COUNT, 4);
        List<IndexChunkDto> out = new ArrayList<>();
        for (IndexChunkDto source : sourceChunks(request)) {
            Map<String, Object> metadata = generationSupport.metadata(request.documentName(), source.chunkText(), keywordCount);
            String text = buildIndexText(source.chunkText(), metadata);
            out.add(derivedChunk(source, "-m", text, "metadata", source.chunkOrder(), metadata));
        }
        return out;
    }

    private static String buildIndexText(String sourceText, Map<String, Object> metadata) {
        List<String> lines = new ArrayList<>();
        if (metadata != null && !metadata.isEmpty()) {
            metadata.forEach((key, value) -> {
                if (value instanceof List<?> list && !list.isEmpty()) {
                    lines.add(key + ": " + String.join(", ", list.stream().map(String::valueOf).toList()));
                } else if (value != null && !String.valueOf(value).isBlank()) {
                    lines.add(key + ": " + value);
                }
            });
        }
        lines.add("content: " + sourceText);
        return String.join("\n", lines);
    }
}
