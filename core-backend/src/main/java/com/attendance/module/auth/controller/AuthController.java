package com.attendance.module.auth.controller;

import com.attendance.module.auth.service.RbacService;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.auth.dto.UserResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.auth.model.User;
import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.security.JwtUtils;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.AppUrlService;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.auth.service.PasswordResetTokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/auth")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class AuthController {

    private static final Logger logger = LoggerFactory.getLogger(AuthController.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final AuthenticatedUserService authenticatedUserService;
    private final PasswordResetTokenService passwordResetTokenService;
    private final EmailService emailService;
    private final AppUrlService appUrlService;
    private final com.attendance.module.auth.service.RbacService rbacService;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<Map<String, Object>>> login(@RequestBody Map<String, String> credentials) {
        String email = credentials.get("email");
        String password = credentials.get("password");

        if (email != null) {
            email = email.trim().toLowerCase();
        }

        Optional<User> userOpt = (email == null || email.isBlank())
                ? Optional.empty()
                : userRepository.findByEmailIgnoreCase(email);

        if (userOpt.isPresent()) {
            User user = userOpt.get();

            if (user.getStatus() != AccountStatus.ACTIVE) {
                logger.warn("Login rejected for email: {}. Account status: {}", email, user.getStatus());
                throw new AppException(ErrorCode.ACCOUNT_LOCKED);
            }

            if (password != null && passwordEncoder.matches(password, user.getPassword())) {
                logger.info("Login successful for email: {}", email);
                return ResponseEntity.ok(ApiResponse.success("Đăng nhập thành công!", buildAuthSessionPayload(user)));
            } else {
                logger.warn("Login failed for email: {}. Password mismatch.", email);
            }
        } else {
            logger.warn("Login failed for email: {}. User not found in database.", email);
        }

        throw new AppException(ErrorCode.INVALID_CREDENTIALS);
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCurrentUserSession() {
        try {
            User user = authenticatedUserService.getCurrentUser();
            java.util.Set<String> roles = rbacService.getRoleCodesForUser(user);
            java.util.Set<String> permissions = rbacService.getPermissionsForUser(user);

            Map<String, Object> responseObj = new HashMap<>();
            responseObj.put("user", UserResponseDTO.fromEntity(user));
            responseObj.put("employeeCode", user.getEmployeeCode());
            responseObj.put("mustChangePassword", Boolean.TRUE.equals(user.getMustChangePassword()));
            responseObj.put("roles", roles);
            responseObj.put("permissions", permissions);

            return ResponseEntity.ok(ApiResponse.success(responseObj));
        } catch (Exception ex) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn!");
        }
    }

    @PostMapping("/change-password")
    public ResponseEntity<ApiResponse<Map<String, Object>>> changePassword(@RequestBody Map<String, String> payload) {
        User user = authenticatedUserService.getCurrentUser();
        String currentPassword = payload.get("currentPassword");
        String newPassword = payload.get("newPassword");
        String confirmPassword = payload.get("confirmPassword");

        String validationError = validateNewPassword(newPassword, confirmPassword);
        if (validationError != null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, validationError);
        }
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new AppException(ErrorCode.OLD_PASSWORD_INCORRECT);
        }
        if (passwordEncoder.matches(newPassword, user.getPassword())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mật khẩu mới phải khác mật khẩu hiện tại!");
        }

        updatePassword(user, newPassword);
        userRepository.save(user);
        return ResponseEntity.ok(ApiResponse.success("Đổi mật khẩu thành công!", buildAuthSessionPayload(user)));
    }

    private Map<String, Object> buildAuthSessionPayload(User user) {
        java.util.Set<String> roles = rbacService.getRoleCodesForUser(user);
        java.util.Set<String> permissions = rbacService.getPermissionsForUser(user);
        String token = jwtUtils.generateToken(user, roles, permissions);

        Map<String, Object> responseObj = new HashMap<>();
        responseObj.put("token", token);
        responseObj.put("user", UserResponseDTO.fromEntity(user));
        responseObj.put("employeeCode", user.getEmployeeCode());
        responseObj.put("mustChangePassword", Boolean.TRUE.equals(user.getMustChangePassword()));
        responseObj.put("roles", roles);
        responseObj.put("permissions", permissions);
        return responseObj;
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(@RequestBody Map<String, String> payload, HttpServletRequest request) {
        String email = payload.get("email");
        if (email != null && !email.isBlank()) {
            userRepository.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
                String token = passwordResetTokenService.issueResetToken(user, Duration.ofMinutes(30));
                userRepository.save(user);
                emailService.sendPasswordResetEmail(
                        user.getEmail(),
                        user.getFullName(),
                        token,
                        appUrlService.resolveBaseUrl(request));
            });
        }

        return ResponseEntity.ok(ApiResponse.successMessage("Nếu email tồn tại trong hệ thống, hướng dẫn đặt lại mật khẩu đã được gửi!"));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@RequestBody Map<String, String> payload) {
        String token = payload.get("token");
        String newPassword = payload.get("newPassword");
        String confirmPassword = payload.get("confirmPassword");

        String validationError = validateNewPassword(newPassword, confirmPassword);
        if (validationError != null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, validationError);
        }

        Optional<User> userOpt = token == null ? Optional.empty() : userRepository.findByResetToken(token);
        if (userOpt.isEmpty() || !passwordResetTokenService.isResetTokenValid(userOpt.get(), token)) {
            throw new AppException(ErrorCode.RESET_TOKEN_INVALID);
        }

        User user = userOpt.get();
        updatePassword(user, newPassword);
        userRepository.save(user);
        return ResponseEntity.ok(ApiResponse.successMessage("Đặt lại mật khẩu thành công!"));
    }

    private void updatePassword(User user, String newPassword) {
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.setPasswordUpdatedAt(Timestamp.from(Instant.now()));
        passwordResetTokenService.clearResetToken(user);
    }

    private String validateNewPassword(String newPassword, String confirmPassword) {
        if (newPassword == null || newPassword.isBlank()) {
            return "Vui lòng nhập mật khẩu mới!";
        }
        if (!newPassword.equals(confirmPassword)) {
            return "Xác nhận mật khẩu không khớp!";
        }
        if (newPassword.length() < 8) {
            return "Mật khẩu mới phải có ít nhất 8 ký tự!";
        }
        boolean hasLetter = newPassword.chars().anyMatch(Character::isLetter);
        boolean hasDigit = newPassword.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            return "Mật khẩu mới phải có cả chữ và số!";
        }
        return null;
    }
}
