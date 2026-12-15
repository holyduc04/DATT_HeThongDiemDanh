package com.attendance.module.auth.controller;

import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmploymentStatus;
import com.attendance.module.auth.model.Department;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.payroll.service.CompensationAdministrationService;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.auth.service.DataScopeService;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.auth.dto.UserResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.auth.model.User;
import com.attendance.enums.UserRole;
import com.attendance.enums.AccountStatus;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.AppUrlService;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.attendance.service.FaceAiClient;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.auth.service.PasswordResetTokenService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.security.ResourceContext;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class AdminController {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AdminController.class);
    private static final int FACE_VECTOR_DIMENSION = 512;

    private final UserRepository userRepository;
    private final com.attendance.module.schedule.repository.UserShiftScheduleRepository scheduleRepository;
    private final AttendanceRepository attendanceRepository;
    private final com.attendance.module.attendance.repository.AttendanceLogRepository attendanceLogRepository;
    private final EmployeeRequestRepository employeeRequestRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogRepository auditLogRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;
    private final EmailService emailService;
    private final FaceAiClient faceAiClient;
    private final PasswordResetTokenService passwordResetTokenService;
    private final AppUrlService appUrlService;
    private final FileStorageService fileStorageService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private com.attendance.module.chatbot.service.ChatbotHandoffService chatbotHandoffService;
    private final com.attendance.module.auth.repository.BranchRepository branchRepository;
    private final com.attendance.module.auth.repository.DepartmentRepository departmentRepository;
    private final com.attendance.module.auth.repository.JobTitleRepository jobTitleRepository;
    private final com.attendance.module.auth.service.DataScopeService dataScopeService;
    private final SystemRoleRepository systemRoleRepository;
    private final RbacService rbacService;
    private final com.attendance.module.payroll.repository.EmploymentProfileRepository employmentProfileRepository;
    private final com.attendance.module.payroll.service.CompensationAdministrationService compensationAdministrationService;
    private final com.attendance.module.system.service.MailProvisioningService mailProvisioningService;
    private final com.attendance.module.leave.service.AnnualLeaveService annualLeaveService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.schedule.service.DefaultShiftScheduleService defaultShiftScheduleService;

    /** Only 512-D ArcFace face templates are accepted. */
    private boolean isAllowedFaceDimension(int dim) {
        return dim == FACE_VECTOR_DIMENSION;
    }

    private void enrollFaceFromBase64(User targetUser, String avatarBase64) {
        try {
            Map<String, Object> aiResult = faceAiClient.extractFaceBase64(avatarBase64);
            if (aiResult != null && aiResult.get("face_encoding") instanceof java.util.List<?> vector
                    && isAllowedFaceDimension(vector.size())
                    && vector.stream().allMatch(v -> v instanceof Number n && Double.isFinite(n.doubleValue()))) {
                com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                String jsonEncoding = mapper.writeValueAsString(aiResult.get("face_encoding"));
                targetUser.setFaceEncoding(jsonEncoding);
            } else {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa trích xuất được khuôn mặt hợp lệ. Vui lòng dùng ảnh rõ mặt, không che mắt hoặc miệng.");
            }
            long ownerRef = targetUser.getId() != null ? targetUser.getId() : System.currentTimeMillis();
            String avatarPath = fileStorageService.saveSnapshot(avatarBase64, "avatar", ownerRef);
            if (avatarPath == null || avatarPath.isBlank()) {
                throw new AppException(ErrorCode.FILE_STORAGE_ERROR,
                        "Không thể lưu ảnh hồ sơ lên kho lưu trữ. Vui lòng kiểm tra dịch vụ lưu trữ và thử lại.");
            }
            targetUser.setAvatarPath(avatarPath);
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to enroll face for user {}: {}", targetUser.getId(), e.getMessage(), e);
            throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE,
                    "Không thể lưu đăng ký khuôn mặt. Vui lòng thử lại sau.");
        }
    }

    @Transactional
    @PostMapping("/face/users/{id}")
    public ResponseEntity<ApiResponse<UserResponseDTO>> updateUserFace(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> payload) {
        User operator = authenticatedUserService.getCurrentUser();
        User existingUser = userRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (!dataScopeService.canAccessUser(existingUser.getId(), "face:manage")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Bạn không có quyền cập nhật ảnh khuôn mặt cho nhân viên ngoài phạm vi quản lý!");
        }
        String avatarBase64 = payload != null ? payload.get("avatarBase64") : null;
        if (avatarBase64 == null || avatarBase64.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Vui lòng chọn hoặc chụp ảnh khuôn mặt hợp lệ.");
        }
        String oldValues = describeUser(existingUser);
        enrollFaceFromBase64(existingUser, avatarBase64);
        User updatedUser = userRepository.save(existingUser);
        auditLogService.record(
                "UPDATE_USER_FACE",
                "User",
                updatedUser.getId(),
                operator,
                oldValues,
                describeUser(updatedUser));
        notifyHandoffAutoResolved(updatedUser.getId(), Set.of("faceId"), operator);
        return ResponseEntity.ok(ApiResponse.success(
                "Cập nhật ảnh hồ sơ và khuôn mặt thành công!",
                toProjectedDTO(operator, updatedUser)));
    }

    @PostMapping(value = "/face/extract", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Map<String, Object>>> extractFace(@RequestParam("image") MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Vui lòng tải ảnh lên!");
        }
        try {
            return ResponseEntity
                    .ok(ApiResponse.success("Trích xuất khuôn mặt thành công!", faceAiClient.extractFace(image)));
        } catch (AppException e) {
            throw e;
        } catch (org.springframework.web.client.HttpClientErrorException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Ảnh chưa đạt yêu cầu nhận diện. Vui lòng dùng ảnh rõ mặt, không che mắt hoặc miệng.");
        } catch (Exception e) {
            log.error("Face extract failed: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE,
                    "Dịch vụ nhận diện tạm thời không khả dụng. Vui lòng thử lại sau.");
        }
    }

    @GetMapping("/audit-logs")
    public ResponseEntity<ApiResponse<List<AuditLog>>> getAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityName,
            @RequestParam(required = false) String performedBy,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) Integer limit) {
        int effectiveLimit = limit != null ? limit : size;
        int safeLimit = Math.max(1, Math.min(effectiveLimit, 500));
        int safePage = Math.max(0, page);
        List<AuditLog> logs = auditLogRepository.searchAuditLogs(normalizeFilter(action), normalizeFilter(entityName),
                normalizeFilter(performedBy), PageRequest.of(safePage, safeLimit));
        return ResponseEntity.ok(ApiResponse.success(logs));
    }

    // API 1: Tạo mới nhân viên
    @Transactional
    @PostMapping("/users")
    public ResponseEntity<ApiResponse<UserResponseDTO>> createUser(@RequestBody User user, HttpServletRequest request) {
        User operator = authenticatedUserService.getCurrentUser();

        // Kiểm tra số CCCD/Định danh trùng lặp
        if (user.getCitizenId() != null && !user.getCitizenId().isBlank()) {
            String trimmedCitizenId = user.getCitizenId().trim();
            user.setCitizenId(trimmedCitizenId);
            if (userRepository.existsByCitizenId(trimmedCitizenId)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Số CCCD/Định danh đã tồn tại trong hệ thống!");
            }
        } else {
            user.setCitizenId(null);
        }

        if (user.getPersonalEmail() != null) {
            user.setPersonalEmail(user.getPersonalEmail().trim().toLowerCase());
        }
        if (user.getPhoneNumber() != null) {
            user.setPhoneNumber(user.getPhoneNumber().trim());
        }
        if (user.getGender() != null) {
            user.setGender(user.getGender().trim().toUpperCase());
        }

        // Only server-side extraction can establish an enrollment template.
        user.setFaceEncoding(null);
        user.setAvatarPath(null);

        // 1. Phân giải Chi nhánh
        if (user.getBranch() == null || user.getBranch().getId() == null) {
            branchRepository.findById(1L).ifPresent(user::setBranch);
        } else {
            user.setBranch(branchRepository.findById(user.getBranch().getId())
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Chi nhánh không tồn tại")));
        }

        // 2. Phân giải Chức danh
        if (user.getJobTitleEntity() != null && user.getJobTitleEntity().getId() != null) {
            user.setJobTitleEntity(jobTitleRepository.findById(user.getJobTitleEntity().getId())
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Chức danh không tồn tại")));
        } else if (user.getJobTitle() != null && !user.getJobTitle().isBlank()) {
            user.setJobTitleEntity(resolveOrCreateJobTitle(user.getJobTitle()));
        }

        // 3. Phân giải Phòng ban theo mô hình phân cấp:
        // Domain belongs to the organizational assignment, never to the job title.
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getId() != null) {
            departmentRepository.findById(user.getDepartmentEntity().getId()).ifPresent(user::setDepartmentEntity);
        } else if (user.getDepartment() != null && !user.getDepartment().isBlank()) {
            departmentRepository.findByDepartmentCode(user.getDepartment().trim().toUpperCase())
                    .ifPresent(user::setDepartmentEntity);
        }
        if (user.getDepartmentEntity() == null || user.getDepartmentEntity().getDomain() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Tài khoản nghiệp vụ phải thuộc phòng ban có domain hợp lệ");
        }
        user.setDepartment(user.getDepartmentEntity().getDepartmentName());
        if (user.getBranch() != null && user.getDepartmentEntity().getBranch() != null
                && !user.getDepartmentEntity().getBranch().getId().equals(user.getBranch().getId())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phòng ban được chọn không thuộc chi nhánh làm việc!");
        }

        // GẮN MÃ THÔNG MINH CHO USER TRƯỚC ĐỂ PHỤC VỤ CẤP PHÁT EMAIL
        String newSmartCode = generateSmartEmployeeCode(user.getDepartment(), user.getJobTitleEntity());
        user.setEmployeeCode(newSmartCode);

        // Tự động cấp phát Email công ty nếu không truyền thủ công
        if (user.getEmail() == null || user.getEmail().isBlank()) {
            com.attendance.module.system.service.MailProvisioningService.ProvisionResult mailResult = mailProvisioningService
                    .provisionMailbox(user.getFullName(), newSmartCode);
            user.setEmail(mailResult.getAssignedEmail());
        } else {
            user.setEmail(user.getEmail().trim().toLowerCase());
        }
        if (user.getEmail() != null && userRepository.findByEmailIgnoreCase(user.getEmail()).isPresent()) {
            throw new AppException(ErrorCode.USER_EMAIL_EXISTS);
        }
        // Account starts at the base business role. Title never assigns authority.
        user.setRole(UserRole.EMPLOYEE.value());
        if (user.getStatus() == null) {
            user.setStatus(AccountStatus.ACTIVE);
        }

        // Mã hóa mật khẩu
        if (user.getPassword() == null || user.getPassword().isEmpty()) {
            user.setPassword(passwordEncoder.encode("123456"));
        } else {
            user.setPassword(passwordEncoder.encode(user.getPassword()));
        }
        user.setMustChangePassword(true);

        // --- LƯU ẢNH HỒ SƠ & TRÍCH XUẤT KHUÔN MẶT ---
        if (user.getAvatarBase64() != null && !user.getAvatarBase64().isEmpty()) {
            enrollFaceFromBase64(user, user.getAvatarBase64());
        }
        String resetToken = passwordResetTokenService.issueResetToken(user, Duration.ofDays(7));

        User savedUser = userRepository.save(user);

        LocalDate effectiveStartDate = user.getStartDate() != null ? user.getStartDate() : LocalDate.now();
        com.attendance.enums.EmploymentStatus effectiveStatus = user.getEmploymentStatus() != null
                ? user.getEmploymentStatus()
                : com.attendance.enums.EmploymentStatus.ACTIVE;

        Long dynamicRoleId = compensationAdministrationService.resolveDefaultEntryRoleId(effectiveStatus.name());
        com.attendance.module.auth.model.SystemRole initialRole = (dynamicRoleId != null
                ? systemRoleRepository.findById(dynamicRoleId)
                : Optional.<com.attendance.module.auth.model.SystemRole>empty())
                .or(() -> effectiveStatus == com.attendance.enums.EmploymentStatus.INTERN
                        ? systemRoleRepository.findByRoleCode(UserRole.INTERN.value())
                        : Optional.empty())
                .or(() -> systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .or(() -> systemRoleRepository.findByRoleCode(UserRole.STAFF.value()))
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa cấu hình vai trò nhân viên cơ bản."));
        if (initialRole.getRoleCode() != null && !initialRole.getRoleCode().isBlank()) {
            savedUser.setRole(initialRole.getRoleCode());
        }
        rbacService.assignRolesToUser(1L, savedUser.getId(), Set.of(initialRole.getId()), operator);

        compensationAdministrationService.recordAssignment(savedUser, operator, effectiveStartDate);
        if (user.getInitialBaseSalary() != null) {
            compensationAdministrationService.recordInitialSalary(
                    savedUser,
                    user.getInitialBaseSalary(),
                    effectiveStartDate,
                    user.getSalaryDecisionReference(),
                    operator);
        }
        String policyNotes = (effectiveStatus == com.attendance.enums.EmploymentStatus.PROBATION
                || effectiveStatus == com.attendance.enums.EmploymentStatus.INTERN)
                        ? "CHÍNH SÁCH ĐẶC BIỆT: Kích hoạt quyền check-in/out linh hoạt trước khi hết ca"
                        : null;
        employmentProfileRepository.save(com.attendance.module.payroll.model.EmploymentProfile.builder()
                .userId(savedUser.getId())
                .employmentStatus(effectiveStatus)
                .startDate(effectiveStartDate)
                .notes(policyNotes)
                .build());

        annualLeaveService.initializeOnOnboarding(
                savedUser.getId(),
                effectiveStartDate,
                user.getAnnualLeaveCategory(),
                user.getInitialAnnualLeaveDays(),
                operator != null ? operator.getId() : null);

        if (defaultShiftScheduleService != null) {
            final Long createdUserId = savedUser.getId();
            final Long operatorId = operator != null ? operator.getId() : null;
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                defaultShiftScheduleService.assignDefaultShiftsForNewUserAsync(createdUserId,
                                        operatorId);
                            }
                        });
            } else {
                defaultShiftScheduleService.assignDefaultShiftsForNewUserAsync(createdUserId, operatorId);
            }
        }

        String appBaseUrl = appUrlService.resolveBaseUrl(request);
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                if (savedUser.getPersonalEmail() != null && !savedUser.getPersonalEmail().isBlank()) {
                    emailService.sendOnboardingWelcomeEmail(
                            savedUser.getPersonalEmail(),
                            savedUser.getFullName(),
                            savedUser.getEmail(),
                            "123456",
                            resetToken,
                            appBaseUrl);
                    System.out.println("-> Đã gửi thư chào mừng onboarding thành công tới email cá nhân: "
                            + savedUser.getPersonalEmail());
                } else {
                    emailService.sendWelcomeEmail(
                            savedUser.getEmail(),
                            savedUser.getFullName(),
                            resetToken,
                            appBaseUrl);
                    System.out.println("-> Đã gửi thư chào mừng thành công tới email công vụ: " + savedUser.getEmail());
                }
            } catch (Exception e) {
                System.out.println("-> Tạo tài khoản thành công nhưng gửi email bị lỗi: " + e.getMessage());
            }
        });

        auditLogService.record(
                "CREATE_USER",
                "User",
                savedUser.getId(),
                operator,
                null,
                describeUser(savedUser));

        return ResponseEntity
                .ok(ApiResponse.success("Tạo nhân viên mới thành công!", toProjectedDTO(operator, savedUser)));
    }

    private User getCurrentUserSafely() {
        try {
            return authenticatedUserService.getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }

    private UserResponseDTO toProjectedDTO(User operator, User targetUser) {
        if (targetUser == null)
            return null;
        if (operator == null) {
            return UserResponseDTO.fromEntityCore(targetUser);
        }
        ResourceContext resource = dataScopeService.createResourceContext(targetUser);
        // Onboarding and core-read grants open the roster, not private identity or
        // banking fields.
        if (!dataScopeService.authorize("user:read", resource)) {
            return UserResponseDTO.fromEntityCore(targetUser);
        }
        boolean isSelf = operator.getId() != null && operator.getId().equals(targetUser.getId());

        boolean canViewFullBank = isSelf;

        if (dataScopeService != null) {
            if (!canViewFullBank) {
                canViewFullBank = dataScopeService.authorize("user:read_bank_details", resource);
            }
        }

        return UserResponseDTO.fromEntity(targetUser, false, canViewFullBank);
    }

    private Set<Long> visiblePersonnelIds() {
        Set<Long> visible = new LinkedHashSet<>();
        for (String permission : List.of("user:read", "user:read_core", "user:onboard")) {
            Set<Long> ids = dataScopeService.visibleUserIds(permission);
            if (ids != null)
                visible.addAll(ids);
        }
        return visible;
    }

    // API 2: Lấy dữ liệu thống kê
    @GetMapping("/dashboard/summary")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getDashboardSummary() {
        Date today = Date.valueOf(LocalDate.now());
        java.util.Set<Long> visibleUserIds = dataScopeService.visibleUserIds();
        List<Attendance> todayLogs = visibleUserIds.isEmpty() ? List.of()
                : attendanceRepository.findByDateAndUserIdIn(today, visibleUserIds);
        long totalEmployees = userRepository.findByIdIn(visibleUserIds).stream()
                .filter(u -> UserRole.fromValue(u.getRole()) == UserRole.EMPLOYEE)
                .filter(u -> u.getStatus() != AccountStatus.INACTIVE).count();
        long checkedInCount = todayLogs.stream().filter(a -> a.getCheckInTime() != null).count();
        long lateCount = todayLogs.stream().filter(a -> a.getStatus() == com.attendance.enums.AttendanceStatus.LATE
                || a.getStatus() == com.attendance.enums.AttendanceStatus.LATE_AND_EARLY_LEAVE).count();

        Map<String, Object> summary = new HashMap<>();
        summary.put("totalEmployees", totalEmployees);
        summary.put("checkedIn", checkedInCount);
        summary.put("lateCount", lateCount);
        summary.put("logs", todayLogs);
        return ResponseEntity.ok(ApiResponse.success(summary));
    }

    // API: Lấy danh sách nhân viên có phân trang và lọc server-side
    @GetMapping("/users")
    public ResponseEntity<ApiResponse<Page<UserResponseDTO>>> getUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) String status) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by("id").descending());

        Long tenantId = dataScopeService.currentTenantId();
        Set<Long> visibleUserIds = visiblePersonnelIds();
        if (visibleUserIds == null || visibleUserIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success(Page.empty(pageable)));
        }

        Page<User> usersPage = userRepository.findUsersPaged(visibleUserIds, normalizeFilter(search), departmentId,
                branchId, normalizeFilter(status), pageable);

        User operator = getCurrentUserSafely();
        return ResponseEntity.ok(ApiResponse.success(usersPage.map(u -> toProjectedDTO(operator, u))));
    }

    // API 3: Lấy danh sách nhân viên
    @GetMapping("/users/all")
    public ResponseEntity<ApiResponse<List<UserResponseDTO>>> getAllUsers() {
        User operator = getCurrentUserSafely();
        List<User> employees = userRepository.findByIdIn(visiblePersonnelIds());
        List<UserResponseDTO> safeUsers = employees.stream()
                .filter(u -> u.getStatus() != AccountStatus.INACTIVE)
                .map(u -> toProjectedDTO(operator, u))
                .toList();
        return ResponseEntity.ok(ApiResponse.success(safeUsers));
    }

    // API 4: Cập nhật thông tin nhân viên
    @Transactional
    @PutMapping("/users/{id}")
    public ResponseEntity<ApiResponse<UserResponseDTO>> updateUser(@PathVariable Long id,
            @RequestBody User userDetails) {
        User operator = authenticatedUserService.getCurrentUser();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }

        User existingUser = userOpt.get();
        Long oldTitleId = existingUser.getJobTitleEntity() == null ? null : existingUser.getJobTitleEntity().getId();
        Long oldDepartmentId = existingUser.getDepartmentId();
        Long oldBranchId = existingUser.getBranch() == null ? null : existingUser.getBranch().getId();
        String oldFullName = existingUser.getFullName();
        String oldPersonalEmail = existingUser.getPersonalEmail();
        String oldPhone = existingUser.getPhoneNumber();
        String oldCitizenId = existingUser.getCitizenId();
        LocalDate oldDob = existingUser.getDateOfBirth();
        String oldGender = existingUser.getGender();
        String oldJobTitle = existingUser.getJobTitle();
        boolean faceUpdated = false;
        if (!dataScopeService.canAccessUser(existingUser.getId(), "user:update")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Bạn không có quyền cập nhật nhân viên ngoài phạm vi quản lý!");
        }
        String oldValues = describeUser(existingUser);
        existingUser.setFullName(userDetails.getFullName());
        if (userDetails.getEmail() != null) {
            existingUser.setEmail(userDetails.getEmail().trim().toLowerCase());
        }
        if (userDetails.getPersonalEmail() != null) {
            existingUser.setPersonalEmail(userDetails.getPersonalEmail().trim().toLowerCase());
        }
        if (userDetails.getPhoneNumber() != null) {
            existingUser.setPhoneNumber(userDetails.getPhoneNumber().trim());
        }
        if (userDetails.getCitizenId() != null && !userDetails.getCitizenId().isBlank()) {
            String trimmedCitizenId = userDetails.getCitizenId().trim();
            if (!trimmedCitizenId.equals(existingUser.getCitizenId())
                    && userRepository.existsByCitizenId(trimmedCitizenId)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Số CCCD/Định danh đã tồn tại trong hệ thống!");
            }
            existingUser.setCitizenId(trimmedCitizenId);
        } else if (userDetails.getCitizenId() != null) {
            existingUser.setCitizenId(null);
        }
        if (userDetails.getDateOfBirth() != null) {
            existingUser.setDateOfBirth(userDetails.getDateOfBirth());
        }
        if (userDetails.getGender() != null) {
            existingUser.setGender(userDetails.getGender().trim().toUpperCase());
        }

        // Role changes must pass through the role assignment endpoint, which
        // rematerializes grants.
        if (userDetails.getDepartmentEntity() != null) {
            if (userDetails.getDepartmentEntity().getId() == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Tài khoản nghiệp vụ phải thuộc phòng ban có domain hợp lệ");
            }
            Long nextDepartmentId = userDetails.getDepartmentEntity().getId();
            if (!nextDepartmentId.equals(existingUser.getDepartmentId())
                    && scheduleRepository.existsByUserIdAndScheduleDateGreaterThanEqual(
                            existingUser.getId(), Date.valueOf(LocalDate.now()))) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Cần hủy hoặc phân lại các ca từ hôm nay trước khi chuyển phòng ban");
            }
            if (!dataScopeService.canAccessDepartment(nextDepartmentId, "user:update")) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Phòng ban mới ngoài phạm vi cập nhật");
            }
            Department nextDept = departmentRepository.findById(nextDepartmentId)
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Phòng ban không tồn tại"));
            if (nextDept.getDomain() == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Tài khoản nghiệp vụ phải thuộc phòng ban có domain hợp lệ");
            }
            existingUser.setDepartmentEntity(nextDept);
            existingUser.setDepartment(nextDept.getDepartmentName());
        } else if (userDetails.getDepartment() != null && !userDetails.getDepartment().isBlank()) {
            existingUser.setDepartment(userDetails.getDepartment());
        }
        if (userDetails.getJobTitleEntity() != null && userDetails.getJobTitleEntity().getId() != null) {
            existingUser.setJobTitleEntity(jobTitleRepository.findById(userDetails.getJobTitleEntity().getId())
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Chức danh không tồn tại")));
        } else if (userDetails.getJobTitle() != null && !userDetails.getJobTitle().isBlank()) {
            existingUser.setJobTitleEntity(resolveOrCreateJobTitle(userDetails.getJobTitle()));
        }
        if (userDetails.getBranch() != null && userDetails.getBranch().getId() != null) {
            existingUser.setBranch(branchRepository.findById(userDetails.getBranch().getId())
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Chi nhánh không tồn tại")));
        }
        if (existingUser.getDepartmentEntity() != null && existingUser.getDepartmentEntity().getBranch() != null
                && (existingUser.getBranch() == null || !existingUser.getDepartmentEntity().getBranch().getId()
                        .equals(existingUser.getBranch().getId())))
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phòng ban không thuộc chi nhánh làm việc");

        // Các trường tài chính legacy trong payload bị bỏ qua. Quyết định lương và
        // chính sách phụ cấp/bảo hiểm có workflow độc lập và ngày hiệu lực riêng.

        boolean canEditBank = operator.getId().equals(existingUser.getId())
                || dataScopeService.authorize("user:read_bank_details",
                        dataScopeService.createResourceContext(existingUser));
        if (canEditBank) {
            if (userDetails.getBankAccountNumber() != null) {
                existingUser.setBankAccountNumber(userDetails.getBankAccountNumber());
            }
            if (userDetails.getBankAccountName() != null) {
                existingUser.setBankAccountName(userDetails.getBankAccountName());
            }
            if (userDetails.getBankName() != null) {
                existingUser.setBankName(userDetails.getBankName());
            }
            if (userDetails.getBankBin() != null) {
                existingUser.setBankBin(userDetails.getBankBin());
            }
        }

        if (userDetails.getStatus() != null) {
            existingUser.setStatus(userDetails.getStatus());
        }

        if (userDetails.getAvatarBase64() != null && !userDetails.getAvatarBase64().isBlank()) {
            if (!dataScopeService.canAccessUser(existingUser.getId(), "face:manage")) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                        "Bạn không có quyền cập nhật ảnh khuôn mặt cho nhân viên này!");
            }
            enrollFaceFromBase64(existingUser, userDetails.getAvatarBase64());
            faceUpdated = true;
        }

        User updatedUser = userRepository.save(existingUser);
        Long newTitleId = updatedUser.getJobTitleEntity() == null ? null : updatedUser.getJobTitleEntity().getId();
        Long newBranchId = updatedUser.getBranch() == null ? null : updatedUser.getBranch().getId();
        if ((!java.util.Objects.equals(oldTitleId, newTitleId)
                || !java.util.Objects.equals(oldDepartmentId, updatedUser.getDepartmentId())
                || !java.util.Objects.equals(oldBranchId, newBranchId))
                && updatedUser.getSystemRoles() != null && updatedUser.getSystemRoles().size() == 1) {
            rbacService.assignRolesToUser(1L, updatedUser.getId(),
                    Set.of(updatedUser.getSystemRoles().iterator().next().getId()), operator);
        }
        if (!java.util.Objects.equals(oldTitleId, newTitleId)
                || !java.util.Objects.equals(oldBranchId, newBranchId)) {
            compensationAdministrationService.recordAssignment(updatedUser, operator, LocalDate.now());
        }
        auditLogService.record(
                "UPDATE_USER",
                "User",
                updatedUser.getId(),
                operator,
                oldValues,
                describeUser(updatedUser));
        Set<String> changedFields = new LinkedHashSet<>();
        if (!java.util.Objects.equals(oldFullName, updatedUser.getFullName())) changedFields.add("fullName");
        if (!java.util.Objects.equals(oldPersonalEmail, updatedUser.getPersonalEmail())) changedFields.add("personalEmail");
        if (!java.util.Objects.equals(oldPhone, updatedUser.getPhoneNumber())) changedFields.add("phoneNumber");
        if (!java.util.Objects.equals(oldCitizenId, updatedUser.getCitizenId())) changedFields.add("citizenId");
        if (!java.util.Objects.equals(oldDob, updatedUser.getDateOfBirth())) changedFields.add("dateOfBirth");
        if (!java.util.Objects.equals(oldGender, updatedUser.getGender())) changedFields.add("gender");
        if (!java.util.Objects.equals(oldDepartmentId, updatedUser.getDepartmentId())) changedFields.add("department");
        if (!java.util.Objects.equals(oldBranchId, newBranchId)) changedFields.add("branch");
        if (!java.util.Objects.equals(oldTitleId, newTitleId) || !java.util.Objects.equals(oldJobTitle, updatedUser.getJobTitle())) changedFields.add("jobTitle");
        if (faceUpdated) changedFields.add("faceId");
        notifyHandoffAutoResolved(updatedUser.getId(), changedFields, operator);
        return ResponseEntity.ok(
                ApiResponse.success("Cập nhật thông tin nhân viên thành công!", toProjectedDTO(operator, updatedUser)));
    }

    private void notifyHandoffAutoResolved(Long targetUserId, Set<String> changedFields, User operator) {
        if (chatbotHandoffService == null || changedFields == null || changedFields.isEmpty()) {
            return;
        }
        try {
            chatbotHandoffService.autoResolveMatchingHandoffs(targetUserId, changedFields, operator);
        } catch (Exception e) {
            log.warn("Bỏ qua lỗi tự động đối chiếu yêu cầu hỗ trợ cho user {}: {}", targetUserId, e.getMessage());
        }
    }

    // API 5: Xóa nhân viên
    @Transactional
    @DeleteMapping("/users/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteUser(@PathVariable Long id) {
        User operator = authenticatedUserService.getCurrentUser();
        Optional<User> userOpt = userRepository.findById(id);

        if (userOpt.isEmpty()) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }

        User user = userOpt.get();
        if (!dataScopeService.canAccessUser(user.getId(), "user:delete")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xóa nhân viên ngoài phạm vi quản lý!");
        }
        if ("admin@congty.com".equalsIgnoreCase(user.getEmail())) {
            throw new AppException(ErrorCode.CANNOT_DELETE_ADMIN);
        }

        String oldValues = describeUser(user);

        user.setStatus(AccountStatus.INACTIVE);
        userRepository.save(user);

        auditLogService.record(
                "DEACTIVATE_USER",
                "User",
                id,
                operator,
                oldValues,
                describeUser(user));

        return ResponseEntity
                .ok(ApiResponse.successMessage("Đã chuyển hồ sơ nhân viên sang ngừng hoạt động, giữ nguyên lịch sử."));
    }

    private com.attendance.module.auth.model.JobTitle resolveOrCreateJobTitle(String rawJobTitle) {
        if (rawJobTitle == null || rawJobTitle.isBlank()) {
            return null;
        }
        String trimmed = rawJobTitle.trim();
        return jobTitleRepository.findFirstByTitleNameIgnoreCase(trimmed)
                .or(() -> jobTitleRepository.findByTitleCode(trimmed.toUpperCase(java.util.Locale.ROOT)))
                .orElseGet(() -> {
                    String normalized = java.text.Normalizer.normalize(
                            trimmed.replace('Đ', 'D').replace('đ', 'd'),
                            java.text.Normalizer.Form.NFD)
                            .replaceAll("\\p{M}+", "")
                            .toUpperCase(java.util.Locale.ROOT)
                            .replaceAll("[^A-Z0-9]+", "_")
                            .replaceAll("^_+|_+$", "");
                    if (normalized.isEmpty()) {
                        normalized = "CUSTOM_TITLE";
                    }
                    if (normalized.length() > 42) {
                        normalized = normalized.substring(0, 42).replaceAll("_+$", "");
                    }
                    String uniqueCode = normalized;
                    int suffix = 2;
                    while (jobTitleRepository.existsByTitleCode(uniqueCode)) {
                        uniqueCode = normalized + "_" + suffix++;
                    }
                    return jobTitleRepository.save(com.attendance.module.auth.model.JobTitle.builder()
                            .titleCode(uniqueCode)
                            .titleName(trimmed)
                            .level(1)
                            .defaultRole(UserRole.EMPLOYEE.value())
                            .status(AccountStatus.ACTIVE)
                            .build());
                });
    }

    private String generateSmartEmployeeCode(String department, com.attendance.module.auth.model.JobTitle jobTitle) {
        String deptPrefix = "NV";
        if (jobTitle != null && ("DIRECTOR".equalsIgnoreCase(jobTitle.getTitleCode())
                || "CEO".equalsIgnoreCase(jobTitle.getTitleCode())
                || (jobTitle.getTitleName() != null && jobTitle.getTitleName().toLowerCase().contains("giám đốc")))) {
            deptPrefix = "GD";
        } else if (department != null) {
            String norm = department.toLowerCase();
            if (norm.contains("vận hành"))
                deptPrefix = "VH";
            else if (norm.contains("kỹ thuật") || norm.contains("kĩ thuật"))
                deptPrefix = "KT";
            else if (norm.contains("nhân sự"))
                deptPrefix = "NS";
            else if (norm.contains("kinh doanh"))
                deptPrefix = "KD";
            else if (norm.contains("kế toán") || norm.contains("tài chính"))
                deptPrefix = "TC";
        }

        String yearSuffix = String.valueOf(java.time.Year.now().getValue()).substring(2);
        String searchPrefix = deptPrefix + yearSuffix;

        Optional<User> lastUser = userRepository
                .findTopByEmployeeCodeStartingWithOrderByEmployeeCodeDesc(searchPrefix);

        int nextSequence = 1;

        if (lastUser.isPresent() && lastUser.get().getEmployeeCode() != null) {
            String lastCode = lastUser.get().getEmployeeCode();
            try {
                String lastSequenceStr = lastCode.substring(searchPrefix.length());
                nextSequence = Integer.parseInt(lastSequenceStr) + 1;
            } catch (NumberFormatException e) {
                // Bỏ qua lỗi format
            }
        }

        return searchPrefix + String.format("%03d", nextSequence);
    }

    private String normalizeFilter(String value) {
        if (value == null || value.trim().isEmpty() || "undefined".equalsIgnoreCase(value.trim())) {
            return null;
        }
        return value.trim();
    }

    private String describeUser(User user) {
        if (user == null) {
            return null;
        }

        return String.format(
                "FullName: %s, Email: %s, EmployeeCode: %s, Role: %s, Department: %s, Status: %s",
                user.getFullName(),
                user.getEmail(),
                user.getEmployeeCode(),
                user.getRole(),
                user.getDepartment(),
                user.getStatus());
    }
}
