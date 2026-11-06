package com.attendance.module.chatbot.context;

import java.util.Collections;
import java.util.List;

/**
 * Ngữ cảnh danh bạ công vụ công khai và thông tin cơ cấu tổ chức theo domain AUTH.
 * Tuân thủ RBAC: Cho phép tra cứu danh bạ công vụ công khai (Họ tên, Email công ty, Phòng ban),
 * TUYỆT ĐỐI KHÔNG hiển thị Mã nhân viên / ID cạnh tên (tuân thủ Rule 9).
 */
public record DirectoryDomainContext(
        String userFullName,
        String userEmail,
        String userDepartmentName,
        String managerName,
        String managerEmail,
        List<PublicDirectoryEntry> directoryEntries,
        DepartmentHeadcountSummary departmentHeadcount
) {
    /**
     * Bản ghi danh bạ công vụ công khai của nhân sự trong công ty.
     */
    public record PublicDirectoryEntry(
            String fullName,
            String email,
            String departmentName,
            String position
    ) {}

    /**
     * Tóm tắt quân số và tình hình nhân sự phòng ban (nếu người hỏi là Quản lý/Trưởng phòng).
     */
    public record DepartmentHeadcountSummary(
            boolean isManager,
            String departmentName,
            int totalMembers,
            int checkedInCount,
            List<String> notCheckedInNames
    ) {
        public static DepartmentHeadcountSummary notManager() {
            return new DepartmentHeadcountSummary(false, "", 0, 0, Collections.emptyList());
        }
    }

    public static DirectoryDomainContext empty() {
        return new DirectoryDomainContext(
                "",
                "",
                "Chưa phân bổ",
                "Chưa cập nhật",
                "Chưa cập nhật",
                Collections.emptyList(),
                DepartmentHeadcountSummary.notManager()
        );
    }
}
