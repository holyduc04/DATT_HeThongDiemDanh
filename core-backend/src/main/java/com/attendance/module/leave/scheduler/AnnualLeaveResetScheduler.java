package com.attendance.module.leave.scheduler;

import com.attendance.module.leave.service.AnnualLeaveService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Tự động khởi tạo/reset kỳ phép năm mới vào 00:05 ngày 01/01 hằng năm
 * và chạy bù (catch-up) khi hệ thống khởi động nếu kỳ hiện tại chưa được tạo.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnnualLeaveResetScheduler {

    private final AnnualLeaveService annualLeaveService;

    @Scheduled(cron = "${annual-leave.reset.cron:0 5 0 1 1 *}")
    @Transactional
    public void scheduleYearlyReset() {
        initializeCurrentYear("cron");
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void onApplicationStartup() {
        initializeCurrentYear("startup");
    }

    private void initializeCurrentYear(String trigger) {
        int year = LocalDate.now().getYear();
        try {
            int created = annualLeaveService.initializeMissingForYear(year, null, null);
            log.info("[ANNUAL_LEAVE_SCHEDULER] ({}) Đã khởi tạo bổ sung {} kỳ phép năm {}", trigger, created, year);
        } catch (Exception ex) {
            log.error("[ANNUAL_LEAVE_SCHEDULER] ({}) Lỗi khởi tạo kỳ phép năm {}: {}", trigger, year, ex.getMessage(), ex);
        }
    }
}
