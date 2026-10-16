package com.attendance.service;

import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.model.*;
import com.attendance.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
    private TimesheetRevisionRepository revisionRepository;

    @Mock
    private TimesheetDeptConfirmationRepository confirmationRepository;

    @Mock
    private TimesheetLineRepository lineRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AttendanceRepository attendanceRepository;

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
        operator = User.builder().id(1L).tenantId(10L).fullName("HR Lead").role(UserRole.HR_OFFICER.value()).build();
        dept1 = Department.builder().id(101L).tenantId(10L).departmentName("Phòng Kỹ thuật").build();
        dept2 = Department.builder().id(102L).tenantId(10L).departmentName("Phòng Kinh doanh").build();
    }

    @Test
    @DisplayName("Khởi tạo kỳ công mới: Tự động tạo TimesheetPeriod OPEN và tạo confirmations PENDING cho tất cả phòng ban")
    void testGetOrCreatePeriod_CreatesNewPeriodWithPendingDepts() {
        when(periodRepository.findByTenantIdAndMonthAndYear(10L, 10, 2026)).thenReturn(Optional.empty());
        when(periodRepository.save(any(TimesheetPeriod.class))).thenAnswer(inv -> {
            TimesheetPeriod p = inv.getArgument(0);
            p.setId(1L);
            return p;
        });
        when(departmentRepository.findByTenantId(10L)).thenReturn(List.of(dept1, dept2));

        TimesheetPeriod period = timesheetService.getOrCreatePeriod(10L, 10, 2026);

        assertNotNull(period);
        assertEquals(com.attendance.enums.TimesheetPeriodStatus.OPEN, period.getStatus());
        assertEquals(1, period.getCurrentRevision());
        verify(revisionRepository, times(1)).save(any(TimesheetRevision.class));
        verify(confirmationRepository, times(2)).save(any(TimesheetDeptConfirmation.class));
    }

    @Test
    @DisplayName("Xác nhận phòng ban: Cập nhật trạng thái CONFIRMED và lưu audit log")
    void testConfirmDepartment_Success() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).tenantId(10L).status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(periodRepository.findByTenantIdAndId(10L, 1L)).thenReturn(Optional.of(period));

        TimesheetDeptConfirmation existingConf = TimesheetDeptConfirmation.builder()
                .id(5L).tenantId(10L).periodId(1L).revisionNumber(1).departmentId(101L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING).build();
        when(confirmationRepository.findByTenantIdAndPeriodIdAndRevisionNumberAndDepartmentId(10L, 1L, 1, 101L))
                .thenReturn(Optional.of(existingConf));
        when(confirmationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TimesheetDeptConfirmation result = timesheetService.confirmDepartment(10L, 1L, 101L, operator, "Đã kiểm tra đủ công");

        assertEquals(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED, result.getStatus());
        assertEquals(1L, result.getConfirmedBy());
        assertEquals("Đã kiểm tra đủ công", result.getNote());
        verify(auditLogService, times(1)).record(eq("CONFIRM_TIMESHEET_DEPT"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Khóa bảng công toàn công ty: Thất bại khi còn phòng ban chưa xác nhận")
    void testLockCompany_FailsWhenDepartmentNotConfirmed() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).tenantId(10L).status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(periodRepository.findByTenantIdAndId(10L, 1L)).thenReturn(Optional.of(period));
        when(departmentRepository.findByTenantId(10L)).thenReturn(List.of(dept1, dept2));

        TimesheetDeptConfirmation conf1 = TimesheetDeptConfirmation.builder()
                .departmentId(101L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED).build();
        TimesheetDeptConfirmation conf2 = TimesheetDeptConfirmation.builder()
                .departmentId(102L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING).build(); // Dept 2 chưa duyệt

        when(confirmationRepository.findByTenantIdAndPeriodIdAndRevisionNumber(10L, 1L, 1))
                .thenReturn(List.of(conf1, conf2));

        AppException ex = assertThrows(AppException.class, () -> timesheetService.lockCompany(10L, 1L, operator));
        assertTrue(ex.getMessage().contains("chưa xác nhận"));
        verify(periodRepository, never()).save(any());
    }

    @Test
    @DisplayName("Khóa bảng công toàn công ty: Thành công khi 100% phòng ban đã CONFIRMED và sinh TimesheetLines")
    void testLockCompany_Success_WhenAllDeptsConfirmed() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(1L).tenantId(10L).status(com.attendance.enums.TimesheetPeriodStatus.OPEN).currentRevision(1).month(10).year(2026).build();
        when(periodRepository.findByTenantIdAndId(10L, 1L)).thenReturn(Optional.of(period));
        when(departmentRepository.findByTenantId(10L)).thenReturn(List.of(dept1, dept2));

        TimesheetDeptConfirmation conf1 = TimesheetDeptConfirmation.builder()
                .departmentId(101L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED).build();
        TimesheetDeptConfirmation conf2 = TimesheetDeptConfirmation.builder()
                .departmentId(102L).status(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED).build();

        when(confirmationRepository.findByTenantIdAndPeriodIdAndRevisionNumber(10L, 1L, 1))
                .thenReturn(List.of(conf1, conf2));

        TimesheetRevision rev = TimesheetRevision.builder().id(10L).tenantId(10L).periodId(1L).revisionNumber(1).status(com.attendance.enums.TimesheetRevisionStatus.DRAFT).build();
        when(revisionRepository.findByTenantIdAndPeriodIdAndRevisionNumber(10L, 1L, 1))
                .thenReturn(Optional.of(rev));

        User emp = User.builder().id(50L).tenantId(10L).fullName("Staff").build();
        when(userRepository.findByTenantId(10L)).thenReturn(List.of(emp));

        TimesheetPeriod locked = timesheetService.lockCompany(10L, 1L, operator);

        assertEquals(com.attendance.enums.TimesheetPeriodStatus.LOCKED, locked.getStatus());
        assertEquals(com.attendance.enums.TimesheetRevisionStatus.LOCKED, rev.getStatus());
        assertNotNull(rev.getContentHash());
        verify(lineRepository, times(1)).save(any(TimesheetLine.class));
        verify(auditLogService, times(1)).record(eq("LOCK_TIMESHEET_COMPANY"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Mở lại bảng công: Thất bại khi tiền lương kỳ này đã giải ngân thành công")
    void testUnlock_FailsWhenPayrollDisbursed() {
        TimesheetPeriod period = TimesheetPeriod.builder()
                .id(1L).tenantId(10L).status(com.attendance.enums.TimesheetPeriodStatus.LOCKED).currentRevision(1).month(10).year(2026).build();
        when(periodRepository.findByTenantIdAndId(10L, 1L)).thenReturn(Optional.of(period));

        PayrollPeriod payrollPeriod = PayrollPeriod.builder().id(99L).tenantId(10L).month(10).year(2026).build();
        when(payrollPeriodRepository.findByTenantIdAndMonthAndYear(10L, 10, 2026))
                .thenReturn(Optional.of(payrollPeriod));

        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(100L).tenantId(10L).periodId(99L).status(com.attendance.enums.DisbursementOrderStatus.SUCCESS).build();
        when(disbursementOrderRepository.findByTenantIdAndPeriodId(10L, 99L))
                .thenReturn(Optional.of(order));

        AppException ex = assertThrows(AppException.class, () -> timesheetService.unlock(10L, 1L, operator));
        assertTrue(ex.getMessage().contains("đã hoặc đang được giải ngân"));
    }

    @Test
    @DisplayName("Mở lại bảng công: Thành công tăng Revision và reset các confirmations sang PENDING")
    void testUnlock_Success_IncrementsRevision() {
        TimesheetPeriod period = TimesheetPeriod.builder()
                .id(1L).tenantId(10L).status(com.attendance.enums.TimesheetPeriodStatus.LOCKED).currentRevision(1).month(10).year(2026).build();
        when(periodRepository.findByTenantIdAndId(10L, 1L)).thenReturn(Optional.of(period));
        when(payrollPeriodRepository.findByTenantIdAndMonthAndYear(10L, 10, 2026))
                .thenReturn(Optional.empty());
        when(departmentRepository.findByTenantId(10L)).thenReturn(List.of(dept1, dept2));

        TimesheetPeriod reopened = timesheetService.unlock(10L, 1L, operator);

        assertEquals(com.attendance.enums.TimesheetPeriodStatus.REOPENED, reopened.getStatus());
        assertEquals(2, reopened.getCurrentRevision());
        verify(revisionRepository, times(1)).save(argThat(r -> r.getRevisionNumber() == 2
                && r.getStatus() == com.attendance.enums.TimesheetRevisionStatus.DRAFT));
        verify(confirmationRepository, times(2)).save(argThat(c -> c.getRevisionNumber() == 2
                && c.getStatus() == com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING));
        verify(auditLogService, times(1)).record(eq("UNLOCK_TIMESHEET_COMPANY"), any(), any(), any(User.class), any(), any());
    }
}
