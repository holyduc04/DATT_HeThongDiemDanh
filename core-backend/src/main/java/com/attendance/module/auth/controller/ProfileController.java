package com.attendance.module.auth.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.payroll.dto.BankAccountUpdateRequest;
import com.attendance.module.auth.dto.UserResponseDTO;
import com.attendance.module.auth.dto.ContactUpdateRequest;
import com.attendance.module.auth.dto.ContactUpdateResponse;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.engine.meta.ChatbotCapable;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/profile")
@RequiredArgsConstructor
public class ProfileController {
    private static final Pattern PHONE = Pattern.compile("\\+?[0-9]{9,15}");
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private final AuthenticatedUserService authenticatedUserService;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @GetMapping
    @PreAuthorize("hasAuthority('user:read_own')")
    public ResponseEntity<ApiResponse<UserResponseDTO>> getProfile() {
        User user = authenticatedUserService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(UserResponseDTO.fromEntity(user, false, false)));
    }

    @ChatbotCapable(
            operationId = "update_own_contact",
            title = "Cập nhật thông tin liên hệ cá nhân",
            description = "Cập nhật số điện thoại cá nhân (phoneNumber) và email cá nhân (personalEmail) của chính người đang trò chuyện.",
            permission = "user:update_contact_own"
    )
    @PutMapping("/contact")
    @PreAuthorize("hasAuthority('user:update_contact_own')")
    @Transactional
    public ResponseEntity<ApiResponse<ContactUpdateResponse>> updateContact(@RequestBody ContactUpdateRequest request) {
        if (request == null || request.phoneNumber() == null || request.personalEmail() == null || request.hasUnknownFields()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Vui lòng nhập số điện thoại và email cá nhân.");
        }
        String phone = trim(request.phoneNumber());
        String email = trim(request.personalEmail());
        if (!phone.isEmpty() && (phone.length() > 15 || !PHONE.matcher(phone).matches())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Số điện thoại phải gồm 9 đến 15 ký tự và chỉ chứa chữ số, có thể bắt đầu bằng +.");
        }
        if (!email.isEmpty() && (email.length() > 150 || !EMAIL.matcher(email).matches())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Email cá nhân không hợp lệ hoặc dài quá 150 ký tự.");
        }

        User user = authenticatedUserService.getCurrentUser();
        boolean phoneChanged = !java.util.Objects.equals(user.getPhoneNumber(), phone.isEmpty() ? null : phone);
        boolean emailChanged = !java.util.Objects.equals(user.getPersonalEmail(), email.isEmpty() ? null : email);
        user.setPhoneNumber(phone.isEmpty() ? null : phone);
        user.setPersonalEmail(email.isEmpty() ? null : email);
        User updated = userRepository.save(user);
        auditLogService.record("UPDATE_OWN_CONTACT", "User", updated.getId(), updated,
                null, "phoneChanged=" + phoneChanged + ",personalEmailChanged=" + emailChanged);
        return ResponseEntity.ok(ApiResponse.success(new ContactUpdateResponse(updated.getPhoneNumber(), updated.getPersonalEmail())));
    }

    @PutMapping("/bank-account")
    @PreAuthorize("hasAuthority('user:update_bank_own')")
    public ResponseEntity<ApiResponse<UserResponseDTO>> updateBankAccount(@RequestBody BankAccountUpdateRequest request) {
        if (request == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Vui lòng nhập thông tin tài khoản ngân hàng.");
        }
        String number = trim(request.bankAccountNumber());
        String accountName = trim(request.bankAccountName());
        String bankName = trim(request.bankName());
        String bin = trim(request.bankBin());
        if (!number.matches("[0-9]{6,30}")) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Số tài khoản phải gồm 6 đến 30 chữ số.");
        }
        if (accountName.isBlank() || accountName.length() > 150 || bankName.isBlank() || bankName.length() > 100) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tên chủ tài khoản hoặc tên ngân hàng không hợp lệ.");
        }
        if (!bin.isBlank() && !bin.matches("[0-9]{6,8}")) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã ngân hàng phải gồm 6 đến 8 chữ số.");
        }

        User user = authenticatedUserService.getCurrentUser();
        boolean hadBankAccount = user.getBankAccountNumber() != null && !user.getBankAccountNumber().isBlank();
        user.setBankAccountNumber(number);
        user.setBankAccountName(accountName);
        user.setBankName(bankName);
        user.setBankBin(bin.isBlank() ? null : bin);
        User updated = userRepository.save(user);
        auditLogService.record("UPDATE_OWN_BANK_ACCOUNT", "User", updated.getId(), updated,
                "bankAccountConfigured=" + hadBankAccount, "bankAccountConfigured=true");
        return ResponseEntity.ok(ApiResponse.success(UserResponseDTO.fromEntity(updated, false, false)));
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
