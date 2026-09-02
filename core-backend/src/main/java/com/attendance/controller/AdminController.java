package com.attendance.controller;

import com.attendance.model.User;
import com.attendance.dto.UserResponseDTO;
import com.attendance.model.Attendance;
import com.attendance.model.LeaveRequest;
import java.util.List;
import com.attendance.repository.AuditLogRepository;
import com.attendance.repository.UserRepository;
import com.attendance.repository.AttendanceRepository;
import com.attendance.service.EmailService;
import com.attendance.service.FaceAiClient;
import com.attendance.service.AppUrlService;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.PasswordResetTokenService;
import com.attendance.service.FileStorageService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.annotation.Transactional;

import jakarta.servlet.http.HttpServletRequest;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/admin")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
public class AdminController {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @Autowired
    private com.attendance.repository.LeaveRequestRepository leaveRequestRepository;

    @Autowired
    private com.attendance.repository.AttendanceCorrectionRepository attendanceCorrectionRepository;

    @Autowired
    private com.attendance.repository.ShiftChangeRequestRepository shiftChangeRequestRepository;

    @Autowired
    private com.attendance.repository.ShiftRepository shiftRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private AuthenticatedUserService authenticatedUserService;

    @Autowired
    private EmailService emailService;

    @Autowired
    private FaceAiClient faceAiClient;

    @Autowired
    private PasswordResetTokenService passwordResetTokenService;

    @Autowired
    private AppUrlService appUrlService;

    @Autowired
    private FileStorageService fileStorageService;

    @PostMapping("/face/extract")
    public ResponseEntity<?> extractFace(@RequestParam("image") MultipartFile image) {
        try {
            if (image == null || image.isEmpty()) {
                return ResponseEntity.badRequest().body("Vui long tai anh len!");
            }
            return ResponseEntity.ok(faceAiClient.extractFace(image));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Loi AI Service: " + e.getMessage());
        }
    }

    @GetMapping("/audit-logs")
    public ResponseEntity<?> getAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityName,
            @RequestParam(required = false) String performedBy,
            @RequestParam(defaultValue = "200") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        return ResponseEntity.ok(auditLogRepository.searchAuditLogs(
                normalizeFilter(action),
                normalizeFilter(entityName),
                normalizeFilter(performedBy),
                PageRequest.of(0, safeLimit)));
    }

    // API 1: Tạo mới nhân viên
    @PostMapping("/users")
    public ResponseEntity<?> createUser(@RequestBody User user, HttpServletRequest request) {
        try {
            User operator = authenticatedUserService.getCurrentUser();
            if (user.getEmail() != null) {
                user.setEmail(user.getEmail().trim().toLowerCase());
            }
            if (user.getEmail() != null && userRepository.findByEmailIgnoreCase(user.getEmail()).isPresent()) {
                return ResponseEntity.badRequest().body("Lỗi: Email này đã tồn tại trong hệ thống!");
            }
            if (user.getRole() == null || user.getRole().isEmpty()) {
                user.setRole("ROLE_EMPLOYEE");
            }
            if (user.getStatus() == null || user.getStatus().isEmpty()) {
                user.setStatus("ACTIVE");
            }

            if (user.getShift() == null) {
                com.attendance.model.Shift defaultShift = new com.attendance.model.Shift();
                defaultShift.setId(1L);
                user.setShift(defaultShift);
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
            // THÊM MỚI Ở ĐÂY: GỌI HÀM SINH MÃ VÀ GẮN VÀO USER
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

            return ResponseEntity.ok(UserResponseDTO.fromEntity(savedUser));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi: " + e.getMessage());
        }
    }

    // API 2: Lấy dữ liệu thống kê
    @GetMapping("/dashboard/summary")
    public ResponseEntity<?> getDashboardSummary() {
        try {
            Date today = Date.valueOf(LocalDate.now());
            List<Attendance> todayLogs = attendanceRepository.findByDate(today);
            long totalEmployees = userRepository.countByRole("ROLE_EMPLOYEE");
            long checkedInCount = todayLogs.stream().filter(a -> a.getCheckInTime() != null).count();
            long lateCount = todayLogs.stream().filter(a -> "LATE".equals(a.getStatus())).count();

            Map<String, Object> summary = new HashMap<>();
            summary.put("totalEmployees", totalEmployees);
            summary.put("checkedIn", checkedInCount);
            summary.put("lateCount", lateCount);
            summary.put("logs", todayLogs);
            return ResponseEntity.ok(summary);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi tải dữ liệu: " + e.getMessage());
        }
    }

    // API 3: Lấy danh sách nhân viên
    @GetMapping("/users/all")
    public ResponseEntity<?> getAllUsers() {
        try {
            List<User> employees = userRepository.findAll();
            List<UserResponseDTO> safeUsers = employees.stream()
                    .filter(u -> !"INACTIVE".equals(u.getStatus()))
                    .map(UserResponseDTO::fromEntity)
                    .toList();
            return ResponseEntity.ok(safeUsers);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi: " + e.getMessage());
        }
    }

    // API 4: Cập nhật thông tin nhân viên
    @PutMapping("/users/{id}")
    public ResponseEntity<?> updateUser(@PathVariable Long id, @RequestBody User userDetails) {
        try {
            User operator = authenticatedUserService.getCurrentUser();
            Optional<User> userOpt = userRepository.findById(id);
            if (userOpt.isPresent()) {
                User existingUser = userOpt.get();
                String oldValues = describeUser(existingUser);
                existingUser.setFullName(userDetails.getFullName());
                if (userDetails.getEmail() != null) {
                    existingUser.setEmail(userDetails.getEmail().trim().toLowerCase());
                }

                if (userDetails.getRole() != null && !userDetails.getRole().isEmpty()) {
                    existingUser.setRole(userDetails.getRole());
                }
                if (userDetails.getDepartment() != null) {
                    existingUser.setDepartment(userDetails.getDepartment());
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
                    existingUser.setStatus(userDetails.getStatus());
                }

                User updatedUser = userRepository.save(existingUser);
                auditLogService.record(
                        "UPDATE_USER",
                        "User",
                        updatedUser.getId(),
                        operator,
                        oldValues,
                        describeUser(updatedUser));
                return ResponseEntity.ok(UserResponseDTO.fromEntity(updatedUser));
            }
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi khi cập nhật: " + e.getMessage());
        }
    }

    // API 5: Xóa nhân viên
    @Transactional
    @DeleteMapping("/users/{id}")
    public ResponseEntity<?> deleteUser(@PathVariable Long id) {
        try {
            User operator = authenticatedUserService.getCurrentUser();
            Optional<User> userOpt = userRepository.findById(id);

            if (userOpt.isPresent()) {
                User user = userOpt.get();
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

                return ResponseEntity.ok("Đã xóa nhân viên và dọn dẹp toàn bộ dữ liệu thành công!");
            }
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi khi xóa nhân viên: " + e.getMessage());
        }
    }

    // ==========================================
    // HÀM HỖ TRỢ ĐẶT Ở CUỐI CÙNG
    // ==========================================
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

        java.util.Optional<com.attendance.model.User> lastUser = userRepository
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
