package com.attendance.module.chatbot.engine.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Đánh dấu một trường dữ liệu (field/getter) trong Entity được công bố cho Chatbot đọc và tra cứu.
 */
@Target({ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface SchemaField {

    /**
     * Tên hiển thị chuẩn tiếng Việt (ví dụ: "Địa chỉ", "Tên chi nhánh", "Mức lương cơ bản")
     */
    String label();

    /**
     * Danh sách bí danh ngôn ngữ tự nhiên để khớp ý định câu hỏi:
     * ví dụ cho trường address: {"địa chỉ", "ở đâu", "vị trí", "nơi làm việc", "tọa lạc", "chỗ nào"}
     */
    String[] aliases() default {};

    /**
     * Cấp độ hiển thị công khai:
     * true: Công khai cho toàn thể nhân viên xem (Tên, Mã, Địa chỉ công vụ, Email, Chức danh, Phòng ban...)
     * false: Bảo mật cá nhân (Lương, Số ngày phép, SĐT riêng, Chấm công...) cần kiểm tra RBAC
     */
    boolean isPublic() default true;

    /**
     * Mã quyền RBAC yêu cầu để xem dữ liệu này (nếu có)
     */
    String requiredPermission() default "";
}
