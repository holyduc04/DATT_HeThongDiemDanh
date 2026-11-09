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
public class GeminiChatClient implements ChatModelClient {

    private final String apiKey;
    private final String chatModel;
    private final String baseUrl;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public GeminiChatClient(
            @Value("${attendance.chatbot.embedding.gemini.api-key:}") String apiKey,
            @Value("${attendance.chatbot.chat.model:gemini-flash-lite-latest}") String chatModel,
            @Value("${attendance.chatbot.embedding.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
            @Value("${attendance.chatbot.embedding.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${attendance.chatbot.embedding.read-timeout-ms:20000}") int readTimeoutMs,
            RestTemplateBuilder restTemplateBuilder,
            ObjectMapper objectMapper) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.chatModel = chatModel != null ? chatModel.trim() : "gemini-flash-lite-latest";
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

    @Override
    public String getProviderName() {
        return "GEMINI";
    }

    /**
     * Generate grounded response using Gemini Flash LLM.
     * Tự động chuyển đổi giữa các candidate models (gemini-flash-lite-latest, gemini-3.1-flash-lite, gemini-3.8-flash)
     * nếu gặp sự cố quá tải quota hoặc HTTP 503.
     */
    public String generateResponse(String systemInstruction, String userPrompt) {
        if (!isAvailable()) {
            return null;
        }

        List<String> modelCandidates = new ArrayList<>();
        modelCandidates.add(chatModel);
        if (!modelCandidates.contains("gemini-flash-lite-latest")) {
            modelCandidates.add("gemini-flash-lite-latest");
        }
        if (!modelCandidates.contains("gemini-3.1-flash-lite")) {
            modelCandidates.add("gemini-3.1-flash-lite");
        }
        if (!modelCandidates.contains("gemini-3.8-flash")) {
            modelCandidates.add("gemini-3.8-flash");
        }

        Map<String, Object> payload = new HashMap<>();

        if (systemInstruction != null && !systemInstruction.isBlank()) {
            payload.put("systemInstruction", Map.of(
                    "parts", List.of(Map.of("text", systemInstruction))
            ));
        }

        payload.put("contents", List.of(
                Map.of("role", "user", "parts", List.of(Map.of("text", userPrompt)))
        ));

        // Tối ưu token và độ trễ phản hồi dưới 2s, tương thích với toàn bộ các dòng model
        payload.put("generationConfig", Map.of(
                "temperature", 0.2,
                "maxOutputTokens", 1024
        ));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", apiKey);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        for (String candidateModel : modelCandidates) {
            String fullModel = candidateModel.startsWith("models/") ? candidateModel : "models/" + candidateModel;
            String url = String.format("%s/%s:generateContent", baseUrl, fullModel);

            try {
                ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
                JsonNode root = objectMapper.readTree(response.getBody());
                JsonNode candidate = root.path("candidates").path(0);
                JsonNode parts = candidate.path("content").path("parts");
                if (parts.isArray() && !parts.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (JsonNode p : parts) {
                        String text = p.path("text").asText("");
                        if (!text.isEmpty()) {
                            sb.append(text);
                        }
                    }
                    if (!sb.isEmpty()) {
                        return sb.toString();
                    }
                }
            } catch (Exception e) {
                log.warn("Gemini candidate [{}] call failed: {}. Trying next candidate...", candidateModel, e.getMessage());
            }
        }
        return null;
    }
}
