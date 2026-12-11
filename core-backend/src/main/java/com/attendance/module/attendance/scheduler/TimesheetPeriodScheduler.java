package com.attendance.module.attendance.scheduler;

import com.attendance.module.attendance.service.TimesheetService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/** Backfills missing monthly timesheets without locking payroll snapshots. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "attendance.timesheet.auto-create-enabled", havingValue = "true", matchIfMissing = true)
public class TimesheetPeriodScheduler {
    private final TimesheetService timesheetService;

    @EventListener(ApplicationReadyEvent.class)
    public void ensureCurrentPeriodOnStartup() {
        ensureCurrentPeriod();
    }

    @Scheduled(cron = "${attendance.timesheet.monthly-create-cron:0 5 0 1 * *}", zone = "Asia/Ho_Chi_Minh")
    public void ensureCurrentPeriodAtMonthStart() {
        ensureCurrentPeriod();
    }

    private void ensureCurrentPeriod() {
        timesheetService.ensurePeriodsThroughCurrentMonth();
    }
}
