package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.UserResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Attendance;
import com.attendance.model.AuditLog;
import com.attendance.model.LeaveRequest;
import com.attendance.model.User;
import com.attendance.model.UserRole;
import com.attendance.model.AccountStatus;
import com.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.AuditLogRepository;
import com.attendance.repository.LeaveRequestRepository;
import com.attendance.repository.ShiftChangeRequestRepository;
import com.attendance.repository.ShiftRepository;
import com.attendance.repository.UserRepository;
import com.attendance.service.AppUrlService;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.EmailService;
import com.attendance.service.FaceAiClient;
import com.attendance.service.FileStorageService;
import com.attendance.service.PasswordResetTokenService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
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

@RestController
@RequestMapping("/api/v1/admin")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class AdminController {

    private final UserRepository userRepository;
    private final AttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceCorrectionRepository attendanceCorrectionRepository;
    private final ShiftChangeRequestRepository shiftChangeRequestRepository;
    private final ShiftRepository shiftRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogRepository auditLogRepository;
    private final AuditLogService auditLogService;
    private final AuthenticatedUserService authenticatedUserService;
    private final EmailService emailService;
    private final FaceAiClient faceAiClient;
    private final PasswordResetTokenService passwordResetTokenService;
    private final AppUrlService appUrlService;
    private final FileStorageService fileStorageService;
    private final com.attendance.repository.BranchRepository branchRepository;
    private final com.attendance.repository.DepartmentRepository departmentRepository;
    private final com.attendance.repository.JobTitleRepository jobTitleRepository;
    private final com.attendance.service.DataScopeService dataScopeService;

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
            @RequestParam(defaultValue = "200") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        List<AuditLog> logs = auditLogRepository.searchAuditLogs(
                dataScopeService.currentTenantId(),
                normalizeFilter(action),
                normalizeFilter(entityName),
                normalizeFilter(performedBy),
                PageRequest.of(0, safeLimit));
        return ResponseEntity.ok(ApiResponse.success(logs));
    }

    // API 1: Tạo mới nhân viên
    @PostMapping("/users")
    public ResponseEntity<ApiResponse<UserResponseDTO>> createUser(@RequestBody User user, HttpServletRequest request) {
        User operator = authenticatedUserService.getCurrentUser();
        if (user.getTenantId() != null && !user.getTenantId().equals(operator.getTenantId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không được tạo người dùng sang tenant khác.");
        }
        user.setTenantId(operator.getTenantId());
        if (user.getEmail() != null) {
            user.setEmail(user.getEmail().trim().toLowerCase());
        }
        if (user.getEmail() != null && userRepository.findByEmailIgnoreCase(user.getEmail()).isPresent()) {
            throw new AppException(ErrorCode.USER_EMAIL_EXISTS);
        }
        if (user.getRole() == null || user.getRole().isEmpty()) {
            user.setRole(UserRole.EMPLOYEE.value());
        }
        if (user.getStatus() == null || user.getStatus().isEmpty()) {
            user.setStatus(AccountStatus.ACTIVE.value());
        }

        if (user.getShift() == null) {
            com.attendance.model.Shift defaultShift = new com.attendance.model.Shift();
            defaultShift.setId(1L);
            user.setShift(defaultShift);
        }

        if (user.getBranch() == null || user.getBranch().getId() == null) {
            branchRepository.findById(1L).ifPresent(user::setBranch);
        } else {
            branchRepository.findById(user.getBranch().getId()).ifPresent(user::setBranch);
        }

        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getId() != null) {
            departmentRepository.findById(user.getDepartmentEntity().getId()).ifPresent(user::setDepartmentEntity);
        } else if (user.getDepartment() != null && !user.getDepartment().isBlank()) {
            departmentRepository.findByDepartmentCode(user.getDepartment().trim().toUpperCase())
                    .ifPresent(user::setDepartmentEntity);
        }

        if (user.getJobTitleEntity() != null && user.getJobTitleEntity().getId() != null) {
            jobTitleRepository.findById(user.getJobTitleEntity().getId()).ifPresent(jt -> {
                user.setJobTitleEntity(jt);
                if (user.getRole() == null || user.getRole().isEmpty() || UserRole.fromValue(user.getRole()) == UserRole.EMPLOYEE) {
                    if (jt.getDefaultRole() != null) {
                        user.setRole(jt.getDefaultRole());
                    }
                }
            });
        } else if (user.getJobTitle() != null && !user.getJobTitle().isBlank()) {
            jobTitleRepository.findByTitleCode(user.getJobTitle().trim().toUpperCase())
                    .ifPresent(jt -> {
                        user.setJobTitleEntity(jt);
                        if (user.getRole() == null || user.getRole().isEmpty() || UserRole.fromValue(user.getRole()) == UserRole.EMPLOYEE) {
                            if (jt.getDefaultRole() != null) {
                                user.setRole(jt.getDefaultRole());
                            }
                        }
                    });
        }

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
        // GẮN MÃ THÔNG MINH CHO USER
        String newSmartCode = generateSmartEmployeeCode(user.getDepartment());
        user.setEmployeeCode(newSmartCode);
        String resetToken = passwordResetTokenService.issueResetToken(user, Duration.ofDays(7));

        User savedUser = userRepository.save(user);

        try {
            emailService.sendWelcomeEmail(
                    savedUser.getEmail(),
                    savedUser.getFullName(),
                    resetToken,
                    appUrlService.resolveBaseUrl(request));
            System.out.println("-> Đã gửi thư chào mừng thành công tới: " + savedUser.getEmail());
        } catch (Exception e) {
            System.out.println("-> Tạo tài khoản thành công nhưng gửi email bị lỗi: " + e.getMessage());
        }

        auditLogService.record(
                "CREATE_USER",
                "User",
                savedUser.getId(),
                operator,
                null,
                describeUser(savedUser));

        return ResponseEntity.ok(ApiResponse.success("Tạo nhân viên mới thành công!", UserResponseDTO.fromEntity(savedUser)));
    }

    // API 2: Lấy dữ liệu thống kê
    @GetMapping("/dashboard/summary")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getDashboardSummary() {
        Date today = Date.valueOf(LocalDate.now());
        java.util.Set<Long> visibleUserIds = dataScopeService.visibleUserIds();
        List<Attendance> todayLogs = visibleUserIds.isEmpty() ? List.of()
                : attendanceRepository.findByTenantIdAndDateAndUserIdIn(
                        dataScopeService.currentTenantId(), today, visibleUserIds);
        long totalEmployees = userRepository.findByTenantIdAndIdIn(
                dataScopeService.currentTenantId(), visibleUserIds).stream()
                .filter(u -> UserRole.fromValue(u.getRole()) == UserRole.EMPLOYEE)
                .filter(u -> AccountStatus.fromValue(u.getStatus()) != AccountStatus.INACTIVE).count();
        long checkedInCount = todayLogs.stream().filter(a -> a.getCheckInTime() != null).count();
        long lateCount = todayLogs.stream().filter(a -> a.getStatus() == com.attendance.model.AttendanceStatus.LATE
                || a.getStatus() == com.attendance.model.AttendanceStatus.LATE_AND_EARLY_LEAVE).count();

        Map<String, Object> summary = new HashMap<>();
        summary.put("totalEmployees", totalEmployees);
        summary.put("checkedIn", checkedInCount);
        summary.put("lateCount", lateCount);
        summary.put("logs", todayLogs);
        return ResponseEntity.ok(ApiResponse.success(summary));
    }

    // API 3: Lấy danh sách nhân viên
    @GetMapping("/users/all")
    public ResponseEntity<ApiResponse<List<UserResponseDTO>>> getAllUsers() {
        List<User> employees = userRepository.findByTenantIdAndIdIn(
                dataScopeService.currentTenantId(), dataScopeService.visibleUserIds());
        List<UserResponseDTO> safeUsers = employees.stream()
                .filter(u -> AccountStatus.fromValue(u.getStatus()) != AccountStatus.INACTIVE)
                .map(UserResponseDTO::fromEntity)
                .toList();
        return ResponseEntity.ok(ApiResponse.success(safeUsers));
    }

    // API 4: Cập nhật thông tin nhân viên
    @PutMapping("/users/{id}")
    public ResponseEntity<ApiResponse<UserResponseDTO>> updateUser(@PathVariable Long id, @RequestBody User userDetails) {
        User operator = authenticatedUserService.getCurrentUser();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }

        User existingUser = userOpt.get();
        if (!dataScopeService.canAccessUser(existingUser.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền cập nhật nhân viên ngoài phạm vi quản lý!");
        }
        String oldValues = describeUser(existingUser);
        existingUser.setFullName(userDetails.getFullName());
        if (userDetails.getEmail() != null) {
            existingUser.setEmail(userDetails.getEmail().trim().toLowerCase());
        }

        if (userDetails.getRole() != null && !userDetails.getRole().isEmpty()) {
            existingUser.setRole(UserRole.fromValue(userDetails.getRole()).value());
        }
        if (userDetails.getDepartmentEntity() != null && userDetails.getDepartmentEntity().getId() != null) {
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
        if (userDetails.getBaseSalary() != null) {
            existingUser.setBaseSalary(userDetails.getBaseSalary());
        }
        if (userDetails.getShift() != null && userDetails.getShift().getId() != null) {
            com.attendance.model.Shift updatedShift = shiftRepository.findById(userDetails.getShift().getId())
                    .orElse(null);
            if (updatedShift != null) {
                existingUser.setShift(updatedShift);
            }
        }
        if (userDetails.getStatus() != null) {
            existingUser.setStatus(AccountStatus.fromValue(userDetails.getStatus()).value());
        }

        User updatedUser = userRepository.save(existingUser);
        auditLogService.record(
                "UPDATE_USER",
                "User",
                updatedUser.getId(),
                operator,
                oldValues,
                describeUser(updatedUser));
        return ResponseEntity.ok(ApiResponse.success("Cập nhật thông tin nhân viên thành công!", UserResponseDTO.fromEntity(updatedUser)));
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

    private String generateSmartEmployeeCode(String department) {
        String deptPrefix = "NV";
        if (department != null) {
            if (department.equalsIgnoreCase("Phòng Kĩ Thuật"))
                deptPrefix = "KT";
            else if (department.equalsIgnoreCase("Phòng Nhân sự"))
                deptPrefix = "NS";
            else if (department.equalsIgnoreCase("Phòng Kinh doanh"))
                deptPrefix = "KD";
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
