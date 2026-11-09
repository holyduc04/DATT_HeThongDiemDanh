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
public class GeminiEmbeddingClient implements EmbeddingClient {

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public GeminiEmbeddingClient(
            @Value("${attendance.chatbot.embedding.gemini.api-key:}") String apiKey,
            @Value("${attendance.chatbot.embedding.gemini.model:gemini-embedding-2}") String model,
            @Value("${attendance.chatbot.embedding.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
            @Value("${attendance.chatbot.embedding.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${attendance.chatbot.embedding.read-timeout-ms:15000}") int readTimeoutMs,
            RestTemplateBuilder restTemplateBuilder,
            ObjectMapper objectMapper) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.model = model != null ? model.trim() : "gemini-embedding-2";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "https://generativelanguage.googleapis.com/v1beta";
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .setReadTimeout(Duration.ofMillis(readTimeoutMs))
                .build();
        this.objectMapper = objectMapper;
    }

    private final Map<String, float[]> embeddingCache = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public float[] embedDocument(String text) {
        if (text == null || text.isBlank()) return new float[0];
        String key = "DOC:" + text.trim();
        return embeddingCache.computeIfAbsent(key, k -> callSingle(text, "RETRIEVAL_DOCUMENT"));
    }

    @Override
    public float[] embedQuery(String query) {
        if (query == null || query.isBlank()) return new float[0];
        String key = "QRY:" + query.trim().toLowerCase();
        return embeddingCache.computeIfAbsent(key, k -> callSingle(query, "RETRIEVAL_QUERY"));
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        if (!isAvailable()) {
            throw new IllegalStateException("Gemini API key is not configured");
        }

        String fullModel = model.startsWith("models/") ? model : "models/" + model;
        String url = String.format("%s/%s:batchEmbedContents", baseUrl, fullModel);

        List<Map<String, Object>> requests = new ArrayList<>();
        for (String text : texts) {
            Map<String, Object> req = new HashMap<>();
            req.put("model", fullModel);
            req.put("content", Map.of("parts", List.of(Map.of("text", text))));
            req.put("taskType", "RETRIEVAL_DOCUMENT");
            req.put("outputDimensionality", 768);
            requests.add(req);
        }

        Map<String, Object> payload = Map.of("requests", requests);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", apiKey);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<String> response = executeWithRetry(() ->
                    restTemplate.postForEntity(url, entity, String.class)
            );

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode embeddingsNode = root.path("embeddings");
            List<float[]> results = new ArrayList<>();
            if (embeddingsNode.isArray()) {
                for (JsonNode emb : embeddingsNode) {
                    results.add(extractValues(emb.path("values")));
                }
            }
            return results;
        } catch (Exception e) {
            log.warn("Failed to call Gemini batch embed API: {}. Falling back to offline semantic embeddings.", e.getMessage());
            return new MockEmbeddingClient().embedBatch(texts);
        }
    }

    private float[] callSingle(String text, String taskType) {
        if (!isAvailable()) {
            throw new IllegalStateException("Gemini API key is not configured");
        }

        String fullModel = model.startsWith("models/") ? model : "models/" + model;
        String url = String.format("%s/%s:embedContent", baseUrl, fullModel);

        Map<String, Object> payload = new HashMap<>();
        payload.put("model", fullModel);
        payload.put("content", Map.of("parts", List.of(Map.of("text", text))));
        payload.put("taskType", taskType);
        payload.put("outputDimensionality", 768);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", apiKey);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<String> response = executeWithRetry(() ->
                    restTemplate.postForEntity(url, entity, String.class)
            );

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode valuesNode = root.path("embedding").path("values");
            return extractValues(valuesNode);
        } catch (Exception e) {
            log.warn("Failed to call Gemini embed API: {}. Falling back to offline semantic embeddings.", e.getMessage());
            return new MockEmbeddingClient().embedQuery(text);
        }
    }

    private float[] extractValues(JsonNode valuesNode) {
        if (!valuesNode.isArray()) {
            return new float[0];
        }
        float[] vector = new float[valuesNode.size()];
        for (int i = 0; i < valuesNode.size(); i++) {
            vector[i] = (float) valuesNode.get(i).asDouble();
        }
        return vector;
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
                    log.warn("Gemini API call failed with status {}, retrying in {}ms (attempt {}/{})",
                            status, backoff, attempt, maxAttempts);
                    try {
                        Thread.sleep(backoff);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Gemini API retry interrupted", ie);
                    }
                    backoff *= 2;
                } else {
                    throw e;
                }
            } catch (Exception e) {
                if (attempt < maxAttempts) {
                    log.warn("Gemini API call network error, retrying in {}ms: {}", backoff, e.getMessage());
                    try {
                        Thread.sleep(backoff);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Gemini API retry interrupted", ie);
                    }
                    backoff *= 2;
                } else {
                    throw e;
                }
            }
        }
        throw new RuntimeException("Max retry attempts reached for Gemini API");
    }

    @FunctionalInterface
    private interface ApiSupplier<T> {
        T get() throws Exception;
    }

    @Override
    public int getDimension() {
        return 768;
    }

    @Override
    public String getProviderName() {
        return "GEMINI";
    }

    @Override
    public boolean isAvailable() {
        return apiKey != null && !apiKey.isBlank();
    }
}
