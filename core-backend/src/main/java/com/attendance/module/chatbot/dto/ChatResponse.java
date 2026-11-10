package com.attendance.module.chatbot.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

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
}
