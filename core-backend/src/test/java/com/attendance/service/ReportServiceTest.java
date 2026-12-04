package com.attendance.service;

import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.system.service.ReportService;

import com.attendance.enums.AccountStatus;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;
import com.attendance.module.payroll.repository.PayrollSnapshotRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;

import com.attendance.module.payroll.dto.PayrollResponseDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.User;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class ReportServiceTest {

    @Mock
    private AttendanceRepository attendanceRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private WorkingDayService workingDayService;

    @Mock
    private com.attendance.module.payroll.repository.PayrollPeriodRepository payrollPeriodRepository;

    @Mock
    private com.attendance.module.payroll.repository.PayrollSnapshotRepository payrollSnapshotRepository;

    @Mock
    private com.attendance.module.payroll.repository.SalaryAdvanceRepository salaryAdvanceRepository;

    @Mock
    private com.attendance.module.payroll.service.CompensationPolicyService compensationPolicyService;

    @Mock
    private com.attendance.module.system.service.ExcelExportService excelExportService;

    @Mock
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @InjectMocks
    private ReportService reportService;

    private User mockUser;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(reportService, "penaltyPerIncident", 50000L);
        ReflectionTestUtils.setField(reportService, "standardWorkHoursPerDay", 8);
        ReflectionTestUtils.setField(reportService, "otMultiplier", 1.5);
        when(jdbc.queryForObject(any(String.class), eq(Date.class))).thenReturn(null);

        mockUser = User.builder()
                .id(1L)
                .employeeCode("EMP001")
                .fullName("Nguyễn Văn A")
                .department("Kỹ thuật")
                .role("ROLE_EMPLOYEE")
                .status(com.attendance.enums.AccountStatus.ACTIVE)
                .baseSalary(10000000L)
                .insuranceSalary(0L) // Không trích BHXH trong unit test cơ bản
                .build();
    }

    @Test
    @DisplayName("Kiểm tra sửa lỗi: LATE_AND_EARLY_LEAVE phải phạt cả đi muộn và về sớm (100.000đ)")
    void testLateAndEarlyLeavePenalty() {
        when(userRepository.findAll()).thenReturn(List.of(mockUser));
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);

        Attendance att = Attendance.builder()
                .user(mockUser)
                .date(Date.valueOf("2026-09-01"))
                .status(AttendanceStatus.LATE_AND_EARLY_LEAVE)
                .totalHours(480) // 8 giờ
                .build();

        when(attendanceRepository.findByDateBetween(any(Date.class), any(Date.class)))
                .thenReturn(List.of(att));

        List<PayrollResponseDTO> payroll = reportService.generateMonthlyPayroll(9, 2026);

        assertNotNull(payroll);
        assertEquals(1, payroll.size());
        PayrollResponseDTO dto = payroll.get(0);

        assertEquals(1, dto.getLateDays(), "Số lần đi muộn phải là 1");
        assertEquals(1, dto.getEarlyLeaveDays(), "Số lần về sớm phải là 1");
        assertEquals(new java.math.BigDecimal("100000"), dto.getPenaltyAmount(), "Tổng tiền phạt phải là 100.000đ cho cả 2 vi phạm");
        assertEquals(1.0, dto.getPaidDays(), "Vẫn được tính 1 ngày công đi làm");
    }

    @Test
    @DisplayName("Kiểm tra tính giờ tăng ca (OT) vào lương và làm tròn chính xác")
    void testOtSalaryCalculation() {
        when(userRepository.findAll()).thenReturn(List.of(mockUser));
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);

        // 1 ngày làm 10 giờ (600 phút) -> 2 giờ OT (120 phút)
        Attendance att = Attendance.builder()
                .user(mockUser)
                .date(Date.valueOf("2026-09-02"))
                .status(AttendanceStatus.ON_TIME)
                .totalHours(600)
                .build();

        when(attendanceRepository.findByDateBetween(any(Date.class), any(Date.class)))
                .thenReturn(List.of(att));

        List<PayrollResponseDTO> payroll = reportService.generateMonthlyPayroll(9, 2026);

        assertNotNull(payroll);
        PayrollResponseDTO dto = payroll.get(0);

        assertEquals(2.0, dto.getTotalOtHours(), "Phải ghi nhận đúng 2.0 giờ OT");
        assertTrue(dto.getOtSalary().signum() > 0, "Tiền lương OT phải lớn hơn 0");
        assertEquals(dto.getActualSalary().subtract(dto.getInsuranceDeduction()), dto.getFinalSalary(), "Không có phạt và tạm ứng thì finalSalary = actualSalary - BHXH");
        assertTrue(dto.getActualSalary().compareTo(dto.getDailyRate()) > 0, "Lương thực lĩnh phải bao gồm cả ngày công và lương OT");
    }
}
