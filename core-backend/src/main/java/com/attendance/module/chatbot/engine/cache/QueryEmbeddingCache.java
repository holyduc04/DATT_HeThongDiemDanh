package com.attendance.module.chatbot.engine.cache;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Cache LRU ngắn hạn trong RAM cho vector embedding câu hỏi (tránh gọi Embedding API lặp lại).
 * Khóa theo (providerName + normalizedQuery), tối đa 2.000 mục, TTL 30 phút.
 */
@Component
public class QueryEmbeddingCache {

    private static final int MAX_ENTRIES = 2000;
    private static final Duration TTL = Duration.ofMinutes(30);

    private record Entry(float[] vector, Instant expiresAt) {
        boolean isExpired(Instant now) {
            return now.isAfter(expiresAt);
        }
    }

    private final Map<String, Entry> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
                    return size() > MAX_ENTRIES;
                }
            }
    );

    /**
     * Đọc vector từ RAM cache mà KHÔNG gọi Embedding API nếu miss (dùng cho đường nóng 0-HTTP của Router).
     */
    public float[] getIfPresent(String providerName, String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        String key = buildKey(providerName, rawQuery);
        Entry hit = cache.get(key);
        if (hit != null && !hit.isExpired(Instant.now())) {
            return hit.vector();
        }
        return null;
    }

    public float[] getOrCompute(String providerName, String rawQuery, Supplier<float[]> computer) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return new float[0];
        }
        String key = buildKey(providerName, rawQuery);
        Instant now = Instant.now();
        Entry hit = cache.get(key);
        if (hit != null && !hit.isExpired(now)) {
            return hit.vector();
        }
        float[] computed = computer != null ? computer.get() : null;
        if (computed != null && computed.length > 0) {
            cache.put(key, new Entry(computed, now.plus(TTL)));
        }
        return computed != null ? computed : new float[0];
    }

    public void clear() {
        cache.clear();
    }

    public int size() {
        return cache.size();
    }

    static String buildKey(String providerName, String rawQuery) {
        String p = providerName != null ? providerName.trim().toLowerCase(Locale.ROOT) : "default";
        String q = rawQuery.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return p + "::" + q;
    }
}
