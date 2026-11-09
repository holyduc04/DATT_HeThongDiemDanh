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
}
