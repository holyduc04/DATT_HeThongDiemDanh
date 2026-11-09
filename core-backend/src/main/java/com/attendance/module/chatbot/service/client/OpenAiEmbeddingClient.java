package com.attendance.module.chatbot.service.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.*;

@Slf4j
@Component
public class OpenAiEmbeddingClient implements EmbeddingClient {

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final int dimensions;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public OpenAiEmbeddingClient(
            @Value("${attendance.chatbot.embedding.openai.api-key:}") String apiKey,
            @Value("${attendance.chatbot.embedding.openai.model:text-embedding-3-small}") String model,
            @Value("${attendance.chatbot.embedding.openai.dimensions:1536}") int dimensions,
            @Value("${attendance.chatbot.embedding.openai.base-url:https://api.openai.com/v1}") String baseUrl,
            @Value("${attendance.chatbot.embedding.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${attendance.chatbot.embedding.read-timeout-ms:15000}") int readTimeoutMs,
            RestTemplateBuilder restTemplateBuilder,
            ObjectMapper objectMapper) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model != null ? model.trim() : "text-embedding-3-small";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "https://api.openai.com/v1";
        this.dimensions = dimensions > 0 ? dimensions : 1536;
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                .build();
        this.objectMapper = objectMapper;
    }

    private final Map<String, float[]> embeddingCache = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public float[] embedDocument(String text) {
        if (text == null || text.isBlank()) return new float[dimensions];
        String key = "DOC:" + text.trim();
        return embeddingCache.computeIfAbsent(key, k -> {
            List<float[]> list = embedBatch(List.of(text));
            return list.isEmpty() ? new float[dimensions] : list.get(0);
        });
    }

    @Override
    public float[] embedQuery(String query) {
        if (query == null || query.isBlank()) return new float[dimensions];
        String key = "QRY:" + query.trim().toLowerCase();
        return embeddingCache.computeIfAbsent(key, k -> {
            List<float[]> list = embedBatch(List.of(query));
            return list.isEmpty() ? new float[dimensions] : list.get(0);
        });
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        if (!isAvailable()) {
            throw new IllegalStateException("OpenAI API key is not configured");
        }

        String url = baseUrl.endsWith("/") ? baseUrl + "embeddings" : baseUrl + "/embeddings";

        Map<String, Object> payload = new HashMap<>();
        payload.put("model", model);
        payload.put("input", texts);
        if (dimensions > 0) {
            payload.put("dimensions", dimensions);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<String> response = executeWithRetry(() ->
                    restTemplate.postForEntity(url, entity, String.class)
            );

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode dataNode = root.path("data");
            List<float[]> results = new ArrayList<>();
            if (dataNode.isArray()) {
                for (JsonNode item : dataNode) {
                    JsonNode embNode = item.path("embedding");
                    if (embNode.isArray()) {
                        float[] vector = new float[embNode.size()];
                        for (int i = 0; i < embNode.size(); i++) {
                            vector[i] = (float) embNode.get(i).asDouble();
                        }
                        results.add(vector);
                    }
                }
            }
            return results;
        } catch (Exception e) {
            log.error("Failed to call OpenAI embedding API: {}", e.getMessage());
            throw new RuntimeException("OpenAI embedding failed: " + e.getMessage(), e);
        }
    }

    private <T> ResponseEntity<T> executeWithRetry(ApiSupplier<ResponseEntity<T>> supplier) throws Exception {
        int maxAttempts = 3;
        long backoff = 1000;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return supplier.get();
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                if ((status == 429 || status >= 500) && attempt < maxAttempts) {
                    log.warn("OpenAI API call failed with status {}, retrying in {}ms (attempt {}/{})",
                            status, backoff, attempt, maxAttempts);
                    try {
                        Thread.sleep(backoff);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("OpenAI API retry interrupted", ie);
                    }
                    backoff *= 2;
                } else {
                    throw e;
                }
            } catch (Exception e) {
                if (attempt < maxAttempts) {
                    log.warn("OpenAI API call network error, retrying in {}ms: {}", backoff, e.getMessage());
                    try {
                        Thread.sleep(backoff);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("OpenAI API retry interrupted", ie);
                    }
                    backoff *= 2;
                } else {
                    throw e;
                }
            }
        }
        throw new RuntimeException("Max retry attempts reached for OpenAI API");
    }

    @FunctionalInterface
    private interface ApiSupplier<T> {
        T get() throws Exception;
    }

    @Override
    public int getDimension() {
        return dimensions;
    }

    @Override
    public String getProviderName() {
        return "OPENAI";
    }

    @Override
    public boolean isAvailable() {
        return apiKey != null && !apiKey.isBlank();
    }
}
