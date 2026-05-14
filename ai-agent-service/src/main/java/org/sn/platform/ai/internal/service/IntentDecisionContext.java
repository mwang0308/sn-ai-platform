package org.sn.platform.ai.internal.service;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import org.sn.platform.ai.internal.persistence.ExpenseCaseEntity;

/**
 * Router 做意图判断时使用的上下文。
 */
public record IntentDecisionContext(
        List<ConversationTurn> recentConversation,
        String longTermMemory,
        ExpenseCaseEntity activeExpense,
        Map<String, Object> expenseSignals
) implements Serializable {

    private static final long serialVersionUID = 1L;
    public static IntentDecisionContext empty() {
        return new IntentDecisionContext(List.of(), "", null, Map.of());
    }

    public boolean hasActiveExpense() {
        return activeExpense != null;
    }

    public record ConversationTurn(String role, String content) implements Serializable {
        private static final long serialVersionUID = 1L;
    }
}
