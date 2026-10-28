package com.attendance.module.attendance.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;

@Service
@RequiredArgsConstructor
public class TimesheetRequestGateService {
    private final JdbcTemplate jdbc;

    /** Keep the month locks until the caller's transaction commits. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockMonth(int month, int year) {
        jdbc.update("INSERT INTO timesheet_request_gates (year, month) VALUES (?, ?) "
                + "ON DUPLICATE KEY UPDATE month = month", year, month);
        jdbc.queryForObject("SELECT month FROM timesheet_request_gates WHERE year = ? AND month = ? FOR UPDATE",
                Integer.class, year, month);
    }

    /** Reject requests that would change an already confirmed or locked timesheet. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void assertOpenForRequest(LocalDate start, LocalDate end, Long departmentId) {
        if (start == null || end == null || end.isBefore(start) || departmentId == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày đơn hoặc phòng ban không hợp lệ");
        }
        YearMonth first = YearMonth.from(start);
        YearMonth last = YearMonth.from(end);
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            lockMonth(month.getMonthValue(), month.getYear());
        }
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            var periods = jdbc.queryForList("SELECT id, status, current_revision FROM timesheet_periods WHERE month = ? AND year = ?",
                    month.getMonthValue(), month.getYear());
            if (periods.isEmpty()) continue;
            var period = periods.get(0);
            Long paidRegular = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM payroll_revisions r
                    JOIN payroll_runs run ON run.id = r.run_id
                    WHERE run.timesheet_period_id = ? AND run.run_type = 'REGULAR' AND r.state = 'PAID'
                    """, Long.class, period.get("id"));
            if (paidRegular != null && paidRegular > 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Kỳ đã chi lương chỉ nhận đơn gắn hồ sơ điều chỉnh được ủy quyền");
            }
            if ("LOCKED".equals(String.valueOf(period.get("status")))) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Kỳ công đã khóa, không thể nộp đơn");
            }
            Long confirmed = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM timesheet_dept_confirmations
                    WHERE period_id = ? AND revision_number = ? AND department_id = ? AND status = 'CONFIRMED'
                    """, Long.class, period.get("id"), period.get("current_revision"), departmentId);
            if (confirmed != null && confirmed > 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Phòng ban đã xác nhận kỳ công; cần mở lại xác nhận trước khi nộp đơn");
            }
        }
    }
}
