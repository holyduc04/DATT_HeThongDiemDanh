package com.attendance.module.leave.scheduler;

import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.system.recovery.RecoveryTask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Tự động khởi tạo/reset kỳ phép năm mới vào 00:05 ngày 01/01 hằng năm
 * và chạy bù (catch-up) trên nền khi hệ thống khởi động nếu kỳ hiện tại chưa được tạo.
 */
@Slf4j
@Component
@Order(30)
@RequiredArgsConstructor
public class AnnualLeaveResetScheduler implements RecoveryTask {

    private final AnnualLeaveService annualLeaveService;

    @Override
    public String taskName() {
        return "annual-leave-reset";
    }

    @Override
    @Transactional
    public void recover() {
        initializeCurrentYear("startup-recovery");
    }

    @Scheduled(cron = "${annual-leave.reset.cron:0 5 0 1 1 *}")
    @Transactional
    public void scheduleYearlyReset() {
        initializeCurrentYear("cron");
    }

    private void initializeCurrentYear(String trigger) {
        int year = LocalDate.now().getYear();
        int created = annualLeaveService.initializeMissingForYear(year, null, null);
        log.info("[ANNUAL_LEAVE_SCHEDULER] ({}) Đã khởi tạo bổ sung {} kỳ phép năm {}", trigger, created, year);
    }
}
