package com.attendance.controller;

import com.attendance.dto.UserResponseDTO;
import com.attendance.model.User;
import com.attendance.repository.UserRepository;
import com.attendance.security.JwtUtils;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.AppUrlService;
import com.attendance.service.EmailService;
import com.attendance.service.PasswordResetTokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.CrossOrigin;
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
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
public class AuthController {

    private static final Logger logger = LoggerFactory.getLogger(AuthController.class);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private AuthenticatedUserService authenticatedUserService;

    @Autowired
    private PasswordResetTokenService passwordResetTokenService;

    @Autowired
    private EmailService emailService;

    @Autowired
    private AppUrlService appUrlService;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> credentials) {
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

            if (!"ACTIVE".equals(user.getStatus())) {
                logger.warn("Login rejected for email: {}. Account status: {}", email, user.getStatus());
                return ResponseEntity.status(403).body("Tài khoản đã bị vô hiệu hóa!");
            }

            if (password != null && passwordEncoder.matches(password, user.getPassword())) {
                logger.info("Login successful for email: {}", email);
                String token = jwtUtils.generateToken(user);

                Map<String, Object> responseObj = new HashMap<>();
                responseObj.put("token", token);
                responseObj.put("user", UserResponseDTO.fromEntity(user));
                responseObj.put("employeeCode", user.getEmployeeCode());
                responseObj.put("mustChangePassword", Boolean.TRUE.equals(user.getMustChangePassword()));

                return ResponseEntity.ok(responseObj);
            } else {
                logger.warn("Login failed for email: {}. Password mismatch.", email);
            }
        } else {
            logger.warn("Login failed for email: {}. User not found in database.", email);
        }
        return ResponseEntity.badRequest().body("Sai email hoac mat khau!");
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> payload) {
        User user = authenticatedUserService.getCurrentUser();
        String currentPassword = payload.get("currentPassword");
        String newPassword = payload.get("newPassword");
        String confirmPassword = payload.get("confirmPassword");

        String validationError = validateNewPassword(newPassword, confirmPassword);
        if (validationError != null) {
            return ResponseEntity.badRequest().body(validationError);
        }
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPassword())) {
            return ResponseEntity.badRequest().body("Mat khau hien tai khong dung!");
        }
        if (passwordEncoder.matches(newPassword, user.getPassword())) {
            return ResponseEntity.badRequest().body("Mat khau moi phai khac mat khau hien tai!");
        }

        updatePassword(user, newPassword);
        userRepository.save(user);
        return ResponseEntity.ok("Doi mat khau thanh cong!");
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody Map<String, String> payload, HttpServletRequest request) {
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

        return ResponseEntity.ok("Neu email ton tai, he thong da gui huong dan dat lai mat khau.");
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody Map<String, String> payload) {
        String token = payload.get("token");
        String newPassword = payload.get("newPassword");
        String confirmPassword = payload.get("confirmPassword");

        String validationError = validateNewPassword(newPassword, confirmPassword);
        if (validationError != null) {
            return ResponseEntity.badRequest().body(validationError);
        }

        Optional<User> userOpt = token == null ? Optional.empty() : userRepository.findByResetToken(token);
        if (userOpt.isEmpty() || !passwordResetTokenService.isResetTokenValid(userOpt.get(), token)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body("Lien ket dat lai mat khau khong hop le hoac da het han!");
        }

        User user = userOpt.get();
        updatePassword(user, newPassword);
        userRepository.save(user);
        return ResponseEntity.ok("Dat lai mat khau thanh cong!");
    }

    private void updatePassword(User user, String newPassword) {
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.setPasswordUpdatedAt(Timestamp.from(Instant.now()));
        passwordResetTokenService.clearResetToken(user);
    }

    private String validateNewPassword(String newPassword, String confirmPassword) {
        if (newPassword == null || newPassword.isBlank()) {
            return "Vui long nhap mat khau moi!";
        }
        if (!newPassword.equals(confirmPassword)) {
            return "Xac nhan mat khau khong khop!";
        }
        if (newPassword.length() < 8) {
            return "Mat khau moi phai co it nhat 8 ky tu!";
        }
        boolean hasLetter = newPassword.chars().anyMatch(Character::isLetter);
        boolean hasDigit = newPassword.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            return "Mat khau moi phai co ca chu va so!";
        }
        return null;
    }
}
