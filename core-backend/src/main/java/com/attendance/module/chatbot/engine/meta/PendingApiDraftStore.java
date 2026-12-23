package com.attendance.module.chatbot.engine.meta;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kho lưu tạm server-side cho các bản đề xuất API (TTL 15 phút, khóa cứng theo userId, dùng 1 lần).
 * Chống việc trình duyệt sửa đổi payload trước khi bấm Xác nhận.
 */
@Component
public class PendingApiDraftStore {

    private static final Duration DEFAULT_TTL = Duration.ofMinutes(15);

    public record PendingApiDraft(
            String draftId,
            Long userId,
            String operationId,
            String title,
            String httpMethod,
            String resolvedPath,
            boolean multipart,
            Map<String, Object> payload,
            Instant createdAt
    ) {
        public boolean isExpired(Instant now) {
            return createdAt.plus(DEFAULT_TTL).isBefore(now);
        }
    }

    private final ConcurrentHashMap<String, PendingApiDraft> store = new ConcurrentHashMap<>();

    public PendingApiDraft save(
            Long userId,
            String operationId,
            String title,
            String httpMethod,
            String resolvedPath,
            boolean multipart,
            Map<String, Object> payload) {
        purgeExpired();
        String draftId = UUID.randomUUID().toString();
        PendingApiDraft draft = new PendingApiDraft(
                draftId, userId, operationId, title, httpMethod, resolvedPath, multipart, payload, Instant.now());
        store.put(draftId, draft);
        return draft;
    }

    public Optional<PendingApiDraft> findForUser(String draftId, Long userId) {
        if (draftId == null || draftId.isBlank() || userId == null) {
            return Optional.empty();
        }
        PendingApiDraft existing = store.get(draftId.trim());
        if (existing == null || existing.isExpired(Instant.now()) || !userId.equals(existing.userId())) {
            return Optional.empty();
        }
        return Optional.of(existing);
    }

    public void remove(String draftId) {
        if (draftId != null && !draftId.isBlank()) {
            store.remove(draftId.trim());
        }
    }

    public Optional<PendingApiDraft> consumeForUser(String draftId, Long userId) {
        Optional<PendingApiDraft> found = findForUser(draftId, userId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        PendingApiDraft removed = store.remove(draftId.trim());
        return Optional.ofNullable(removed);
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        store.entrySet().removeIf(e -> e.getValue().isExpired(now));
    }
}
