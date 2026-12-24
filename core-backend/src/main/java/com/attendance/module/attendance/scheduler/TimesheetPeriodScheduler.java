package com.attendance.module.attendance.scheduler;

import com.attendance.module.attendance.service.TimesheetService;
import com.attendance.module.system.recovery.RecoveryTask;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Mở kỳ công tháng hiện tại theo lịch đầu tháng và phục hồi bù trên nền khi khởi động. */
@Component
@Order(10)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "attendance.timesheet.auto-create-enabled", havingValue = "true", matchIfMissing = true)
public class TimesheetPeriodScheduler implements RecoveryTask {
    private final TimesheetService timesheetService;

    @Override
    public String taskName() {
        return "timesheet-period";
    }

    @Override
    public void recover() {
        timesheetService.ensurePeriodsThroughCurrentMonth();
    }

    @Scheduled(cron = "${attendance.timesheet.monthly-create-cron:0 5 0 1 * *}", zone = "Asia/Ho_Chi_Minh")
    public void ensureCurrentPeriodAtMonthStart() {
        timesheetService.ensurePeriodsThroughCurrentMonth();
    }
}
