package org.sn.platform.ai.internal.service.index;

import org.sn.platform.common.kb.FrontIndexRuleType;
import org.springframework.stereotype.Component;

@Component
public class SummaryIndexChunkStrategy extends AbstractFrontIndexStrategy {

    public SummaryIndexChunkStrategy(FrontIndexGenerationSupport generationSupport) {
        super(FrontIndexRuleType.SUMMARY, generationSupport);
    }

    @Override
    public java.util.List<org.sn.platform.ai.internal.dto.index.IndexChunkDto> buildChunks(org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest request) {
        int sentenceCount = positive(request.chunkConfig(), org.sn.platform.common.kb.FrontIndexConfigKeys.SUMMARY_SENTENCE_COUNT, 3);
        return sourceChunks(request).stream()
                .map(source -> derivedChunk(
                        source,
                        "-s",
                        generationSupport.summarize(source.chunkText(), sentenceCount),
                        "summary",
                        source.chunkOrder(),
                        java.util.Map.of("summarySentenceCount", sentenceCount)))
                .toList();
    }
}
