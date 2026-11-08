package com.attendance.module.chatbot.engine.subject;

/**
 * Con trỏ tham chiếu đến một thực thể cụ thể kèm loại thực thể và tên hiển thị.
 */
public record EntityRef(
        Long id,
        EntityType type,
        String displayName
) {
    public static EntityRef user(Long id, String name) {
        return new EntityRef(id, EntityType.USER, name);
    }

    public static EntityRef department(Long id, String name) {
        return new EntityRef(id, EntityType.DEPARTMENT, name);
    }

    public static EntityRef branch(Long id, String name) {
        return new EntityRef(id, EntityType.BRANCH, name);
    }

    public static EntityRef tenant(Long id, String name) {
        return new EntityRef(id, EntityType.TENANT, name);
    }
}
