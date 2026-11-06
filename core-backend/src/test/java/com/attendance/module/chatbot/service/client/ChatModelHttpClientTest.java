package com.attendance.module.chatbot.service.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ChatModelHttpClientTest {
    private RestTemplateBuilder builder(RestTemplate restTemplate) {
        RestTemplateBuilder builder = mock(RestTemplateBuilder.class);
        when(builder.setConnectTimeout(any(Duration.class))).thenReturn(builder);
        when(builder.setReadTimeout(any(Duration.class))).thenReturn(builder);
        when(builder.build()).thenReturn(restTemplate);
        return builder;
    }

    @Test
    void openAiResponsesUsesInstructionsAndReadsOutputText() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"store\":false")))
                .andRespond(withSuccess("{\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"Xin chào\"}]}]}", MediaType.APPLICATION_JSON));
        OpenAiChatClient client = new OpenAiChatClient("test-key", "gpt-5-mini", "https://api.openai.com/v1",
                5000, 20000, builder(restTemplate), new ObjectMapper());
        assertEquals("Xin chào", client.generateResponse("Chỉ trả lời tiếng Việt", "Chào"));
        server.verify();
    }

    @Test
    void anthropicMessagesUsesSystemPromptAndReadsTextBlocks() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(header("anthropic-version", "2026-10-21"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"system\":\"Chỉ trả lời tiếng Việt\"")))
                .andRespond(withSuccess("{\"content\":[{\"type\":\"text\",\"text\":\"Xin chào\"}]}", MediaType.APPLICATION_JSON));
        AnthropicChatClient client = new AnthropicChatClient("test-key", "claude-haiku-4-5-20251001", "https://api.anthropic.com/v1",
                5000, 20000, builder(restTemplate), new ObjectMapper());
        assertEquals("Xin chào", client.generateResponse("Chỉ trả lời tiếng Việt", "Chào"));
        server.verify();
    }
}
