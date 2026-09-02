package com.attendance.dto;

import com.attendance.model.User;

public class UserResponseDTO {
    private Long id;
    private String fullName;
    private String email;
    private String department;
    private String role;
    private String avatarPath;
    private Long shiftId;
    private String shiftName;
    private String status;
    private String employeeCode;
    private Long baseSalary;

    // --- HÀM MAPPER: CHUYỂN TỪ ENTITY SANG DTO ---
    public static UserResponseDTO fromEntity(User user) {
        if (user == null)
            return null;

        UserResponseDTO dto = new UserResponseDTO();
        dto.setId(user.getId());
        dto.setFullName(user.getFullName());
        dto.setEmail(user.getEmail());
        dto.setDepartment(user.getDepartment());
        dto.setRole(user.getRole());
        dto.setAvatarPath(user.getAvatarPath());
        dto.setStatus(user.getStatus());
        dto.setEmployeeCode(user.getEmployeeCode());
        dto.setBaseSalary(user.getBaseSalary());

        // Lấy thông tin ca làm việc một cách an toàn
        if (user.getShift() != null) {
            dto.setShiftId(user.getShift().getId());
            dto.setShiftName(user.getShift().getShiftName());
        }

        return dto;
    }

    // --- GETTERS & SETTERS ---
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String department) {
        this.department = department;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getAvatarPath() {
        return avatarPath;
    }

    public void setAvatarPath(String avatarPath) {
        this.avatarPath = avatarPath;
    }

    public Long getShiftId() {
        return shiftId;
    }

    public void setShiftId(Long shiftId) {
        this.shiftId = shiftId;
    }

    public String getShiftName() {
        return shiftName;
    }

    public void setShiftName(String shiftName) {
        this.shiftName = shiftName;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getEmployeeCode() {
        return employeeCode;
    }

    public void setEmployeeCode(String employeeCode) {
        this.employeeCode = employeeCode;
    }

    public Long getBaseSalary() {
        return baseSalary;
    }

    public void setBaseSalary(Long baseSalary) {
        this.baseSalary = baseSalary;
    }
}