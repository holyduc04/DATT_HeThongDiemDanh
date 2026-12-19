package com.attendance.module.chatbot.engine.meta;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Đánh dấu một REST Endpoint của Spring Controller được phép Chatbot khám phá và đề xuất gọi
 * qua cơ chế Meta-Tool (Zero-Contract, Whitelist-only).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ChatbotCapable {

    /** Mã định danh duy nhất của hành động (vd: create_leave_request, cancel_salary_advance). */
    String operationId();

    /** Tên hiển thị tiếng Việt ngắn gọn trên thẻ xác nhận UI. */
    String title();

    /** Mô tả nghiệp vụ giúp LLM hiểu chính xác khi nào nên dùng API này. */
    String description();

    /** Quyền tối thiểu để người dùng thấy và sử dụng hành động này (để trống nếu mọi nhân viên đều dùng được). */
    String permission() default "";

    /** True nếu endpoint nhận multipart/form-data (@RequestParam), false nếu nhận JSON (@RequestBody). */
    boolean multipart() default false;
}
