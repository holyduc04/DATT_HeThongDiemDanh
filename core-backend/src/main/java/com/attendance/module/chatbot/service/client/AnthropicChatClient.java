package com.attendance.module.chatbot.service.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class AnthropicChatClient implements ChatModelClient {
    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public AnthropicChatClient(
            @Value("${attendance.chatbot.chat.anthropic.api-key:}") String apiKey,
            @Value("${attendance.chatbot.chat.anthropic.model:claude-haiku-4-5-20251001}") String model,
            @Value("${attendance.chatbot.chat.anthropic.base-url:https://api.anthropic.com/v1}") String baseUrl,
            @Value("${attendance.chatbot.chat.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${attendance.chatbot.chat.read-timeout-ms:20000}") int readTimeoutMs,
            RestTemplateBuilder builder,
            ObjectMapper objectMapper) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.restTemplate = builder.setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .setReadTimeout(Duration.ofMillis(readTimeoutMs)).build();
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean isAvailable() {
        return !apiKey.isBlank();
    }

    @Override
    public String getProviderName() {
        return "ANTHROPIC";
    }

    @Override
    public String generateResponse(String systemInstruction, String userPrompt) {
        if (!isAvailable()) return null;
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-api-key", apiKey);
        headers.set("anthropic-version", "2026-10-21");
        Map<String, Object> body = Map.of(
                "model", model,
                "system", systemInstruction == null ? "" : systemInstruction,
                "messages", List.of(Map.of("role", "user", "content", userPrompt)),
                "max_tokens", 2048
        );
        try {
            String response = restTemplate.postForObject(baseUrl + "/messages", new HttpEntity<>(body, headers), String.class);
            JsonNode content = objectMapper.readTree(response).path("content");
            StringBuilder text = new StringBuilder();
            for (JsonNode part : content) {
                if ("text".equals(part.path("type").asText())) text.append(part.path("text").asText(""));
            }
            return text.isEmpty() ? null : text.toString();
        } catch (Exception e) {
            log.warn("Anthropic chat request failed: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public ModelTurnResult generateWithTools(
            String systemInstruction,
            List<AgentMessage> messages,
            List<ToolSpec> tools) {
        if (!isAvailable()) {
            return new ModelTurnResult(null, List.of());
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-api-key", apiKey);
        headers.set("anthropic-version", "2026-10-21");

        List<Map<String, Object>> msgList = new ArrayList<>();
        if (messages != null) {
            for (AgentMessage msg : messages) {
                switch (msg.role()) {
                    case USER -> msgList.add(Map.of("role", "user", "content", msg.text() == null ? "" : msg.text()));
                    case ASSISTANT -> {
                        List<Map<String, Object>> contentBlocks = new ArrayList<>();
                        if (msg.text() != null && !msg.text().isBlank()) {
                            contentBlocks.add(Map.of("type", "text", "text", msg.text()));
                        }
                        for (ToolCall call : msg.toolCalls()) {
                            contentBlocks.add(Map.of(
                                    "type", "tool_use",
                                    "id", call.id(),
                                    "name", call.name(),
                                    "input", call.arguments()
                            ));
                        }
                        if (!contentBlocks.isEmpty()) {
                            msgList.add(Map.of("role", "assistant", "content", contentBlocks));
                        }
                    }
                    case TOOL -> msgList.add(Map.of(
                            "role", "user",
                            "content", List.of(Map.of(
                                    "type", "tool_result",
                                    "tool_use_id", msg.toolCallId() == null ? "" : msg.toolCallId(),
                                    "content", msg.text() == null ? "" : msg.text()
                            ))
                    ));
                }
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("system", systemInstruction == null ? "" : systemInstruction);
        body.put("messages", msgList);
        body.put("max_tokens", 2048);

        if (tools != null && !tools.isEmpty()) {
            List<Map<String, Object>> toolDefs = new ArrayList<>();
            for (ToolSpec spec : tools) {
                toolDefs.add(Map.of(
                        "name", spec.name(),
                        "description", spec.description() == null ? "" : spec.description(),
                        "input_schema", spec.parametersSchema() == null ? Map.of("type", "object", "properties", Map.of()) : spec.parametersSchema()
                ));
            }
            body.put("tools", toolDefs);
        }

        try {
            String response = restTemplate.postForObject(baseUrl + "/messages", new HttpEntity<>(body, headers), String.class);
            JsonNode content = objectMapper.readTree(response).path("content");
            StringBuilder text = new StringBuilder();
            List<ToolCall> calls = new ArrayList<>();
            for (JsonNode part : content) {
                String type = part.path("type").asText();
                if ("text".equals(type)) {
                    text.append(part.path("text").asText(""));
                } else if ("tool_use".equals(type)) {
                    String id = part.path("id").asText("");
                    String name = part.path("name").asText("");
                    Map<String, Object> args = part.has("input") && part.get("input").isObject()
                            ? objectMapper.convertValue(part.get("input"), new TypeReference<>() {})
                            : Map.of();
                    if (!name.isBlank()) {
                        calls.add(new ToolCall(id, name, args));
                    }
                }
            }
            return new ModelTurnResult(text.isEmpty() ? null : text.toString(), calls);
        } catch (Exception e) {
            log.warn("Anthropic tool-calling request failed: {}", e.getMessage());
            return new ModelTurnResult(null, List.of());
        }
    }
}
