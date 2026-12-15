package com.attendance.module.chatbot.controller;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatbotHandoffDTO;
import com.attendance.module.chatbot.service.ChatbotHandoffService;
import com.attendance.module.system.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/chatbot/handoffs")
@RequiredArgsConstructor
@Tag(name = "Chatbot Support Handoff", description = "Điều phối yêu cầu hỗ trợ trung gian của Chatbot")
public class ChatbotHandoffController {

    private final ChatbotHandoffService handoffService;
    private final AuthenticatedUserService authenticatedUserService;

    @Data
    public static class HandoffActionNoteRequest {
        private String note;
    }

    @GetMapping("/inbox")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Lấy danh sách yêu cầu hỗ trợ Chatbot chuyển tới người dùng hiện tại")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getInbox(
            @RequestParam(defaultValue = "PENDING") String status) {
        User currentUser = authenticatedUserService.getCurrentUser();
        List<ChatbotHandoffDTO> items = handoffService.getInbox(currentUser.getId(), status);
        long pendingCount = handoffService.countPendingInbox(currentUser.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("pendingCount", pendingCount);
        return ResponseEntity.ok(ApiResponse.success(data));
    }

    @GetMapping("/sent")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Lấy danh sách yêu cầu hỗ trợ người dùng hiện tại đã gửi qua Chatbot")
    public ResponseEntity<ApiResponse<List<ChatbotHandoffDTO>>> getSent() {
        User currentUser = authenticatedUserService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(handoffService.getSent(currentUser.getId())));
    }

    @GetMapping("/updates")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Lấy các kết quả xử lý yêu cầu hỗ trợ chưa được người gửi xác nhận đã xem (catch-up khi offline)")
    public ResponseEntity<ApiResponse<List<ChatbotHandoffDTO>>> getUnseenUpdates() {
        User currentUser = authenticatedUserService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(handoffService.getUnseenUpdatesForRequester(currentUser.getId())));
    }

    @PostMapping("/{id}/ack")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Đánh dấu người gửi đã xem kết quả xử lý yêu cầu hỗ trợ")
    public ResponseEntity<ApiResponse<ChatbotHandoffDTO>> acknowledgeUpdate(@PathVariable Long id) {
        User currentUser = authenticatedUserService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(handoffService.acknowledgeRequesterUpdate(id, currentUser)));
    }

    @PostMapping("/{id}/apply")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Xác nhận để Chatbot tự động cập nhật trường hồ sơ an toàn và đóng yêu cầu")
    public ResponseEntity<ApiResponse<ChatbotHandoffDTO>> applyAutoUpdate(
            @PathVariable Long id,
            @RequestBody(required = false) HandoffActionNoteRequest body) {
        User currentUser = authenticatedUserService.getCurrentUser();
        ChatbotHandoffDTO result = handoffService.applyAutoUpdateAndResolve(
                id, currentUser, body != null ? body.getNote() : null);
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật thông tin và thông báo lại cho nhân viên.", result));
    }

    @PostMapping("/{id}/resolve")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Đánh dấu đã tự cập nhật thủ công trên trang quản trị")
    public ResponseEntity<ApiResponse<ChatbotHandoffDTO>> markResolved(
            @PathVariable Long id,
            @RequestBody(required = false) HandoffActionNoteRequest body) {
        User currentUser = authenticatedUserService.getCurrentUser();
        ChatbotHandoffDTO result = handoffService.markResolvedManually(
                id, currentUser, body != null ? body.getNote() : null);
        return ResponseEntity.ok(ApiResponse.success("Đã đánh dấu hoàn tất và thông báo lại cho nhân viên.", result));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Từ chối hoặc yêu cầu nhân viên bổ sung chứng từ")
    public ResponseEntity<ApiResponse<ChatbotHandoffDTO>> reject(
            @PathVariable Long id,
            @RequestBody(required = false) HandoffActionNoteRequest body) {
        User currentUser = authenticatedUserService.getCurrentUser();
        ChatbotHandoffDTO result = handoffService.rejectHandoff(
                id, currentUser, body != null ? body.getNote() : null);
        return ResponseEntity.ok(ApiResponse.success("Đã gửi phản hồi lại cho nhân viên.", result));
    }
}
