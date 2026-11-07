package com.attendance.module.chatbot.controller;

import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.PolicyChatService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PolicyChatControllerTest {
    @Test
    void removesMarkdownBoldMarkersFromEveryReplyAtApiBoundary() {
        PolicyChatService service = mock(PolicyChatService.class);
        when(service.chat(any())).thenReturn(ChatResponse.builder()
                .reply("**Giám đốc chi nhánh:** Chưa xác định. **Email:** chưa cập nhật")
                .build());

        String reply = new PolicyChatController(service).chat(new ChatRequest("test"))
                .getBody().getData().getReply();

        assertEquals("Giám đốc chi nhánh: Chưa xác định. Email: chưa cập nhật", reply);
    }
}
