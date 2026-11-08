package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Service Provider Interface (SPI) trích xuất dữ liệu thuộc tính theo từng Domain nghiệp vụ độc lập.
 * Tuân thủ Open-Closed Principle (OCP): Khi thêm domain mới vào hệ thống, chỉ cần tạo thêm 1 Provider Component
 * triển khai interface này mà không cần sửa đổi mã nguồn cốt lõi của Chatbot Engine.
 * 
 * Hỗ trợ cơ chế Functional Handler & Đồ thị Năng lực (Domain Capability Graph):
 * Mỗi Provider tự khai báo danh sách AttributeDescriptor gắn liền với hàm xử lý (Method Reference).
 */
public interface DomainAttributeProvider {

    /**
     * Miền nghiệp vụ mà Provider này đảm nhiệm
     */
    default BusinessDomain domain() {
        return BusinessDomain.GENERAL;
    }

    /**
     * Danh sách các AttributeDescriptor (Node Vệ tinh) mà Provider này cung cấp.
     * Mặc định trả về rỗng nếu Provider sử dụng cách triển khai legacy switch-case.
     */
    default List<AttributeDescriptor> getDescriptors() {
        return List.of();
    }

    /**
     * Tập hợp các AttributeKey mà Provider này hỗ trợ trích xuất.
     * Mặc định tự động suy diễn từ getDescriptors().
     */
    default Set<AttributeKey> supportedAttributes() {
        List<AttributeDescriptor> descriptors = getDescriptors();
        if (descriptors == null || descriptors.isEmpty()) {
            return Collections.emptySet();
        }
        Set<AttributeKey> keys = new HashSet<>();
        for (AttributeDescriptor d : descriptors) {
            if (d.attributeKey() != null) {
                keys.add(d.attributeKey());
            }
        }
        return Collections.unmodifiableSet(keys);
    }

    /**
     * Trích xuất giá trị thuộc tính cho đối tượng mục tiêu theo mốc thời gian.
     * Mặc định tự động tìm kiếm trong getDescriptors() và kích hoạt AttributeResolverHandler.
     *
     * @param userId    ID của nhân sự cần tra cứu
     * @param attribute Thuộc tính cần lấy giá trị
     * @param window    Khung thời gian truy vấn (ngày cụ thể, hôm nay, tháng...)
     * @return Giá trị thuộc tính thực tế từ CSDL hoặc null nếu không có
     */
    default Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        if (userId == null || attribute == null) {
            return null;
        }
        for (AttributeDescriptor d : getDescriptors()) {
            if (d.attributeKey() == attribute || attribute.name().equalsIgnoreCase(d.key())) {
                if (d.handler() != null) {
                    return d.handler().resolve(userId, window);
                }
            }
        }
        return null;
    }
}
