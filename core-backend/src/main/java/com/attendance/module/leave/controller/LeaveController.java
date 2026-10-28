package com.attendance.module.leave.controller;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.auth.service.DataScopeService;

import com.attendance.module.system.dto.ApiResponse;
import jakarta.persistence.EntityManager;
import com.attendance.module.leave.dto.LeaveRequestDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.auth.model.User;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.enums.PersonalLeaveEvent;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.leave.service.LeaveAttendanceEffectService;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.service.AttendanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Duration;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/leaves")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class LeaveController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceRepository attendanceRepository;
    private final com.attendance.module.schedule.repository.UserShiftScheduleRepository scheduleRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuthenticatedUserService authenticatedUserService;
    private final AuditLogService auditLogService;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;
    private final com.attendance.module.auth.service.DataScopeService dataScopeService;
    private final ApprovalDecisionRepository approvalDecisionRepository;
    private final AnnualLeaveService annualLeaveService;
    private final OvertimePolicyService overtimePolicyService;
    private final TimesheetRequestGateService timesheetRequestGateService;
    private final LeaveAttendanceEffectService leaveAttendanceEffectService;
    private final LateRequestIntakeService lateRequestIntakeService;
    private final AttendanceService attendanceService;
    private final EntityManager entityManager;

    private static final Set<LeavePayPolicy> SOCIAL_INSURANCE_POLICIES = Set.of(
            LeavePayPolicy.NGHI_OM, LeavePayPolicy.CHAM_CON_OM,
            LeavePayPolicy.THAI_SAN, LeavePayPolicy.DUONG_SUC);

    @Operation(summary = "Gửi đơn xin nghỉ hoặc đăng ký tăng ca",
            description = "Đơn tăng ca dùng requestKind=OVERTIME, reason là lý do tự nhập. "
                    + "startDate là ngày neo lịch ca; endDate là ngày lịch của otEndAt. "
                    + "otStartAt/otEndAt là thời điểm thực chính xác đến phút, có thể qua nửa đêm "
                    + "và kết thúc chậm nhất ngày kế tiếp, tối đa 4 giờ.")
    @PostMapping(value = "/submit", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> submitLeaveRequest(
            @RequestParam(value = "userId", required = false) Long userId,
            @Parameter(description = "LEAVE hoặc OVERTIME; mặc định LEAVE")
            @RequestParam(value = "requestKind", required = false) String requestKind,
            @Parameter(description = "Ngày bắt đầu nghỉ; với OT là ngày neo lịch ca được phân (YYYY-MM-DD)")
            @RequestParam("startDate") String startDate,
            @Parameter(description = "Ngày kết thúc nghỉ; với OT phải bằng ngày lịch của otEndAt (YYYY-MM-DD)")
            @RequestParam("endDate") String endDate,
            @RequestParam("reason") String reason,
            @RequestParam(value = "otShiftId", required = false) Long otShiftId,
            @Parameter(description = "Bắt đầu OT theo thời gian thực, chính xác đến phút (yyyy-MM-dd'T'HH:mm)")
            @RequestParam(value = "otStartAt", required = false) LocalDateTime otStartAt,
            @Parameter(description = "Kết thúc OT theo thời gian thực, có thể ở ngày kế tiếp (yyyy-MM-dd'T'HH:mm)")
            @RequestParam(value = "otEndAt", required = false) LocalDateTime otEndAt,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "lateIntakeId", required = false) Long lateIntakeId) {

        Long currentUserId = authenticatedUserService.getCurrentUser().getId();
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        String kind = requestKind == null || requestKind.isBlank() ? "LEAVE" : requestKind;
        if (!Set.of("LEAVE", "OVERTIME").contains(kind)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại đơn không hợp lệ");
        }
        // Lý do do nhân viên nhập là văn bản tự do. HR phân loại chế độ trước khi duyệt.

        Date sqlStartDate;
        Date sqlEndDate;
        try {
            sqlStartDate = Date.valueOf(startDate);
            sqlEndDate = Date.valueOf(endDate);
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng ngày không hợp lệ (YYYY-MM-DD)!");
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
                    otShiftId, otStartAt, otEndAt, reason);
        }
        user = userRepository.findByIdForLeaveUpdate(currentUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        if ("OVERTIME".equals(kind)) {
            validateOvertime(user.getId(), sqlStartDate, sqlEndDate, otShiftId, otStartAt, otEndAt);
            if (leaveRequestRepository.countOverlappingOvertime(user.getId(), otStartAt, otEndAt) > 0) {
                throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING);
            }
        }
        long overlappingCount = "OVERTIME".equals(kind)
                ? leaveRequestRepository.countOverlappingTimeOff(user.getId(), sqlStartDate, sqlEndDate)
                : leaveRequestRepository.countOverlappingRequests(user.getId(), sqlStartDate, sqlEndDate);
        if (overlappingCount > 0) {
            throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING);
        }

        String attachmentUrl = null;
        if (file != null && !file.isEmpty()) {
            attachmentUrl = fileStorageService.uploadFile(file, "leave_doc", user.getId());
        }

        LeaveRequest request = LeaveRequest.builder()
                .user(user)
                .type("OVERTIME".equals(kind) ? "OT" : "LEAVE")
                .requestKind(kind)
                .payPolicy(null)
                .startDate(sqlStartDate)
                .endDate(sqlEndDate)
                .reason(reason.trim())
                .attachmentPath(attachmentUrl)
                .acceptUnpaidExcess(false)
                .acceptUnpaidLeave(false)
                .personalLeaveEvent(null)
                .insuranceClaimStatus("NOT_APPLICABLE")
                .otShiftId("OVERTIME".equals(kind) ? otShiftId : null)
                .otStartAt("OVERTIME".equals(kind) ? otStartAt : null)
                .otEndAt("OVERTIME".equals(kind) ? otEndAt : null)
                .build();

        LeaveRequest saved = leaveRequestRepository.save(request);
        if (lateIntake != null) {
            leaveRequestRepository.flush();
            lateRequestIntakeService.consume(lateIntake, saved.getId(), user);
        }

        String requestLabel = "OVERTIME".equals(kind) ? "làm thêm giờ" : "xin nghỉ";
        String thongBao = "Có đơn " + requestLabel + " mới từ: " + user.getFullName();
        messagingTemplate.convertAndSend("/topic/leaves", thongBao);

        return ResponseEntity.ok(ApiResponse.success("Gửi đơn thành công!", LeaveRequestDTO.fromEntity(saved)));
    }

    @GetMapping("/my-requests")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<LeaveRequestDTO>>> getMyRequests() {
        User user = authenticatedUserService.getCurrentUser();
        List<LeaveRequestDTO> list = leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(user.getId())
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

    public record LeavePreview(long requestedWorkingDays, long paidAnnualDays, long unpaidDays,
                               List<LeaveRequestDTO.Day> days) { }

    @GetMapping("/preview")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<LeavePreview>> previewAnnualLeave(
            @RequestParam LocalDate startDate, @RequestParam LocalDate endDate) {
        if (startDate.isAfter(endDate) || endDate.isAfter(startDate.plusYears(1))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khoảng ngày nghỉ không hợp lệ");
        }
        User user = authenticatedUserService.getCurrentUser();
        LeaveRequest preview = LeaveRequest.builder().user(user).type(LeavePayPolicy.NGHI_PHEP.value())
                .requestKind("LEAVE").payPolicy(LeavePayPolicy.NGHI_PHEP.value())
                .startDate(Date.valueOf(startDate)).endDate(Date.valueOf(endDate))
                .acceptUnpaidExcess(true).build();
        annualLeaveService.allocate(preview);
        long paid = preview.getDays().stream().filter(day -> "PAID_ANNUAL".equals(day.getPayType())).count();
        return ResponseEntity.ok(ApiResponse.success(new LeavePreview(preview.getDays().size(), paid,
                preview.getDays().size() - paid,
                preview.getDays().stream().map(LeaveRequestDTO.Day::fromEntity).toList())));
    }

    public record PeriodPolicyRequest(int grantedDays, int carryoverDays, int adjustmentDays,
                                      String sourceNote) { }

    public record EntitlementProfileRequest(LocalDate serviceStartDate, String category, String basis) { }
    public record AnnualEntitlementRequest(int qualifyingMonths, Integer verifiedLegacyRemainingDays,
                                           String basis) { }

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
        User employee = userRepository.findByIdForLeaveUpdate(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        int beforeAvailable = employee.getLeaveBalance() == null ? 0 : employee.getLeaveBalance();
        var result = annualLeaveService.certifyEntitlement(userId, year, request.qualifyingMonths(),
                request.verifiedLegacyRemainingDays(), request.basis(), actor.getId());
        AnnualLeaveService.Balance after = annualLeaveService.balance(userId, year);
        if (year == LocalDate.now().getYear()) {
            employee.setLeaveBalance(Math.toIntExact(Math.max(0, after.availableDays())));
            userRepository.save(employee);
        }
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

    private void validateOvertime(Long userId, Date startDate, Date endDate, Long shiftId,
                                  LocalDateTime startAt, LocalDateTime endAt) {
        if (shiftId == null || startAt == null || endAt == null || !endAt.isAfter(startAt)
                || startAt.getSecond() != 0 || startAt.getNano() != 0
                || endAt.getSecond() != 0 || endAt.getNano() != 0
                || Duration.between(startAt, endAt).toMinutes() > 240
                || startAt.toLocalDate().isBefore(startDate.toLocalDate())
                || startAt.toLocalDate().isAfter(startDate.toLocalDate().plusDays(1))
                || !endDate.toLocalDate().equals(endAt.toLocalDate())
                || endDate.toLocalDate().isAfter(startDate.toLocalDate().plusDays(1))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Tăng ca cần ca, ngày neo lịch ca và khoảng giờ thực không quá 4 giờ, kết thúc chậm nhất ngày kế tiếp");
        }
        var schedule = scheduleRepository.findByUserIdAndScheduleDateAndShiftId(userId, startDate, shiftId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Ca tăng ca không nằm trong lịch phân ca"));
        var shift = schedule.getShift();
        if (shift.getStartTime() == null || shift.getEndTime() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Ca tăng ca chưa có giờ bắt đầu/kết thúc hợp lệ");
        }
        LocalDateTime normalStart = startDate.toLocalDate().atTime(shift.getStartTime());
        LocalDateTime normalEnd = startDate.toLocalDate().atTime(shift.getEndTime());
        if (!normalEnd.isAfter(normalStart)) normalEnd = normalEnd.plusDays(1);
        String dayType = overtimePolicyService.dayType(startDate.toLocalDate());
        if ("WORKDAY".equals(dayType)) {
            boolean before = !endAt.isAfter(normalStart) && !startAt.isBefore(normalStart.minusHours(4));
            boolean after = !startAt.isBefore(normalEnd) && !endAt.isAfter(normalEnd.plusHours(4));
            if (!before && !after) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Giờ tăng ca ngày làm việc phải sát trước hoặc sau ca và không trùng giờ thường");
            }
        } else if (startAt.isBefore(normalStart) || endAt.isAfter(normalEnd)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Tăng ca ngày nghỉ hoặc lễ phải nằm trong ca được phân");
        }
        for (var assigned : scheduleRepository.findByUserIdAndScheduleDateBetween(userId,
                Date.valueOf(startDate.toLocalDate().minusDays(1)), endDate)) {
            if (assigned.getId().equals(schedule.getId())) continue;
            LocalDateTime otherStart = assigned.getScheduleDate().toLocalDate()
                    .atTime(assigned.getShift().getStartTime());
            LocalDateTime otherEnd = assigned.getScheduleDate().toLocalDate()
                    .atTime(assigned.getShift().getEndTime());
            if (!otherEnd.isAfter(otherStart)) otherEnd = otherEnd.plusDays(1);
            if (startAt.isBefore(otherEnd) && endAt.isAfter(otherStart)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Giờ tăng ca trùng với ca khác đã phân cho nhân viên");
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
        User employee = userRepository.findByIdForLeaveUpdate(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        AnnualLeaveService.Balance before = annualLeaveService.balance(userId, year);
        annualLeaveService.setPeriod(userId, year, policy.grantedDays(), policy.carryoverDays(),
                policy.adjustmentDays(), policy.sourceNote());
        AnnualLeaveService.Balance after = annualLeaveService.balance(userId, year);
        if (year == LocalDate.now().getYear()) {
            employee.setLeaveBalance(Math.toIntExact(Math.max(0, after.availableDays())));
            userRepository.save(employee);
        }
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
        java.util.Set<Long> leaveScope = new java.util.LinkedHashSet<>();
        for (String permission : List.of("leave:read_all", "leave:read_scope", "leave:approve", "leave:policy_manage")) {
            leaveScope.addAll(dataScopeService.visibleUserIds(permission));
        }
        java.util.Set<Long> otScope = dataScopeService.visibleUserIds("leave:approve_ot");
        java.util.Set<Long> allScope = new java.util.LinkedHashSet<>(leaveScope);
        allScope.addAll(otScope);
        List<LeaveRequest> requests = allScope.isEmpty() ? List.of()
                : leaveRequestRepository.findByUserIdInOrderByCreatedAtDesc(allScope).stream()
                    .filter(request -> isOvertime(request)
                            ? leaveScope.contains(request.getUser().getId()) || otScope.contains(request.getUser().getId())
                            : leaveScope.contains(request.getUser().getId()))
                    .toList();

        List<LeaveRequestDTO> list = requests.stream().map(LeaveRequestDTO::fromEntity).collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    public record PayPolicyUpdate(String payPolicy, String personalLeaveEvent, String basis) { }

    @PutMapping("/{id}/pay-policy")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> updatePayPolicy(
            @PathVariable Long id, @RequestBody PayPolicyUpdate update) {
        LeaveRequest leave = leaveRequestRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        Long employeeId = leave.getUser().getId();
        if (!dataScopeService.canAccessUser(employeeId, "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xác định chế độ nghỉ cho nhân viên này");
        }
        lateRequestIntakeService.assertSourceAction("LEAVE", leave.getId(), employeeId,
                leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        User employee = userRepository.findByIdForLeaveUpdate(employeeId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        if (isOvertime(leave) || leave.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ xác định chế độ cho đơn xin nghỉ đang chờ duyệt");
        }
        if (update == null || update.basis() == null || update.basis().isBlank() || update.basis().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần ghi căn cứ xác định chế độ nghỉ");
        }
        LeavePayPolicy policy;
        try {
            policy = LeavePayPolicy.valueOf(update.payPolicy());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chế độ tính công/lương không hợp lệ");
        }
        PersonalLeaveEvent event = null;
        if (policy == LeavePayPolicy.VIEC_RIENG_HUONG_LUONG) {
            try {
                event = PersonalLeaveEvent.valueOf(update.personalLeaveEvent());
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần chọn sự kiện nghỉ việc riêng hưởng lương");
            }
            long calendarDays = java.time.temporal.ChronoUnit.DAYS.between(
                    leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate()) + 1;
            if (calendarDays > event.maximumDays()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Số ngày nghỉ vượt giới hạn của sự kiện đã chọn");
            }
        }
        String previous = leave.getPayPolicy();
        // Replacing a proposal must remove its old rows before inserting rows for
        // the same dates; otherwise the unique (request, date) key can fail.
        clearAllocatedDays(leave);
        // Every HR decision creates a new proposal. Consent from a previous
        // proposal, including legacy submissions, cannot authorize its amount.
        leave.setAcceptUnpaidExcess(false);
        leave.setAcceptUnpaidLeave(false);
        leave.setPayPolicy(policy.value());
        leave.setType(policy.value()); // Adapter for historical data and clients during migration.
        leave.setPersonalLeaveEvent(event == null ? null : event.name());
        leave.setInsuranceClaimStatus(SOCIAL_INSURANCE_POLICIES.contains(policy)
                ? "DOCUMENTS_PENDING" : "NOT_APPLICABLE");
        // Keep proposed days visible while awaiting consent. They are not approved
        // leave and the approval gate below will reject an unconsented unpaid part.
        if (policy == LeavePayPolicy.NGHI_PHEP && !Boolean.TRUE.equals(leave.getAcceptUnpaidExcess())) {
            leave.setAcceptUnpaidExcess(true);
            try {
                annualLeaveService.allocate(leave);
            } finally {
                leave.setAcceptUnpaidExcess(false);
            }
        } else {
            annualLeaveService.allocate(leave);
        }
        leaveRequestRepository.save(leave);
        employee.setLeaveBalance(Math.toIntExact(Math.max(0,
                annualLeaveService.balance(employeeId, LocalDate.now().getYear()).availableDays())));
        userRepository.save(employee);
        auditLogService.record("UPDATE_LEAVE_PAY_POLICY", "LeaveRequest", id,
                authenticatedUserService.getCurrentUser(), previous,
                policy.value() + "; căn cứ: " + update.basis().trim());
        return ResponseEntity.ok(ApiResponse.success(LeaveRequestDTO.fromEntity(leave)));
    }

    @PostMapping("/{id}/accept-unpaid-excess")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> acceptUnpaidExcess(@PathVariable Long id) {
        LeaveRequest leave = leaveRequestRepository.findById(id)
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
        if (leave.getStatus() != ApprovalStatus.PENDING
                || !LeavePayPolicy.NGHI_PHEP.value().equals(leave.getPayPolicy())
                || Boolean.TRUE.equals(leave.getAcceptUnpaidExcess())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn không ở bước xác nhận phần vượt phép năm");
        }
        long proposedUnpaidDays = leave.getDays().stream()
                .filter(day -> "UNPAID".equals(day.getPayType())).count();
        if (proposedUnpaidDays == 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn không có ngày vượt quỹ phép năm cần xác nhận");
        }
        leave.setAcceptUnpaidExcess(true);
        clearAllocatedDays(leave);
        annualLeaveService.allocate(leave);
        long actualUnpaidDays = leave.getDays().stream()
                .filter(day -> "UNPAID".equals(day.getPayType())).count();
        if (actualUnpaidDays != proposedUnpaidDays) {
            throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                    "Quỹ phép đã thay đổi; HR cần cập nhật số ngày vượt quỹ để nhân viên xác nhận lại");
        }
        leaveRequestRepository.save(leave);
        employee.setLeaveBalance(Math.toIntExact(Math.max(0,
                annualLeaveService.balance(currentUserId, LocalDate.now().getYear()).availableDays())));
        userRepository.save(employee);
        auditLogService.record("ACCEPT_UNPAID_LEAVE_EXCESS", "LeaveRequest", id,
                employee, "false", "true");
        return ResponseEntity.ok(ApiResponse.success("Đã xác nhận phần nghỉ không hưởng lương", LeaveRequestDTO.fromEntity(leave)));
    }

    @PostMapping("/{id}/accept-unpaid-leave")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> acceptUnpaidLeave(@PathVariable Long id) {
        LeaveRequest leave = leaveRequestRepository.findById(id)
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
        if (leave.getStatus() != ApprovalStatus.PENDING
                || !LeavePayPolicy.NGHI_KHONG_LUONG.value().equals(leave.getPayPolicy())
                || Boolean.TRUE.equals(leave.getAcceptUnpaidLeave())
                || leave.getDays().isEmpty()
                || leave.getDays().stream().anyMatch(day -> !"UNPAID".equals(day.getPayType()))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn không ở bước xác nhận nghỉ không hưởng lương");
        }
        leave.setAcceptUnpaidLeave(true);
        leaveRequestRepository.save(leave);
        auditLogService.record("ACCEPT_UNPAID_LEAVE", "LeaveRequest", id,
                employee, "false", "true");
        return ResponseEntity.ok(ApiResponse.success("Đã xác nhận đơn nghỉ không hưởng lương", LeaveRequestDTO.fromEntity(leave)));
    }

    @PutMapping("/{id}/status")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<Void>> updateStatus(@PathVariable Long id, @RequestBody Map<String, String> payload) {
        User approver = authenticatedUserService.getCurrentUser();
        ApprovalStatus newStatus = ApprovalStatus.fromValue(String.valueOf(payload.get("status")));
        LeaveRequest leave = leaveRequestRepository.findById(id)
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
        String requiredPermission = isOvertime(leave) ? "leave:approve_ot"
                : isStatutoryOrPersonalType(leave.getPayPolicy()) ? "leave:policy_manage" : "leave:approve";
        if (!dataScopeService.canAccessUser(employee.getId(), requiredPermission)) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Bạn không có quyền duyệt đơn ngoài phòng ban của mình!");
        }
        if (newStatus == ApprovalStatus.APPROVED && isOvertime(leave)) {
            validateOvertime(leave.getUser().getId(), leave.getStartDate(), leave.getEndDate(),
                    leave.getOtShiftId(), leave.getOtStartAt(), leave.getOtEndAt());
        }
        if (newStatus == ApprovalStatus.APPROVED && !isOvertime(leave)) {
            if (leave.getPayPolicy() == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "HR cần xác định chế độ nghỉ trước khi duyệt");
            }
            if (leave.getDays().isEmpty()) annualLeaveService.allocate(leave);
            annualLeaveService.verifyAllocationAtApproval(leave);
            if (LeavePayPolicy.NGHI_KHONG_LUONG.value().equals(leave.getPayPolicy())
                    && !Boolean.TRUE.equals(leave.getAcceptUnpaidLeave())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Nhân viên cần xác nhận đơn nghỉ không hưởng lương trước khi duyệt");
            }
            if (LeavePayPolicy.VIEC_RIENG_HUONG_LUONG.value().equals(leave.getPayPolicy())
                    && (leave.getAttachmentPath() == null || leave.getAttachmentPath().isBlank())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần chứng từ sự kiện trước khi xác nhận nghỉ việc riêng hưởng lương");
            }
        }

        String oldValues = describeLeave(leave);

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
                        if (existing.isPresent() && existing.get().getStatus() == com.attendance.enums.AttendanceStatus.ABSENT) {
                            Attendance absence = existing.get();
                            String previousNote = absence.getNote();
                            absence.setStatus(com.attendance.enums.AttendanceStatus.APPROVED_LEAVE);
                            absence.setNote(approvedLeaveNote(leave));
                            leaveAttendanceEffectService.record(leave.getId(), absence, false,
                                    com.attendance.enums.AttendanceStatus.ABSENT, previousNote);
                        } else if (existing.isPresent() && existing.get().getStatus() != com.attendance.enums.AttendanceStatus.APPROVED_LEAVE) {
                            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                                    "Không thể duyệt nghỉ khi ca đã có chấm công ngày " + temp);
                        } else if (existing.isEmpty()) {
                            Attendance autoLog = Attendance.builder()
                                    .user(employee).shift(schedule.getShift()).branch(employee.getBranch())
                                    .date(loopDate)
                                    .status(com.attendance.enums.AttendanceStatus.APPROVED_LEAVE)
                                    .note(approvedLeaveNote(leave))
                                    .build();
                            leaveAttendanceEffectService.record(leave.getId(), autoLog, true, null, null);
                        }
                    }
                }
                temp = temp.plusDays(1);
            }
        }

        leave.setStatus(newStatus);
        if (newStatus == ApprovalStatus.APPROVED) leave.setApprovalEffectsRecorded(true);
        leave.setRejectionReason(newStatus == ApprovalStatus.REJECTED ? payload.get("rejectionReason").trim() : null);
        leaveRequestRepository.save(leave);
        if (newStatus == ApprovalStatus.REJECTED) {
            leaveRequestRepository.flush();
            lateRequestIntakeService.closeRejectedSource(
                    com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest.SourceKind.LEAVE, leave.getId(), approver);
        }
        if (isOvertime(leave) && newStatus == ApprovalStatus.APPROVED) {
            leaveRequestRepository.flush();
            synchronizeOvertimeAttendance(leave, approver);
        }

        if (LeavePayPolicy.NGHI_PHEP.value().equals(leave.getPayPolicy())) {
            employee.setLeaveBalance(Math.toIntExact(Math.max(0,
                    annualLeaveService.balance(employee.getId(), LocalDate.now().getYear()).availableDays())));
            userRepository.save(employee);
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
                describeLeave(leave));

        return ResponseEntity.ok(ApiResponse.successMessage("Cập nhật trạng thái đơn thành công!"));
    }

    public record LeaveCancellationRequest(String reason) { }

    @PutMapping("/{id}/cancel")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> cancelOwn(
            @PathVariable Long id, @RequestBody(required = false) LeaveCancellationRequest request) {
        User actor = authenticatedUserService.getCurrentUser();
        LeaveRequest leave = leaveRequestRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        Long employeeId = leave.getUser().getId();
        if (leave.getStatus() == ApprovalStatus.APPROVED) {
            lateRequestIntakeService.assertCancellationAction(leave.getId(), employeeId,
                    leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        } else if (leave.getStatus() == ApprovalStatus.PENDING) {
            lateRequestIntakeService.assertSourceAction("LEAVE", leave.getId(), employeeId,
                    leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());
        }
        User employee = userRepository.findByIdForLeaveUpdate(employeeId)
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
        String reason = request == null ? null : request.reason();
        if (previousStatus == ApprovalStatus.APPROVED) {
            if (reason == null || reason.isBlank() || reason.length() > 500) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần ghi lý do hủy đơn đã duyệt (tối đa 500 ký tự)");
            }
            if (!Boolean.TRUE.equals(leave.getApprovalEffectsRecorded())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Đơn cũ chưa có dấu vết hoàn nguyên công; HR cần xử lý điều chỉnh công trước khi hủy");
            }
            if (Set.of("SUBMITTED", "APPROVED").contains(leave.getInsuranceClaimStatus())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Hồ sơ bảo hiểm đã nộp hoặc được duyệt; HR cần điều chỉnh hồ sơ trước khi hủy đơn");
            }
            if (!isOvertime(leave)) leaveAttendanceEffectService.reverse(id);
        }
        leave.setStatus(ApprovalStatus.CANCELLED);
        leaveRequestRepository.save(leave);
        if (previousStatus == ApprovalStatus.PENDING) {
            leaveRequestRepository.flush();
            lateRequestIntakeService.closeRejectedSource(
                    com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest.SourceKind.LEAVE, leave.getId(), actor);
        }
        if (isOvertime(leave) && previousStatus == ApprovalStatus.APPROVED) {
            leaveRequestRepository.flush();
            synchronizeOvertimeAttendance(leave, actor);
        }
        if (LeavePayPolicy.NGHI_PHEP.value().equals(leave.getPayPolicy())) {
            employee.setLeaveBalance(Math.toIntExact(Math.max(0,
                    annualLeaveService.balance(employeeId, LocalDate.now().getYear()).availableDays())));
            userRepository.save(employee);
        }
        approvalDecisionRepository.save(ApprovalDecision.builder()
                .requestType("LEAVE").requestId(id).approverId(actor.getId())
                .decision("CANCELLED").reason(reason == null ? null : reason.trim()).build());
        auditLogService.record(previousStatus == ApprovalStatus.APPROVED ? "CANCEL_APPROVED_LEAVE" : "CANCEL_OWN_LEAVE",
                "LeaveRequest", id, actor, previousStatus.value(),
                "CANCELLED" + (reason == null || reason.isBlank() ? "" : "; lý do: " + reason.trim()));
        return ResponseEntity.ok(ApiResponse.success(LeaveRequestDTO.fromEntity(leave)));
    }

    private String approvedLeaveNote(LeaveRequest leave) {
        String note = "Nghỉ được duyệt: " + leave.getReason();
        return note.length() <= 500 ? note : note.substring(0, 500);
    }

    /** Recalculate from all approved OT requests after the decision has been flushed. */
    private void synchronizeOvertimeAttendance(LeaveRequest leave, User actor) {
        if (leave.getOtShiftId() == null || leave.getOtStartAt() == null || leave.getOtEndAt() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn làm thêm thiếu ca hoặc giờ đã xác thực");
        }
        var found = attendanceRepository.findByUserIdAndDateAndShiftId(leave.getUser().getId(),
                leave.getStartDate(), leave.getOtShiftId());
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

    public record InsuranceClaimUpdate(String status, String reference, String note, Long benefitAmount) { }

    @PostMapping(value = "/{id}/attachment", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> supplementAttachment(
            @PathVariable Long id, @RequestParam("file") MultipartFile file) {
        LeaveRequest leave = leaveRequestRepository.findById(id)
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
                || leave.getStatus() == ApprovalStatus.CANCELLED
                || "APPROVED".equals(leave.getInsuranceClaimStatus())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không thể bổ sung chứng từ cho hồ sơ này");
        }
        String oldPath = leave.getAttachmentPath();
        leave.setAttachmentPath(fileStorageService.uploadFile(file, "leave_doc", leave.getUser().getId()));
        leaveRequestRepository.save(leave);
        auditLogService.record("SUPPLEMENT_LEAVE_ATTACHMENT", "LeaveRequest", id, actor, oldPath,
                leave.getAttachmentPath());
        return ResponseEntity.ok(ApiResponse.success(LeaveRequestDTO.fromEntity(leave)));
    }

    @PutMapping("/{id}/insurance-claim")
    @Transactional
    public ResponseEntity<ApiResponse<LeaveRequestDTO>> updateInsuranceClaim(
            @PathVariable Long id, @RequestBody InsuranceClaimUpdate update) {
        LeaveRequest leave = leaveRequestRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));
        userRepository.findByIdForLeaveUpdate(leave.getUser().getId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        if (!dataScopeService.canAccessUser(leave.getUser().getId(), "leave:policy_manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xử lý hồ sơ BHXH này");
        }
        if (!SOCIAL_INSURANCE_POLICIES.stream().anyMatch(type -> type.value().equals(leave.getPayPolicy()))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn này không thuộc chế độ BHXH");
        }
        if (leave.getStatus() != ApprovalStatus.APPROVED) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ xử lý hồ sơ BHXH sau khi đã xác nhận ngày nghỉ");
        }
        if (update.status() == null || !Set.of("DOCUMENTS_PENDING", "READY_TO_SUBMIT", "SUBMITTED",
                "NEEDS_SUPPLEMENT", "APPROVED", "REJECTED").contains(update.status())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Trạng thái hồ sơ BHXH không hợp lệ");
        }
        String currentClaimStatus = leave.getInsuranceClaimStatus();
        Set<String> nextStatuses = switch (currentClaimStatus) {
            case "DOCUMENTS_PENDING" -> Set.of("DOCUMENTS_PENDING", "READY_TO_SUBMIT");
            case "READY_TO_SUBMIT" -> Set.of("READY_TO_SUBMIT", "DOCUMENTS_PENDING", "SUBMITTED");
            case "SUBMITTED" -> Set.of("SUBMITTED", "NEEDS_SUPPLEMENT", "APPROVED", "REJECTED");
            case "NEEDS_SUPPLEMENT" -> Set.of("NEEDS_SUPPLEMENT", "READY_TO_SUBMIT");
            case "REJECTED" -> Set.of("REJECTED", "READY_TO_SUBMIT");
            default -> Set.of();
        };
        if (!nextStatuses.contains(update.status())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Bước chuyển hồ sơ BHXH không hợp lệ");
        }
        if (Set.of("SUBMITTED", "APPROVED", "REJECTED").contains(update.status())
                && (update.reference() == null || update.reference().isBlank())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần mã hồ sơ hoặc chứng cứ phản hồi BHXH");
        }
        if ((update.reference() != null && update.reference().length() > 100)
                || (update.note() != null && update.note().length() > 500)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã hoặc ghi chú hồ sơ BHXH quá dài");
        }
        if (Set.of("READY_TO_SUBMIT", "SUBMITTED").contains(update.status())
                && (leave.getAttachmentPath() == null || leave.getAttachmentPath().isBlank())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần bổ sung chứng từ trước khi nộp hồ sơ BHXH");
        }
        if (update.benefitAmount() != null && (update.benefitAmount() < 0 || !"APPROVED".equals(update.status()))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ ghi số tiền trợ cấp khi hồ sơ đã được BHXH chấp thuận");
        }
        String previous = leave.getInsuranceClaimStatus();
        leave.setInsuranceClaimStatus(update.status());
        leave.setInsuranceClaimReference(update.reference());
        leave.setInsuranceClaimNote(update.note());
        leave.setInsuranceBenefitAmount(update.benefitAmount());
        leaveRequestRepository.save(leave);
        auditLogService.record("UPDATE_INSURANCE_CLAIM", "LeaveRequest", id,
                authenticatedUserService.getCurrentUser(), previous, update.status());
        return ResponseEntity.ok(ApiResponse.success(LeaveRequestDTO.fromEntity(leave)));
    }

    private void clearAllocatedDays(LeaveRequest leave) {
        if (!leave.getDays().isEmpty()) {
            leave.getDays().clear();
            entityManager.flush();
        }
    }

    private String describeLeave(LeaveRequest leave) {
        if (leave == null) {
            return null;
        }

        User user = leave.getUser();
        return String.format(
                "Type: %s, Status: %s, User: %s <%s>, StartDate: %s, EndDate: %s, Reason: %s",
                leave.getType(),
                leave.getStatus(),
                user != null ? user.getFullName() : null,
                user != null ? user.getEmail() : null,
                leave.getStartDate(),
                leave.getEndDate(),
                leave.getReason());
    }

    private boolean isOvertime(LeaveRequest leave) {
        return "OVERTIME".equals(leave.getRequestKind());
    }

    private boolean isStatutoryOrPersonalType(String type) {
        return LeavePayPolicy.VIEC_RIENG_HUONG_LUONG.value().equals(type)
                || SOCIAL_INSURANCE_POLICIES.stream().anyMatch(value -> value.value().equals(type));
    }

}
