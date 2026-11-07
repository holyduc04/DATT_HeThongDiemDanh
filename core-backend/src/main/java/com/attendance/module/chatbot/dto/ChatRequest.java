package com.attendance.module.chatbot.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatRequest {

    @NotBlank(message = "Nội dung câu hỏi không được để trống")
    private String message;
    private String conversationId;

    public ChatRequest(String message) {
        this.message = message;
    }
}
