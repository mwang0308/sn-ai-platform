package org.sn.platform.ai.internal.web;

import jakarta.validation.Valid;
import org.sn.platform.ai.internal.dto.index.DeleteIndexRequest;
import org.sn.platform.ai.internal.dto.index.DeleteIndexResponse;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexResponse;
import org.sn.platform.ai.internal.service.VectorIndexService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部索引接口：用于 system-server 发布知识后触发向量化入库。
 * <p>
 * 方案文档里建议最终走 MQ（publish_task -> indexer 消费），MVP 先用 HTTP 内部接口跑通链路。
 */
@RestController
@RequestMapping("/internal/index")
public class InternalIndexController {

    private final VectorIndexService vectorIndexService;

    public InternalIndexController(VectorIndexService vectorIndexService) {
        this.vectorIndexService = vectorIndexService;
    }

    @PostMapping("/publish-task")
    public PublishTaskIndexResponse indexPublishTask(@Valid @RequestBody PublishTaskIndexRequest request) {
        return vectorIndexService.indexPublishTask(request);
    }

    @PostMapping("/delete-document")
    public DeleteIndexResponse deleteDocumentIndex(@Valid @RequestBody DeleteIndexRequest request) {
        return vectorIndexService.deleteByDocumentId(request.documentId());
    }
}
