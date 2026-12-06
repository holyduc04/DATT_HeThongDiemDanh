package com.attendance.module.chatbot.service.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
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

    @Test
    void openAiGenerateWithToolsParsesFunctionCallAndSendsToolOutput() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"type\":\"function\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"name\":\"search_policy\"")))
                .andRespond(withSuccess("""
                        {"output":[{"type":"function_call","call_id":"call_1","name":"search_policy","arguments":"{\\"query\\":\\"phạt đi muộn\\"}"}]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"type\":\"function_call_output\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"call_id\":\"call_1\"")))
                .andRespond(withSuccess("""
                        {"output":[{"type":"message","content":[{"type":"output_text","text":"Mức phạt là 150.000 VNĐ."}]}]}
                        """, MediaType.APPLICATION_JSON));

        OpenAiChatClient client = new OpenAiChatClient("test-key", "gpt-5-mini", "https://api.openai.com/v1",
                5000, 20000, builder(restTemplate), new ObjectMapper());
        var specs = List.of(new ToolSpec("search_policy", "Tìm quy chế",
                Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string")))));

        ModelTurnResult turn1 = client.generateWithTools("sys", List.of(AgentMessage.user("phạt đi muộn?")), specs);
        assertTrue(turn1.hasToolCalls());
        assertEquals("call_1", turn1.toolCalls().get(0).id());
        assertEquals("search_policy", turn1.toolCalls().get(0).name());
        assertEquals("phạt đi muộn", turn1.toolCalls().get(0).arguments().get("query"));

        ModelTurnResult turn2 = client.generateWithTools("sys", List.of(
                AgentMessage.user("phạt đi muộn?"),
                AgentMessage.assistantToolCalls(turn1.toolCalls()),
                AgentMessage.toolResult("call_1", "search_policy", "Đi muộn quá 15p phạt 150.000 VNĐ")
        ), specs);
        assertFalse(turn2.hasToolCalls());
        assertEquals("Mức phạt là 150.000 VNĐ.", turn2.text());
        server.verify();
    }

    @Test
    void geminiGenerateWithToolsParsesFunctionCallAndSendsFunctionResponse() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("functionDeclarations")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"functionCall":{"name":"search_policy","args":{"query":"nghỉ phép"}}}]}}]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("functionResponse")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"Bạn có 12 ngày phép."}]}}]}
                        """, MediaType.APPLICATION_JSON));

        GeminiChatClient client = new GeminiChatClient("test-key", "gemini-flash-lite-latest",
                "https://generativelanguage.googleapis.com/v1beta", 5000, 20000, builder(restTemplate), new ObjectMapper());
        var specs = List.of(new ToolSpec("search_policy", "Tìm quy chế",
                Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string")))));

        ModelTurnResult turn1 = client.generateWithTools("sys", List.of(AgentMessage.user("nghỉ phép?")), specs);
        assertTrue(turn1.hasToolCalls());
        assertEquals("search_policy", turn1.toolCalls().get(0).name());
        assertEquals("nghỉ phép", turn1.toolCalls().get(0).arguments().get("query"));

        ModelTurnResult turn2 = client.generateWithTools("sys", List.of(
                AgentMessage.user("nghỉ phép?"),
                AgentMessage.assistantToolCalls(turn1.toolCalls()),
                AgentMessage.toolResult(turn1.toolCalls().get(0).id(), "search_policy", "12 ngày/năm")
        ), specs);
        assertFalse(turn2.hasToolCalls());
        assertEquals("Bạn có 12 ngày phép.", turn2.text());
        server.verify();
    }

    @Test
    void anthropicGenerateWithToolsParsesToolUseAndSendsToolResult() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"input_schema\"")))
                .andRespond(withSuccess("""
                        {"content":[{"type":"tool_use","id":"toolu_1","name":"search_policy","input":{"query":"tăng ca"}}]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"type\":\"tool_result\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"tool_use_id\":\"toolu_1\"")))
                .andRespond(withSuccess("""
                        {"content":[{"type":"text","text":"OT ngày thường 150%."}]}
                        """, MediaType.APPLICATION_JSON));

        AnthropicChatClient client = new AnthropicChatClient("test-key", "claude-haiku-4-5-20251001", "https://api.anthropic.com/v1",
                5000, 20000, builder(restTemplate), new ObjectMapper());
        var specs = List.of(new ToolSpec("search_policy", "Tìm quy chế",
                Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string")))));

        ModelTurnResult turn1 = client.generateWithTools("sys", List.of(AgentMessage.user("OT tính sao?")), specs);
        assertTrue(turn1.hasToolCalls());
        assertEquals("toolu_1", turn1.toolCalls().get(0).id());
        assertEquals("tăng ca", turn1.toolCalls().get(0).arguments().get("query"));

        ModelTurnResult turn2 = client.generateWithTools("sys", List.of(
                AgentMessage.user("OT tính sao?"),
                AgentMessage.assistantToolCalls(turn1.toolCalls()),
                AgentMessage.toolResult("toolu_1", "search_policy", "Ngày thường 150%")
        ), specs);
        assertFalse(turn2.hasToolCalls());
        assertEquals("OT ngày thường 150%.", turn2.text());
        server.verify();
    }
}
