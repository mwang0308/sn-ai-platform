package org.sn.platform.chat.gateway.internal.system;
import java.time.LocalDateTime;

/**
 * 人工工单信息（system-server 返回）。
 */
public record HumanTicketDto(
        /** 工单 ID。 */
        String ticketId,
        /** 会话 ID。 */
        String conversationId,
        /** 用户 ID。 */
        String userId,
        /** 用户问题/诉求。 */
        String question,
        /** 工单状态（以 system-server 的枚举值字符串为准）。 */
        String status,
        /** 顾问姓名（接单后会有）。 */
        String advisorName,
        /** 创建时间。 */
        LocalDateTime createdAt,
        /** 接单时间。 */
        LocalDateTime acceptedAt,
        /** 结单时间。 */
        LocalDateTime closedAt
) {
}
