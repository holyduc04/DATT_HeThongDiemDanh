package com.attendance.module.schedule.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;

/**
 * Kích hoạt phân ca mặc định bất đồng bộ lúc khởi động và đầu mỗi tháng
 * thông qua bean tách biệt để proxy {@code @Async} hoạt động chuẩn.
 */
@Component
@RequiredArgsConstructor
public class DefaultShiftScheduleScheduler {

    private final DefaultShiftScheduleService defaultShiftScheduleService;

    @Value("${attendance.schedule.auto-seed-default-enabled:true}")
    private boolean autoSeedDefaultEnabled = true;

    @EventListener(ApplicationReadyEvent.class)
    public void seedCurrentAndNextMonthAsync() {
        if (!autoSeedDefaultEnabled) {
            return;
        }
        YearMonth current = YearMonth.now();
        defaultShiftScheduleService.ensureDefaultShiftsForActiveUsersAsync(
                current.atDay(1), current.plusMonths(1).atEndOfMonth());
    }

    @Scheduled(cron = "${attendance.schedule.monthly-seed-cron:0 5 0 1 * *}")
    public void seedNextMonthMonthlyAsync() {
        if (!autoSeedDefaultEnabled) {
            return;
        }
        YearMonth nextMonth = YearMonth.now().plusMonths(1);
        defaultShiftScheduleService.ensureDefaultShiftsForActiveUsersAsync(
                nextMonth.atDay(1), nextMonth.atEndOfMonth());
    }
}
