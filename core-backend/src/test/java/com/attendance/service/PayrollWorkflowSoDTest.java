package com.attendance.service;

import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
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

import java.math.BigDecimal;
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
    private ContractSalaryVersionRepository contractSalaryVersionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuditLogService auditLogService;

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
        TimesheetPeriod openPeriod = TimesheetPeriod.builder().id(100L).status(com.attendance.enums.TimesheetPeriodStatus.OPEN).build();
        when(timesheetPeriodRepository.findById(100L)).thenReturn(Optional.of(openPeriod));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.calculatePayroll(1L, 100L, "REGULAR", maker));
        assertTrue(ex.getMessage().contains("chưa được khóa"));
    }

    @Test
    @DisplayName("Maker tính lương: Thành công khi bảng công đã LOCKED, sinh revision CALCULATED và các dòng lương")
    void testCalculate_Success_WhenTimesheetLocked() {
        TimesheetPeriod lockedPeriod = TimesheetPeriod.builder()
                .id(100L).status(com.attendance.enums.TimesheetPeriodStatus.LOCKED).currentRevision(1).build();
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

        TimesheetLine tsLine = TimesheetLine.builder().id(1L).periodId(100L).userId(99L).build();
        when(timesheetLineRepository.findByPeriodIdAndRevisionNumber(100L, 1))
                .thenReturn(List.of(tsLine));

        ContractSalaryVersion contract = ContractSalaryVersion.builder()
                .id(1L).userId(99L).baseSalary(BigDecimal.valueOf(15000000)).status(com.attendance.enums.ContractSalaryVersionStatus.ACTIVE).build();
        when(contractSalaryVersionRepository.findByUserIdAndStatus(99L, "ACTIVE"))
                .thenReturn(Optional.of(contract));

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
        when(payrollRevisionRepository.findById(501L)).thenReturn(Optional.of(rev));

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
        when(payrollRevisionRepository.findById(501L)).thenReturn(Optional.of(rev));
        when(payrollRevisionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PayrollRevision verified = workflowService.verifyPayroll(1L, 501L, checker);

        assertEquals(com.attendance.enums.PayrollRevisionState.VERIFIED, verified.getState());
        assertEquals(checker.getId(), verified.getCheckerId());
        assertNotNull(verified.getVerifiedAt());
        verify(auditLogService, times(1)).record(eq("VERIFY_PAYROLL"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Approver phê duyệt lương: Thất bại nếu bỏ qua Checker (nhảy cóc từ CALCULATED -> APPROVED)")
    void testApprove_FailsWhenSkippingChecker() {
        PayrollRevision rev = PayrollRevision.builder()
                .id(501L).state(com.attendance.enums.PayrollRevisionState.CALCULATED).makerId(maker.getId()).build();
        when(payrollRevisionRepository.findById(501L)).thenReturn(Optional.of(rev));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.approvePayroll(1L, 501L, approver));
        assertTrue(ex.getMessage().contains("chưa qua bước thẩm tra"));
    }

    @Test
    @DisplayName("Approver phê duyệt lương: Thành công khi bản lương đã ở trạng thái VERIFIED -> Chuyển sang APPROVED")
    void testApprove_Success_WhenVerified() {
        PayrollRevision rev = PayrollRevision.builder()
                .id(501L).state(com.attendance.enums.PayrollRevisionState.VERIFIED).makerId(maker.getId()).checkerId(checker.getId()).build();
        when(payrollRevisionRepository.findById(501L)).thenReturn(Optional.of(rev));
        when(payrollRevisionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PayrollRevision approved = workflowService.approvePayroll(1L, 501L, approver);

        assertEquals(com.attendance.enums.PayrollRevisionState.APPROVED, approved.getState());
        assertEquals(approver.getId(), approved.getApproverId());
        assertNotNull(approved.getApprovedAt());
        verify(auditLogService, times(1)).record(eq("APPROVE_PAYROLL"), any(), any(), any(User.class), any(), any());
    }
}
