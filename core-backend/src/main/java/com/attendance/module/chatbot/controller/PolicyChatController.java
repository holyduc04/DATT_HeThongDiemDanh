package com.attendance.module.chatbot.controller;

import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.PolicyChatService;
import com.attendance.module.chatbot.service.ChatConversationService;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;

@RestController
@RequestMapping("/api/v1/chatbot")
@RequiredArgsConstructor
@Tag(name = "Policy Chatbot", description = "Trợ lý AI hỏi đáp quy chế, thời gian làm việc và chính sách nội bộ")
public class PolicyChatController {

    private final PolicyChatService chatService;
    @Autowired(required = false)
    private ChatConversationService conversationService;
    @Autowired(required = false)
    private AuthenticatedUserService authenticatedUserService;

    @PostMapping("/chat")
    @PreAuthorize("hasAuthority('policy:read')")
    @Operation(summary = "Gửi câu hỏi tới Trợ lý AI hỏi đáp quy chế")
    public ResponseEntity<ApiResponse<ChatResponse>> chat(@Valid @RequestBody ChatRequest request) {
        ChatResponse response = chatService.chat(request);
        if (response != null && response.getReply() != null) {
            response.setReply(response.getReply().replace("**", ""));
        }
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/conversations/{conversationId}/turns")
    @PreAuthorize("hasAuthority('policy:read')")
    @Operation(summary = "Lấy lịch sử một cuộc trò chuyện của người đang đăng nhập")
    public ResponseEntity<ApiResponse<List<ChatTurnItem>>> history(@PathVariable String conversationId) {
        return ResponseEntity.ok(ApiResponse.success(
                conversationService.history(conversationId, authenticatedUserService.getCurrentUser().getId())));
    }
}
