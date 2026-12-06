package com.attendance.module.chatbot.engine.resilience;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Cầu dao tự ngắt (Circuit Breaker 3 trạng thái: CLOSED / OPEN / HALF_OPEN) cho luồng Online LLM.
 * - CLOSED: cho phép gọi Online (kèm Soft Deadline).
 * - OPEN: sau N lần lỗi/timeout liên tiếp, tự ngắt Online trong cooldownSeconds -> mọi request đi thẳng Offline (< 50ms).
 * - HALF_OPEN: hết cooldown, chỉ cho phép 1 request thăm dò duy nhất để tự động phục hồi khi API LLM sống lại.
 */
@Slf4j
@Component
public class OnlineModelCircuitBreaker {

    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final Duration cooldown;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicReference<Instant> openedAt = new AtomicReference<>(null);
    private final AtomicBoolean halfOpenProbeInFlight = new AtomicBoolean(false);

    public OnlineModelCircuitBreaker(
            @Value("${attendance.chatbot.circuit-breaker.failure-threshold:3}") int failureThreshold,
            @Value("${attendance.chatbot.circuit-breaker.cooldown-seconds:60}") long cooldownSeconds) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.cooldown = Duration.ofSeconds(Math.max(1, cooldownSeconds));
    }

    /**
     * Kiểm tra xem request hiện tại có được phép gọi Online LLM hay không.
     */
    public boolean allowRequest() {
        return allowRequest(Instant.now());
    }

    boolean allowRequest(Instant now) {
        State current = state.get();
        if (current == State.CLOSED) {
            return true;
        }
        if (current == State.OPEN) {
            Instant openTime = openedAt.get();
            if (openTime != null && !now.isBefore(openTime.plus(cooldown))) {
                if (state.compareAndSet(State.OPEN, State.HALF_OPEN)) {
                    halfOpenProbeInFlight.set(true);
                    log.info("[CIRCUIT_BREAKER] Hết cooldown ({}s), chuyển sang HALF_OPEN để thăm dò Online LLM.", cooldown.toSeconds());
                    return true;
                }
            }
            return false;
        }
        // HALF_OPEN: chỉ cho duy nhất 1 probe chạy cùng lúc
        return halfOpenProbeInFlight.compareAndSet(false, true);
    }

    /**
     * Ghi nhận 1 lượt Online thành công -> đóng lại CLOSED và reset bộ đếm lỗi.
     */
    public void recordSuccess() {
        consecutiveFailures.set(0);
        halfOpenProbeInFlight.set(false);
        State prev = state.getAndSet(State.CLOSED);
        openedAt.set(null);
        if (prev != State.CLOSED) {
            log.info("[CIRCUIT_BREAKER] Online LLM phục hồi -> chuyển {} sang CLOSED.", prev);
        }
    }

    /**
     * Ghi nhận 1 lượt Online lỗi hoặc vượt Soft Deadline -> mở OPEN nếu đạt ngưỡng.
     */
    public void recordFailure() {
        recordFailure(Instant.now());
    }

    void recordFailure(Instant now) {
        halfOpenProbeInFlight.set(false);
        if (state.get() == State.HALF_OPEN) {
            state.set(State.OPEN);
            openedAt.set(now);
            log.warn("[CIRCUIT_BREAKER] Probe HALF_OPEN thất bại -> mở lại OPEN thêm {}s.", cooldown.toSeconds());
            return;
        }
        int failures = consecutiveFailures.incrementAndGet();
        if (failures >= failureThreshold) {
            state.set(State.OPEN);
            openedAt.set(now);
            log.warn("[CIRCUIT_BREAKER] Online LLM lỗi/timeout {} lần liên tiếp -> mở OPEN trong {}s (chuyển thẳng Offline).",
                    failures, cooldown.toSeconds());
        }
    }

    public State getState() {
        return state.get();
    }

    public void reset() {
        consecutiveFailures.set(0);
        halfOpenProbeInFlight.set(false);
        state.set(State.CLOSED);
        openedAt.set(null);
    }
}
