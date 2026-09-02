package com.attendance.model;

import jakarta.persistence.*;
import lombok.Data;

import java.sql.Timestamp;

@Entity
@Table(name = "users")
@Data
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String fullName;
    private String email;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String password;
    private String status;

    @Column(name = "must_change_password")
    private Boolean mustChangePassword = false;

    @Column(name = "leave_balance")
    private Integer leaveBalance = 12;

    @Column(name = "password_updated_at")
    private Timestamp passwordUpdatedAt;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "reset_token", length = 128)
    private String resetToken;

    @Column(name = "reset_token_expiry")
    private Timestamp resetTokenExpiry;

    @Column(columnDefinition = "TEXT")
    private String faceEncoding;

    @Column(name = "department")
    private String department;


    @Column(name = "role")
    private String role;

    @Column(name = "employee_code", unique = true, length = 20)
    private String employeeCode;

    // Map với cột avatar_path trong Database
    @Column(name = "avatar_path")
    private String avatarPath;

    // Biến ảo dùng để nhận chuỗi ảnh mã hóa từ Web (Không tạo cột trong MySQL)
    @Transient
    private String avatarBase64;

    @ManyToOne
    @JoinColumn(name = "shift_id")
    private Shift shift;

    @Column(name = "base_salary")
    private Long baseSalary = 10000000L; // Mặc định 10 triệu
}
