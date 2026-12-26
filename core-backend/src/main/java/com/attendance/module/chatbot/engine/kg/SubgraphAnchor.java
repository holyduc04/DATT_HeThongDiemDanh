package com.attendance.module.chatbot.engine.kg;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;

/**
 * Mốc ngữ cảnh phạm vi + thời gian của một truy vấn trên Knowledge Graph.
 * Được dùng xuyên suốt cả pipeline truy vấn (cá nhân lẫn tập thể) và lưu trong phiên hội thoại
 * để các lượt hỏi nối tiếp ("thông tin những người vắng mặt như nào") tự kế thừa đúng phạm vi
 * mà vẫn đi qua kiểm tra MDO-RBAC đầy đủ.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SubgraphAnchor(
        String scope,           // SELF | USER | DEPARTMENT | BRANCH | COMPANY
        Long userId,
        Long departmentId,
        String departmentName,
        Long branchId,
        String branchName,
        String startDate,       // ISO YYYY-MM-DD
        String endDate          // ISO YYYY-MM-DD
) {
    public boolean isCollective() {
        return "COMPANY".equalsIgnoreCase(scope)
                || "DEPARTMENT".equalsIgnoreCase(scope)
                || "BRANCH".equalsIgnoreCase(scope);
    }

    public LocalDate parsedStartDate(LocalDate fallback) {
        if (startDate == null || startDate.isBlank()) return fallback;
        try {
            return LocalDate.parse(startDate.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    public LocalDate parsedEndDate(LocalDate fallback) {
        if (endDate == null || endDate.isBlank()) return fallback;
        try {
            return LocalDate.parse(endDate.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    public String scopeLabel() {
        if ("COMPANY".equalsIgnoreCase(scope)) {
            return "Toàn công ty";
        }
        if ("DEPARTMENT".equalsIgnoreCase(scope)) {
            return (departmentName != null && !departmentName.isBlank()) ? departmentName : "Phòng ban";
        }
        if ("BRANCH".equalsIgnoreCase(scope)) {
            return (branchName != null && !branchName.isBlank()) ? branchName : "Chi nhánh";
        }
        return "Cá nhân";
    }
}
