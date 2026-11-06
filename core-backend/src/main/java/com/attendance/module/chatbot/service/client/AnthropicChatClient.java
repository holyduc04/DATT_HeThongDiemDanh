package com.attendance.module.chatbot.service.client;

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
}
