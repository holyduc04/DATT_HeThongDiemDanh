package com.attendance.service;

import com.attendance.module.attendance.model.TimesheetDailyLine;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.TimesheetDailyLineRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.enums.ContractSalaryVersionStatus;
import com.attendance.enums.PayrollRevisionState;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.PayrollRun;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.payroll.service.CompensationAdministrationService;
import com.attendance.module.payroll.service.CompensationPolicyService;
import com.attendance.module.payroll.service.PayrollWorkflowService;

import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PayrollWorkflowSoDTest {

    @Mock
    private PayrollRunRepository payrollRunRepository;

    @Mock
    private PayrollRevisionRepository payrollRevisionRepository;

    @Mock
    private PayrollLineRepository payrollLineRepository;

    @Mock
    private TimesheetPeriodRepository timesheetPeriodRepository;

    @Mock
    private TimesheetLineRepository timesheetLineRepository;

    @Mock
    private TimesheetDailyLineRepository dailyLineRepository;

    @Mock
    private ContractSalaryVersionRepository contractSalaryVersionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SalaryAdvanceRepository salaryAdvanceRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private CompensationPolicyService compensationPolicyService;

    @Mock
    private CompensationAdministrationService compensationAdmin;

    @Mock
    private JdbcTemplate jdbc;

    @InjectMocks
    private PayrollWorkflowService workflowService;

    private User maker;
    private User checker;
    private User approver;

    @BeforeEach
    void setUp() {
        maker = User.builder().id(10L).fullName("Payroll Maker").role(UserRole.PAYROLL_OFFICER.value()).build();
        checker = User.builder().id(20L).fullName("Payroll Checker Lead").role(UserRole.PAYROLL_OFFICER.value()).build();
        approver = User.builder().id(30L).fullName("CEO Approver").role(UserRole.EXECUTIVE.value()).build();
    }

    @Test
    @DisplayName("Maker tính lương: Thất bại nếu bảng công chưa được khóa (LOCKED)")
    void testCalculate_FailsWhenTimesheetNotLocked() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Long.class))).thenReturn(1L);
        TimesheetPeriod openPeriod = TimesheetPeriod.builder().id(100L).status(com.attendance.enums.TimesheetPeriodStatus.OPEN).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(openPeriod));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.calculatePayroll(1L, 100L, "REGULAR", maker));
        assertTrue(ex.getMessage().contains("chưa được khóa"));
    }

    @Test
    @DisplayName("Maker tính lương: Thành công khi bảng công đã LOCKED, sinh revision CALCULATED và các dòng lương")
    void testCalculate_Success_WhenTimesheetLocked() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Long.class))).thenReturn(1L);
        when(jdbc.queryForObject(contains("payroll_revision_cutover"), eq(java.sql.Date.class)))
                .thenReturn(java.sql.Date.valueOf("2026-01-01"));

        TimesheetPeriod lockedPeriod = TimesheetPeriod.builder()
                .id(100L).month(11).year(2026).status(com.attendance.enums.TimesheetPeriodStatus.LOCKED).currentRevision(1).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(lockedPeriod));

        PayrollRun run = PayrollRun.builder().id(50L).timesheetPeriodId(100L).runType("REGULAR").runNo(1).build();
        when(payrollRunRepository.findByTimesheetPeriodIdAndRunTypeAndRunNo(100L, "REGULAR", 1))
                .thenReturn(Optional.of(run));
        when(payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(50L))
                .thenReturn(List.of());

        when(payrollRevisionRepository.save(any(PayrollRevision.class))).thenAnswer(inv -> {
            PayrollRevision r = inv.getArgument(0);
            r.setId(501L);
            return r;
        });
        when(payrollLineRepository.save(any(PayrollLine.class))).thenAnswer(inv -> {
            PayrollLine pl = inv.getArgument(0);
            pl.setId(701L);
            return pl;
        });

        TimesheetLine tsLine = TimesheetLine.builder()
                .id(1L).periodId(100L).userId(99L).nominalWorkdays(22).otHours(BigDecimal.ZERO).build();
        when(timesheetLineRepository.findByPeriodIdAndRevisionNumber(100L, 1))
                .thenReturn(List.of(tsLine));

        TimesheetDailyLine dailyLine = TimesheetDailyLine.builder()
                .id(1L).periodId(100L).revisionNumber(1).userId(99L)
                .workDate(LocalDate.of(2026, 11, 2))
                .standardHours(new BigDecimal("8.00"))
                .actualHours(new BigDecimal("8.00"))
                .paidHours(new BigDecimal("8.00"))
                .unpaidHours(BigDecimal.ZERO)
                .overtimeHours(BigDecimal.ZERO)
                .unpaidLeaveWorkday(false)
                .build();
        when(dailyLineRepository.findByPeriodIdAndRevisionNumber(100L, 1))
                .thenReturn(List.of(dailyLine));

        User employee = User.builder().id(99L).fullName("Nhân viên mẫu").build();
        when(userRepository.findById(99L)).thenReturn(Optional.of(employee));
        when(compensationPolicyService.resolveAt(any(User.class), any(LocalDate.class)))
                .thenReturn(new CompensationPolicyService.Compensation(
                        1L, 1L, 1L, 1L, 1L, 1L,
                        BigDecimal.valueOf(15000000), BigDecimal.ZERO,
                        BigDecimal.valueOf(15000000), BigDecimal.ZERO, BigDecimal.ZERO));

        PayrollRevision result = workflowService.calculatePayroll(1L, 100L, "REGULAR", maker);

        assertNotNull(result);
        assertEquals(com.attendance.enums.PayrollRevisionState.CALCULATED, result.getState());
        assertEquals(10L, result.getMakerId());
        assertNotNull(result.getContentHash());
        verify(payrollLineRepository, times(1)).save(any(PayrollLine.class));
        verify(auditLogService, times(1)).record(eq("CALCULATE_PAYROLL"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Checker thẩm tra lương: Vi phạm SoD nếu Maker tự làm Checker -> Bị từ chối Forbidden")
    void testVerify_FailsWhenMakerIsChecker_SoDViolation() {
        PayrollRevision rev = PayrollRevision.builder()
                .id(501L).state(com.attendance.enums.PayrollRevisionState.CALCULATED).makerId(maker.getId()).build();
        when(payrollRevisionRepository.findByIdForUpdate(501L)).thenReturn(Optional.of(rev));

        // Người gọi verify chính là Maker (id 10L)
        AppException ex = assertThrows(AppException.class,
                () -> workflowService.verifyPayroll(1L, 501L, maker));
        assertTrue(ex.getMessage().contains("SoD"));
        assertTrue(ex.getMessage().contains("không được tự thẩm tra"));
    }

    @Test
    @DisplayName("Checker thẩm tra lương: Thành công khi Checker là thể nhân khác Maker -> Chuyển sang VERIFIED")
    void testVerify_Success_WhenDifferentChecker() {
        PayrollRevision rev = PayrollRevision.builder()
                .id(501L).state(com.attendance.enums.PayrollRevisionState.CALCULATED).makerId(maker.getId()).build();
        when(payrollRevisionRepository.findByIdForUpdate(501L)).thenReturn(Optional.of(rev));
        when(payrollRevisionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PayrollRevision verified = workflowService.verifyPayroll(1L, 501L, checker);

        assertEquals(com.attendance.enums.PayrollRevisionState.VERIFIED, verified.getState());
        assertEquals(checker.getId(), verified.getCheckerId());
        assertNotNull(verified.getVerifiedAt());
        verify(auditLogService, times(1)).record(eq("VERIFY_PAYROLL"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Approver phê duyệt lương: Thất bại nếu bỏ qua Checker và HR xác nhận (nhảy cóc từ CALCULATED -> APPROVED)")
    void testApprove_FailsWhenSkippingChecker() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Integer.class))).thenReturn(1);
        PayrollRevision rev = PayrollRevision.builder()
                .id(501L).state(com.attendance.enums.PayrollRevisionState.CALCULATED).makerId(maker.getId()).build();
        when(payrollRevisionRepository.findByIdForUpdate(501L)).thenReturn(Optional.of(rev));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.approvePayroll(1L, 501L, approver));
        assertTrue(ex.getMessage().contains("đã được HR xác nhận"));
    }

    @Test
    @DisplayName("Approver phê duyệt lương: Thành công khi bản lương đã được HR xác nhận (HR_CONFIRMED) -> Chuyển sang APPROVED")
    void testApprove_Success_WhenVerified() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Integer.class))).thenReturn(1);
        when(jdbc.queryForObject(contains("FROM salary_advances"), eq(Integer.class), eq(11), eq(2026))).thenReturn(0);

        TimesheetPeriod period = TimesheetPeriod.builder()
                .id(100L).month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).currentRevision(1).build();
        PayrollRun run = PayrollRun.builder().id(50L).timesheetPeriodId(100L).runType("REGULAR").runNo(1).build();
        PayrollRevision rev = PayrollRevision.builder()
                .id(501L).runId(50L).state(PayrollRevisionState.VERIFIED)
                .makerId(maker.getId()).checkerId(checker.getId()).build();
        PayrollLine pLine = PayrollLine.builder()
                .id(701L).payrollRevisionId(501L).userId(99L)
                .baseSalary(BigDecimal.valueOf(15000000)).netSalary(BigDecimal.valueOf(15000000))
                .currency("VND").build();

        when(payrollRevisionRepository.findByIdForUpdate(501L)).thenReturn(Optional.of(rev));
        when(payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(50L)).thenReturn(List.of(rev));
        when(payrollRunRepository.findById(50L)).thenReturn(Optional.of(run));
        when(payrollRunRepository.findByTimesheetPeriodIdOrderByCreatedAtDesc(100L)).thenReturn(List.of(run));
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(period));
        when(payrollLineRepository.findByPayrollRevisionId(501L)).thenReturn(List.of(pLine));
        when(payrollRevisionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        User hrConfirmer = User.builder().id(25L).fullName("HR Officer").role(UserRole.HR_OFFICER.value()).build();
        workflowService.confirmByHr(501L, hrConfirmer);
        PayrollRevision approved = workflowService.approvePayroll(1L, 501L, approver);

        assertEquals(com.attendance.enums.PayrollRevisionState.APPROVED, approved.getState());
        assertEquals(approver.getId(), approved.getApproverId());
        assertNotNull(approved.getApprovedAt());
        verify(auditLogService, times(1)).record(eq("APPROVE_PAYROLL"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Maker tính lương: Chặn tính lặp khi đã có bản CALCULATED trên cùng phiên bản bảng công")
    void testCalculate_BlocksDuplicateWhenInProgressOnSameTimesheetRevision() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Long.class))).thenReturn(1L);
        TimesheetPeriod lockedPeriod = TimesheetPeriod.builder()
                .id(100L).month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).currentRevision(2).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(lockedPeriod));

        PayrollRun run = PayrollRun.builder().id(50L).timesheetPeriodId(100L).runType("REGULAR").runNo(1).build();
        when(payrollRunRepository.findByTimesheetPeriodIdAndRunTypeAndRunNo(100L, "REGULAR", 1))
                .thenReturn(Optional.of(run));
        PayrollRevision activeRev = PayrollRevision.builder()
                .id(501L).runId(50L).revisionNumber(1).timesheetRevisionNumber(2)
                .state(PayrollRevisionState.CALCULATED).makerId(maker.getId()).build();
        when(payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(50L))
                .thenReturn(List.of(activeRev));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.calculatePayroll(1L, 100L, "REGULAR", maker));
        assertTrue(ex.getMessage().contains("đang xử lý"));
        verify(payrollRevisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Maker tính lương: Chặn tính lặp khi bản lương đang ở VERIFIED hoặc HR_CONFIRMED trên cùng bảng công")
    void testCalculate_BlocksDuplicateWhenVerifiedOrHrConfirmedOnSameTimesheetRevision() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Long.class))).thenReturn(1L);
        TimesheetPeriod lockedPeriod = TimesheetPeriod.builder()
                .id(100L).month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).currentRevision(1).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(lockedPeriod));
        PayrollRun run = PayrollRun.builder().id(50L).timesheetPeriodId(100L).runType("REGULAR").runNo(1).build();
        when(payrollRunRepository.findByTimesheetPeriodIdAndRunTypeAndRunNo(100L, "REGULAR", 1))
                .thenReturn(Optional.of(run));

        for (PayrollRevisionState blockedState : List.of(PayrollRevisionState.VERIFIED, PayrollRevisionState.HR_CONFIRMED)) {
            PayrollRevision activeRev = PayrollRevision.builder()
                    .id(502L).runId(50L).revisionNumber(1).timesheetRevisionNumber(1)
                    .state(blockedState).makerId(maker.getId()).build();
            when(payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(50L))
                    .thenReturn(List.of(activeRev));

            AppException ex = assertThrows(AppException.class,
                    () -> workflowService.calculatePayroll(1L, 100L, "REGULAR", maker));
            assertTrue(ex.getMessage().contains("đang xử lý"));
        }
        verify(payrollRevisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Maker tính lương: Chặn tính lại khi kỳ đã có bản APPROVED hoặc PAID (bắt buộc qua Kỳ điều chỉnh lương)")
    void testCalculate_BlocksWhenAlreadyApprovedOrPaid() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Long.class))).thenReturn(1L);
        TimesheetPeriod lockedPeriod = TimesheetPeriod.builder()
                .id(100L).month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).currentRevision(3).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(lockedPeriod));
        PayrollRun run = PayrollRun.builder().id(50L).timesheetPeriodId(100L).runType("REGULAR").runNo(1).build();
        when(payrollRunRepository.findByTimesheetPeriodIdAndRunTypeAndRunNo(100L, "REGULAR", 1))
                .thenReturn(Optional.of(run));

        for (PayrollRevisionState finalState : List.of(PayrollRevisionState.APPROVED, PayrollRevisionState.PAID)) {
            PayrollRevision finalRev = PayrollRevision.builder()
                    .id(503L).runId(50L).revisionNumber(1).timesheetRevisionNumber(1)
                    .state(finalState).makerId(maker.getId()).build();
            when(payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(50L))
                    .thenReturn(List.of(finalRev));

            AppException ex = assertThrows(AppException.class,
                    () -> workflowService.calculatePayroll(1L, 100L, "REGULAR", maker));
            assertTrue(ex.getMessage().contains("đã được phê duyệt hoặc chi trả"));
        }
        verify(payrollRevisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Maker tính lương: Cho phép tính bản mới khi bản trước đã bị trả lại (INVALIDATED)")
    void testCalculate_AllowsRecalculateAfterRejection() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Long.class))).thenReturn(1L);
        when(jdbc.queryForObject(contains("payroll_revision_cutover"), eq(java.sql.Date.class)))
                .thenReturn(java.sql.Date.valueOf("2026-01-01"));
        TimesheetPeriod lockedPeriod = TimesheetPeriod.builder()
                .id(100L).month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).currentRevision(1).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(lockedPeriod));
        PayrollRun run = PayrollRun.builder().id(50L).timesheetPeriodId(100L).runType("REGULAR").runNo(1).build();
        when(payrollRunRepository.findByTimesheetPeriodIdAndRunTypeAndRunNo(100L, "REGULAR", 1))
                .thenReturn(Optional.of(run));
        PayrollRevision rejectedRev = PayrollRevision.builder()
                .id(501L).runId(50L).revisionNumber(1).timesheetRevisionNumber(1)
                .state(PayrollRevisionState.INVALIDATED).makerId(maker.getId()).build();
        when(payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(50L))
                .thenReturn(List.of(rejectedRev));
        when(payrollRevisionRepository.save(any(PayrollRevision.class))).thenAnswer(inv -> {
            PayrollRevision r = inv.getArgument(0);
            r.setId(502L);
            return r;
        });
        when(timesheetLineRepository.findByPeriodIdAndRevisionNumber(100L, 1)).thenReturn(List.of());
        when(dailyLineRepository.findByPeriodIdAndRevisionNumber(100L, 1)).thenReturn(List.of());

        PayrollRevision rev2 = workflowService.calculatePayroll(1L, 100L, "REGULAR", maker);
        assertEquals(2, rev2.getRevisionNumber());
        assertEquals(PayrollRevisionState.CALCULATED, rev2.getState());
    }

    @Test
    @DisplayName("Maker tính lương: Cho phép tính bản mới khi bảng công đã mở khóa & chốt lại phiên bản mới hơn")
    void testCalculate_AllowsRecalculateWhenNewerTimesheetRevisionLocked() {
        when(jdbc.queryForObject(contains("compensation_policy_locks"), eq(Long.class))).thenReturn(1L);
        when(jdbc.queryForObject(contains("payroll_revision_cutover"), eq(java.sql.Date.class)))
                .thenReturn(java.sql.Date.valueOf("2026-01-01"));
        TimesheetPeriod lockedPeriod = TimesheetPeriod.builder()
                .id(100L).month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).currentRevision(2).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(lockedPeriod));
        PayrollRun run = PayrollRun.builder().id(50L).timesheetPeriodId(100L).runType("REGULAR").runNo(1).build();
        when(payrollRunRepository.findByTimesheetPeriodIdAndRunTypeAndRunNo(100L, "REGULAR", 1))
                .thenReturn(Optional.of(run));
        PayrollRevision oldTimesheetRev = PayrollRevision.builder()
                .id(501L).runId(50L).revisionNumber(1).timesheetRevisionNumber(1)
                .state(PayrollRevisionState.CALCULATED).makerId(maker.getId()).build();
        when(payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(50L))
                .thenReturn(List.of(oldTimesheetRev));
        when(payrollRevisionRepository.save(any(PayrollRevision.class))).thenAnswer(inv -> {
            PayrollRevision r = inv.getArgument(0);
            r.setId(502L);
            return r;
        });
        when(timesheetLineRepository.findByPeriodIdAndRevisionNumber(100L, 2)).thenReturn(List.of());
        when(dailyLineRepository.findByPeriodIdAndRevisionNumber(100L, 2)).thenReturn(List.of());

        PayrollRevision rev2 = workflowService.calculatePayroll(1L, 100L, "REGULAR", maker);
        assertEquals(2, rev2.getRevisionNumber());
        assertEquals(2, rev2.getTimesheetRevisionNumber());
        assertEquals(PayrollRevisionState.CALCULATED, rev2.getState());
    }
}
