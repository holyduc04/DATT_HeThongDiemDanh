package com.attendance.module.attendance.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TimesheetRequestGateTest {

    @Mock
    private JdbcTemplate jdbc;

    @InjectMocks
    private TimesheetRequestGateService gateService;

    private final LocalDate start = LocalDate.of(2026, 6, 1);
    private final LocalDate end = LocalDate.of(2026, 6, 5);
    private final Long deptId = 10L;

    @BeforeEach
    void setUp() {
        lenient().when(jdbc.update(anyString(), any(), any())).thenReturn(1);
        lenient().when(jdbc.queryForObject(contains("SELECT month FROM timesheet_request_gates"), eq(Integer.class), any(), any()))
                .thenReturn(6);
    }

    @Test
    @DisplayName("assertOpenForRequest: Ném VALIDATION_FAILED nếu khoảng ngày hoặc phòng ban rỗng/không hợp lệ")
    void testAssertOpen_InvalidInputs() {
        assertThatThrownBy(() -> gateService.assertOpenForRequest(null, end, deptId))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Ngày đơn hoặc phòng ban không hợp lệ");

        assertThatThrownBy(() -> gateService.assertOpenForRequest(start, null, deptId))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Ngày đơn hoặc phòng ban không hợp lệ");

        assertThatThrownBy(() -> gateService.assertOpenForRequest(end, start, deptId)) // end before start
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Ngày đơn hoặc phòng ban không hợp lệ");

        assertThatThrownBy(() -> gateService.assertOpenForRequest(start, end, null))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Ngày đơn hoặc phòng ban không hợp lệ");
    }

    @Test
    @DisplayName("assertOpenForRequest: Ném VALIDATION_FAILED nếu kỳ công đã chi lương (PAID)")
    void testAssertOpen_FailsWhenPayrollPaid() {
        when(jdbc.queryForList(contains("SELECT id, status, current_revision FROM timesheet_periods"), eq(6), eq(2026)))
                .thenReturn(List.of(Map.of("id", 100L, "status", "LOCKED", "current_revision", 1)));

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM payroll_revisions"), eq(Long.class), eq(100L)))
                .thenReturn(1L); // Đã có bản lương PAID

        assertThatThrownBy(() -> gateService.assertOpenForRequest(start, end, deptId))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Kỳ đã chi lương chỉ nhận đơn gắn hồ sơ điều chỉnh được ủy quyền");
    }

    @Test
    @DisplayName("assertOpenForRequest: Ném VALIDATION_FAILED nếu kỳ công đã LOCKED")
    void testAssertOpen_FailsWhenTimesheetPeriodLocked() {
        when(jdbc.queryForList(contains("SELECT id, status, current_revision FROM timesheet_periods"), eq(6), eq(2026)))
                .thenReturn(List.of(Map.of("id", 100L, "status", "LOCKED", "current_revision", 1)));

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM payroll_revisions"), eq(Long.class), eq(100L)))
                .thenReturn(0L);

        assertThatThrownBy(() -> gateService.assertOpenForRequest(start, end, deptId))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Kỳ công đã khóa, không thể nộp đơn");
    }

    @Test
    @DisplayName("assertOpenForRequest: Ném VALIDATION_FAILED nếu phòng ban đã CONFIRMED kỳ công")
    void testAssertOpen_FailsWhenDepartmentConfirmed() {
        when(jdbc.queryForList(contains("SELECT id, status, current_revision FROM timesheet_periods"), eq(6), eq(2026)))
                .thenReturn(List.of(Map.of("id", 100L, "status", "OPEN", "current_revision", 1)));

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM payroll_revisions"), eq(Long.class), eq(100L)))
                .thenReturn(0L);

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM timesheet_dept_confirmations"), eq(Long.class), eq(100L), eq(1), eq(deptId)))
                .thenReturn(1L); // Phòng ban đã xác nhận

        assertThatThrownBy(() -> gateService.assertOpenForRequest(start, end, deptId))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Phòng ban đã xác nhận kỳ công; cần mở lại xác nhận trước khi nộp đơn");
    }

    @Test
    @DisplayName("assertOpenForRequest: Thành công khi kỳ công OPEN và phòng ban chưa CONFIRMED")
    void testAssertOpen_SuccessWhenOpenAndNotConfirmed() {
        when(jdbc.queryForList(contains("SELECT id, status, current_revision FROM timesheet_periods"), eq(6), eq(2026)))
                .thenReturn(List.of(Map.of("id", 100L, "status", "OPEN", "current_revision", 1)));

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM payroll_revisions"), eq(Long.class), eq(100L)))
                .thenReturn(0L);

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM timesheet_dept_confirmations"), eq(Long.class), eq(100L), eq(1), eq(deptId)))
                .thenReturn(0L); // Chưa xác nhận

        assertThatCode(() -> gateService.assertOpenForRequest(start, end, deptId))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("assertOpenForRequest: Thành công khi chưa tồn tại timesheet period cho tháng")
    void testAssertOpen_SuccessWhenNoPeriodYet() {
        when(jdbc.queryForList(contains("SELECT id, status, current_revision FROM timesheet_periods"), eq(6), eq(2026)))
                .thenReturn(Collections.emptyList());

        assertThatCode(() -> gateService.assertOpenForRequest(start, end, deptId))
                .doesNotThrowAnyException();
    }
}
