package com.attendance.module.chatbot.engine.common;

import com.attendance.enums.PayrollPeriodStatus;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Nguồn sự thật duy nhất tra cứu trạng thái kỳ thực tế từ DB cho cả Read Tool lẫn ActionValidationRule.
 */
@Component
public class PeriodLookup {

    @Autowired(required = false)
    private AnnualLeaveService annualLeaveService;

    @Autowired(required = false)
    private TimesheetPeriodRepository timesheetPeriodRepository;

    @Autowired(required = false)
    private PayrollPeriodRepository payrollPeriodRepository;

    public PeriodInfo leavePeriod(Long userId, int year) {
        if (annualLeaveService == null || userId == null) {
            return PeriodInfo.open(null);
        }
        if (!annualLeaveService.hasPeriod(userId, year)) {
            return PeriodInfo.missing(true,
                    "Quỹ phép năm " + year
                            + " chưa được hệ thống khởi tạo (chưa có bản ghi trong annual_leave_periods), không phải đã dùng hết phép.");
        }
        return PeriodInfo.open(null);
    }

    public PeriodInfo leavePeriod(AnnualLeaveService.Balance balance, String error, int year) {
        if (error != null) {
            return PeriodInfo.missing(true,
                    "Chưa có dữ liệu quỹ phép năm " + year + " trên hệ thống (" + error + ").");
        }
        if (balance == null) {
            return PeriodInfo.open(null);
        }
        if (!balance.periodInitialized()) {
            return PeriodInfo.missing(true,
                    "Quỹ phép năm " + year
                            + " chưa được hệ thống khởi tạo (chưa có bản ghi trong annual_leave_periods), không phải đã dùng hết phép.");
        }
        return PeriodInfo.open(null);
    }

    public PeriodInfo timesheetPeriod(int month, int year) {
        if (timesheetPeriodRepository == null) {
            return PeriodInfo.open(null);
        }
        TimesheetPeriod period = timesheetPeriodRepository.findByMonthAndYear(month, year).orElse(null);
        if (period == null || period.getStatus() == null) {
            return PeriodInfo.missing(false,
                    "Chưa có bản ghi kỳ chấm công tháng " + month + "/" + year + " trên hệ thống.");
        }
        TimesheetPeriodStatus status = period.getStatus();
        if (status == TimesheetPeriodStatus.LOCKED || status == TimesheetPeriodStatus.ARCHIVED) {
            return PeriodInfo.locked(status.name(),
                    "Kỳ chấm công tháng " + month + "/" + year
                            + " đã khóa sổ (" + status.name() + "), không thể gửi đơn cho kỳ này.");
        }
        return PeriodInfo.open(status.name());
    }

    public PeriodInfo payrollPeriod(int month, int year) {
        if (payrollPeriodRepository == null) {
            return PeriodInfo.open(null);
        }
        PayrollPeriod period = payrollPeriodRepository.findByMonthAndYear(month, year).orElse(null);
        if (period == null || period.getStatus() == null) {
            return PeriodInfo.missing(false,
                    "Chưa có kỳ lương tháng " + month + "/" + year + " trên hệ thống.");
        }
        PayrollPeriodStatus status = period.getStatus();
        if (status == PayrollPeriodStatus.LOCKED) {
            return PeriodInfo.locked(status.name(),
                    "Kỳ lương tháng " + month + "/" + year
                            + " đã khóa sổ (LOCKED), không thể tạo đơn tạm ứng cho kỳ này.");
        }
        return PeriodInfo.open(status.name());
    }
}
