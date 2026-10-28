package com.attendance.module.system.service;

import com.attendance.enums.IdempotencyStatus;
import lombok.Builder;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service quản lý Idempotency Key chống spam và tránh lặp thao tác (Duplicate Requests)
 * Đảm bảo tính nguyên tử (Atomicity), hỗ trợ cơ chế bộ nhớ đệm In-Memory có TTL tự hủy.
 */
@Service
public class IdempotencyService {

    private static final Logger logger = LoggerFactory.getLogger(IdempotencyService.class);

    @Getter
    @Builder
    public static class IdempotencyRecord {
        private final IdempotencyStatus status;
        private final Object responseData;
        private final Instant createdAt;
        private final Instant expiresAt;

        public boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    @Getter
    public static class AcquireResult {
        private final boolean acquired;
        private final boolean inProgress;
        private final Object cachedResponse;

        private AcquireResult(boolean acquired, boolean inProgress, Object cachedResponse) {
            this.acquired = acquired;
            this.inProgress = inProgress;
            this.cachedResponse = cachedResponse;
        }

        public static AcquireResult acquired() {
            return new AcquireResult(true, false, null);
        }

        public static AcquireResult inProgress() {
            return new AcquireResult(false, true, null);
        }

        public static AcquireResult completed(Object cachedResponse) {
            return new AcquireResult(false, false, cachedResponse);
        }
    }

    private final Map<String, IdempotencyRecord> store = new ConcurrentHashMap<>();

    /**
     * Thử chiếm quyền xử lý cho một Idempotency Key (Atomic Acquire)
     *
     * @param key Chuỗi khóa định danh duy nhất của request
     * @param ttl Thời hạn lưu trữ khóa (Time to Live)
     * @return AcquireResult (ACQUIRED, IN_PROGRESS, hoặc COMPLETED kèm cachedResponse)
     */
    public AcquireResult tryAcquire(String key, Duration ttl) {
        if (key == null || key.isBlank()) {
            return AcquireResult.acquired();
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plus(ttl != null ? ttl : Duration.ofMinutes(15));

        IdempotencyRecord current = store.compute(key, (k, existing) -> {
            if (existing == null || existing.isExpired()) {
                // Key mới hoặc đã hết hạn -> Cho phép chiếm quyền
                return IdempotencyRecord.builder()
                .status(IdempotencyStatus.IN_PROGRESS)
                        .responseData(null)
                        .createdAt(now)
                        .expiresAt(expiresAt)
                        .build();
            }
            // Key vẫn còn hiệu lực
            return existing;
        });

        if (current.getCreatedAt().equals(now) && current.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            logger.debug("[Idempotency] Key '{}' đã được cấp phát quyền xử lý (IN_PROGRESS)", key);
            return AcquireResult.acquired();
        }

        if (current.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            logger.warn("[Idempotency] Phát hiện xung đột trùng lặp! Key '{}' đang được xử lý dở dang", key);
            return AcquireResult.inProgress();
        }

        logger.info("[Idempotency] Key '{}' đã hoàn tất trước đó, trả về kết quả trong cache", key);
        return AcquireResult.completed(current.getResponseData());
    }

    /**
     * Đánh dấu key hoàn thành và lưu kết quả response trả về
     */
    public void complete(String key, Object responseData, Duration ttl) {
        if (key == null || key.isBlank()) {
            return;
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plus(ttl != null ? ttl : Duration.ofMinutes(30));

        store.put(key, IdempotencyRecord.builder()
                .status(IdempotencyStatus.COMPLETED)
                .responseData(responseData)
                .createdAt(now)
                .expiresAt(expiresAt)
                .build());

        logger.debug("[Idempotency] Key '{}' đã hoàn tất và lưu cache kết quả thành công", key);
    }

    /**
     * Hủy bỏ chiếm quyền nếu quá trình xử lý gặp lỗi nghiệp vụ (cho phép client retry)
     */
    public void release(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        store.remove(key);
        logger.debug("[Idempotency] Key '{}' đã được giải phóng do gặp ngoại lệ", key);
    }

    /**
     * Sinh khóa fingerprint tự động dựa trên SHA-256 từ thông tin payload
     */
    public String generateFingerprint(String prefix, Long tenantId, Long userId, String action, String payloadKey) {
        String raw = String.format("%s:%s:%s:%s:%s", prefix, tenantId, userId, action, payloadKey);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return prefix + "_" + HexFormat.of().formatHex(hash).substring(0, 24);
        } catch (NoSuchAlgorithmException e) {
            return prefix + "_" + Math.abs(raw.hashCode());
        }
    }

    /**
     * Dọn dẹp các bản ghi hết hạn định kỳ mỗi 5 phút để bảo vệ RAM
     */
    @Scheduled(fixedRate = 300000)
    public void purgeExpiredKeys() {
        int initialSize = store.size();
        if (initialSize == 0) return;

        Instant now = Instant.now();
        store.entrySet().removeIf(entry -> entry.getValue().isExpired());
        int removed = initialSize - store.size();
        if (removed > 0) {
            logger.info("[Idempotency] Đã dọn dẹp {} khóa hết hạn. Tổng số khóa hiện tại: {}", removed, store.size());
        }
    }
}
