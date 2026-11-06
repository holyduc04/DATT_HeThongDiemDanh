package com.attendance.module.chatbot.engine.model;

/**
 * Đại diện thực thể trong mô hình đồ thị quan hệ doanh nghiệp.
 */
public record EntityRef(
        EntityType type,
        Long id,
        String displayName
) {
    public static EntityRef user(Long id, String name) {
        return new EntityRef(EntityType.USER, id, name);
    }

    public static EntityRef department(Long id, String name) {
        return new EntityRef(EntityType.DEPARTMENT, id, name);
    }

    public static EntityRef branch(Long id, String name) {
        return new EntityRef(EntityType.BRANCH, id, name);
    }

    public static EntityRef tenant(Long id, String name) {
        return new EntityRef(EntityType.TENANT, id, name);
    }
}
