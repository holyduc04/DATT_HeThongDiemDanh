package com.attendance.module.chatbot.context;

import com.attendance.module.auth.model.User;
import java.util.Collections;
import java.util.List;

public record DepartmentManagementContext(
        boolean isManager,
        String departmentName,
        List<User> notCheckedInUsers,
        int totalMembers,
        int checkedInCount,
        int pendingRequestsCount
) {
    public static DepartmentManagementContext notManager() {
        return new DepartmentManagementContext(false, "", Collections.emptyList(), 0, 0, 0);
    }
}
