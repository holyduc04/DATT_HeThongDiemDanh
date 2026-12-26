package com.attendance.module.system.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.WorkflowNotificationDTO;
import com.attendance.module.system.service.WorkflowNotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@Tag(name = "Workflow Notifications", description = "Thông báo luồng nghiệp vụ realtime/lưu bền và nhắc việc cá nhân")
public class WorkflowNotificationController {

    private final WorkflowNotificationService notificationService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Lấy danh sách thông báo luồng nghiệp vụ và số chưa đọc của người dùng hiện tại")
    public ResponseEntity<ApiResponse<WorkflowNotificationDTO.NotificationFeedResponse>> list(
            @RequestParam(defaultValue = "30") int limit) {
        return ResponseEntity.ok(ApiResponse.success(notificationService.listForCurrentUser(limit)));
    }

    @PutMapping("/{id}/read")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Đánh dấu 1 thông báo đã đọc")
    public ResponseEntity<ApiResponse<WorkflowNotificationDTO.NotificationItem>> markRead(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(notificationService.markRead(id)));
    }

    @PutMapping("/read-all")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Đánh dấu toàn bộ thông báo của người dùng hiện tại đã đọc")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> markAllRead() {
        int updated = notificationService.markAllRead();
        return ResponseEntity.ok(ApiResponse.success(Map.of("updated", updated)));
    }

    @GetMapping("/pending-reminders")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Tổng hợp các đầu việc nghiệp vụ đang chờ chính người dùng hiện tại xử lý theo quyền & luật SoD")
    public ResponseEntity<ApiResponse<WorkflowNotificationDTO.PendingRemindersResponse>> pendingReminders() {
        return ResponseEntity.ok(ApiResponse.success(notificationService.getPendingRemindersForCurrentUser()));
    }
}
