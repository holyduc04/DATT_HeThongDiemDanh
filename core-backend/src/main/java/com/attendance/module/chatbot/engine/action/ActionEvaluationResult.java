package com.attendance.module.chatbot.engine.action;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kết quả thẩm định điều kiện tiên quyết chuẩn hóa từ Engine CSDL cho mọi loại ActionContract.
 */
public record ActionEvaluationResult(
        boolean valid,
        boolean noActionNeeded,
        String draftStatus,
        String titleOverride,
        String summaryNote,
        String advisoryFactText,
        Map<String, Object> enrichedSlots,
        List<DisplayField> displayFields
) {
    public record DisplayField(String label, String value) {}

    public static ActionEvaluationResult ready(
            String titleOverride,
            String summaryNote,
            Map<String, Object> enrichedSlots,
            List<DisplayField> displayFields) {
        return new ActionEvaluationResult(
                true, false, "READY_TO_SUBMIT", titleOverride, summaryNote, summaryNote,
                enrichedSlots != null ? enrichedSlots : new LinkedHashMap<>(),
                displayFields != null ? displayFields : Collections.emptyList()
        );
    }

    public static ActionEvaluationResult noActionNeeded(String advisoryFactText, Map<String, Object> enrichedSlots) {
        return new ActionEvaluationResult(
                false, true, "NO_ACTION_NEEDED", null, advisoryFactText, advisoryFactText,
                enrichedSlots != null ? enrichedSlots : new LinkedHashMap<>(),
                Collections.emptyList()
        );
    }

    public static ActionEvaluationResult rejected(String reason) {
        return new ActionEvaluationResult(
                false, false, "FATAL_GUARD_REJECTED", null, reason, reason,
                new LinkedHashMap<>(), Collections.emptyList()
        );
    }
}
