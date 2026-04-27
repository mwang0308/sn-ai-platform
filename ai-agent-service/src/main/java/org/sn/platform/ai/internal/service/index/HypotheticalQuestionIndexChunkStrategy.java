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
public class HypotheticalQuestionIndexChunkStrategy extends AbstractFrontIndexStrategy {

    public HypotheticalQuestionIndexChunkStrategy(FrontIndexGenerationSupport generationSupport) {
        super(FrontIndexRuleType.HYPOTHETICAL_QUESTION, generationSupport);
    }

    @Override
    public List<IndexChunkDto> buildChunks(PublishTaskIndexRequest request) {
        int questionCount = positive(request.chunkConfig(), FrontIndexConfigKeys.HYPOTHETICAL_QUESTION_COUNT, 3);
        List<IndexChunkDto> out = new ArrayList<>();
        for (IndexChunkDto source : sourceChunks(request)) {
            List<String> questions = generationSupport.hypotheticalQuestions(source.chunkText(), questionCount);
            for (int i = 0; i < questions.size(); i++) {
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("questionIndex", i + 1);
                out.add(derivedChunk(
                        source,
                        "-q" + String.format("%02d", i + 1),
                        questions.get(i),
                        "hypothetical-question",
                        source.chunkOrder() == null ? null : source.chunkOrder() * 10 + (i + 1),
                        metadata
                ));
            }
        }
        return out;
    }
}
