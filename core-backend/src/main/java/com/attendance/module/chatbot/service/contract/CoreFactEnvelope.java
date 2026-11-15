package com.attendance.module.chatbot.service.contract;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Phong bì dữ liệu sự thật tổng quát (Core -> Prompt Pipeline -> Model).
 * Chỉ chứa dữ liệu đã được kiểm quyền RBAC.
 */
public record CoreFactEnvelope(
        FactOutcome outcome,
        String summaryKey,
        Map<String, Object> structuredFacts,
        List<Map<String, String>> publicCandidates,
        int totalCandidates,
        String offlineFallbackText
) {
    public CoreFactEnvelope {
        outcome = outcome != null ? outcome : FactOutcome.NO_DATA;
        structuredFacts = structuredFacts != null ? Map.copyOf(structuredFacts) : Collections.emptyMap();
        publicCandidates = publicCandidates != null ? List.copyOf(publicCandidates) : Collections.emptyList();
        totalCandidates = Math.max(0, totalCandidates);
    }

    public static CoreFactEnvelope resolved(
            String summaryKey,
            Map<String, Object> structuredFacts,
            String offlineFallbackText) {
        return new CoreFactEnvelope(FactOutcome.RESOLVED, summaryKey, structuredFacts,
                Collections.emptyList(), 0, offlineFallbackText);
    }

    public static CoreFactEnvelope ambiguous(
            String summaryKey,
            List<Map<String, String>> publicCandidates,
            int totalCandidates,
            String offlineFallbackText) {
        return new CoreFactEnvelope(FactOutcome.AMBIGUOUS_CANDIDATES, summaryKey, Collections.emptyMap(),
                publicCandidates, totalCandidates, offlineFallbackText);
    }

    public static CoreFactEnvelope ofOutcome(
            FactOutcome outcome,
            String summaryKey,
            Map<String, Object> structuredFacts,
            String offlineFallbackText) {
        return new CoreFactEnvelope(outcome, summaryKey, structuredFacts,
                Collections.emptyList(), 0, offlineFallbackText);
    }
}
