package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.chatbot.engine.temporal.TimeWindow;

/**
 * Functional Interface định nghĩa hàm trích xuất/xử lý thuộc tính nghiệp vụ (Attribute Handler).
 * Cho phép các Provider liên kết trực tiếp method reference (ví dụ: this::getBaseSalary)
 * vào từng AttributeDescriptor mà không cần cấu trúc switch-case thủ công.
 */
@FunctionalInterface
public interface AttributeResolverHandler {

    /**
     * Thực thi trích xuất dữ liệu thuộc tính cho một đối tượng người dùng cụ thể.
     *
     * @param userId ID nhân viên
     * @param window Khung thời gian truy vấn (ngày cụ thể, tháng, hoặc null)
     * @return Giá trị thuộc tính từ CSDL hoặc null
     */
    Object resolve(Long userId, TimeWindow window);
}
