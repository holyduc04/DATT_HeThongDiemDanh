package com.attendance.module.attendance.model;

import com.attendance.enums.AttendanceStatus;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * JPA Converter ánh xạ 2 chiều an toàn giữa AttendanceStatus Enum và chuỗi VARCHAR trong CSDL.
 * Hỗ trợ đọc cả dữ liệu chuỗi tiếng Việt cũ lẫn mã Enum mới.
 */
@Converter(autoApply = true)
public class AttendanceStatusConverter implements AttributeConverter<AttendanceStatus, String> {

    @Override
    public String convertToDatabaseColumn(AttendanceStatus attribute) {
        if (attribute == null) {
            return null;
        }
        return attribute.name();
    }

    @Override
    public AttendanceStatus convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.trim().isEmpty()) {
            return null;
        }
        return AttendanceStatus.fromString(dbData);
    }
}
