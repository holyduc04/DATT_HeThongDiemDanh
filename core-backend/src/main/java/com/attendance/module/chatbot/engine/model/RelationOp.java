package com.attendance.module.chatbot.engine.model;

import lombok.Getter;

/**
 * Các phép toán quan hệ bắc cầu trong đồ thị tổ chức nhân sự.
 */
@Getter
public enum RelationOp {
    MANAGER_OF("Người quản lý trực tiếp, sếp, trưởng phòng của đối tượng"),
    SUBORDINATES_OF("Nhân viên cấp dưới, quân số thuộc quyền quản lý của đối tượng"),
    DEPARTMENT_OF("Phòng ban, đơn vị của đối tượng"),
    BRANCH_OF("Chi nhánh, cơ sở làm việc của đối tượng"),
    DEPARTMENTS_IN("Các phòng ban trực thuộc chi nhánh"),
    MEMBERS_OF("Toàn bộ nhân sự trực thuộc phòng ban, chi nhánh hoặc tổ chức"),
    COLLEAGUES_OF("Các đồng nghiệp cùng phòng ban với đối tượng");

    private final String description;

    RelationOp(String description) {
        this.description = description;
    }
}
