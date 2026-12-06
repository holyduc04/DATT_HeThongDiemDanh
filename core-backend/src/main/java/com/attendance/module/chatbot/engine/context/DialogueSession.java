package com.attendance.module.chatbot.engine.context;

import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionType;
import lombok.Data;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Phiên làm việc đối thoại đa lượt (Stateful Dialogue Session) cho một người dùng.
 * Lưu giữ trạng thái máy trạng thái, loại tác vụ đang theo đuổi, các slot đã gom được và bản dự thảo.
 */
@Data
public class DialogueSession {

    private DialogueState state = DialogueState.IDLE;
    private ActionType activeActionType;
    private ActionType suggestedActionType;
    private final Map<String, Object> collectedSlots = new LinkedHashMap<>();
    private ChatResponse.ActionDraft activeDraft;
    private Instant updatedAt = Instant.now();

    public void suggestAction(ActionType actionType, Instant now) {
        this.suggestedActionType = actionType;
        this.updatedAt = now != null ? now : Instant.now();
    }

    public void clearSuggestion() {
        this.suggestedActionType = null;
    }

    public void startAction(ActionType actionType, Instant now) {
        if (this.activeActionType != actionType) {
            this.collectedSlots.clear();
            this.activeDraft = null;
        }
        this.activeActionType = actionType;
        this.suggestedActionType = null;
        this.state = DialogueState.COLLECTING_SLOTS;
        this.updatedAt = now != null ? now : Instant.now();
    }

    public void mergeSlots(Map<String, Object> newSlots, Instant now) {
        if (newSlots != null) {
            newSlots.forEach((k, v) -> {
                if (v != null && !(v instanceof String s && s.isBlank())) {
                    this.collectedSlots.put(k, v);
                }
            });
        }
        this.updatedAt = now != null ? now : Instant.now();
    }

    public void proposeDraft(ChatResponse.ActionDraft draft, Instant now) {
        this.activeDraft = draft;
        this.state = DialogueState.DRAFT_PROPOSED;
        this.updatedAt = now != null ? now : Instant.now();
    }

    public void reset(Instant now) {
        this.state = DialogueState.IDLE;
        this.activeActionType = null;
        this.suggestedActionType = null;
        this.collectedSlots.clear();
        this.activeDraft = null;
        this.updatedAt = now != null ? now : Instant.now();
    }
}
