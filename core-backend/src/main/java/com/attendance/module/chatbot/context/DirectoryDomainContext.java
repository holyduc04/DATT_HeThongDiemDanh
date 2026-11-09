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
        DepartmentHeadcountSummary departmentHeadcount,
        List<DepartmentOverview> companyDepartments
) {
    public DirectoryDomainContext(
            String userFullName,
            String userEmail,
            String userDepartmentName,
            String managerName,
            String managerEmail,
            List<PublicDirectoryEntry> directoryEntries,
            DepartmentHeadcountSummary departmentHeadcount) {
        this(userFullName, userEmail, userDepartmentName, managerName, managerEmail, directoryEntries, departmentHeadcount, Collections.emptyList());
    }

    /**
     * Thông tin chức năng/nhiệm vụ của từng phòng ban trong công ty, bao gồm phân định theo Chi nhánh / Trụ sở chính.
     */
    public record DepartmentOverview(
            String code,
            String name,
            String description,
            String managerName,
            Long branchId,
            String branchName,
            boolean isHeadquarters
    ) {
        public DepartmentOverview(String code, String name, String description, String managerName) {
            this(code, name, description, managerName, null, "Chưa xác định", false);
        }
    }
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
