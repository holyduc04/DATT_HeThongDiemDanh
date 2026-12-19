package com.attendance.module.chatbot.controller;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.engine.meta.GenericApiActionExecutor;
import com.attendance.module.chatbot.engine.meta.ProposeApiActionTool;
import com.attendance.module.chatbot.model.ChatbotActionJob;
import com.attendance.module.chatbot.repository.ChatbotActionJobRepository;
import com.attendance.module.chatbot.service.ChatbotActionExecutionWorker;
import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.RequestCancellationReason;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping({"/api/v1/chatbot/actions", "/api/v1/v1/chatbot/actions"})
@RequiredArgsConstructor
@Tag(name = "Chatbot Action Execution", description = "Thực thi các tác vụ CRUD do Chatbot khởi tạo qua Job nền bất đồng bộ")
public class ChatbotActionController {

    private final ChatbotActionExecutionWorker actionWorker;
    private final ChatbotActionJobRepository jobRepository;
    private final AuthenticatedUserService authenticatedUserService;

    @Autowired(required = false)
    private GenericApiActionExecutor genericApiActionExecutor;

    @Data
    public static class ExecuteActionRequest {
        private String actionType;
        private Map<String, Object> payload;
    }

    @Data
    public static class PeerConsentRequest {
        private boolean approved;
        private String note;
    }

    @PostMapping("/execute")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Tiếp nhận tác vụ từ Chatbot và thực thi qua API gốc (Meta-Tool) hoặc Job nền")
    public ResponseEntity<ApiResponse<ChatbotActionJob>> executeAction(
            @RequestBody ExecuteActionRequest request,
            HttpServletRequest httpRequest) {
        User currentUser = authenticatedUserService.getCurrentUser();
        if (ProposeApiActionTool.META_ACTION_TYPE.equalsIgnoreCase(request.getActionType())
                && genericApiActionExecutor != null) {
            String draftId = request.getPayload() != null && request.getPayload().get("draftId") != null
                    ? String.valueOf(request.getPayload().get("draftId"))
                    : null;
            String authHeader = httpRequest != null ? httpRequest.getHeader(HttpHeaders.AUTHORIZATION) : null;
            ChatbotActionJob completed = genericApiActionExecutor.executeDraft(draftId, currentUser, authHeader);
            return ResponseEntity.ok(ApiResponse.success(completed.getErrorMessage(), completed));
        }
        ChatbotActionJob job = actionWorker.queueActionJob(
                currentUser.getId(),
                request.getActionType(),
                request.getPayload()
        );
        return ResponseEntity.ok(ApiResponse.success(job));
    }

    @PostMapping("/{jobId}/peer-consent")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Phản hồi đồng thuận từ đối phương (Two-Phase Peer Consent) cho lịch hẹn hoặc đổi ca")
    public ResponseEntity<ApiResponse<ChatbotActionJob>> submitPeerConsent(
            @PathVariable Long jobId,
            @RequestBody PeerConsentRequest request) {
        User currentUser = authenticatedUserService.getCurrentUser();
        ChatbotActionJob job = actionWorker.handlePeerConsent(
                jobId,
                currentUser.getId(),
                request.isApproved(),
                request.getNote()
        );
        return ResponseEntity.ok(ApiResponse.success(job));
    }

    @GetMapping("/status/{jobId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Kiểm tra tiến độ thực thi của Job nền")
    public ResponseEntity<ApiResponse<ChatbotActionJob>> getJobStatus(@PathVariable Long jobId) {
        return jobRepository.findById(jobId)
                .map(job -> ResponseEntity.ok(ApiResponse.success(job)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{jobId}/cancel")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Thu hồi / hủy tác vụ Chatbot đang chờ thực thi")
    public ResponseEntity<ApiResponse<ChatbotActionJob>> cancelActionJob(
            @PathVariable Long jobId,
            @RequestBody(required = false) RequestCancellationReason body) {
        User currentUser = authenticatedUserService.getCurrentUser();
        String reason = body != null ? body.normalizedReason() : null;
        ChatbotActionJob cancelled = actionWorker.cancelActionJob(jobId, currentUser.getId(), reason);
        return ResponseEntity.ok(ApiResponse.success("Đã thu hồi tác vụ Chatbot!", cancelled));
    }
}
