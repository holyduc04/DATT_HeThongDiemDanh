package com.attendance.module.chatbot.service.contract;

import com.attendance.module.chatbot.dto.ChatResponse;

import java.util.Collections;
import java.util.List;

/**
 * Phong bì trạng thái vòng đời tác vụ tổng quát do ActionLifecyclePort trả về.
 */
public record ActionStateEnvelope(
        String actionType,
        String actionTitle,
        String lifecycleState,
        ChatResponse.ActionDraft draft,
        List<String> missingSlots,
        List<String> guardFindings,
        String offlineFallbackText
) {
    public ActionStateEnvelope {
        missingSlots = missingSlots != null ? List.copyOf(missingSlots) : Collections.emptyList();
        guardFindings = guardFindings != null ? List.copyOf(guardFindings) : Collections.emptyList();
    }
}
