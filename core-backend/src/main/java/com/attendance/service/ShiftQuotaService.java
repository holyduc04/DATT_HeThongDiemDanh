package com.attendance.service;

import com.attendance.model.Shift;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserShiftScheduleRepository;
import lombok.Builder;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Service quản lý hạn mức suất ca (Shift Quota / Capacity) theo cơ chế In-Memory Atomic Counter.
 * Mô phỏng cơ chế Redis Atomic Lua Script (Decr / Rollback) chạy trực tiếp trong RAM với độ trễ < 1ms.
 * Bảo vệ triệt để MySQL khỏi nghẽn hàng đợi (Row Lock Contention) khi hàng nghìn nhân sự đăng ký ca cùng lúc.
 */
@Service
public class ShiftQuotaService {

    private static final Logger logger = LoggerFactory.getLogger(ShiftQuotaService.class);

    private final ShiftRepository shiftRepository;
    private final UserShiftScheduleRepository scheduleRepository;

    public ShiftQuotaService(ShiftRepository shiftRepository, UserShiftScheduleRepository scheduleRepository) {
        this.shiftRepository = shiftRepository;
        this.scheduleRepository = scheduleRepository;
    }

    @Getter
    public static class QuotaBucket {
        private final Long tenantId;
        private final Long shiftId;
        private final Date scheduleDate;
        private final int maxSlots;
        private final AtomicInteger remainingSlots;
        private final Instant initializedAt;

        public QuotaBucket(Long tenantId, Long shiftId, Date scheduleDate, int maxSlots, int initialRemaining) {
            this.tenantId = tenantId;
            this.shiftId = shiftId;
            this.scheduleDate = scheduleDate;
            this.maxSlots = maxSlots;
            this.remainingSlots = new AtomicInteger(initialRemaining);
            this.initializedAt = Instant.now();
        }

        public boolean isUnlimited() {
            return maxSlots <= 0;
        }
    }

    @Getter
    @Builder
    public static class QuotaReservationResult {
        private final boolean success;
        private final int remainingSlots;
        private final int maxSlots;
        private final String message;
    }

    // Key format: tenantId:shiftId:scheduleDate
    private final Map<String, QuotaBucket> quotaCache = new ConcurrentHashMap<>();

    private String buildKey(Long tenantId, Long shiftId, Date scheduleDate) {
        return String.format("%d:%d:%s", tenantId, shiftId, scheduleDate.toString());
    }

    /**
     * Khởi tạo hoặc nạp Quota Bucket từ CSDL vào RAM
     */
    public QuotaBucket getOrLoadBucket(Long tenantId, Long shiftId, Date scheduleDate, Long currentUserId) {
        String key = buildKey(tenantId, shiftId, scheduleDate);
        return quotaCache.computeIfAbsent(key, k -> {
            Shift shift = shiftRepository.findByTenantIdAndId(tenantId, shiftId).orElse(null);
            int max = (shift != null && shift.getMaxSlots() != null) ? shift.getMaxSlots() : 0;
            if (max <= 0) {
                return new QuotaBucket(tenantId, shiftId, scheduleDate, 0, 999999);
            }
            long assigned = scheduleRepository.countAssignedSlots(tenantId, shiftId, scheduleDate, currentUserId);
            int remaining = Math.max(0, max - (int) assigned);
            logger.info("[ShiftQuota] Nạp Quota RAM cho ca #{} ngày {}: max={}, đã gán={}, còn trống={}", 
                    shiftId, scheduleDate, max, assigned, remaining);
            return new QuotaBucket(tenantId, shiftId, scheduleDate, max, remaining);
        });
    }

    /**
     * Thao tác nguyên tử: Giữ chỗ ca (Atomic Decrement)
     * Trả về kết quả ngay trong < 1ms mà không chạm vào CSDL.
     */
    public QuotaReservationResult tryReserveSlot(Long tenantId, Long shiftId, Date scheduleDate, Long userId) {
        QuotaBucket bucket = getOrLoadBucket(tenantId, shiftId, scheduleDate, userId);
        if (bucket.isUnlimited()) {
            return QuotaReservationResult.builder()
                    .success(true)
                    .maxSlots(0)
                    .remainingSlots(999999)
                    .message("Ca làm việc không giới hạn định biên")
                    .build();
        }

        while (true) {
            int current = bucket.getRemainingSlots().get();
            if (current <= 0) {
                logger.warn("[ShiftQuota] Ca #{} ngày {} đã hết suất! (Định biên: {})", shiftId, scheduleDate, bucket.getMaxSlots());
                return QuotaReservationResult.builder()
                        .success(false)
                        .maxSlots(bucket.getMaxSlots())
                        .remainingSlots(0)
                        .message(String.format("Ca làm việc này đã đủ định biên (%d/%d người). Vui lòng chọn ca khác!", 
                                bucket.getMaxSlots(), bucket.getMaxSlots()))
                        .build();
            }
            if (bucket.getRemainingSlots().compareAndSet(current, current - 1)) {
                logger.info("[ShiftQuota] Giữ chỗ thành công ca #{} ngày {}. Suất còn lại trong RAM: {}", 
                        shiftId, scheduleDate, current - 1);
                return QuotaReservationResult.builder()
                        .success(true)
                        .maxSlots(bucket.getMaxSlots())
                        .remainingSlots(current - 1)
                        .message("Giữ chỗ thành công")
                        .build();
            }
            // Nếu bị tranh chấp CAS (Compare-And-Swap), vòng lặp while sẽ tự thử lại ngay lập tức
        }
    }

    /**
     * Hoàn lại suất ca nếu quá trình lưu DB gặp lỗi hoặc giao dịch bị hủy (Atomic Rollback)
     */
    public void releaseSlot(Long tenantId, Long shiftId, Date scheduleDate) {
        String key = buildKey(tenantId, shiftId, scheduleDate);
        QuotaBucket bucket = quotaCache.get(key);
        if (bucket != null && !bucket.isUnlimited()) {
            int newVal = bucket.getRemainingSlots().incrementAndGet();
            if (newVal > bucket.getMaxSlots()) {
                bucket.getRemainingSlots().set(bucket.getMaxSlots());
            }
            logger.info("[ShiftQuota] Hoàn lại 1 suất ca #{} ngày {}. Suất hiện tại: {}", shiftId, scheduleDate, bucket.getRemainingSlots().get());
        }
    }

    /**
     * Đồng bộ lại RAM khi Admin thay đổi maxSlots của ca hoặc xóa lịch
     */
    public void invalidateQuota(Long tenantId, Long shiftId, Date scheduleDate) {
        if (scheduleDate != null) {
            quotaCache.remove(buildKey(tenantId, shiftId, scheduleDate));
        } else {
            // Xóa toàn bộ bucket của shift này
            quotaCache.entrySet().removeIf(e -> e.getKey().startsWith(tenantId + ":" + shiftId + ":"));
        }
    }

    /**
     * Tự động dọn dẹp các cache bucket quá 24h để giải phóng bộ nhớ
     */
    @Scheduled(fixedRate = 3600000)
    public void cleanupOldBuckets() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(24));
        quotaCache.entrySet().removeIf(entry -> entry.getValue().getInitializedAt().isBefore(cutoff));
    }
}
