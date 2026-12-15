package com.attendance.module.chatbot.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatbotHandoffDTO {
    private Long id;
    private Long requesterId;
    private String requesterName;
    private String requesterEmail;
    private String requesterDepartment;
    private String requesterBranch;
    private Long assigneeId;
    private String assigneeName;
    private String assigneeEmail;
    private String assigneeJobTitle;
    private String domainCode;
    private String domainLabel;
    private String targetField;
    private String targetFieldLabel;
    private String currentValue;
    private String proposedValue;
    private String summary;
    private boolean autoUpdatable;
    private String managementRoute;
    private String status;
    private String statusLabel;
    private String resolutionNote;
    private LocalDateTime readAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime requesterSeenAt;
    private LocalDateTime createdAt;
}
