package com.attendance.module.chatbot.engine.cache;

import com.attendance.module.chatbot.dto.ChatResponse;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Cache ngắn hạn trong RAM CHỈ dành cho câu hỏi quy chế CÔNG KHAI (PUBLIC, không chứa dữ liệu cá nhân/action).
 * Tự động hết hiệu lực khi tập policyIds hoặc policyVersionStamp thay đổi, TTL 15 phút.
 */
@Component
public class PublicPolicyAnswerCache {

    private static final int MAX_ENTRIES = 1000;
    private static final Duration TTL = Duration.ofMinutes(15);

    private record Entry(String reply, List<ChatResponse.SourceItem> sources, Instant expiresAt) {
        boolean isExpired(Instant now) {
            return now.isAfter(expiresAt);
        }
    }

    private final Map<String, Entry> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
                    return size() > MAX_ENTRIES;
                }
            }
    );

    public Optional<ChatResponse> get(String rawQuery, Set<Long> authorizedPolicyIds, long policyVersionStamp, String contactAdvice) {
        if (rawQuery == null || rawQuery.isBlank() || authorizedPolicyIds == null || authorizedPolicyIds.isEmpty()) {
            return Optional.empty();
        }
        String key = buildKey(rawQuery, authorizedPolicyIds, policyVersionStamp);
        Entry entry = cache.get(key);
        if (entry == null || entry.isExpired(Instant.now())) {
            if (entry != null) {
                cache.remove(key);
            }
            return Optional.empty();
        }
        return Optional.of(ChatResponse.builder()
                .reply(entry.reply())
                .fallback(false)
                .sources(entry.sources())
                .contactAdvice(contactAdvice)
                .build());
    }

    public void put(String rawQuery, Set<Long> authorizedPolicyIds, long policyVersionStamp, String reply, List<ChatResponse.SourceItem> sources) {
        if (rawQuery == null || rawQuery.isBlank() || reply == null || reply.isBlank()
                || authorizedPolicyIds == null || authorizedPolicyIds.isEmpty()
                || sources == null || sources.isEmpty()) {
            return;
        }
        String key = buildKey(rawQuery, authorizedPolicyIds, policyVersionStamp);
        cache.put(key, new Entry(reply, List.copyOf(sources), Instant.now().plus(TTL)));
    }

    public void invalidateAll() {
        cache.clear();
    }

    static String buildKey(String rawQuery, Set<Long> authorizedPolicyIds, long policyVersionStamp) {
        String norm = rawQuery.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        String scope = authorizedPolicyIds.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
        return policyVersionStamp + "|" + scope + "|" + norm;
    }
}
