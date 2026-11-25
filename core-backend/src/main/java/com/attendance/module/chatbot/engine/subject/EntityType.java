package com.attendance.module.chatbot.engine.subject;

import com.attendance.module.chatbot.engine.logic.AttributeKey;

import java.util.List;

/**
 * Loại thực thể trong đồ thị tổ chức nhân sự.
 * Gắn chặt với tập {@link AttributeKey} trực thuộc để thực thể và thông tin gắn trực tiếp với nó không tách rời.
 */
public enum EntityType {
    USER,
    DEPARTMENT,
    BRANCH,
    SHIFT,
    ATTENDANCE,
    LEAVE,
    PAYROLL,
    ADJUSTMENT,
    POLICY,
    JOB_TITLE,
    ANNUAL_LEAVE_PERIOD,
    LEAVE_TYPE,
    TENANT;

    /**
     * Toàn bộ thuộc tính chuẩn gắn trực tiếp với thực thể này.
     */
    public List<AttributeKey> aspects() {
        return AttributeKey.aspectsOf(this);
    }

    /**
     * Thuộc tính định danh mặc định của thực thể này (vd: BRANCH -> BRANCH_NAME, DEPARTMENT -> DEPARTMENT_NAME).
     */
    public AttributeKey defaultAttribute() {
        return AttributeKey.defaultAspectOf(this);
    }

    /**
     * Kiểm tra thuộc tính có thuộc sở hữu trực tiếp của thực thể này không.
     */
    public boolean ownsAttribute(AttributeKey key) {
        return key != null && key.getRootEntity() == this;
    }
}
