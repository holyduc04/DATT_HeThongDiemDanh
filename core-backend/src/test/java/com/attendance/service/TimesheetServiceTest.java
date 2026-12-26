package com.attendance.service;

import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.attendance.service.TimesheetService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.attendance.service.DailyTimesheetSnapshotService;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.TimesheetDeptConfirmationStatus;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;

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
import jakarta.persistence.EntityManager;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TimesheetServiceTest {

    @Mock
    private TimesheetPeriodRepository periodRepository;

    @Mock
    private TimesheetDeptConfirmationRepository confirmationRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock private DailyTimesheetSnapshotService dailyTimesheetSnapshotService;
    @Mock private TimesheetRequestGateService requestGate;
    @Mock private EntityManager entityManager;
    @Mock private JdbcTemplate jdbc;
    @Mock
    private PayrollPeriodRepository payrollPeriodRepository;

    @Mock
    private BankDisbursementOrderRepository disbursementOrderRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private DataScopeService dataScopeService;

    @InjectMocks
    private TimesheetService timesheetService;

    private User operator;
    private Department dept1;
    private Department dept2;

    @BeforeEach
    void setUp() {
        operator = User.builder().id(1L).fullName("HR Lead").role(UserRole.HR_OFFICER.value()).build();
        dept1 = Department.builder().id(101L).departmentName("Phòng Kỹ thuật").build();
        dept2 = Department.builder().id(102L).departmentName("Phòng Kinh doanh").build();
    }

    @Test
    @DisplayName("Khởi tạo kỳ công mới: Tự động tạo TimesheetPeriod OPEN và tạo confirmations PENDING cho tất cả phòng ban")
    void testGetOrCreatePeriod_CreatesNewPeriodWithPendingDepts() {
        when(periodRepository.findByMonthAndYear(10, 2026)).thenReturn(Optional.empty());
        when(periodRepository.save(any(TimesheetPeriod.class))).thenAnswer(inv -> {
            TimesheetPeriod p = inv.getArgument(0);
            p.setId(1L);
            return p;
        });
        when(departmentRepository.findAll()).thenReturn(List.of(dept1, dept2));

        TimesheetPeriod period = timesheetService.getOrCreatePeriod(10L, 10, 2026);

        assertNotNull(period);
        assertEquals(com.attendance.enums.TimesheetPeriodStatus.OPEN, period.getStatus());
        assertEquals(1, period.getCurrentRevision());
        verify(confirmationRepository, times(2)).save(any(TimesheetDeptConfirmation.class));
    }

    @Test
    @DisplayName("Xác nhận phòng ban: Trưởng phòng trực tiếp cập nhật trạng thái CONFIRMED và lưu audit log")
    void testConfirmDepartment_Success() {
        dept1.setManager(operator);
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).month(10).year(2026)
                .status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(dataScopeService.canAccessDepartment(101L, "timesheet:confirm_dept")).thenReturn(true);
        when(periodRepository.findById(1L)).thenReturn(Optional.of(period));
        when(departmentRepository.findById(101L)).thenReturn(Optional.of(dept1));

        TimesheetDeptConfirmation existingConf = TimesheetDeptConfirmation.builder()
                .id(5L).periodId(1L).revisionNumber(1).departmentId(101L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING).build();
        when(confirmationRepository.findByPeriodIdAndRevisionNumberAndDepartmentId(1L, 1, 101L))
                .thenReturn(Optional.of(existingConf));
        when(confirmationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TimesheetDeptConfirmation result = timesheetService.confirmDepartment(10L, 1L, 101L, operator, "Đã kiểm tra đủ công");

        assertEquals(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED, result.getStatus());
        assertEquals(1L, result.getConfirmedBy());
        assertEquals("Đã kiểm tra đủ công", result.getNote());
        verify(auditLogService, times(1)).record(eq("CONFIRM_TIMESHEET_DEPT"), any(), any(), any(User.class), any(), eq("CONFIRMED on dept 101"));
    }

    @Test
    @DisplayName("Xác nhận thay phòng ban: Thiếu lý do -> ném AppException VALIDATION_FAILED")
    void testConfirmDepartment_ProxyWithoutNote_ThrowsValidationFailed() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).month(10).year(2026)
                .status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(dataScopeService.canAccessDepartment(101L, "timesheet:confirm_dept")).thenReturn(true);
        when(periodRepository.findById(1L)).thenReturn(Optional.of(period));
        when(departmentRepository.findById(101L)).thenReturn(Optional.of(dept1)); // khuyết trưởng phòng

        AppException ex = assertThrows(AppException.class,
                () -> timesheetService.confirmDepartment(10L, 1L, 101L, operator, "   "));

        assertEquals(com.attendance.enums.ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("bắt buộc phải nêu rõ lý do"));
        verify(confirmationRepository, never()).save(any());
    }

    @Test
    @DisplayName("Xác nhận thay phòng ban: Có lý do -> tự gắn tiền tố [Xác nhận thay] và ghi audit log")
    void testConfirmDepartment_ProxyWithNote_PrefixesNoteAndRecordsAudit() {
        User otherManager = User.builder().id(99L).fullName("Trưởng phòng A").build();
        dept1.setManager(otherManager);
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).month(10).year(2026)
                .status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(dataScopeService.canAccessDepartment(101L, "timesheet:confirm_dept")).thenReturn(true);
        when(periodRepository.findById(1L)).thenReturn(Optional.of(period));
        when(departmentRepository.findById(101L)).thenReturn(Optional.of(dept1));

        TimesheetDeptConfirmation existingConf = TimesheetDeptConfirmation.builder()
                .id(6L).periodId(1L).revisionNumber(1).departmentId(101L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING).build();
        when(confirmationRepository.findByPeriodIdAndRevisionNumberAndDepartmentId(1L, 1, 101L))
                .thenReturn(Optional.of(existingConf));
        when(confirmationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TimesheetDeptConfirmation result = timesheetService.confirmDepartment(10L, 1L, 101L, operator, "Trưởng phòng đi công tác");

        assertEquals(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED, result.getStatus());
        assertEquals("[Xác nhận thay] Trưởng phòng đi công tác", result.getNote());
        verify(auditLogService, times(1)).record(
                eq("CONFIRM_TIMESHEET_DEPT"),
                eq("TimesheetDeptConfirmation"),
                eq(6L),
                eq(operator),
                eq("PENDING"),
                contains("PROXY CONFIRMED on dept 101: [Xác nhận thay] Trưởng phòng đi công tác"));
    }

    @Test
    @DisplayName("Khóa bảng công toàn công ty: Thất bại khi còn phòng ban chưa xác nhận")
    void testLockCompany_FailsWhenDepartmentNotConfirmed() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).month(10).year(2026)
                .status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(periodRepository.findById(1L)).thenReturn(Optional.of(period));
        when(departmentRepository.findAll()).thenReturn(List.of(dept1, dept2));

        TimesheetDeptConfirmation conf1 = TimesheetDeptConfirmation.builder()
                .departmentId(101L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED).build();
        TimesheetDeptConfirmation conf2 = TimesheetDeptConfirmation.builder()
                .departmentId(102L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING).build(); // Dept 2 chưa duyệt

        when(confirmationRepository.findByPeriodIdAndRevisionNumber(1L, 1))
                .thenReturn(List.of(conf1, conf2));

        AppException ex = assertThrows(AppException.class, () -> timesheetService.lockCompany(10L, 1L, operator));
        assertTrue(ex.getMessage().contains("chưa xác nhận"));
        verify(periodRepository, never()).save(any());
    }

    @Test
    @DisplayName("Khóa bảng công toàn công ty: xác nhận đủ phòng ban và gọi dịch vụ tạo snapshot")
    void testLockCompany_DelegatesSnapshotWhenAllDeptsConfirmed() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).month(10).year(2026).build();
        when(periodRepository.findById(1L)).thenReturn(Optional.of(period));
        when(departmentRepository.findAll()).thenReturn(List.of(dept1, dept2));

        TimesheetDeptConfirmation conf1 = TimesheetDeptConfirmation.builder()
                .departmentId(101L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED).build();
        TimesheetDeptConfirmation conf2 = TimesheetDeptConfirmation.builder()
                .departmentId(102L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED).build();

        when(confirmationRepository.findByPeriodIdAndRevisionNumber(1L, 1))
                .thenReturn(List.of(conf1, conf2));

        TimesheetPeriod locked = timesheetService.lockCompany(10L, 1L, operator);

        assertEquals(com.attendance.enums.TimesheetPeriodStatus.LOCKED, locked.getStatus());
        assertNotNull(locked.getContentHash());
        verify(dailyTimesheetSnapshotService).snapshot(1L, 1,
                java.time.LocalDate.of(2026, 10, 1), java.time.LocalDate.of(2026, 10, 31));
        verify(auditLogService, times(1)).record(eq("LOCK_TIMESHEET_COMPANY"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Mở lại bảng công: Thất bại khi tiền lương kỳ này đã giải ngân thành công")
    void testUnlock_FailsWhenPayrollDisbursed() {
        TimesheetPeriod period = TimesheetPeriod.builder()
                .id(1L).status(com.attendance.enums.TimesheetPeriodStatus.LOCKED).currentRevision(1).month(10).year(2026).build();
        when(periodRepository.findById(1L)).thenReturn(Optional.of(period));

        PayrollPeriod payrollPeriod = PayrollPeriod.builder().id(99L).month(10).year(2026).build();
        when(payrollPeriodRepository.findByMonthAndYear(10, 2026))
                .thenReturn(Optional.of(payrollPeriod));

        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(100L).periodId(99L).status(com.attendance.enums.DisbursementOrderStatus.SUCCESS).build();
        when(disbursementOrderRepository.findByPeriodId(99L))
                .thenReturn(Optional.of(order));

        AppException ex = assertThrows(AppException.class, () -> timesheetService.unlock(10L, 1L, operator));
        assertTrue(ex.getMessage().contains("đã hoặc đang được giải ngân"));
    }

    @Test
    @DisplayName("Mở lại bảng công: Thành công tăng Revision và reset các confirmations sang PENDING")
    void testUnlock_Success_IncrementsRevision() {
        TimesheetPeriod period = TimesheetPeriod.builder()
                .id(1L).status(com.attendance.enums.TimesheetPeriodStatus.LOCKED).currentRevision(1).month(10).year(2026).build();
        when(periodRepository.findById(1L)).thenReturn(Optional.of(period));
        when(payrollPeriodRepository.findByMonthAndYear(10, 2026))
                .thenReturn(Optional.empty());
        when(departmentRepository.findAll()).thenReturn(List.of(dept1, dept2));

        TimesheetPeriod reopened = timesheetService.unlock(10L, 1L, operator);

        assertEquals(com.attendance.enums.TimesheetPeriodStatus.REOPENED, reopened.getStatus());
        assertEquals(2, reopened.getCurrentRevision());
        verify(confirmationRepository, times(2)).save(argThat(c -> c.getRevisionNumber() == 2
                && c.getStatus() == com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING));
        verify(auditLogService, times(1)).record(eq("UNLOCK_TIMESHEET_COMPANY"), any(), any(), any(User.class), any(), any());
    }
}
