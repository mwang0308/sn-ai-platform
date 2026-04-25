package org.sn.platform.ai.internal.web;

import jakarta.validation.Valid;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.sn.platform.ai.internal.dto.RagAnswerResponse;
import org.sn.platform.ai.internal.service.RagAgentService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/rag")
public class InternalRagController {

    private final RagAgentService ragAgentService;

    public InternalRagController(RagAgentService ragAgentService) {
        this.ragAgentService = ragAgentService;
    }

    @PostMapping("/answer")
    public RagAnswerResponse answer(@Valid @RequestBody RagAnswerRequest request) {
        return ragAgentService.answer(request);
    }
}

