package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;

import java.util.Set;

/**
 * Service Provider Interface (SPI) trích xuất dữ liệu thuộc tính theo từng Domain nghiệp vụ độc lập.
 * Tuân thủ Open-Closed Principle (OCP): Khi thêm domain mới vào hệ thống, chỉ cần tạo thêm 1 Provider Component
 * triển khai interface này mà không cần sửa đổi mã nguồn cốt lõi của Chatbot Engine.
 */
public interface DomainAttributeProvider {

    /**
     * Miền nghiệp vụ mà Provider này đảm nhiệm
     */
    BusinessDomain domain();

    /**
     * Tập hợp các AttributeKey mà Provider này hỗ trợ trích xuất
     */
    Set<AttributeKey> supportedAttributes();

    /**
     * Trích xuất giá trị thuộc tính cho đối tượng mục tiêu theo mốc thời gian
     *
     * @param userId    ID của nhân sự cần tra cứu
     * @param attribute Thuộc tính cần lấy giá trị
     * @param window    Khung thời gian truy vấn (ngày cụ thể, hôm nay, tháng...)
     * @return Giá trị thuộc tính thực tế từ CSDL hoặc null nếu không có
     */
    Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window);
}
