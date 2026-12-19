package com.attendance.module.leave.controller;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.exception.AppException;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.engine.meta.ChatbotCapable;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.dto.LeaveRequestDTO;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveType;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.repository.LeaveTypeRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.leave.service.LeaveAttendanceEffectService;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.schedule.dto.ShiftCatalogItem;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.FileStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/leaves")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class LeaveController {

    private static final List<EmployeeRequestType> LEAVE_AND_OT =
            List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME);

    private final EmployeeRequestRepository employeeRequestRepository;
    private final AttendanceRepository attendanceRepository;
    private final UserShiftScheduleRepository scheduleRepository;
    private final ShiftRepository shiftRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuthenticatedUserService authenticatedUserService;
    private final AuditLogService auditLogService;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;
    private final DataScopeService dataScopeService;
    private final ApprovalDecisionRepository approvalDecisionRepository;
    private final AnnualLeaveService annualLeaveService;
    private final OvertimePolicyService overtimePolicyService;
    private final TimesheetRequestGateService timesheetRequestGateService;
    private final LeaveAttendanceEffectService leaveAttendanceEffectService;
    private final LateRequestIntakeService lateRequestIntakeService;
    private final AttendanceService attendanceService;
    private final EntityManager entityManager;

    @Autowired(required = false)
    private LeaveTypeRepository leaveTypeRepository;

    public ResponseEntity<ApiResponse<LeaveRequestDTO>> submitLeaveRequest(
            Long userId,
            String requestKind,
            String startDate,
            String endDate,
            String reason,
            Long otShiftId,
            LocalDateTime otStartAt,
            LocalDateTime otEndAt,
            MultipartFile file,
            Long lateIntakeId) {
        return submitLeaveRequest(userId, requestKind, startDate, endDate, reason,
                otShiftId, otStartAt, otEndAt, file, lateIntakeId, null, null, null);
    }

    @Operation(summary = "Gửi đơn xin nghỉ hoặc đăng ký tăng ca",
            description = "Đơn tăng ca dùng requestKind=OVERTIME, reason là lý do tự nhập. "
                    + "startDate là ngày thực hiện làm thêm; endDate là ngày lịch của otEndAt. "
                    + "otShiftId là ca làm thêm trong danh mục không trùng và không chồng giờ với ca chính đã phân. "
                    + "Nếu bỏ trống otStartAt/otEndAt, hệ thống tự lấy trọn khung giờ của otShiftId "
                    + "(có thể qua nửa đêm và kết thúc chậm nhất ngày kế tiếp, tối đa 12 giờ).")
    @ChatbotCapable(
            operationId = "create_leave_or_overtime_request",
            title = "Đơn xin nghỉ phép / Làm thêm giờ (OT)",
            description = "Gửi đơn xin nghỉ phép (requestKind=LEAVE) hoặc đăng ký làm thêm giờ (requestKind=OVERTIME). Yêu cầu bắt buộc startDate (YYYY-MM-DD) và reason thật từ nhân viên; với nghỉ phép vượt quỹ truyền acceptUnpaidExcess=true sau khi nhân viên đồng ý.",
            multipart = true
    )
    @PostMapping(value = "/submit", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> submitLeaveRequest(
            @RequestParam(value = "userId", required = false) Long userId,
            @Parameter(description = "LEAVE hoặc OVERTIME; mặc định LEAVE")
            @RequestParam(value = "requestKind", required = false) String requestKind,
            @Parameter(description = "Ngày bắt đầu nghỉ; với OT là ngày thực hiện làm thêm (YYYY-MM-DD)")
            @RequestParam("startDate") String startDate,
            @Parameter(description = "Ngày kết thúc nghỉ; với OT mặc định theo ngày kết thúc của ca làm thêm (YYYY-MM-DD)")
            @RequestParam(value = "endDate", required = false) String endDate,
            @RequestParam("reason") String reason,
            @RequestParam(value = "otShiftId", required = false) Long otShiftId,
            @Parameter(description = "Bắt đầu OT theo thời gian thực, chính xác đến phút (tùy chọn; mặc định giờ bắt đầu ca)")
            @RequestParam(value = "otStartAt", required = false) LocalDateTime otStartAt,
            @Parameter(description = "Kết thúc OT theo thời gian thực, có thể ở ngày kế tiếp (tùy chọn; mặc định giờ kết thúc ca)")
            @RequestParam(value = "otEndAt", required = false) LocalDateTime otEndAt,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "lateIntakeId", required = false) Long lateIntakeId,
            @RequestParam(value = "leaveTypeId", required = false) Long leaveTypeId,
            @RequestParam(value = "acceptUnpaidExcess", required = false) Boolean acceptUnpaidExcess,
            @RequestParam(value = "acceptUnpaidLeave", required = false) Boolean acceptUnpaidLeave) {

        Long currentUserId = authenticatedUserService.getCurrentUser().getId();
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        String kind = requestKind == null || requestKind.isBlank() ? "LEAVE" : requestKind;
        if (!Set.of("LEAVE", "OVERTIME").contains(kind)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại đơn không hợp lệ");
        }
        boolean overtime = "OVERTIME".equals(kind);
        // Lý do do nhân viên nhập là văn bản tự do. HR phân loại chế độ trước khi duyệt.

        Date sqlStartDate;
        Date sqlEndDate;
        try {
            sqlStartDate = Date.valueOf(startDate);
            sqlEndDate = (endDate == null || endDate.isBlank()) ? sqlStartDate : Date.valueOf(endDate);
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng ngày không hợp lệ (YYYY-MM-DD)!");
        }

        LocalDateTime effectiveOtStartAt = otStartAt;
        LocalDateTime effectiveOtEndAt = otEndAt;
        if (overtime && otShiftId != null && (effectiveOtStartAt == null || effectiveOtEndAt == null)) {
            Shift resolvedShift = shiftRepository.findById(otShiftId).orElse(null);
            if (resolvedShift != null && resolvedShift.getStartTime() != null && resolvedShift.getEndTime() != null) {
                ShiftWindow defaultWindow = toShiftWindow(sqlStartDate.toLocalDate(), resolvedShift);
                if (effectiveOtStartAt == null) {
                    effectiveOtStartAt = defaultWindow.start();
                }
                if (effectiveOtEndAt == null) {
                    effectiveOtEndAt = defaultWindow.end();
                }
                if (endDate == null || endDate.isBlank()) {
                    sqlEndDate = Date.valueOf(effectiveOtEndAt.toLocalDate());
                }
            }
        }

        if (sqlStartDate.after(sqlEndDate)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày bắt đầu không thể lớn hơn ngày kết thúc!");
        }
        if (reason == null || reason.isBlank() || reason.length() > 500
                || sqlEndDate.toLocalDate().isAfter(sqlStartDate.toLocalDate().plusYears(1))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lý do hoặc khoảng ngày nghỉ không hợp lệ");
        }
        LateRequestIntakeService.Intake lateIntake = null;
        if (lateIntakeId == null) {
            timesheetRequestGateService.assertOpenForRequest(
                    sqlStartDate.toLocalDate(), sqlEndDate.toLocalDate(), user.getDepartmentId());
        } else {
            lateIntake = lateRequestIntakeService.assertSubmit(lateIntakeId, user.getId(), "LEAVE", kind,
                    sqlStartDate.toLocalDate(), sqlEndDate.toLocalDate(), null,
                    otShiftId, effectiveOtStartAt, effectiveOtEndAt, reason);
        }
        user = userRepository.findByIdForLeaveUpdate(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        if (overtime) {
            validateOvertime(user.getId(), sqlStartDate, sqlEndDate, otShiftId, effectiveOtStartAt, effectiveOtEndAt);
            List<EmployeeRequest> candidateOts = employeeRequestRepository
                    .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                            EmployeeRequestType.OVERTIME,
                            user.getId(),
                            List.of(ApprovalStatus.PENDING, ApprovalStatus.APPROVED),
                            Date.valueOf(effectiveOtEndAt.toLocalDate()),
                            Date.valueOf(effectiveOtStartAt.toLocalDate().minusDays(1)));
            final LocalDateTime submittedStart = effectiveOtStartAt;
            final LocalDateTime submittedEnd = effectiveOtEndAt;
            boolean overlapsOt = candidateOts.stream().anyMatch(existing -> {
                EmployeeRequestPayload.LeavePayload p = EmployeeRequestPayload.parseLeave(existing.getPayloadJson());
                LocalDateTime exStart = p.otStartLocalDateTime();
                LocalDateTime exEnd = p.otEndLocalDateTime();
                return exStart != null && exEnd != null && exStart.isBefore(submittedEnd) && exEnd.isAfter(submittedStart);
            });
            if (overlapsOt) {
                throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING);
            }
        }
        long overlappingCount = overtime
                ? employeeRequestRepository.countOverlappingRequests(
                        user.getId(), List.of(EmployeeRequestType.LEAVE), sqlStartDate, sqlEndDate)
                : employeeRequestRepository.countOverlappingRequests(
                        user.getId(), LEAVE_AND_OT, sqlStartDate, sqlEndDate);
        if (overlappingCount > 0) {
            throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING);
        }

        LeaveType resolvedLeaveType = null;
        if (!overtime && leaveTypeId != null) {
            if (leaveTypeRepository == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Danh mục loại nghỉ phép chưa sẵn sàng");
            }
            resolvedLeaveType = leaveTypeRepository.findById(leaveTypeId)
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Loại nghỉ phép không tồn tại"));
            if (resolvedLeaveType.getStatus() != AccountStatus.ACTIVE) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại nghỉ phép hiện không còn hoạt động");
            }
            if (Boolean.TRUE.equals(resolvedLeaveType.getRequiresAttachment())
                    && (file == null || file.isEmpty())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Loại nghỉ phép này bắt buộc phải đính kèm tài liệu/minh chứng");
            }
        }

        String attachmentUrl = null;
        if (file != null && !file.isEmpty()) {
            attachmentUrl = fileStorageService.uploadFile(file, "leave_doc", user.getId());
        }

        EmployeeRequestPayload.LeavePayload leavePayload;
        if (resolvedLeaveType != null) {
            String mappedPolicy = mapLeavePayPolicy(resolvedLeaveType);
            boolean effectiveAcceptUnpaidExcess = Boolean.TRUE.equals(acceptUnpaidExcess);
            boolean effectiveAcceptUnpaidLeave = Boolean.TRUE.equals(acceptUnpaidLeave)
                    || (!Boolean.TRUE.equals(resolvedLeaveType.getIsPaid()) && acceptUnpaidLeave == null);
            leavePayload = EmployeeRequestPayload.LeavePayload.empty().withLeaveTypeSnapshot(
                    resolvedLeaveType, mappedPolicy, mappedPolicy,
                    effectiveAcceptUnpaidExcess, effectiveAcceptUnpaidLeave);
        } else if (overtime) {
            leavePayload = new EmployeeRequestPayload.LeavePayload(
                    "OT",
                    null,
                    false,
                    false,
                    false,
                    null,
                    otShiftId,
                    EmployeeRequestPayload.formatLocalDateTime(effectiveOtStartAt),
                    EmployeeRequestPayload.formatLocalDateTime(effectiveOtEndAt),
                    List.of()
            );
        } else {
            // Đơn xin nghỉ chuẩn (1 loại duy nhất): mặc định NGHI_PHEP, tự trừ phép năm rồi phần vượt thành không lương
            leavePayload = new EmployeeRequestPayload.LeavePayload(
                    LeavePayPolicy.NGHI_PHEP.value(),
                    LeavePayPolicy.NGHI_PHEP.value(),
                    Boolean.TRUE.equals(acceptUnpaidExcess),
                    Boolean.TRUE.equals(acceptUnpaidLeave),
                    false,
                    null,
                    null,
                    null,
                    null,
                    List.of()
            );
        }

        EmployeeRequest request = EmployeeRequest.builder()
                .user(user)
                .requestType(overtime ? EmployeeRequestType.OVERTIME : EmployeeRequestType.LEAVE)
                .leaveType(resolvedLeaveType)
                .startDate(sqlStartDate)
                .endDate(sqlEndDate)
                .reason(reason.trim())
                .attachmentPath(attachmentUrl)
                .isPostPayroll(lateIntake != null)
                .payloadJson(EmployeeRequestPayload.toJson(leavePayload))
                .status(ApprovalStatus.PENDING)
                .build();

        if (!overtime) {
            annualLeaveService.allocate(request);
            if (resolvedLeaveType != null
                    && resolvedLeaveType.getMaxDaysAllowed() != null
                    && request.getDays().size() > resolvedLeaveType.getMaxDaysAllowed()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Loại nghỉ phép này chỉ cho phép tối đa " + resolvedLeaveType.getMaxDaysAllowed() + " ngày làm việc");
            }
        }

        EmployeeRequest saved = employeeRequestRepository.save(request);
        if (lateIntake != null) {
            employeeRequestRepository.flush();
            lateRequestIntakeService.consume(lateIntake, saved.getId(), user);
        }

        String requestLabel = overtime ? "làm thêm giờ" : "xin nghỉ";
        String thongBao = "Có đơn " + requestLabel + " mới từ: " + user.getFullName();
        messagingTemplate.convertAndSend("/topic/leaves", java.util.Map.of(
                "type", overtime ? "OVERTIME_REQUEST" : "LEAVE_REQUEST",
                "title", overtime ? "Đơn làm thêm giờ mới" : "Đơn xin nghỉ mới",
                "message", thongBao
        ));

        return ResponseEntity.ok(ApiResponse.success("Gửi đơn thành công!", LeaveRequestDTO.fromEntity(saved)));
    }

    @GetMapping("/my-requests")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<LeaveRequestDTO>>> getMyRequests() {
        User user = authenticatedUserService.getCurrentUser();
        List<LeaveRequestDTO> list = employeeRequestRepository
                .findByRequestTypeInAndUserIdOrderByCreatedAtDesc(LEAVE_AND_OT, user.getId())
                .stream().map(LeaveRequestDTO::fromEntity).collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    @GetMapping("/my-balance")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<AnnualLeaveService.Balance>> myBalance(
            @RequestParam(required = false) Integer year) {
        int leaveYear = year == null ? LocalDate.now().getYear() : year;
        Long userId = authenticatedUserService.getCurrentUser().getId();
        return ResponseEntity.ok(ApiResponse.success(annualLeaveService.balance(userId, leaveYear)));
    }

    public record LeavePreview(
            long requestedWorkingDays,
            long paidAnnualDays,
            long unpaidDays,
            List<LeaveRequestDTO.Day> days,
            long paidPersonalDays,
            long socialInsuranceDays,
            Integer maxDaysAllowed,
            boolean exceedsMaxDays,
            Long leaveTypeId,
            String leaveTypeCode,
            String leaveTypeName
    ) {
        public LeavePreview(long requestedWorkingDays, long paidAnnualDays, long unpaidDays,
                            List<LeaveRequestDTO.Day> days) {
            this(requestedWorkingDays, paidAnnualDays, unpaidDays, days, 0, 0, null, false, null, null, null);
        }
    }

    public ResponseEntity<ApiResponse<LeavePreview>> previewAnnualLeave(LocalDate startDate, LocalDate endDate) {
        return previewAnnualLeave(startDate, endDate, null);
    }

    @GetMapping("/preview")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<LeavePreview>> previewAnnualLeave(
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate,
            @RequestParam(value = "leaveTypeId", required = false) Long leaveTypeId) {
        if (startDate.isAfter(endDate) || endDate.isAfter(startDate.plusYears(1))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khoảng ngày nghỉ không hợp lệ");
        }
        User user = authenticatedUserService.getCurrentUser();
        LeaveType lt = null;
        EmployeeRequestPayload.LeavePayload previewPayload;
        if (leaveTypeId != null && leaveTypeRepository != null) {
            lt = leaveTypeRepository.findById(leaveTypeId)
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Loại nghỉ phép không tồn tại"));
            if (lt.getStatus() != AccountStatus.ACTIVE) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại nghỉ phép hiện không còn hoạt động");
            }
            String mappedPolicy = mapLeavePayPolicy(lt);
            previewPayload = EmployeeRequestPayload.LeavePayload.empty()
                    .withLeaveTypeSnapshot(lt, mappedPolicy, mappedPolicy, true, true);
        } else {
            previewPayload = new EmployeeRequestPayload.LeavePayload(
                    LeavePayPolicy.NGHI_PHEP.value(), LeavePayPolicy.NGHI_PHEP.value(),
                    true, false, false, null, null, null, null, List.of());
        }
        EmployeeRequest preview = EmployeeRequest.builder()
                .user(user)
                .requestType(EmployeeRequestType.LEAVE)
                .leaveType(lt)
                .startDate(Date.valueOf(startDate))
                .endDate(Date.valueOf(endDate))
                .payloadJson(EmployeeRequestPayload.toJson(previewPayload))
                .build();
        annualLeaveService.allocate(preview);
        long paidAnnual = preview.getDays().stream().filter(day -> "PAID_ANNUAL".equals(day.getPayType())).count();
        long unpaid = preview.getDays().stream().filter(day -> "UNPAID".equals(day.getPayType())).count();
        long paidPersonal = preview.getDays().stream().filter(day -> "PAID_PERSONAL".equals(day.getPayType())).count();
        long socialInsurance = preview.getDays().stream().filter(day -> "SOCIAL_INSURANCE".equals(day.getPayType())).count();
        Integer maxDaysAllowed = lt != null ? lt.getMaxDaysAllowed() : null;
        boolean exceedsMaxDays = maxDaysAllowed != null && preview.getDays().size() > maxDaysAllowed;
        return ResponseEntity.ok(ApiResponse.success(new LeavePreview(
                preview.getDays().size(),
                paidAnnual,
                unpaid,
                preview.getDays().stream().map(LeaveRequestDTO.Day::fromEntity).toList(),
                paidPersonal,
                socialInsurance,
                maxDaysAllowed,
                exceedsMaxDays,
                lt != null ? lt.getId() : null,
                lt != null ? lt.getTypeCode() : null,
                lt != null ? lt.getTypeName() : null
        )));
    }

    public record PeriodPolicyRequest(int grantedDays, int carryoverDays, int adjustmentDays,
                                      String sourceNote) { }

    public record EntitlementProfileRequest(LocalDate serviceStartDate, String category, String basis) { }
    public record AnnualEntitlementRequest(int qualifyingMonths, Integer verifiedLegacyRemainingDays,
                                           String basis) { }
    public record ManageAnnualLeaveRequest(LocalDate serviceStartDate, String category, int qualifyingMonths,
                                           Integer grantedDays, int carryoverDays, int adjustmentDays,
                                           Integer verifiedLegacyRemainingDays, String basis) { }

    @GetMapping("/annual-entitlement/overview")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<AnnualLeaveService.EmployeeAnnualLeaveOverview>>> getAnnualEntitlementOverview(
            @RequestParam(required = false) Integer year) {
        int targetYear = year != null ? year : LocalDate.now().getYear();
        if (targetYear < 2000 || targetYear > 2100) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Năm phép không hợp lệ");
        }
        Set<Long> allowedUserIds = userRepository.findAll().stream()
                .map(User::getId)
                .filter(id -> dataScopeService.canAccessUser(id, "leave:policy_manage"))
                .collect(java.util.stream.Collectors.toSet());
        return ResponseEntity.ok(ApiResponse.success(annualLeaveService.listOverview(targetYear, allowedUserIds)));
    }

    @PostMapping("/annual-entitlement/initialize-year")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<Map<String, Object>>> initializeAnnualEntitlementYear(
            @RequestParam(required = false) Integer year) {
        int targetYear = year != null ? year : LocalDate.now().getYear();
        if (targetYear < 2000 || targetYear > LocalDate.now().getYear()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ khởi tạo kỳ phép đến năm hiện tại");
        }
        User actor = authenticatedUserService.getCurrentUser();
        Set<Long> allowedUserIds = userRepository.findAll().stream()
                .map(User::getId)
                .filter(id -> dataScopeService.canAccessUser(id, "leave:policy_manage"))
                .collect(java.util.stream.Collectors.toSet());
        int initializedCount = annualLeaveService.initializeMissingForYear(targetYear, allowedUserIds, actor.getId());
        auditLogService.record("INITIALIZE_ANNUAL_LEAVE_YEAR", "AnnualLeavePeriod", (long) targetYear,
                actor, null, "initializedCount=" + initializedCount);
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "year", targetYear,
                "initializedCount", initializedCount
        )));
    }

    @PutMapping("/annual-entitlement/{userId}/{year}/manage")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<AnnualLeaveService.EmployeeAnnualLeaveOverview>> manageEmployeeAnnualLeave(
            @PathVariable Long userId, @PathVariable int year, @RequestBody ManageAnnualLeaveRequest request) {
        if (!dataScopeService.canAccessUser(userId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền quản lý quỹ phép năm của nhân viên này");
        }
        User actor = authenticatedUserService.getCurrentUser();
        userRepository.findByIdForLeaveUpdate(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        int beforeAvailable = (int) Math.max(0, annualLeaveService.balance(userId, year).availableDays());
        var updated = annualLeaveService.upsertEmployeeAnnualLeave(
                userId,
                year,
                request.serviceStartDate(),
                request.category(),
                request.qualifyingMonths(),
                request.grantedDays(),
                request.carryoverDays(),
                request.adjustmentDays(),
                request.verifiedLegacyRemainingDays(),
                request.basis(),
                actor.getId()
        );
        auditLogService.record("MANAGE_ANNUAL_LEAVE_ENTITLEMENT", "AnnualLeavePeriod", userId,
                actor, Integer.toString(beforeAvailable), updated.toString());
        return ResponseEntity.ok(ApiResponse.success(updated));
    }

    @GetMapping("/annual-entitlement/profile/{userId}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<AnnualLeaveService.EntitlementProfile>> getEntitlementProfile(
            @PathVariable Long userId) {
        if (!dataScopeService.canAccessUser(userId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xem căn cứ phép năm của nhân viên này");
        }
        return ResponseEntity.ok(ApiResponse.success(annualLeaveService.entitlementProfile(userId)));
    }

    @PutMapping("/annual-entitlement/profile/{userId}")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<AnnualLeaveService.EntitlementProfile>> verifyEntitlementProfile(
            @PathVariable Long userId, @RequestBody EntitlementProfileRequest request) {
        if (!dataScopeService.canAccessUser(userId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xác minh quyền phép của nhân viên này");
        }
        User actor = authenticatedUserService.getCurrentUser();
        userRepository.findByIdForLeaveUpdate(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        var result = annualLeaveService.verifyEntitlementProfile(userId, request.serviceStartDate(),
                request.category(), request.basis(), actor.getId());
        auditLogService.record("VERIFY_ANNUAL_LEAVE_PROFILE", "EmploymentProfile", userId,
                actor, null, result.toString());
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @GetMapping("/annual-entitlement/{userId}/{year}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<AnnualLeaveService.Entitlement>> getAnnualEntitlement(
            @PathVariable Long userId, @PathVariable int year) {
        if (!dataScopeService.canAccessUser(userId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xem định mức phép của nhân viên này");
        }
        return ResponseEntity.ok(ApiResponse.success(annualLeaveService.entitlement(userId, year)));
    }

    @PutMapping("/annual-entitlement/{userId}/{year}")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<AnnualLeaveService.Entitlement>> certifyAnnualEntitlement(
            @PathVariable Long userId, @PathVariable int year, @RequestBody AnnualEntitlementRequest request) {
        if (!dataScopeService.canAccessUser(userId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xác nhận định mức phép của nhân viên này");
        }
        User actor = authenticatedUserService.getCurrentUser();
        userRepository.findByIdForLeaveUpdate(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        int beforeAvailable = (int) Math.max(0, annualLeaveService.balance(userId, year).availableDays());
        var result = annualLeaveService.certifyEntitlement(userId, year, request.qualifyingMonths(),
                request.verifiedLegacyRemainingDays(), request.basis(), actor.getId());
        auditLogService.record("CERTIFY_ANNUAL_LEAVE_ENTITLEMENT", "AnnualLeavePeriod", userId,
                actor, Integer.toString(beforeAvailable), result.toString());
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    public record OvertimePolicyRequest(String dayType, String timeBand, BigDecimal multiplier,
                                        LocalDate effectiveFrom, LocalDate effectiveTo,
                                        String sourceNote) { }

    @GetMapping("/overtime-policies")
    public ResponseEntity<ApiResponse<List<OvertimePolicyService.Policy>>> listOvertimePolicies() {
        return ResponseEntity.ok(ApiResponse.success(overtimePolicyService.list()));
    }

    @PostMapping("/overtime-policies")
    public ResponseEntity<ApiResponse<Void>> createOvertimePolicy(@RequestBody OvertimePolicyRequest policy) {
        Long actorId = authenticatedUserService.getCurrentUser().getId();
        String band = policy.timeBand() == null ? "DAY" : policy.timeBand();
        overtimePolicyService.create(policy.dayType(), band, policy.multiplier(), policy.effectiveFrom(),
                policy.effectiveTo(), policy.sourceNote(), actorId);
        auditLogService.record("CREATE_OVERTIME_POLICY", "OvertimeRatePolicy", null,
                authenticatedUserService.getCurrentUser(), null,
                policy.dayType() + ":" + band + ":" + policy.multiplier() + ":" + policy.effectiveFrom());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    private record ShiftWindow(LocalDateTime start, LocalDateTime end) { }

    private ShiftWindow toShiftWindow(LocalDate anchorDate, Shift shift) {
        LocalDateTime start = anchorDate.atTime(shift.getStartTime());
        LocalDateTime end = anchorDate.atTime(shift.getEndTime());
        if (!end.isAfter(start)) {
            end = end.plusDays(1);
        }
        return new ShiftWindow(start, end);
    }

    private boolean overlaps(LocalDateTime s1, LocalDateTime e1, LocalDateTime s2, LocalDateTime e2) {
        return s1.isBefore(e2) && e1.isAfter(s2);
    }

    @GetMapping("/overtime-shifts")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<ShiftCatalogItem>>> listAvailableOvertimeShifts(
            @RequestParam("date") String date) {
        LocalDate targetDate;
        try {
            targetDate = LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng ngày không hợp lệ (YYYY-MM-DD)!");
        }
        Long userId = authenticatedUserService.getCurrentUser().getId();
        var schedules = scheduleRepository.findByUserIdAndScheduleDateBetween(
                userId,
                Date.valueOf(targetDate.minusDays(1)),
                Date.valueOf(targetDate.plusDays(1)));
        Set<Long> sameDayAssignedShiftIds = schedules.stream()
                .filter(s -> s.getScheduleDate() != null
                        && s.getScheduleDate().toLocalDate().equals(targetDate)
                        && s.getShift() != null
                        && s.getShift().getId() != null)
                .map(s -> s.getShift().getId())
                .collect(Collectors.toSet());

        List<ShiftCatalogItem> available = shiftRepository.findAll().stream()
                .filter(shift -> shift != null
                        && (shift.getStatus() == null || shift.getStatus() == AccountStatus.ACTIVE)
                        && shift.getStartTime() != null
                        && shift.getEndTime() != null)
                .filter(shift -> !sameDayAssignedShiftIds.contains(shift.getId()))
                .filter(shift -> {
                    ShiftWindow candidateWindow = toShiftWindow(targetDate, shift);
                    return schedules.stream().noneMatch(assigned -> {
                        Shift mainShift = assigned.getShift();
                        if (mainShift == null || mainShift.getStartTime() == null || mainShift.getEndTime() == null
                                || assigned.getScheduleDate() == null) {
                            return false;
                        }
                        ShiftWindow mainWindow = toShiftWindow(assigned.getScheduleDate().toLocalDate(), mainShift);
                        return overlaps(candidateWindow.start(), candidateWindow.end(),
                                mainWindow.start(), mainWindow.end());
                    });
                })
                .sorted(Comparator.comparing(Shift::getStartTime).thenComparing(Shift::getId))
                .map(ShiftCatalogItem::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.success(available));
    }

    private void validateOvertime(Long userId, Date startDate, Date endDate, Long shiftId,
                                  LocalDateTime startAt, LocalDateTime endAt) {
        if (shiftId == null || startAt == null || endAt == null || !endAt.isAfter(startAt)
                || startAt.getSecond() != 0 || startAt.getNano() != 0
                || endAt.getSecond() != 0 || endAt.getNano() != 0
                || Duration.between(startAt, endAt).toMinutes() > 720
                || startAt.toLocalDate().isBefore(startDate.toLocalDate())
                || startAt.toLocalDate().isAfter(startDate.toLocalDate().plusDays(1))
                || !endDate.toLocalDate().equals(endAt.toLocalDate())
                || endDate.toLocalDate().isAfter(startDate.toLocalDate().plusDays(1))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Tăng ca cần ca làm thêm, ngày làm thêm và khoảng giờ thực tối đa 12 giờ, kết thúc chậm nhất ngày kế tiếp");
        }
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Ca làm thêm không tồn tại"));
        if (shift.getStatus() != null && shift.getStatus() != AccountStatus.ACTIVE) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ca làm thêm đã ngừng hoạt động");
        }
        if (shift.getStartTime() == null || shift.getEndTime() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Ca làm thêm chưa có giờ bắt đầu/kết thúc hợp lệ");
        }
        ShiftWindow otShiftWindow = toShiftWindow(startDate.toLocalDate(), shift);
        if (startAt.isBefore(otShiftWindow.start()) || endAt.isAfter(otShiftWindow.end())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Giờ làm thêm đăng ký phải nằm trong khung giờ của ca làm thêm đã chọn");
        }
        for (var assigned : scheduleRepository.findByUserIdAndScheduleDateBetween(userId,
                Date.valueOf(startDate.toLocalDate().minusDays(1)),
                Date.valueOf(startDate.toLocalDate().plusDays(1)))) {
            Shift mainShift = assigned.getShift();
            if (mainShift == null || assigned.getScheduleDate() == null) {
                continue;
            }
            if (assigned.getScheduleDate().toLocalDate().equals(startDate.toLocalDate())
                    && shiftId.equals(mainShift.getId())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Ca làm thêm không được trùng với ca chính đã phân cho nhân viên");
            }
            if (mainShift.getStartTime() == null || mainShift.getEndTime() == null) {
                continue;
            }
            ShiftWindow mainWindow = toShiftWindow(assigned.getScheduleDate().toLocalDate(), mainShift);
            if (overlaps(otShiftWindow.start(), otShiftWindow.end(), mainWindow.start(), mainWindow.end())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Khung giờ của ca làm thêm bị trùng với ca chính đã phân cho nhân viên");
            }
            if (overlaps(startAt, endAt, mainWindow.start(), mainWindow.end())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Giờ làm thêm bị trùng với ca chính đã phân cho nhân viên");
            }
        }
        overtimePolicyService.requireRates(startAt, endAt);
    }

    @PutMapping("/annual-balance/{userId}/{year}")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<AnnualLeaveService.Balance>> setAnnualPeriod(
            @PathVariable Long userId, @PathVariable int year, @RequestBody PeriodPolicyRequest policy) {
        if (!dataScopeService.canAccessUser(userId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền cấp quỹ phép cho nhân viên này");
        }
        userRepository.findByIdForLeaveUpdate(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        AnnualLeaveService.Balance before = annualLeaveService.balance(userId, year);
        annualLeaveService.setPeriod(userId, year, policy.grantedDays(), policy.carryoverDays(),
                policy.adjustmentDays(), policy.sourceNote());
        auditLogService.record("UPDATE_ANNUAL_LEAVE_PERIOD", "AnnualLeavePeriod", userId,
                authenticatedUserService.getCurrentUser(),
                year + ": " + before.grantedDays() + "/" + before.carryoverDays() + "/" + before.adjustmentDays(),
                year + ": " + policy.grantedDays() + "/" + policy.carryoverDays() + "/" + policy.adjustmentDays()
                        + "; căn cứ: " + policy.sourceNote());
        return ResponseEntity.ok(ApiResponse.success(annualLeaveService.balance(userId, year)));
    }

    @GetMapping("/all")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<LeaveRequestDTO>>> getAllRequests() {
        Set<Long> leaveScope = new java.util.LinkedHashSet<>();
        for (String permission : List.of("leave:read_all", "leave:read_scope", "leave:approve")) {
            leaveScope.addAll(dataScopeService.visibleUserIds(permission));
        }
        Set<Long> otScope = dataScopeService.visibleUserIds("leave:approve_ot");
        Set<Long> allScope = new java.util.LinkedHashSet<>(leaveScope);
        allScope.addAll(otScope);
        List<EmployeeRequest> requests = allScope.isEmpty() ? List.of()
                : employeeRequestRepository.findByRequestTypeInAndUserIdInOrderByCreatedAtDesc(LEAVE_AND_OT, allScope)
                    .stream()
                    .filter(request -> isOvertime(request)
                            ? leaveScope.contains(request.getUser().getId()) || otScope.contains(request.getUser().getId())
                            : leaveScope.contains(request.getUser().getId()))
                    .toList();

        List<LeaveRequestDTO> list = requests.stream().map(LeaveRequestDTO::fromEntity).collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    public record PayPolicyUpdate(String payPolicy, String basis, Long leaveTypeId) {
        public PayPolicyUpdate(String payPolicy, String basis) {
            this(payPolicy, basis, null);
        }
    }

    @PutMapping("/{id}/pay-policy")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> updatePayPolicy(
            @PathVariable Long id, @RequestBody PayPolicyUpdate update) {
        EmployeeRequest leave = employeeRequestRepository.findByIdAndRequestTypeIn(id, LEAVE_AND_OT)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        Long employeeId = leave.getUser().getId();
        if (!dataScopeService.canAccessUser(employeeId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xác định chế độ nghỉ cho nhân viên này");
        }
        lateRequestIntakeService.assertSourceAction("LEAVE", leave.getId(), employeeId,
                leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        userRepository.findByIdForLeaveUpdate(employeeId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        if (isOvertime(leave) || leave.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ xác định chế độ cho đơn xin nghỉ đang chờ duyệt");
        }
        if (update == null || update.basis() == null || update.basis().isBlank() || update.basis().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần ghi căn cứ xác định chế độ nghỉ");
        }

        LeaveType nextLeaveType = null;
        if (update.leaveTypeId() != null) {
            if (leaveTypeRepository == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Danh mục loại nghỉ phép chưa sẵn sàng");
            }
            nextLeaveType = leaveTypeRepository.findById(update.leaveTypeId())
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Loại nghỉ phép không tồn tại"));
            if (nextLeaveType.getStatus() != AccountStatus.ACTIVE) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại nghỉ phép hiện không còn hoạt động");
            }
        }

        LeavePayPolicy policy;
        if (nextLeaveType != null && (update.payPolicy() == null || update.payPolicy().isBlank())) {
            policy = LeavePayPolicy.valueOf(mapLeavePayPolicy(nextLeaveType));
        } else {
            try {
                policy = LeavePayPolicy.valueOf(update.payPolicy());
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Chế độ tính công/lương không hợp lệ");
            }
        }
        EmployeeRequestPayload.LeavePayload leavePayload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        String previous = leavePayload.payPolicy();
        // Replacing a proposal must remove its old rows before inserting rows for
        // the same dates; otherwise the unique (request, date) key can fail.
        clearAllocatedDays(leave);
        // Every HR decision creates a new proposal. Consent from a previous
        // proposal, including legacy submissions, cannot authorize its amount.
        if (nextLeaveType != null) {
            leave.setLeaveType(nextLeaveType);
            leave.setPayloadJson(EmployeeRequestPayload.toJson(
                    leavePayload.withLeaveTypeSnapshot(nextLeaveType, policy.value(), policy.value(), false, false)));
        } else {
            leave.setPayloadJson(EmployeeRequestPayload.toJson(
                    leavePayload.withPayPolicy(policy.value(), policy.value(), false, false)));
        }
        // Keep proposed days visible while awaiting consent. They are not approved
        // leave and the approval gate below will reject an unconsented unpaid part.
        boolean deductsAnnual = nextLeaveType != null
                ? Boolean.TRUE.equals(nextLeaveType.getDeductAnnualLeave())
                : policy == LeavePayPolicy.NGHI_PHEP;
        if (deductsAnnual) {
            leave.setPayloadJson(EmployeeRequestPayload.toJson(
                    EmployeeRequestPayload.parseLeave(leave.getPayloadJson()).withAcceptUnpaidExcess(true)));
            try {
                annualLeaveService.allocate(leave);
            } finally {
                leave.setPayloadJson(EmployeeRequestPayload.toJson(
                        EmployeeRequestPayload.parseLeave(leave.getPayloadJson()).withAcceptUnpaidExcess(false)));
            }
        } else {
            annualLeaveService.allocate(leave);
        }
        employeeRequestRepository.save(leave);
        auditLogService.record("UPDATE_LEAVE_PAY_POLICY", "LeaveRequest", id,
                authenticatedUserService.getCurrentUser(), previous,
                policy.value()
                        + (nextLeaveType != null ? " [" + nextLeaveType.getTypeCode() + "]" : "")
                        + "; căn cứ: " + update.basis().trim());
        return ResponseEntity.ok(ApiResponse.success(LeaveRequestDTO.fromEntity(leave)));
    }

    @PostMapping("/{id}/accept-unpaid-excess")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> acceptUnpaidExcess(@PathVariable Long id) {
        EmployeeRequest leave = employeeRequestRepository.findByIdAndRequestTypeIn(id, LEAVE_AND_OT)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        Long currentUserId = authenticatedUserService.getCurrentUser().getId();
        if (leave.getUser() == null || !currentUserId.equals(leave.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ người nộp đơn được xác nhận phần nghỉ không lương");
        }
        lateRequestIntakeService.assertSourceAction("LEAVE", leave.getId(), currentUserId,
                leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        User employee = userRepository.findByIdForLeaveUpdate(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        EmployeeRequestPayload.LeavePayload leavePayload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        if (leave.getStatus() != ApprovalStatus.PENDING
                || !LeavePayPolicy.NGHI_PHEP.value().equals(leavePayload.payPolicy())
                || Boolean.TRUE.equals(leavePayload.acceptUnpaidExcess())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn không ở bước xác nhận phần vượt phép năm");
        }
        long proposedUnpaidDays = leave.getDays().stream()
                .filter(day -> "UNPAID".equals(day.getPayType())).count();
        if (proposedUnpaidDays == 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn không có ngày vượt quỹ phép năm cần xác nhận");
        }
        leave.setPayloadJson(EmployeeRequestPayload.toJson(leavePayload.withAcceptUnpaidExcess(true)));
        clearAllocatedDays(leave);
        annualLeaveService.allocate(leave);
        long actualUnpaidDays = leave.getDays().stream()
                .filter(day -> "UNPAID".equals(day.getPayType())).count();
        if (actualUnpaidDays != proposedUnpaidDays) {
            throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                    "Quỹ phép đã thay đổi; HR cần cập nhật số ngày vượt quỹ để nhân viên xác nhận lại");
        }
        employeeRequestRepository.save(leave);
        auditLogService.record("ACCEPT_UNPAID_LEAVE_EXCESS", "LeaveRequest", id,
                employee, "false", "true");
        return ResponseEntity.ok(ApiResponse.success("Đã xác nhận phần nghỉ không hưởng lương", LeaveRequestDTO.fromEntity(leave)));
    }

    @PostMapping("/{id}/accept-unpaid-leave")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> acceptUnpaidLeave(@PathVariable Long id) {
        EmployeeRequest leave = employeeRequestRepository.findByIdAndRequestTypeIn(id, LEAVE_AND_OT)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        Long currentUserId = authenticatedUserService.getCurrentUser().getId();
        if (leave.getUser() == null || !currentUserId.equals(leave.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ người nộp đơn được xác nhận nghỉ không hưởng lương");
        }
        lateRequestIntakeService.assertSourceAction("LEAVE", leave.getId(), currentUserId,
                leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        User employee = userRepository.findByIdForLeaveUpdate(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        EmployeeRequestPayload.LeavePayload leavePayload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        if (leave.getStatus() != ApprovalStatus.PENDING
                || !LeavePayPolicy.NGHI_KHONG_LUONG.value().equals(leavePayload.payPolicy())
                || Boolean.TRUE.equals(leavePayload.acceptUnpaidLeave())
                || leave.getDays().isEmpty()
                || leave.getDays().stream().anyMatch(day -> !"UNPAID".equals(day.getPayType()))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn không ở bước xác nhận nghỉ không hưởng lương");
        }
        leave.setPayloadJson(EmployeeRequestPayload.toJson(leavePayload.withAcceptUnpaidLeave(true)));
        employeeRequestRepository.save(leave);
        auditLogService.record("ACCEPT_UNPAID_LEAVE", "LeaveRequest", id,
                employee, "false", "true");
        return ResponseEntity.ok(ApiResponse.success("Đã xác nhận đơn nghỉ không hưởng lương", LeaveRequestDTO.fromEntity(leave)));
    }

    @PutMapping("/{id}/status")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<Void>> updateStatus(@PathVariable Long id, @RequestBody Map<String, String> payload) {
        User approver = authenticatedUserService.getCurrentUser();
        ApprovalStatus newStatus = ApprovalStatus.fromValue(String.valueOf(payload.get("status")));
        EmployeeRequest leave = employeeRequestRepository.findByIdAndRequestTypeIn(id, LEAVE_AND_OT)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));

        if (newStatus != ApprovalStatus.APPROVED && newStatus != ApprovalStatus.REJECTED) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Quyết định duyệt đơn không hợp lệ");
        }
        if (newStatus == ApprovalStatus.REJECTED && (payload.get("rejectionReason") == null
                || payload.get("rejectionReason").isBlank())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần ghi lý do từ chối đơn");
        }
        if (newStatus == ApprovalStatus.REJECTED && payload.get("rejectionReason").length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lý do từ chối quá dài");
        }

        if (leave.getUser() != null && approver.getId().equals(leave.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Người nộp đơn không được tự phê duyệt đơn của chính mình!");
        }

        if (leave.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }
        lateRequestIntakeService.assertSourceAction("LEAVE", leave.getId(), leave.getUser().getId(),
                leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        User employee = userRepository.findByIdForLeaveUpdate(leave.getUser().getId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave); // Đọc lại trạng thái sau khi lấy khóa nhân viên.
        if (leave.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }
        String requiredPermission = isOvertime(leave) ? "leave:approve_ot" : "leave:approve";
        if (!dataScopeService.canAccessUser(employee.getId(), requiredPermission)) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Bạn không có quyền duyệt đơn ngoài phòng ban của mình!");
        }

        EmployeeRequestPayload.LeavePayload leavePayload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        if (newStatus == ApprovalStatus.APPROVED && isOvertime(leave)) {
            validateOvertime(leave.getUser().getId(), leave.getStartDate(), leave.getEndDate(),
                    leavePayload.otShiftId(), leavePayload.otStartLocalDateTime(), leavePayload.otEndLocalDateTime());
        }
        if (newStatus == ApprovalStatus.APPROVED && !isOvertime(leave)) {
            if (leavePayload.payPolicy() == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "HR cần xác định chế độ nghỉ trước khi duyệt");
            }
            if (leave.getDays().isEmpty()) annualLeaveService.allocate(leave);
            annualLeaveService.verifyAllocationAtApproval(leave);
            if (LeavePayPolicy.NGHI_KHONG_LUONG.value().equals(leavePayload.payPolicy())
                    && !Boolean.TRUE.equals(leavePayload.acceptUnpaidLeave())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Nhân viên cần xác nhận đơn nghỉ không hưởng lương trước khi duyệt");
            }
        }

        String oldValues = describeLeave(leave, leavePayload);

        // Hỗ trợ luồng duyệt 2 cấp theo cấu hình LeaveType.approvalTiers
        if (newStatus == ApprovalStatus.APPROVED && !isOvertime(leave)) {
            int approvalTiers = leavePayload.effectiveApprovalTiers();
            int currentTier = leavePayload.effectiveCurrentTier();
            if (approvalTiers >= 2 && currentTier < approvalTiers) {
                EmployeeRequestPayload.LeavePayload tier1Payload =
                        leavePayload.withTier1Approved(approver.getId(), LocalDateTime.now());
                leave.setPayloadJson(EmployeeRequestPayload.toJson(tier1Payload));
                leave.setStatus(ApprovalStatus.PENDING);
                employeeRequestRepository.save(leave);

                if (approvalDecisionRepository != null) {
                    approvalDecisionRepository.save(ApprovalDecision.builder()
                            .requestType("LEAVE")
                            .requestId(leave.getId())
                            .approverId(approver.getId())
                            .decision("APPROVED_TIER_" + currentTier)
                            .reason(payload.get("note"))
                            .build());
                }
                auditLogService.record(
                        "APPROVE_LEAVE_TIER_" + currentTier,
                        "LeaveRequest",
                        leave.getId(),
                        approver,
                        oldValues,
                        describeLeave(leave, tier1Payload) + " [Tier " + currentTier + "/" + approvalTiers + "]");

                return ResponseEntity.ok(ApiResponse.successMessage(
                        "Đã duyệt cấp " + currentTier + "/" + approvalTiers + ", đơn đang chờ duyệt cấp tiếp theo!"));
            }
        }

        if (newStatus == ApprovalStatus.APPROVED && !isOvertime(leave)) {
            LocalDate start = leave.getStartDate().toLocalDate();
            LocalDate end = leave.getEndDate().toLocalDate();

            LocalDate temp = start;
            while (!temp.isAfter(end)) {
                LocalDate leaveDate = temp;
                if (leave.getDays().stream().anyMatch(day -> day.getLeaveDate().equals(leaveDate))) {
                    Date loopDate = Date.valueOf(temp);
                    for (var schedule : scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(employee.getId(), loopDate)) {
                        Optional<Attendance> existing = attendanceRepository.findByUserIdAndDateAndShiftId(
                                employee.getId(), loopDate, schedule.getShift().getId());
                        if (existing.isPresent() && existing.get().getStatus() == AttendanceStatus.ABSENT) {
                            Attendance absence = existing.get();
                            String previousNote = absence.getNote();
                            absence.setStatus(AttendanceStatus.APPROVED_LEAVE);
                            absence.setNote(approvedLeaveNote(leave));
                            leaveAttendanceEffectService.record(leave, absence, false,
                                    AttendanceStatus.ABSENT, previousNote);
                        } else if (existing.isPresent() && existing.get().getStatus() != AttendanceStatus.APPROVED_LEAVE) {
                            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                                    "Không thể duyệt nghỉ khi ca đã có chấm công ngày " + temp);
                        } else if (existing.isEmpty()) {
                            Attendance autoLog = Attendance.builder()
                                    .user(employee).shift(schedule.getShift())
                                    .date(loopDate)
                                    .status(AttendanceStatus.APPROVED_LEAVE)
                                    .note(approvedLeaveNote(leave))
                                    .build();
                            leaveAttendanceEffectService.record(leave, autoLog, true, null, null);
                        }
                    }
                }
                temp = temp.plusDays(1);
            }
        }

        // Đọc lại payload_json sau khi leaveAttendanceEffectService.record cập nhật attendanceEffects
        EmployeeRequestPayload.LeavePayload latestPayload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        boolean effectsRecorded = newStatus == ApprovalStatus.APPROVED
                || Boolean.TRUE.equals(latestPayload.approvalEffectsRecorded());
        String rejectionReason = newStatus == ApprovalStatus.REJECTED ? payload.get("rejectionReason").trim() : null;

        leave.setStatus(newStatus);
        leave.setPayloadJson(EmployeeRequestPayload.toJson(
                latestPayload.withApprovalDecision(effectsRecorded, rejectionReason)));
        employeeRequestRepository.save(leave);

        if (newStatus == ApprovalStatus.REJECTED) {
            employeeRequestRepository.flush();
            lateRequestIntakeService.closeRejectedSource(
                    PayrollAdjustmentCaseRequest.SourceKind.LEAVE, leave.getId(), approver);
        }
        if (isOvertime(leave) && newStatus == ApprovalStatus.APPROVED) {
            employeeRequestRepository.flush();
            synchronizeOvertimeAttendance(leave, latestPayload, approver);
        }

        if (approvalDecisionRepository != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .requestType("LEAVE")
                    .requestId(leave.getId())
                    .approverId(approver.getId())
                    .decision(newStatus.value())
                    .reason(payload.get("rejectionReason"))
                    .build());
        }

        auditLogService.record(
                "UPDATE_LEAVE_STATUS",
                "LeaveRequest",
                leave.getId(),
                approver,
                oldValues,
                describeLeave(leave, latestPayload));

        return ResponseEntity.ok(ApiResponse.successMessage("Cập nhật trạng thái đơn thành công!"));
    }

    public record LeaveCancellationRequest(String reason) { }

    @ChatbotCapable(
            operationId = "cancel_leave_or_overtime_request",
            title = "Thu hồi đơn nghỉ phép / OT",
            description = "Thu hồi hoặc hủy đơn nghỉ phép / làm thêm giờ đang chờ duyệt theo mã đơn id."
    )
    @PutMapping("/{id}/cancel")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> cancelOwn(
            @PathVariable Long id, @RequestBody(required = false) LeaveCancellationRequest request) {
        User actor = authenticatedUserService.getCurrentUser();
        EmployeeRequest leave = employeeRequestRepository.findByIdAndRequestTypeIn(id, LEAVE_AND_OT)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        Long employeeId = leave.getUser().getId();
        if (leave.getStatus() == ApprovalStatus.APPROVED) {
            lateRequestIntakeService.assertCancellationAction(leave.getId(), employeeId,
                    leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        } else if (leave.getStatus() == ApprovalStatus.PENDING) {
            lateRequestIntakeService.assertSourceAction("LEAVE", leave.getId(), employeeId,
                    leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        }
        userRepository.findByIdForLeaveUpdate(employeeId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        boolean owns = actor.getId().equals(employeeId);
        if (!owns && !dataScopeService.canAccessUser(employeeId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ chủ đơn hoặc HR trong phạm vi mới được hủy đơn");
        }
        ApprovalStatus previousStatus = leave.getStatus();
        if (previousStatus != ApprovalStatus.PENDING && previousStatus != ApprovalStatus.APPROVED) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }
        EmployeeRequestPayload.LeavePayload leavePayload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        String reason = request == null ? null : request.reason();
        if (previousStatus == ApprovalStatus.APPROVED) {
            if (reason == null || reason.isBlank() || reason.length() > 500) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần ghi lý do hủy đơn đã duyệt (tối đa 500 ký tự)");
            }
            if (!Boolean.TRUE.equals(leavePayload.approvalEffectsRecorded())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Đơn cũ chưa có dấu vết hoàn nguyên công; HR cần xử lý điều chỉnh công trước khi hủy");
            }
            if (!isOvertime(leave)) leaveAttendanceEffectService.reverse(leave);
        }
        leave.setStatus(ApprovalStatus.CANCELLED);
        employeeRequestRepository.save(leave);
        if (previousStatus == ApprovalStatus.PENDING) {
            employeeRequestRepository.flush();
            lateRequestIntakeService.closeRejectedSource(
                    PayrollAdjustmentCaseRequest.SourceKind.LEAVE, leave.getId(), actor);
        }
        if (isOvertime(leave) && previousStatus == ApprovalStatus.APPROVED) {
            employeeRequestRepository.flush();
            synchronizeOvertimeAttendance(leave, leavePayload, actor);
        }
        approvalDecisionRepository.save(ApprovalDecision.builder()
                .requestType("LEAVE").requestId(id).approverId(actor.getId())
                .decision("CANCELLED").reason(reason == null ? null : reason.trim()).build());
        auditLogService.record(previousStatus == ApprovalStatus.APPROVED ? "CANCEL_APPROVED_LEAVE" : "CANCEL_OWN_LEAVE",
                "LeaveRequest", id, actor, previousStatus.value(),
                "CANCELLED" + (reason == null || reason.isBlank() ? "" : "; lý do: " + reason.trim()));
        return ResponseEntity.ok(ApiResponse.success(LeaveRequestDTO.fromEntity(leave)));
    }

    private String approvedLeaveNote(EmployeeRequest leave) {
        String note = "Nghỉ được duyệt: " + leave.getReason();
        return note.length() <= 500 ? note : note.substring(0, 500);
    }

    /** Recalculate from all approved OT requests after the decision has been flushed. */
    private void synchronizeOvertimeAttendance(EmployeeRequest leave, EmployeeRequestPayload.LeavePayload leavePayload, User actor) {
        if (leavePayload.otShiftId() == null
                || leavePayload.otStartLocalDateTime() == null
                || leavePayload.otEndLocalDateTime() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn làm thêm thiếu ca hoặc giờ đã xác thực");
        }
        var found = attendanceRepository.findByUserIdAndDateAndShiftId(leave.getUser().getId(),
                leave.getStartDate(), leavePayload.otShiftId());
        if (found.isEmpty()) return; // A future shift recalculates approved OT at checkout.
        Attendance attendance = found.get();
        entityManager.lock(attendance, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (attendance.getCheckInTime() == null || attendance.getCheckOutTime() == null) return;
        int previous = attendance.getOvertimeMinutes() == null ? 0 : attendance.getOvertimeMinutes();
        int current = attendanceService.calculateApprovedOvertimeMinutes(attendance.getShift(),
                attendance.getUser(), attendance.getDate(),
                attendance.getCheckInTime().toLocalDateTime(), attendance.getCheckOutTime().toLocalDateTime());
        if (current != previous) {
            attendance.setOvertimeMinutes(current);
            attendanceRepository.save(attendance);
            auditLogService.record("RECONCILE_APPROVED_OVERTIME_MINUTES", "Attendance", attendance.getId(),
                    actor, Integer.toString(previous), Integer.toString(current) + "; leave=" + leave.getId());
        }
    }

    @PostMapping(value = "/{id}/attachment", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> supplementAttachment(
            @PathVariable Long id, @RequestParam("file") MultipartFile file) {
        EmployeeRequest leave = employeeRequestRepository.findByIdAndRequestTypeIn(id, LEAVE_AND_OT)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        User actor = authenticatedUserService.getCurrentUser();
        userRepository.findByIdForLeaveUpdate(leave.getUser().getId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        boolean owns = actor.getId().equals(leave.getUser().getId());
        if (!owns && !dataScopeService.canAccessUser(leave.getUser().getId(), "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền bổ sung chứng từ đơn này");
        }
        if (file == null || file.isEmpty() || leave.getStatus() == ApprovalStatus.REJECTED
                || leave.getStatus() == ApprovalStatus.CANCELLED) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không thể bổ sung chứng từ cho hồ sơ này");
        }
        String oldPath = leave.getAttachmentPath();
        leave.setAttachmentPath(fileStorageService.uploadFile(file, "leave_doc", leave.getUser().getId()));
        employeeRequestRepository.save(leave);
        auditLogService.record("SUPPLEMENT_LEAVE_ATTACHMENT", "LeaveRequest", id, actor, oldPath,
                leave.getAttachmentPath());
        return ResponseEntity.ok(ApiResponse.success(LeaveRequestDTO.fromEntity(leave)));
    }

    private void clearAllocatedDays(EmployeeRequest leave) {
        if (!leave.getDays().isEmpty()) {
            leave.getDays().clear();
            entityManager.flush();
        }
    }

    private String describeLeave(EmployeeRequest leave, EmployeeRequestPayload.LeavePayload leavePayload) {
        if (leave == null) {
            return null;
        }
        User user = leave.getUser();
        String type = leavePayload != null && leavePayload.type() != null
                ? leavePayload.type()
                : (isOvertime(leave) ? "OT" : "LEAVE");
        return String.format(
                "Type: %s, Status: %s, User: %s <%s>, StartDate: %s, EndDate: %s, Reason: %s",
                type,
                leave.getStatus(),
                user != null ? user.getFullName() : null,
                user != null ? user.getEmail() : null,
                leave.getStartDate(),
                leave.getEndDate(),
                leave.getReason());
    }

    private String mapLeavePayPolicy(LeaveType leaveType) {
        if (Boolean.TRUE.equals(leaveType.getDeductAnnualLeave())) {
            return LeavePayPolicy.NGHI_PHEP.value();
        }
        if (!Boolean.TRUE.equals(leaveType.getIsPaid())) {
            return LeavePayPolicy.NGHI_KHONG_LUONG.value();
        }
        return LeavePayPolicy.NGHI_PHEP.value();
    }

    private boolean isOvertime(EmployeeRequest leave) {
        return leave != null && leave.getRequestType() == EmployeeRequestType.OVERTIME;
    }
}
