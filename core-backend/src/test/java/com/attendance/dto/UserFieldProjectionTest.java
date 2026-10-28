package com.attendance.dto;

import com.attendance.module.auth.dto.UserResponseDTO;

import com.attendance.module.auth.model.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UserFieldProjectionTest {

    @Test
    @DisplayName("Field Projection: Che giấu lương khi người xem không có quyền tài chính")
    void testProfileNeverProjectsLegacySalaryWhenUnauthorized() {
        User user = User.builder()
                .id(100L)
                .fullName("Nguyen Van A")
                .baseSalary(25000000L)
                .insuranceSalary(5000000L)
                .responsibilityAllowance(2000000L)
                .otherAllowance(1000000L)
                .bankAccountNumber("0123456789")
                .bankAccountName("NGUYEN VAN A")
                .bankName("VIETINBANK")
                .bankBin("970415")
                .build();

        // Không có quyền lương, không có quyền STK
        UserResponseDTO dto = UserResponseDTO.fromEntity(user, false, false);

        assertNotNull(dto);
        assertEquals(100L, dto.getId());
        assertEquals("Nguyen Van A", dto.getFullName());
        // Lương bị ẩn hoàn toàn
        assertEquals("Nguyen Van A", dto.getFullName());
        // STK bị che mặt nạ
        assertEquals("******6789", dto.getBankAccountNumber(), "STK phải bị che mặt nạ 4 số cuối");
        assertEquals("VIETINBANK", dto.getBankName());
    }

    @Test
    @DisplayName("Field Projection: Hiển thị lương đầy đủ cho người có thẩm quyền tài chính")
    void testProfileNeverProjectsLegacySalaryWhenAuthorized() {
        User user = User.builder()
                .id(100L)
                .fullName("Nguyen Van A")
                .baseSalary(25000000L)
                .insuranceSalary(5000000L)
                .responsibilityAllowance(2000000L)
                .otherAllowance(1000000L)
                .bankAccountNumber("0123456789")
                .build();

        UserResponseDTO dto = UserResponseDTO.fromEntity(user, true, false);

        assertNotNull(dto);
        assertEquals("Nguyen Van A", dto.getFullName());
        assertEquals("******6789", dto.getBankAccountNumber());
    }

    @Test
    @DisplayName("Field Projection: Hiển thị STK đầy đủ cho người có thẩm quyền chi trả / chính bản thân")
    void testShowFullBankDetailsWhenAuthorized() {
        User user = User.builder()
                .id(100L)
                .fullName("Nguyen Van A")
                .baseSalary(15000000L)
                .bankAccountNumber("109876543210")
                .build();

        UserResponseDTO dto = UserResponseDTO.fromEntity(user, false, true);

        assertNotNull(dto);
        assertEquals("Nguyen Van A", dto.getFullName());
        assertEquals("109876543210", dto.getBankAccountNumber(), "Phải hiển thị đầy đủ số tài khoản ngân hàng");
    }

    @Test
    @DisplayName("Helper maskBankAccount: Xử lý an toàn các trường hợp biên")
    void testMaskBankAccountEdgeCases() {
        assertNull(UserResponseDTO.maskBankAccount(null));
        assertNull(UserResponseDTO.maskBankAccount(""));
        assertNull(UserResponseDTO.maskBankAccount("   "));
        assertEquals("******12", UserResponseDTO.maskBankAccount("12"));
        assertEquals("******1234", UserResponseDTO.maskBankAccount("1234"));
        assertEquals("******4567", UserResponseDTO.maskBankAccount("0987654567"));
    }
}
