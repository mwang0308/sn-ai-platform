package org.sn.platform.ai.internal.mq;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexResponse;
import org.sn.platform.ai.internal.service.VectorIndexService;
import org.sn.platform.common.mq.KbPublishIndexMessage;
import org.sn.platform.common.mq.KbPublishMqConstants;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class KbPublishIndexConsumer {

    private static final Logger log = LoggerFactory.getLogger(KbPublishIndexConsumer.class);

    private final VectorIndexService vectorIndexService;

    public KbPublishIndexConsumer(VectorIndexService vectorIndexService) {
        this.vectorIndexService = vectorIndexService;
    }

    @RabbitListener(queues = KbPublishMqConstants.QUEUE)
    public void consume(KbPublishIndexMessage message) {
        int segmentCount = message.segments() == null ? 0 : message.segments().size();
        int chunkCount = message.chunks() == null ? 0 : message.chunks().size();
        log.info("[知识发布索引消费] 收到知识发布消息 queue={} knowledgeBaseId={} directoryId={} documentId={} documentName={} publishVersion={} chunkRuleType={} segments={} chunks={}",
                KbPublishMqConstants.QUEUE,
                message.knowledgeBaseId(),
                message.directoryId(),
                message.documentId(),
                message.documentName(),
                message.publishVersion(),
                message.chunkRuleType(),
                segmentCount,
                chunkCount);
        PublishTaskIndexResponse response = vectorIndexService.indexPublishTask(
                new PublishTaskIndexRequest(
                        message.knowledgeBaseId(),
                        message.directoryId(),
                        message.documentId(),
                        message.documentName(),
                        message.publishVersion(),
                        message.chunkRuleType(),
                        message.chunkConfig(),
                        message.segments() == null ? List.of() : message.segments().stream()
                                .map(segment -> segment.content())
                                .toList(),
                        message.chunks() == null ? List.of() : message.chunks().stream()
                                .map(chunk -> new IndexChunkDto(
                                        chunk.chunkId(),
                                        chunk.chunkText(),
                                        chunk.pageNo(),
                                        chunk.chunkRole(),
                                        chunk.parentChunkId(),
                                        chunk.chunkOrder(),
                                        null
                                ))
                                .toList()
                )
        );

        log.info(
                "[知识发布索引消费] 知识发布索引完成 knowledgeBaseId={} documentId={} publishVersion={} indexedCount={} status={}",
                message.knowledgeBaseId(),
                message.documentId(),
                message.publishVersion(),
                response.indexedCount(),
                response.status()
        );
    }
}
