package com.attendance.module.chatbot.service;

import java.util.Collections;
import java.util.Map;

/**
 * Kết quả phân tích ý định và trích xuất tham số (Slots) chuẩn hóa cho một lượt hội thoại.
 */
public record NluTurnResult(
        TurnIntent turnIntent,
        String actionType,
        Map<String, Object> extractedSlots,
        String unsupportedReason
) {
    public enum TurnIntent {
        POLICY_OR_DATA_QUERY,
        START_OR_CONTINUE_ACTION,
        CONFIRM_ACTION,
        CANCEL_ACTION,
        UNSUPPORTED_ACTION
    }

    public static NluTurnResult query() {
        return new NluTurnResult(TurnIntent.POLICY_OR_DATA_QUERY, null, Collections.emptyMap(), null);
    }

    public static NluTurnResult action(String actionType, Map<String, Object> slots) {
        return new NluTurnResult(
                TurnIntent.START_OR_CONTINUE_ACTION,
                actionType,
                slots != null ? slots : Collections.emptyMap(),
                null
        );
    }

    public static NluTurnResult confirm(String actionType) {
        return new NluTurnResult(TurnIntent.CONFIRM_ACTION, actionType, Collections.emptyMap(), null);
    }

    public static NluTurnResult cancel() {
        return new NluTurnResult(TurnIntent.CANCEL_ACTION, null, Collections.emptyMap(), null);
    }

    public static NluTurnResult unsupported(String reason) {
        return new NluTurnResult(TurnIntent.UNSUPPORTED_ACTION, null, Collections.emptyMap(), reason);
    }
}
