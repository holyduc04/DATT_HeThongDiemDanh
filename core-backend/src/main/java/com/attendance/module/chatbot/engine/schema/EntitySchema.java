package com.attendance.module.chatbot.engine.schema;

import com.attendance.module.chatbot.engine.subject.EntityType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Đánh dấu một Entity là một Nút Thực thể trong Đồ thị Tri thức Động của Chatbot.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface EntitySchema {

    /**
     * Loại thực thể trong đồ thị tổ chức (BRANCH, DEPARTMENT, USER,...)
     */
    EntityType type();

    /**
     * Tên tiếng Việt thân thiện của loại thực thể: "Chi nhánh / Trụ sở", "Phòng ban", "Nhân sự"
     */
    String name();

    /**
     * Danh sách bí danh ngôn ngữ tự nhiên để nhận diện loại thực thể:
     * ví dụ: {"chi nhánh", "trụ sở", "cơ sở", "tsc", "văn phòng"}
     */
    String[] aliases() default {};
}
