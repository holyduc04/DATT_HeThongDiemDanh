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
public class OpenAiChatClient implements ChatModelClient {
    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public OpenAiChatClient(
            @Value("${attendance.chatbot.chat.openai.api-key:}") String apiKey,
            @Value("${attendance.chatbot.chat.openai.model:gpt-4o-mini}") String model,
            @Value("${attendance.chatbot.chat.openai.base-url:https://api.openai.com/v1}") String baseUrl,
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
        return "OPENAI";
    }

    @Override
    public String generateResponse(String systemInstruction, String userPrompt) {
        if (!isAvailable()) return null;
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);
        Map<String, Object> body = Map.of(
                "model", model,
                "instructions", systemInstruction == null ? "" : systemInstruction,
                "input", userPrompt,
                "max_output_tokens", 1024,
                "store", false
        );
        try {
            String response = restTemplate.postForObject(baseUrl + "/responses", new HttpEntity<>(body, headers), String.class);
            JsonNode output = objectMapper.readTree(response).path("output");
            StringBuilder text = new StringBuilder();
            for (JsonNode item : output) {
                if (!"message".equals(item.path("type").asText())) continue;
                for (JsonNode part : item.path("content")) {
                    if ("output_text".equals(part.path("type").asText())) text.append(part.path("text").asText(""));
                }
            }
            return text.isEmpty() ? null : text.toString();
        } catch (Exception e) {
            log.warn("OpenAI chat request failed: {}", e.getMessage());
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
        headers.setBearerAuth(apiKey);

        List<Object> inputItems = new ArrayList<>();
        if (messages != null) {
            for (AgentMessage msg : messages) {
                switch (msg.role()) {
                    case USER -> inputItems.add(Map.of("role", "user", "content", msg.text() == null ? "" : msg.text()));
                    case ASSISTANT -> {
                        if (msg.text() != null && !msg.text().isBlank()) {
                            inputItems.add(Map.of("role", "assistant", "content", msg.text()));
                        }
                        for (ToolCall call : msg.toolCalls()) {
                            try {
                                inputItems.add(Map.of(
                                        "type", "function_call",
                                        "call_id", call.id(),
                                        "name", call.name(),
                                        "arguments", objectMapper.writeValueAsString(call.arguments())
                                ));
                            } catch (Exception ignored) {}
                        }
                    }
                    case TOOL -> inputItems.add(Map.of(
                            "type", "function_call_output",
                            "call_id", msg.toolCallId() == null ? "" : msg.toolCallId(),
                            "output", msg.text() == null ? "" : msg.text()
                    ));
                }
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("instructions", systemInstruction == null ? "" : systemInstruction);
        body.put("input", inputItems);
        body.put("max_output_tokens", 1024);
        body.put("store", false);

        if (tools != null && !tools.isEmpty()) {
            List<Map<String, Object>> toolDefs = new ArrayList<>();
            for (ToolSpec spec : tools) {
                toolDefs.add(Map.of(
                        "type", "function",
                        "name", spec.name(),
                        "description", spec.description() == null ? "" : spec.description(),
                        "strict", false,
                        "parameters", spec.parametersSchema() == null ? Map.of("type", "object", "properties", Map.of()) : spec.parametersSchema()
                ));
            }
            body.put("tools", toolDefs);
        }

        try {
            String response = restTemplate.postForObject(baseUrl + "/responses", new HttpEntity<>(body, headers), String.class);
            JsonNode output = objectMapper.readTree(response).path("output");
            StringBuilder text = new StringBuilder();
            List<ToolCall> calls = new ArrayList<>();
            for (JsonNode item : output) {
                String type = item.path("type").asText();
                if ("message".equals(type)) {
                    for (JsonNode part : item.path("content")) {
                        if ("output_text".equals(part.path("type").asText())) {
                            text.append(part.path("text").asText(""));
                        }
                    }
                } else if ("function_call".equals(type)) {
                    String callId = item.path("call_id").asText(item.path("id").asText(""));
                    String name = item.path("name").asText("");
                    Map<String, Object> args = parseJsonArgs(item.path("arguments"));
                    if (!name.isBlank()) {
                        calls.add(new ToolCall(callId, name, args));
                    }
                }
            }
            return new ModelTurnResult(text.isEmpty() ? null : text.toString(), calls);
        } catch (Exception e) {
            log.warn("OpenAI tool-calling request failed: {}", e.getMessage());
            return new ModelTurnResult(null, List.of());
        }
    }

    private Map<String, Object> parseJsonArgs(JsonNode argsNode) {
        try {
            if (argsNode == null || argsNode.isNull()) return Map.of();
            if (argsNode.isObject()) {
                return objectMapper.convertValue(argsNode, new TypeReference<>() {});
            }
            String raw = argsNode.asText("");
            if (raw.isBlank()) return Map.of();
            return objectMapper.readValue(raw, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }
}
