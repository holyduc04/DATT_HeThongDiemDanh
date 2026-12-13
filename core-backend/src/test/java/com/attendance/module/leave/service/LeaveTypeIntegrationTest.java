package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.controller.LeaveController;
import com.attendance.module.leave.dto.LeaveRequestDTO;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveType;
import com.attendance.module.leave.repository.AnnualLeavePeriodRepository;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.repository.LeaveTypeRepository;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.FileStorageService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaveTypeIntegrationTest {

    @Mock private AnnualLeavePeriodRepository annualPeriodRepository;
    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private LeaveRequestDayRepository leaveRequestDayRepository;
    @Mock private UserRepository userRepository;
    @Mock private WorkingDayService workingDayService;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private CalendarExceptionRepository calendarExceptionRepository;

    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private AuthenticatedUserService authenticatedUserService;
    @Mock private AuditLogService auditLogService;
    @Mock private FileStorageService fileStorageService;
    @Mock private DataScopeService dataScopeService;
    @Mock private ApprovalDecisionRepository approvalDecisionRepository;
    @Mock private OvertimePolicyService overtimePolicyService;
    @Mock private TimesheetRequestGateService timesheetRequestGateService;
    @Mock private LeaveAttendanceEffectService leaveAttendanceEffectService;
    @Mock private LateRequestIntakeService lateRequestIntakeService;
    @Mock private AttendanceService attendanceService;
    @Mock private EntityManager entityManager;
    @Mock private LeaveTypeRepository leaveTypeRepository;

    private AnnualLeaveService annualLeaveService;
    private LeaveController leaveController;
    private User employee;
    private User managerTier1;
    private User directorTier2;

    @BeforeEach
    void setUp() {
        annualLeaveService = new AnnualLeaveService(
                annualPeriodRepository,
                employmentProfileRepository,
                leaveRequestDayRepository,
                userRepository,
                workingDayService,
                scheduleRepository,
                calendarExceptionRepository
        );
        leaveController = new LeaveController(
                employeeRequestRepository,
                attendanceRepository,
                scheduleRepository,
                shiftRepository,
                messagingTemplate,
                authenticatedUserService,
                auditLogService,
                userRepository,
                fileStorageService,
                dataScopeService,
                approvalDecisionRepository,
                annualLeaveService,
                overtimePolicyService,
                timesheetRequestGateService,
                leaveAttendanceEffectService,
                lateRequestIntakeService,
                attendanceService,
                entityManager
        );
        ReflectionTestUtils.setField(leaveController, "leaveTypeRepository", leaveTypeRepository);

        employee = User.builder().id(10L).fullName("Vũ Ngọc Mai").department("Phòng Nhân sự").build();
        managerTier1 = User.builder().id(20L).fullName("Đặng Hồng Nhung").build();
        directorTier2 = User.builder().id(30L).fullName("Nguyễn Minh Anh").build();

        lenient().when(workingDayService.isWorkingDay(any(LocalDate.class))).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(0);
            return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY;
        });
        lenient().when(scheduleRepository.findByUserIdAndScheduleDateBetween(anyLong(), any(Date.class), any(Date.class)))
                .thenReturn(List.of());
        lenient().when(calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY))
                .thenReturn(List.of());
        lenient().when(employeeRequestRepository.countOverlappingRequests(anyLong(), anyList(), any(Date.class), any(Date.class)))
                .thenReturn(0L);
        lenient().when(employeeRequestRepository.save(any(EmployeeRequest.class))).thenAnswer(inv -> {
            EmployeeRequest req = inv.getArgument(0);
            if (req.getId() == null) {
                req.setId(500L);
            }
            return req;
        });
    }

    @Test
    @DisplayName("1. Bắt buộc đính kèm minh chứng khi requiresAttachment=true")
    void shouldRejectWhenAttachmentRequiredButMissing() {
        LeaveType sickLeave = LeaveType.builder()
                .id(2L).typeCode("SICK_LEAVE").typeName("Nghỉ ốm hưởng BHXH")
                .isPaid(true).salaryRate(new BigDecimal("75.00")).deductAnnualLeave(false)
                .requiresAttachment(true).approvalTiers(1).status(AccountStatus.ACTIVE).build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(leaveTypeRepository.findById(2L)).thenReturn(Optional.of(sickLeave));

        AppException ex = assertThrows(AppException.class, () -> leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-15", "Bị cúm cần nghỉ dưỡng",
                null, null, null, null, null, 2L, false, false));

        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("bắt buộc phải đính kèm"));
        verify(employeeRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("2. Chặn đơn vượt số ngày làm việc tối đa (maxDaysAllowed)")
    void shouldRejectWhenExceedingMaxDaysAllowed() {
        LeaveType weddingLeave = LeaveType.builder()
                .id(3L).typeCode("WEDDING_LEAVE").typeName("Nghỉ cưới hỏi")
                .isPaid(true).salaryRate(new BigDecimal("100.00")).deductAnnualLeave(false)
                .requiresAttachment(false).maxDaysAllowed(3).approvalTiers(1).status(AccountStatus.ACTIVE).build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(leaveTypeRepository.findById(3L)).thenReturn(Optional.of(weddingLeave));

        // 2026-12-14 (T2) -> 2026-12-18 (T6) = 5 ngày làm việc > 3
        AppException ex = assertThrows(AppException.class, () -> leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-18", "Tổ chức lễ cưới",
                null, null, null, null, null, 3L, false, false));

        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("tối đa 3 ngày làm việc"));
        verify(employeeRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("3. Tách ngày PAID_ANNUAL + UNPAID trên cùng 1 đơn khi vượt quỹ phép năm và có acceptUnpaidExcess=true")
    void shouldSplitPaidAnnualAndUnpaidDaysOnSingleRequest() {
        LeaveType annualLeave = LeaveType.builder()
                .id(1L).typeCode("ANNUAL_LEAVE").typeName("Nghỉ phép năm")
                .isPaid(true).salaryRate(new BigDecimal("100.00")).deductAnnualLeave(true)
                .requiresAttachment(false).approvalTiers(1).status(AccountStatus.ACTIVE).build();

        AnnualLeavePeriod period = new AnnualLeavePeriod();
        period.setUserId(10L);
        period.setLeaveYear(2026);
        period.setGrantedDays(2); // chỉ còn 2 ngày phép năm

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(leaveTypeRepository.findById(1L)).thenReturn(Optional.of(annualLeave));
        when(annualPeriodRepository.findByUserIdAndLeaveYear(10L, 2026)).thenReturn(Optional.of(period));
        when(leaveRequestDayRepository.countReservedAnnualDays(eq(10L), eq(2026), any())).thenReturn(0L);

        // 2026-12-14 (T2) -> 2026-12-17 (T5) = 4 ngày làm việc -> 2 PAID_ANNUAL + 2 UNPAID
        var response = leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-17", "Về quê thăm gia đình",
                null, null, null, null, null, 1L, true, false);

        assertEquals(200, response.getStatusCode().value());
        LeaveRequestDTO dto = response.getBody().getData();
        assertNotNull(dto);
        assertEquals(1L, dto.getLeaveTypeId());
        assertEquals("ANNUAL_LEAVE", dto.getLeaveTypeCode());
        assertEquals(2L, dto.getPaidAnnualDays());
        assertEquals(2L, dto.getUnpaidDays());
        assertEquals(4, dto.getDays().size());
    }

    @Test
    @DisplayName("4. PAID_PERSONAL (100% lương, deductAnnualLeave=false) không trừ quỹ phép năm")
    void shouldAllocatePaidPersonalWithoutTouchingAnnualBalance() {
        LeaveType weddingLeave = LeaveType.builder()
                .id(3L).typeCode("WEDDING_LEAVE").typeName("Nghỉ cưới hỏi")
                .isPaid(true).salaryRate(new BigDecimal("100.00")).deductAnnualLeave(false)
                .requiresAttachment(false).maxDaysAllowed(3).approvalTiers(1).status(AccountStatus.ACTIVE).build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(leaveTypeRepository.findById(3L)).thenReturn(Optional.of(weddingLeave));

        var response = leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-16", "Nghỉ cưới bản thân",
                null, null, null, null, null, 3L, false, false);

        assertEquals(200, response.getStatusCode().value());
        LeaveRequestDTO dto = response.getBody().getData();
        assertEquals(3L, dto.getPaidPersonalDays());
        assertEquals(0L, dto.getPaidAnnualDays());
        assertEquals(0L, dto.getUnpaidDays());
        verifyNoInteractions(annualPeriodRepository);
    }

    @Test
    @DisplayName("5. Luồng duyệt 2 cấp (approvalTiers=2): cấp 1 giữ PENDING và nâng currentApprovalTier=2, cấp 2 chốt APPROVED")
    void shouldRequireTwoTierApprovalBeforeFinalApprovedStatus() {
        LeaveType maternityLeave = LeaveType.builder()
                .id(4L).typeCode("MATERNITY_LEAVE").typeName("Nghỉ thai sản")
                .isPaid(true).salaryRate(new BigDecimal("100.00")).deductAnnualLeave(false)
                .requiresAttachment(true).approvalTiers(2).status(AccountStatus.ACTIVE).build();

        EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.LeavePayload.empty()
                .withLeaveTypeSnapshot(maternityLeave, "NGHI_PHEP", "NGHI_PHEP", false, false);
        EmployeeRequest leave = EmployeeRequest.builder()
                .id(777L)
                .user(employee)
                .requestType(EmployeeRequestType.LEAVE)
                .leaveType(maternityLeave)
                .startDate(Date.valueOf("2026-12-14"))
                .endDate(Date.valueOf("2026-12-15"))
                .reason("Nghỉ chế độ thai sản")
                .attachmentPath("/uploads/cert.pdf")
                .payloadJson(EmployeeRequestPayload.toJson(payload))
                .status(ApprovalStatus.PENDING)
                .build();
        annualLeaveService.allocate(leave);

        when(employeeRequestRepository.findByIdAndRequestTypeIn(eq(777L), anyList())).thenReturn(Optional.of(leave));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(dataScopeService.canAccessUser(10L, "leave:approve")).thenReturn(true);
        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(10L), any(Date.class)))
                .thenReturn(List.of());

        // Cấp 1 duyệt: giữ PENDING, currentApprovalTier = 2, chưa áp attendance effect
        when(authenticatedUserService.getCurrentUser()).thenReturn(managerTier1);
        var tier1Res = leaveController.updateStatus(777L, Map.of("status", "APPROVED"));
        assertEquals(200, tier1Res.getStatusCode().value());
        assertEquals(ApprovalStatus.PENDING, leave.getStatus());
        EmployeeRequestPayload.LeavePayload afterTier1 = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        assertEquals(2, afterTier1.effectiveCurrentTier());
        assertEquals(20L, afterTier1.tier1ApprovedBy());
        verifyNoInteractions(leaveAttendanceEffectService);

        ArgumentCaptor<ApprovalDecision> decisionCaptor = ArgumentCaptor.forClass(ApprovalDecision.class);
        verify(approvalDecisionRepository, times(1)).save(decisionCaptor.capture());
        assertEquals("APPROVED_TIER_1", decisionCaptor.getValue().getDecision());

        // Cấp 2 duyệt: chốt APPROVED
        when(authenticatedUserService.getCurrentUser()).thenReturn(directorTier2);
        var tier2Res = leaveController.updateStatus(777L, Map.of("status", "APPROVED"));
        assertEquals(200, tier2Res.getStatusCode().value());
        assertEquals(ApprovalStatus.APPROVED, leave.getStatus());
        verify(approvalDecisionRepository, times(2)).save(decisionCaptor.capture());
        assertEquals("APPROVED", decisionCaptor.getValue().getDecision());
    }

    @Test
    @DisplayName("6. Nghỉ ốm hưởng BHXH (75% lương, requiresAttachment=true kèm file) -> phân bổ SOCIAL_INSURANCE")
    void shouldAllocateSocialInsuranceForSickLeaveWithAttachment() {
        LeaveType sickLeave = LeaveType.builder()
                .id(2L).typeCode("SICK_LEAVE").typeName("Nghỉ ốm hưởng BHXH")
                .isPaid(true).salaryRate(new BigDecimal("75.00")).deductAnnualLeave(false)
                .requiresAttachment(true).approvalTiers(1).status(AccountStatus.ACTIVE).build();
        MultipartFile mockFile = mock(MultipartFile.class);
        when(mockFile.isEmpty()).thenReturn(false);
        when(fileStorageService.uploadFile(mockFile, "leave_doc", 10L)).thenReturn("/uploads/sick_cert.pdf");

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(leaveTypeRepository.findById(2L)).thenReturn(Optional.of(sickLeave));

        var response = leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-15", "Nghỉ ốm có giấy bệnh viện",
                null, null, null, mockFile, null, 2L, false, false);

        assertEquals(200, response.getStatusCode().value());
        LeaveRequestDTO dto = response.getBody().getData();
        assertEquals(2L, dto.getSocialInsuranceDays());
        assertEquals(new BigDecimal("75.00"), dto.getSalaryRate());
        assertEquals(Boolean.TRUE, dto.getRequiresAttachment());
    }

    @Test
    @DisplayName("7. LeaveTypeService.getActiveLeaveTypes() truy vấn bằng enum AccountStatus.ACTIVE (không truyền String)")
    void shouldQueryActiveLeaveTypesUsingAccountStatusEnum() {
        LeaveType annualLeave = LeaveType.builder()
                .id(1L).typeCode("ANNUAL_LEAVE").typeName("Nghỉ phép năm")
                .isPaid(true).salaryRate(new BigDecimal("100.00")).deductAnnualLeave(true)
                .requiresAttachment(false).approvalTiers(1).status(AccountStatus.ACTIVE).build();
        when(leaveTypeRepository.findByStatus(AccountStatus.ACTIVE)).thenReturn(List.of(annualLeave));

        LeaveTypeService service = new LeaveTypeService(leaveTypeRepository);
        var active = service.getActiveLeaveTypes();

        assertEquals(1, active.size());
        assertEquals("ANNUAL_LEAVE", active.get(0).getTypeCode());
        assertEquals("ACTIVE", active.get(0).getStatus());
        verify(leaveTypeRepository, times(1)).findByStatus(AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("8. Nộp đơn KHÔNG có leaveTypeId: tự đặt payPolicy=NGHI_PHEP và tách PAID_ANNUAL + UNPAID khi vượt quỹ có xác nhận")
    void shouldDefaultToNghiPhepAndSplitDaysWhenSubmittedWithoutLeaveTypeId() {
        AnnualLeavePeriod period = new AnnualLeavePeriod();
        period.setUserId(10L);
        period.setLeaveYear(2026);
        period.setGrantedDays(2);

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(annualPeriodRepository.findByUserIdAndLeaveYear(10L, 2026)).thenReturn(Optional.of(period));
        when(leaveRequestDayRepository.countReservedAnnualDays(eq(10L), eq(2026), any())).thenReturn(0L);

        // 4 ngày làm việc (14-17/12/2026), quỹ 2 ngày, acceptUnpaidExcess=true -> 2 PAID_ANNUAL + 2 UNPAID
        var response = leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-17", "Nghỉ giải quyết việc gia đình",
                null, null, null, null, null, null, true, false);

        assertEquals(200, response.getStatusCode().value());
        LeaveRequestDTO dto = response.getBody().getData();
        assertNotNull(dto);
        assertEquals("NGHI_PHEP", dto.getPayPolicy());
        assertNull(dto.getLeaveTypeId());
        assertEquals(2L, dto.getPaidAnnualDays());
        assertEquals(2L, dto.getUnpaidDays());
        assertEquals(4, dto.getDays().size());
        assertEquals(1, dto.getApprovalTiers());
    }

    @Test
    @DisplayName("9. Nộp đơn KHÔNG có leaveTypeId vượt quỹ nhưng chưa xác nhận không lương -> ném INSUFFICIENT_LEAVE_BALANCE")
    void shouldBlockExcessLeaveWithoutUnpaidConsentWhenNoLeaveTypeId() {
        AnnualLeavePeriod period = new AnnualLeavePeriod();
        period.setUserId(10L);
        period.setLeaveYear(2026);
        period.setGrantedDays(1);

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(annualPeriodRepository.findByUserIdAndLeaveYear(10L, 2026)).thenReturn(Optional.of(period));
        when(leaveRequestDayRepository.countReservedAnnualDays(eq(10L), eq(2026), any())).thenReturn(0L);

        AppException ex = assertThrows(AppException.class, () -> leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-16", "Nghỉ 3 ngày khi chỉ còn 1 ngày phép",
                null, null, null, null, null, null, false, false));

        assertEquals(ErrorCode.INSUFFICIENT_LEAVE_BALANCE, ex.getErrorCode());
        verify(employeeRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("10. Nhân viên chưa có chứng nhận/quỹ phép năm (period=null) -> coi quỹ=0, cho phép nộp toàn bộ UNPAID khi đã xác nhận")
    void shouldTreatUncertifiedEmployeeAsZeroBalanceAndAllowUnpaidWithConsent() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findById(10L)).thenReturn(Optional.of(employee));
        when(userRepository.findByIdForLeaveUpdate(10L)).thenReturn(Optional.of(employee));
        when(annualPeriodRepository.findByUserIdAndLeaveYear(10L, 2026)).thenReturn(Optional.empty());
        when(leaveRequestDayRepository.countReservedAnnualDays(eq(10L), eq(2026), any())).thenReturn(0L);

        // Chưa xác nhận -> chặn INSUFFICIENT_LEAVE_BALANCE
        AppException blocked = assertThrows(AppException.class, () -> leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-15", "Nghỉ việc riêng",
                null, null, null, null, null, null, false, false));
        assertEquals(ErrorCode.INSUFFICIENT_LEAVE_BALANCE, blocked.getErrorCode());

        // Đã xác nhận -> nộp thành công, toàn bộ 2 ngày UNPAID
        var response = leaveController.submitLeaveRequest(
                null, "LEAVE", "2026-12-14", "2026-12-15", "Nghỉ việc riêng",
                null, null, null, null, null, null, true, false);
        assertEquals(200, response.getStatusCode().value());
        LeaveRequestDTO dto = response.getBody().getData();
        assertEquals("NGHI_PHEP", dto.getPayPolicy());
        assertEquals(0L, dto.getPaidAnnualDays());
        assertEquals(2L, dto.getUnpaidDays());
    }
}
