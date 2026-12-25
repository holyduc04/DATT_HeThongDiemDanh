package com.attendance.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Danh mục chuẩn hóa trạng thái điểm danh trong hệ thống.
 * Hỗ trợ chuyển đổi tương thích hai chiều với các chuỗi tiếng Việt/tiếng Anh cũ.
 */
public enum AttendanceStatus {
    ON_TIME("ĐÚNG GIỜ"),
    LATE("ĐI MUỘN"),
    EARLY_LEAVE("VỀ SỚM"),
    LATE_AND_EARLY_LEAVE("MUỘN & VỀ SỚM"),
    HALF_DAY("NỬA NGÀY"),
    FORGOT_CHECKOUT("QUÊN CHECK-OUT"),
    ABSENT("VẮNG MẶT"),
    APPROVED_LEAVE("CÓ PHÉP"),
    REMOTE("LÀM TỪ XA"),
    PENDING_REMOTE("CHỜ DUYỆT TỪ XA"),
    PENDING_REMOTE_CHECKOUT("CHỜ DUYỆT RA CA TỪ XA"),
    OUT_TIME("NGOÀI GIỜ"),
    REJECTED("TỪ CHỐI");

    private final String description;

    AttendanceStatus(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }

    @JsonValue
    public String getCode() {
        return this.name();
    }

    @JsonCreator
    public static AttendanceStatus fromString(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        String upper = text.trim().toUpperCase();

        // 1. Khớp theo tên Enum chuẩn
        for (AttendanceStatus status : AttendanceStatus.values()) {
            if (status.name().equalsIgnoreCase(upper)) {
                return status;
            }
        }

        // 2. Khớp chuyển đổi với chuỗi tiếng Việt hoặc legacy text
        if (upper.contains("LATE_AND_EARLY_LEAVE") || upper.contains("MUỘN & VỀ SỚM") || upper.contains("MUON & VE SOM")) {
            return LATE_AND_EARLY_LEAVE;
        }
        if (upper.contains("ON_TIME") || upper.contains("ĐÚNG GIỜ") || upper.contains("DUNG GIO")) {
            return ON_TIME;
        }
        if (upper.contains("LATE") || upper.contains("ĐI MUỘN") || upper.contains("DI MUON")) {
            return LATE;
        }
        if (upper.contains("EARLY_LEAVE") || upper.contains("VỀ SỚM") || upper.contains("VE SOM")) {
            return EARLY_LEAVE;
        }
        if (upper.contains("HALF_DAY") || upper.contains("NỬA NGÀY") || upper.contains("NUA NGAY")) {
            return HALF_DAY;
        }
        if (upper.contains("QUÊN CHECK-OUT") || upper.contains("QUEN CHECK-OUT") || upper.contains("FORGOT_CHECKOUT")) {
            return FORGOT_CHECKOUT;
        }
        if (upper.contains("VẮNG MẶT") || upper.contains("VANG MAT") || upper.contains("ABSENT")) {
            return ABSENT;
        }
        if (upper.contains("CÓ PHÉP") || upper.contains("CO PHEP") || upper.contains("APPROVED_LEAVE") || upper.contains("APPROVED")) {
            return APPROVED_LEAVE;
        }
        if (upper.contains("PENDING_REMOTE_CHECKOUT") || upper.contains("CHỜ DUYỆT RA CA TỪ XA") || upper.contains("CHO DUYET RA CA TU XA")) {
            return PENDING_REMOTE_CHECKOUT;
        }
        if (upper.contains("CHỜ DUYỆT TỪ XA") || upper.contains("CHO DUYET TU XA") || upper.contains("PENDING_REMOTE")) {
            return PENDING_REMOTE;
        }
        if (upper.contains("LÀM TỪ XA") || upper.contains("LAM TU XA") || upper.contains("REMOTE")) {
            return REMOTE;
        }
        if (upper.contains("OUT_TIME") || upper.contains("NGOÀI GIỜ") || upper.contains("NGOAI GIO")) {
            return OUT_TIME;
        }
        if (upper.contains("TỪ CHỐI") || upper.contains("TU CHOI") || upper.contains("REJECTED")) {
            return REJECTED;
        }

        return null;
    }
}
