package com.attendance.module.system.dto;

import com.attendance.module.system.model.WorkflowNotification;

import java.time.LocalDateTime;
import java.util.List;

public final class WorkflowNotificationDTO {

    private WorkflowNotificationDTO() {}

    public record NotificationItem(
            Long id,
            Long recipientUserId,
            String eventType,
            String module,
            String title,
            String message,
            String actionUrl,
            String entityType,
            Long entityId,
            String severity,
            boolean read,
            LocalDateTime readAt,
            LocalDateTime createdAt
    ) {
        public static NotificationItem from(WorkflowNotification n) {
            return new NotificationItem(
                    n.getId(),
                    n.getRecipientUserId(),
                    n.getEventType(),
                    n.getModule(),
                    n.getTitle(),
                    n.getMessage(),
                    n.getActionUrl(),
                    n.getEntityType(),
                    n.getEntityId(),
                    n.getSeverity(),
                    Boolean.TRUE.equals(n.getIsRead()),
                    n.getReadAt(),
                    n.getCreatedAt()
            );
        }
    }

    public record NotificationFeedResponse(
            long unreadCount,
            List<NotificationItem> items
    ) {}

    public record PendingReminderItem(
            String code,
            String module,
            String priority,
            String title,
            String message,
            String actionLabel,
            String actionUrl,
            Long entityId
    ) {}

    public record PendingRemindersResponse(
            int totalPending,
            List<PendingReminderItem> items
    ) {}
}
