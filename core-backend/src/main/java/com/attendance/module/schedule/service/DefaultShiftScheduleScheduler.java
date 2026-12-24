package com.attendance.module.schedule.service;

import com.attendance.module.system.recovery.RecoveryTask;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;

/**
 * Kích hoạt phân ca mặc định lúc đầu mỗi tháng và phục hồi bù trên nền khi khởi động.
 */
@Component
@Order(20)
@RequiredArgsConstructor
public class DefaultShiftScheduleScheduler implements RecoveryTask {

    private final DefaultShiftScheduleService defaultShiftScheduleService;

    @Value("${attendance.schedule.auto-seed-default-enabled:true}")
    private boolean autoSeedDefaultEnabled = true;

    @Override
    public String taskName() {
        return "default-shift-schedule";
    }

    @Override
    public void recover() {
        if (!autoSeedDefaultEnabled) {
            return;
        }
        YearMonth current = YearMonth.now();
        defaultShiftScheduleService.ensureDefaultShiftsForActiveUsers(
                current.atDay(1), current.plusMonths(1).atEndOfMonth());
    }

    @Scheduled(cron = "${attendance.schedule.monthly-seed-cron:0 5 0 1 * *}")
    public void seedNextMonthMonthlyAsync() {
        if (!autoSeedDefaultEnabled) {
            return;
        }
        YearMonth nextMonth = YearMonth.now().plusMonths(1);
        defaultShiftScheduleService.ensureDefaultShiftsForActiveUsersAsync(
                nextMonth.atDay(1), nextMonth.plusMonths(1).atEndOfMonth());
    }
}
