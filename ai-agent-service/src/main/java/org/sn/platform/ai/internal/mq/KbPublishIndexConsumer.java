package org.sn.platform.ai.internal.mq;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexResponse;
import org.sn.platform.ai.internal.dto.index.PublishTaskStatusUpdateRequest;
import org.sn.platform.ai.internal.service.VectorIndexService;
import org.sn.platform.common.mq.KbPublishIndexMessage;
import org.sn.platform.common.mq.KbPublishMqConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class KbPublishIndexConsumer {

    private static final Logger log = LoggerFactory.getLogger(KbPublishIndexConsumer.class);

    private final VectorIndexService vectorIndexService;
    private final RestClient systemServerRestClient;

    public KbPublishIndexConsumer(
            VectorIndexService vectorIndexService,
            RestClient.Builder restClientBuilder,
            @Value("${sn.system-server.base-url:http://127.0.0.1:7771}") String systemServerBaseUrl
    ) {
        this.vectorIndexService = vectorIndexService;
        this.systemServerRestClient = restClientBuilder.baseUrl(systemServerBaseUrl).build();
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
        try {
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
            callbackTaskStatus(message, "SUCCESS", response.status());
        } catch (Exception ex) {
            log.error("[知识发布索引消费] 知识发布索引失败 taskId={} knowledgeBaseId={} documentId={} publishVersion={}",
                    message.taskId(), message.knowledgeBaseId(), message.documentId(), message.publishVersion(), ex);
            callbackTaskStatus(message, "FAILED", ex.getMessage());
            throw ex;
        }
    }

    private void callbackTaskStatus(KbPublishIndexMessage message, String status, String detail) {
        if (message.taskId() == null || message.taskId().isBlank()) {
            log.warn("[知识发布索引消费] 缺少 taskId，无法回写发布状态 documentId={} status={}", message.documentId(), status);
            return;
        }
        systemServerRestClient.post()
                .uri("/api/kb/internal/publish-tasks/status")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new PublishTaskStatusUpdateRequest(
                        message.taskId(),
                        message.documentId(),
                        status,
                        detail
                ))
                .retrieve()
                .toBodilessEntity();
        log.info("[知识发布索引消费] 发布状态回写完成 taskId={} documentId={} status={}",
                message.taskId(), message.documentId(), status);
    }
}
