package com.attendance.module.chatbot.service.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Local ONNX Embedding Client ({@code embedding-service}, mặc định {@code intfloat/multilingual-e5-small}, 384 chiều).
 * Chạy trong mạng Docker nội bộ với độ trễ ~15–40ms/câu (không phụ thuộc Internet, 0 tốn quota API).
 */
@Slf4j
@Component
public class LocalHttpEmbeddingClient implements EmbeddingClient {

    private static final long HEALTH_CACHE_MS = 30_000L;

    private final String baseUrl;
    private final String modelName;
    private final int readTimeoutMs;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    private volatile int cachedDimension = 384;
    private volatile boolean lastHealthOk = false;
    private volatile long lastHealthCheckMs = 0L;

    public LocalHttpEmbeddingClient(
            @Value("${attendance.chatbot.embedding.local.base-url:}") String baseUrl,
            @Value("${attendance.chatbot.embedding.local.model:sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2}") String modelName,
            @Value("${attendance.chatbot.embedding.local.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${attendance.chatbot.embedding.local.read-timeout-ms:15000}") int readTimeoutMs,
            ObjectMapper objectMapper) {
        this.baseUrl = baseUrl != null ? baseUrl.trim().replaceAll("/+$", "") : "";
        this.modelName = modelName != null && !modelName.isBlank() ? modelName.trim() : "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2";
        this.readTimeoutMs = Math.max(500, readTimeoutMs);
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(300, connectTimeoutMs)))
                .build();
    }

    @Override
    public float[] embedDocument(String text) {
        List<float[]> batch = callEmbed(List.of(text != null ? text : ""), false);
        return batch.isEmpty() ? new float[0] : batch.get(0);
    }

    @Override
    public float[] embedQuery(String query) {
        List<float[]> batch = callEmbed(List.of(query != null ? query : ""), true);
        return batch.isEmpty() ? new float[0] : batch.get(0);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        return callEmbed(texts, false);
    }

    @Override
    public int getDimension() {
        return cachedDimension;
    }

    @Override
    public String getProviderName() {
        return "local:" + modelName;
    }

    @Override
    public boolean isLocalFast() {
        return true;
    }

    @Override
    public boolean isAvailable() {
        if (baseUrl.isEmpty()) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - lastHealthCheckMs < HEALTH_CACHE_MS) {
            return lastHealthOk;
        }
        synchronized (this) {
            now = System.currentTimeMillis();
            if (now - lastHealthCheckMs < HEALTH_CACHE_MS) {
                return lastHealthOk;
            }
            try {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/embed/health"))
                        .timeout(Duration.ofMillis(5000))
                        .GET()
                        .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() == 200) {
                    JsonNode root = objectMapper.readTree(resp.body());
                    int dim = root.path("dimension").asInt(0);
                    if (dim > 0) {
                        this.cachedDimension = dim;
                    }
                    this.lastHealthOk = true;
                } else {
                    this.lastHealthOk = false;
                }
            } catch (Exception e) {
                this.lastHealthOk = false;
                log.debug("[LOCAL_EMBEDDING] Health check failed ({}): {}", baseUrl, e.getMessage());
            }
            this.lastHealthCheckMs = System.currentTimeMillis();
            return this.lastHealthOk;
        }
    }

    private List<float[]> callEmbed(List<String> texts, boolean isQuery) {
        if (baseUrl.isEmpty() || texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "texts", texts,
                    "is_query", isQuery
            ));
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/embed"))
                    .timeout(Duration.ofMillis(readTimeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                log.warn("[LOCAL_EMBEDDING] HTTP {} from {}: {}", resp.statusCode(), baseUrl, resp.body());
                return Collections.emptyList();
            }
            JsonNode root = objectMapper.readTree(resp.body());
            int dim = root.path("dimension").asInt(0);
            if (dim > 0) {
                this.cachedDimension = dim;
            }
            JsonNode vectorsNode = root.path("vectors");
            if (!vectorsNode.isArray()) {
                return Collections.emptyList();
            }
            List<float[]> result = new ArrayList<>(vectorsNode.size());
            for (JsonNode vecNode : vectorsNode) {
                if (!vecNode.isArray()) {
                    continue;
                }
                float[] arr = new float[vecNode.size()];
                for (int i = 0; i < vecNode.size(); i++) {
                    arr[i] = (float) vecNode.get(i).asDouble();
                }
                result.add(arr);
            }
            return result;
        } catch (Exception e) {
            this.lastHealthOk = false;
            this.lastHealthCheckMs = System.currentTimeMillis();
            log.warn("[LOCAL_EMBEDDING] Lỗi gọi {}: {}", baseUrl, e.getMessage());
            return Collections.emptyList();
        }
    }
}
