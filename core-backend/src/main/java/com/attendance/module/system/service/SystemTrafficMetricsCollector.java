package com.attendance.module.system.service;

import com.attendance.module.system.dto.SystemMetricsResponseDTO;

import com.attendance.module.system.dto.SystemMetricsResponseDTO.TrafficPointDTO;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class SystemTrafficMetricsCollector extends OncePerRequestFilter {

    private final AtomicLong totalRequestsToday = new AtomicLong(0);
    private final AtomicLong successRequestsToday = new AtomicLong(0);
    private final AtomicLong errorRequestsToday = new AtomicLong(0);
    private final AtomicLong totalProcessingTimeMs = new AtomicLong(0);

    private volatile LocalDate currentDay = LocalDate.now();

    // Lưu lượng theo từng phút: key là epoch minute (System.currentTimeMillis() / 60000)
    private final ConcurrentMap<Long, LongAdder> minuteRequestCounts = new ConcurrentHashMap<>();

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId DEFAULT_ZONE = ZoneId.systemDefault();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long startTime = System.currentTimeMillis();
        checkAndResetDailyMetrics();

        // Ghi nhận trước khi xử lý để cập nhật lưu lượng phút và tổng requests
        totalRequestsToday.incrementAndGet();
        long epochMinute = startTime / 60000;
        minuteRequestCounts.computeIfAbsent(epochMinute, k -> new LongAdder()).increment();

        try {
            filterChain.doFilter(request, response);
        } finally {
            long duration = Math.max(0, System.currentTimeMillis() - startTime);
            totalProcessingTimeMs.addAndGet(duration);

            int status = response.getStatus();
            if (status >= 200 && status < 400) {
                successRequestsToday.incrementAndGet();
            } else if (status >= 400) {
                errorRequestsToday.incrementAndGet();
            }
        }
    }

    /**
     * Ghi nhận thủ công một request (hỗ trợ kiểm thử và tích hợp nội bộ)
     */
    public void recordRequest(int statusCode, long latencyMs) {
        checkAndResetDailyMetrics();
        totalRequestsToday.incrementAndGet();

        long epochMinute = System.currentTimeMillis() / 60000;
        minuteRequestCounts.computeIfAbsent(epochMinute, k -> new LongAdder()).increment();

        long safeLatency = Math.max(0, latencyMs);
        totalProcessingTimeMs.addAndGet(safeLatency);

        if (statusCode >= 200 && statusCode < 400) {
            successRequestsToday.incrementAndGet();
        } else if (statusCode >= 400) {
            errorRequestsToday.incrementAndGet();
        }
    }

    /**
     * Ghi nhận số lượng request cho một epoch minute cụ thể (dùng trong test hoặc giả lập)
     */
    public void recordRequestAtMinute(long epochMinute, int count) {
        minuteRequestCounts.computeIfAbsent(epochMinute, k -> new LongAdder()).add(count);
    }

    private synchronized void checkAndResetDailyMetrics() {
        LocalDate today = LocalDate.now();
        if (!today.equals(currentDay)) {
            currentDay = today;
            totalRequestsToday.set(0);
            successRequestsToday.set(0);
            errorRequestsToday.set(0);
            totalProcessingTimeMs.set(0);
        }
    }

    /**
     * Lấy danh sách lưu lượng các điểm thời gian theo từng phút trong rolling window
     * @param windowMinutes số phút của rolling window (ví dụ 15 phút)
     */
    public List<TrafficPointDTO> getRecentTrafficPerMinute(int windowMinutes) {
        cleanOldMinuteBuckets(windowMinutes);
        long currentEpochMinute = System.currentTimeMillis() / 60000;
        List<TrafficPointDTO> points = new ArrayList<>();

        for (int i = windowMinutes - 1; i >= 0; i--) {
            long minuteKey = currentEpochMinute - i;
            LongAdder adder = minuteRequestCounts.get(minuteKey);
            long count = (adder != null) ? adder.sum() : 0L;

            Instant minuteInstant = Instant.ofEpochMilli(minuteKey * 60000);
            LocalTime localTime = minuteInstant.atZone(DEFAULT_ZONE).toLocalTime();
            String formattedTime = localTime.format(TIME_FORMATTER);

            points.add(new TrafficPointDTO(formattedTime, count));
        }

        return points;
    }

    private void cleanOldMinuteBuckets(int windowMinutes) {
        long threshold = (System.currentTimeMillis() / 60000) - (windowMinutes + 10);
        minuteRequestCounts.keySet().removeIf(k -> k < threshold);
    }

    public long getTotalRequestsToday() {
        checkAndResetDailyMetrics();
        return totalRequestsToday.get();
    }

    public long getSuccessRequestsToday() {
        checkAndResetDailyMetrics();
        return successRequestsToday.get();
    }

    public long getErrorRequestsToday() {
        checkAndResetDailyMetrics();
        return errorRequestsToday.get();
    }

    public double getSuccessRatePercent() {
        long total = getTotalRequestsToday();
        if (total == 0) {
            return 100.0;
        }
        long success = successRequestsToday.get();
        double rate = (double) success / total * 100.0;
        return Math.round(rate * 10.0) / 10.0;
    }

    public double getAverageLatencyMs() {
        long total = getTotalRequestsToday();
        if (total == 0) {
            return 0.0;
        }
        double avg = (double) totalProcessingTimeMs.get() / total;
        return Math.round(avg * 10.0) / 10.0;
    }

    /**
     * Đặt lại toàn bộ metrics về 0 (hỗ trợ kiểm thử)
     */
    public synchronized void reset() {
        currentDay = LocalDate.now();
        totalRequestsToday.set(0);
        successRequestsToday.set(0);
        errorRequestsToday.set(0);
        totalProcessingTimeMs.set(0);
        minuteRequestCounts.clear();
    }
}
