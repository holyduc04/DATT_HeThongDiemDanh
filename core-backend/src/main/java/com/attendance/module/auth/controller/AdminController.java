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
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.auth.model.User;
import com.attendance.enums.UserRole;
import com.attendance.enums.AccountStatus;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.schedule.repository.ShiftChangeRequestRepository;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class AdminController {

    private final UserRepository userRepository;
    private final com.attendance.module.schedule.repository.UserShiftScheduleRepository scheduleRepository;
    private final AttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceCorrectionRepository attendanceCorrectionRepository;
    private final ShiftChangeRequestRepository shiftChangeRequestRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogRepository auditLogRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;
    private final EmailService emailService;
    private final FaceAiClient faceAiClient;
    private final PasswordResetTokenService passwordResetTokenService;
    private final AppUrlService appUrlService;
    private final FileStorageService fileStorageService;
    private final com.attendance.module.auth.repository.BranchRepository branchRepository;
    private final com.attendance.module.auth.repository.DepartmentRepository departmentRepository;
    private final com.attendance.module.auth.repository.JobTitleRepository jobTitleRepository;
    private final com.attendance.module.auth.service.DataScopeService dataScopeService;
    private final SystemRoleRepository systemRoleRepository;
    private final RbacService rbacService;
    private final com.attendance.module.payroll.repository.EmploymentProfileRepository employmentProfileRepository;
    private final com.attendance.module.payroll.service.CompensationAdministrationService compensationAdministrationService;
    private final com.attendance.module.system.service.MailProvisioningService mailProvisioningService;

    @PostMapping("/face/extract")
    public ResponseEntity<ApiResponse<Map<String, Object>>> extractFace(@RequestParam("image") MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Vui lòng tải ảnh lên!");
        }
        try {
            return ResponseEntity.ok(ApiResponse.success("Trích xuất khuôn mặt thành công!", faceAiClient.extractFace(image)));
        } catch (Exception e) {
            throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE, "Lỗi AI Service: " + e.getMessage());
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
        List<AuditLog> logs = auditLogRepository.searchAuditLogs(normalizeFilter(action), normalizeFilter(entityName), normalizeFilter(performedBy), PageRequest.of(safePage, safeLimit));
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

        // Hồ sơ nhân sự không phải thao tác phân ca, kể cả khi client gửi shift.
        user.setShift(null);
        // Tài khoản không phải nơi xác lập lương, phụ cấp hoặc căn cứ đóng bảo hiểm.
        user.setBaseSalary(null);
        user.setInsuranceSalary(null);
        user.setResponsibilityAllowance(null);
        user.setOtherAllowance(null);

        // 1. Phân giải Chi nhánh
        if (user.getBranch() == null || user.getBranch().getId() == null) {
            branchRepository.findById(1L).ifPresent(user::setBranch);
        } else {
            branchRepository.findById(user.getBranch().getId()).ifPresent(user::setBranch);
        }

        // 2. Phân giải Chức danh
        if (user.getJobTitleEntity() != null && user.getJobTitleEntity().getId() != null) {
            jobTitleRepository.findById(user.getJobTitleEntity().getId()).ifPresent(user::setJobTitleEntity);
        } else if (user.getJobTitle() != null && !user.getJobTitle().isBlank()) {
            jobTitleRepository.findByTitleCode(user.getJobTitle().trim().toUpperCase())
                    .ifPresent(user::setJobTitleEntity);
        }

        // 3. Phân giải Phòng ban theo mô hình phân cấp:
        // Giám đốc (DIRECTOR/CEO) KHÔNG cần thuộc phòng ban nào (department_id = null)
        boolean isDirector = user.getJobTitleEntity() != null && (
                "DIRECTOR".equalsIgnoreCase(user.getJobTitleEntity().getTitleCode())
                || "CEO".equalsIgnoreCase(user.getJobTitleEntity().getTitleCode())
                || (user.getJobTitleEntity().getTitleName() != null && user.getJobTitleEntity().getTitleName().toLowerCase().contains("giám đốc"))
        );

        if (isDirector) {
            user.setDepartmentEntity(null);
            user.setDepartment(null);
        } else {
            if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getId() != null) {
                departmentRepository.findById(user.getDepartmentEntity().getId()).ifPresent(user::setDepartmentEntity);
            } else if (user.getDepartment() != null && !user.getDepartment().isBlank()) {
                departmentRepository.findByDepartmentCode(user.getDepartment().trim().toUpperCase())
                        .ifPresent(user::setDepartmentEntity);
            }
            if (user.getDepartmentEntity() != null) {
                user.setDepartment(user.getDepartmentEntity().getDepartmentName());
                if (user.getBranch() != null && user.getDepartmentEntity().getBranch() != null
                        && !user.getDepartmentEntity().getBranch().getId().equals(user.getBranch().getId())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Phòng ban được chọn không thuộc chi nhánh làm việc!");
                }
            }
            boolean isStandardTitle = user.getJobTitleEntity() != null && (
                    "DEPT_HEAD".equalsIgnoreCase(user.getJobTitleEntity().getTitleCode())
                    || "SPECIALIST".equalsIgnoreCase(user.getJobTitleEntity().getTitleCode())
                    || "OFFICIAL_STAFF".equalsIgnoreCase(user.getJobTitleEntity().getTitleCode())
            );
            if (isStandardTitle && user.getDepartmentEntity() == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Nhân sự thuộc chức danh này bắt buộc phải thuộc một phòng ban của chi nhánh!");
            }
        }

        // GẮN MÃ THÔNG MINH CHO USER TRƯỚC ĐỂ PHỤC VỤ CẤP PHÁT EMAIL
        String newSmartCode = generateSmartEmployeeCode(user.getDepartment(), user.getJobTitleEntity());
        user.setEmployeeCode(newSmartCode);

        // Tự động cấp phát Email công ty nếu không truyền thủ công
        if (user.getEmail() == null || user.getEmail().isBlank()) {
            com.attendance.module.system.service.MailProvisioningService.ProvisionResult mailResult =
                    mailProvisioningService.provisionMailbox(user.getFullName(), newSmartCode);
            user.setEmail(mailResult.getAssignedEmail());
        } else {
            user.setEmail(user.getEmail().trim().toLowerCase());
        }
        if (user.getEmail() != null && userRepository.findByEmailIgnoreCase(user.getEmail()).isPresent()) {
            throw new AppException(ErrorCode.USER_EMAIL_EXISTS);
        }
        // Fallback an toàn khi chức danh không có role mặc định hợp lệ.
        user.setRole(UserRole.EMPLOYEE.value());
        if (user.getStatus() == null) {
            user.setStatus(AccountStatus.ACTIVE);
        }

        String defaultRole = user.getJobTitleEntity() != null
                ? user.getJobTitleEntity().getDefaultRole()
                : UserRole.EMPLOYEE.value();
        String normalizedDefaultRole = defaultRole == null ? UserRole.EMPLOYEE.value() : defaultRole.trim().toUpperCase();
        String legacyRole = switch (normalizedDefaultRole) {
            case "ROLE_LINE_MANAGER" -> UserRole.MANAGER.value();
            case "ROLE_HR_PAYROLL" -> UserRole.PAYROLL_OFFICER.value();
            default -> UserRole.fromValue(normalizedDefaultRole).value();
        };
        user.setRole(legacyRole);

        // Mã hóa mật khẩu
        if (user.getPassword() == null || user.getPassword().isEmpty()) {
            user.setPassword(passwordEncoder.encode("123456"));
        } else {
            user.setPassword(passwordEncoder.encode(user.getPassword()));
        }
        user.setMustChangePassword(true);

        // --- LƯU ẢNH LÊN CLOUDINARY ---
        if (user.getAvatarBase64() != null && !user.getAvatarBase64().isEmpty()) {
            try {
                String secureUrl = fileStorageService.saveSnapshot(user.getAvatarBase64(), "avatar",
                        System.currentTimeMillis());
                user.setAvatarPath(secureUrl); // Lưu đường dẫn Cloudinary vào DB

                // --- BỔ SUNG: TRÍCH XUẤT KHUÔN MẶT BẰNG AI ---
                Map<String, Object> aiResult = faceAiClient.extractFaceBase64(user.getAvatarBase64());
                if (aiResult != null && aiResult.get("face_encoding") != null) {
                    com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                    String jsonEncoding = mapper.writeValueAsString(aiResult.get("face_encoding"));
                    user.setFaceEncoding(jsonEncoding);
                }

            } catch (Exception e) {
                System.out.println("Lỗi khi lưu ảnh Avatar hoặc trích xuất khuôn mặt: " + e.getMessage());
            }
        }
        String resetToken = passwordResetTokenService.issueResetToken(user, Duration.ofDays(7));

        User savedUser = userRepository.save(user);

        LocalDate effectiveStartDate = user.getStartDate() != null ? user.getStartDate() : LocalDate.now();
        com.attendance.enums.EmploymentStatus effectiveStatus = user.getEmploymentStatus() != null
                ? user.getEmploymentStatus()
                : com.attendance.enums.EmploymentStatus.ACTIVE;

        compensationAdministrationService.recordAssignment(savedUser, operator, effectiveStartDate);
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
        String assignmentRoleCode = UserRole.MANAGER.value().equals(legacyRole)
                ? "ROLE_LINE_MANAGER"
                : legacyRole;
        Long initialRoleId = systemRoleRepository
                .findByRoleCode(assignmentRoleCode)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa cấu hình vai trò mặc định của chức danh."))
                .getId();
        rbacService.assignRolesToUser(1L, savedUser.getId(), Set.of(initialRoleId), operator);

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
                    System.out.println("-> Đã gửi thư chào mừng onboarding thành công tới email cá nhân: " + savedUser.getPersonalEmail());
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

        return ResponseEntity.ok(ApiResponse.success("Tạo nhân viên mới thành công!", toProjectedDTO(operator, savedUser)));
    }

    private User getCurrentUserSafely() {
        try {
            return authenticatedUserService.getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }

    private UserResponseDTO toProjectedDTO(User operator, User targetUser) {
        if (targetUser == null) return null;
        if (operator == null) {
            return UserResponseDTO.fromEntity(targetUser);
        }
        boolean isSelf = operator.getId() != null && operator.getId().equals(targetUser.getId());

        boolean canViewFullBank = isSelf;

        if (dataScopeService != null) {
            ResourceContext res = dataScopeService.createResourceContext(targetUser);
            if (!canViewFullBank) {
                canViewFullBank = dataScopeService.authorize("user:read_bank_details", res);
            }
        }

        return UserResponseDTO.fromEntity(targetUser, false, canViewFullBank);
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
        Set<Long> visibleUserIds = dataScopeService.visibleUserIds();
        if (visibleUserIds == null || visibleUserIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success(Page.empty(pageable)));
        }

        Page<User> usersPage = userRepository.findUsersPaged(visibleUserIds, normalizeFilter(search), departmentId, branchId, normalizeFilter(status), pageable);

        User operator = getCurrentUserSafely();
        return ResponseEntity.ok(ApiResponse.success(usersPage.map(u -> toProjectedDTO(operator, u))));
    }

    // API 3: Lấy danh sách nhân viên
    @GetMapping("/users/all")
    public ResponseEntity<ApiResponse<List<UserResponseDTO>>> getAllUsers() {
        User operator = getCurrentUserSafely();
        List<User> employees = userRepository.findByIdIn(dataScopeService.visibleUserIds());
        List<UserResponseDTO> safeUsers = employees.stream()
                .filter(u -> u.getStatus() != AccountStatus.INACTIVE)
                .map(u -> toProjectedDTO(operator, u))
                .toList();
        return ResponseEntity.ok(ApiResponse.success(safeUsers));
    }

    // API 4: Cập nhật thông tin nhân viên
    @Transactional
    @PutMapping("/users/{id}")
    public ResponseEntity<ApiResponse<UserResponseDTO>> updateUser(@PathVariable Long id, @RequestBody User userDetails) {
        User operator = authenticatedUserService.getCurrentUser();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }

        User existingUser = userOpt.get();
        Long oldTitleId = existingUser.getJobTitleEntity() == null ? null : existingUser.getJobTitleEntity().getId();
        Long oldBranchId = existingUser.getBranch() == null ? null : existingUser.getBranch().getId();
        if (!dataScopeService.canAccessUser(existingUser.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền cập nhật nhân viên ngoài phạm vi quản lý!");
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
            if (!trimmedCitizenId.equals(existingUser.getCitizenId()) && userRepository.existsByCitizenId(trimmedCitizenId)) {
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

        if (userDetails.getRole() != null && !userDetails.getRole().isEmpty()) {
            existingUser.setRole(UserRole.fromValue(userDetails.getRole()).value());
        }
        if (userDetails.getDepartmentEntity() != null && userDetails.getDepartmentEntity().getId() != null) {
            Long nextDepartmentId = userDetails.getDepartmentEntity().getId();
            if (!nextDepartmentId.equals(existingUser.getDepartmentId())
                    && scheduleRepository.existsByUserIdAndScheduleDateGreaterThanEqual(
                            existingUser.getId(), Date.valueOf(LocalDate.now()))) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Cần hủy hoặc phân lại các ca từ hôm nay trước khi chuyển phòng ban");
            }
            departmentRepository.findById(userDetails.getDepartmentEntity().getId()).ifPresent(existingUser::setDepartmentEntity);
        } else if (userDetails.getDepartment() != null) {
            existingUser.setDepartment(userDetails.getDepartment());
        }
        if (userDetails.getJobTitleEntity() != null && userDetails.getJobTitleEntity().getId() != null) {
            jobTitleRepository.findById(userDetails.getJobTitleEntity().getId()).ifPresent(existingUser::setJobTitleEntity);
        } else if (userDetails.getJobTitle() != null) {
            existingUser.setJobTitle(userDetails.getJobTitle());
        }
        if (userDetails.getBranch() != null && userDetails.getBranch().getId() != null) {
            branchRepository.findById(userDetails.getBranch().getId()).ifPresent(existingUser::setBranch);
        }

        // Các trường tài chính legacy trong payload bị bỏ qua. Quyết định lương và
        // chính sách phụ cấp/bảo hiểm có workflow độc lập và ngày hiệu lực riêng.

        boolean canEditBank = operator.getId().equals(existingUser.getId()) 
                || dataScopeService.authorize("user:read_bank_details", dataScopeService.createResourceContext(existingUser));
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

        if (userDetails.getShift() != null && userDetails.getShift().getId() != null
                && (existingUser.getShift() == null
                || !userDetails.getShift().getId().equals(existingUser.getShift().getId()))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Phân ca phải thực hiện trong màn Phân công ca làm việc");
        }
        if (userDetails.getStatus() != null) {
            existingUser.setStatus(userDetails.getStatus());
        }

        User updatedUser = userRepository.save(existingUser);
        Long newTitleId = updatedUser.getJobTitleEntity() == null ? null : updatedUser.getJobTitleEntity().getId();
        Long newBranchId = updatedUser.getBranch() == null ? null : updatedUser.getBranch().getId();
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
        return ResponseEntity.ok(ApiResponse.success("Cập nhật thông tin nhân viên thành công!", toProjectedDTO(operator, updatedUser)));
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
        if (!dataScopeService.canAccessUser(user.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xóa nhân viên ngoài phạm vi quản lý!");
        }
        if ("admin@congty.com".equalsIgnoreCase(user.getEmail())) {
            throw new AppException(ErrorCode.CANNOT_DELETE_ADMIN);
        }

        String oldValues = describeUser(user);

        // --- Dọn dẹp ảnh ở Cloudinary ---
        fileStorageService.deleteFile(user.getAvatarPath());

        List<Attendance> attendances = attendanceRepository.findByUser(user);
        for (Attendance att : attendances) {
            fileStorageService.deleteFile(att.getSnapshotPath());
            fileStorageService.deleteFile(att.getSnapshotOutPath());
        }

        List<LeaveRequest> leaveRequests = leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(id);
        for (LeaveRequest lr : leaveRequests) {
            fileStorageService.deleteFile(lr.getAttachmentPath());
        }

        // --- HARD DELETE: Xóa dữ liệu liên quan ---
        attendanceCorrectionRepository.deleteByUserId(id);
        attendanceRepository.deleteByUserId(id);
        leaveRequestRepository.deleteByUserId(id);
        shiftChangeRequestRepository.deleteByUserId(id);

        userRepository.delete(user);

        auditLogService.record(
                "DELETE_USER",
                "User",
                id,
                operator,
                oldValues,
                "Deleted");

        return ResponseEntity.ok(ApiResponse.successMessage("Đã xóa nhân viên và dọn dẹp toàn bộ dữ liệu thành công!"));
    }

    private String generateSmartEmployeeCode(String department, com.attendance.module.auth.model.JobTitle jobTitle) {
        String deptPrefix = "NV";
        if (jobTitle != null && (
                "DIRECTOR".equalsIgnoreCase(jobTitle.getTitleCode())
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

        String shiftName = user.getShift() != null ? user.getShift().getShiftName() : null;
        Long shiftId = user.getShift() != null ? user.getShift().getId() : null;
        return String.format(
                "FullName: %s, Email: %s, EmployeeCode: %s, Role: %s, Department: %s, Status: %s, Shift: %s #%s",
                user.getFullName(),
                user.getEmail(),
                user.getEmployeeCode(),
                user.getRole(),
                user.getDepartment(),
                user.getStatus(),
                shiftName,
                shiftId);
    }
}
