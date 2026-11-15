package com.attendance.module.chatbot.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatResponse {

    private String conversationId;
    private String reply;
    private boolean fallback;
    private String contactAdvice;
    private List<SourceItem> sources;
    private ActionDraft actionDraft;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SourceItem {
        private Long policyId;
        private String policyTitle;
        private String sectionCode;
        private String sectionTitle;
        private String attachmentUrl;
        private String attachmentName;
        private String effectiveDate;
        private double score;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ActionDraft {
        private String actionType;
        private String title;
        private String status;
        private Map<String, Object> payload;
        private String actionUrl;
        private String confirmButtonText;
        private String cancelButtonText;
        private String note;
        private List<com.attendance.module.chatbot.engine.action.ActionEvaluationResult.DisplayField> displayFields;
    }
}
