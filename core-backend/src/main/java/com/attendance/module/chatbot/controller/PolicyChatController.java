package com.attendance.module.chatbot.controller;

import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.PolicyChatService;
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

@RestController
@RequestMapping("/api/v1/chatbot")
@RequiredArgsConstructor
@Tag(name = "Policy Chatbot", description = "Trợ lý AI hỏi đáp quy chế, thời gian làm việc và chính sách nội bộ")
public class PolicyChatController {

    private final PolicyChatService chatService;

    @PostMapping("/chat")
    @PreAuthorize("hasAuthority('policy:read')")
    @Operation(summary = "Gửi câu hỏi tới Trợ lý AI hỏi đáp quy chế")
    public ResponseEntity<ApiResponse<ChatResponse>> chat(@Valid @RequestBody ChatRequest request) {
        ChatResponse response = chatService.chat(request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
