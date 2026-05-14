package org.sn.platform.chat.gateway.ws;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.sn.platform.chat.gateway.web.dto.ChatSourceDto;

final class WsMessages {

    private WsMessages() {
    }

    static WsOutboundMessage system(String conversationId, WsRole role, String content) {
        return message(WsMessageType.SYSTEM, conversationId, role, "system", content, null, null, null, 0, List.of(), Map.of());
    }

    static WsOutboundMessage error(String content) {
        return message(WsMessageType.ERROR, null, null, "error", content, null, null, null, 0, List.of(), Map.of());
    }

    static WsOutboundMessage chat(
            String conversationId,
            WsRole role,
            String title,
            String content,
            String intent,
            String answerMode,
            String ticketId,
            double confidence,
            List<ChatSourceDto> sources,
            Map<String, Object> payload
    ) {
        return message(WsMessageType.CHAT, conversationId, role, title, content, intent, answerMode, ticketId, confidence, sources, payload);
    }

    static WsOutboundMessage formRequest(
            String conversationId,
            String content,
            String intent,
            String ticketId,
            double confidence,
            Map<String, Object> payload
    ) {
        return message(WsMessageType.FORM_REQUEST, conversationId, WsRole.USER, "system", content, intent, null, ticketId, confidence, List.of(), payload);
    }

    private static WsOutboundMessage message(
            WsMessageType type,
            String conversationId,
            WsRole role,
            String title,
            String content,
            String intent,
            String answerMode,
            String ticketId,
            double confidence,
            List<ChatSourceDto> sources,
            Map<String, Object> payload
    ) {
        return new WsOutboundMessage(
                type,
                conversationId,
                role,
                title,
                content,
                intent,
                answerMode,
                ticketId,
                confidence,
                sources == null ? List.of() : sources,
                payload == null ? Map.of() : payload,
                Instant.now()
        );
    }
}
