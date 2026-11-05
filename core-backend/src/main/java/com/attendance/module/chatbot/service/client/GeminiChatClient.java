package com.attendance.module.chatbot.service.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.*;

@Slf4j
@Component
public class GeminiChatClient {

    private final String apiKey;
    private final String chatModel;
    private final String baseUrl;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public GeminiChatClient(
            @Value("${attendance.chatbot.embedding.gemini.api-key:}") String apiKey,
            @Value("${attendance.chatbot.chat.model:gemini-2.5-flash}") String chatModel,
            @Value("${attendance.chatbot.embedding.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
            @Value("${attendance.chatbot.embedding.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${attendance.chatbot.embedding.read-timeout-ms:20000}") int readTimeoutMs,
            RestTemplateBuilder restTemplateBuilder,
            ObjectMapper objectMapper) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.chatModel = chatModel != null ? chatModel.trim() : "gemini-2.5-flash";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "https://generativelanguage.googleapis.com/v1beta";
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                .build();
        this.objectMapper = objectMapper;
    }

    public boolean isAvailable() {
        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * Generate grounded response using Gemini Flash LLM.
     */
    public String generateResponse(String systemInstruction, String userPrompt) {
        if (!isAvailable()) {
            return "Chế độ AI ngoại vi chưa cấu hình API Key. Đây là phản hồi giả lập dựa trên dữ liệu hệ thống.";
        }

        String fullModel = chatModel.startsWith("models/") ? chatModel : "models/" + chatModel;
        String url = String.format("%s/%s:generateContent", baseUrl, fullModel);

        Map<String, Object> payload = new HashMap<>();

        if (systemInstruction != null && !systemInstruction.isBlank()) {
            payload.put("systemInstruction", Map.of(
                    "parts", List.of(Map.of("text", systemInstruction))
            ));
        }

        payload.put("contents", List.of(
                Map.of("role", "user", "parts", List.of(Map.of("text", userPrompt)))
        ));

        payload.put("generationConfig", Map.of(
                "temperature", 0.2,
                "maxOutputTokens", 1024
        ));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", apiKey);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode candidate = root.path("candidates").path(0);
            JsonNode parts = candidate.path("content").path("parts");
            if (parts.isArray() && !parts.isEmpty()) {
                return parts.get(0).path("text").asText();
            }
            return "Không thể nhận phản hồi từ mô hình AI.";
        } catch (Exception e) {
            log.error("Failed to generate chat response from Gemini: {}", e.getMessage());
            return "Hệ thống AI đang tạm thời gián đoạn kết nối. Vui lòng thử lại sau giây lát.";
        }
    }
}
