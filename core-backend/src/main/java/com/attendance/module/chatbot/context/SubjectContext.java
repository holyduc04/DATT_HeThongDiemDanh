package com.attendance.module.chatbot.context;

import com.attendance.module.auth.model.User;
import java.util.Optional;

public record SubjectContext(
        User currentUser,
        SubjectType targetType,
        String targetName,
        Optional<User> targetPerson,
        boolean isAuthorized
) {
    public boolean isSelf() {
        return targetType == SubjectType.SELF;
    }

    public static SubjectContext forSelf(User currentUser) {
        return new SubjectContext(currentUser, SubjectType.SELF, currentUser != null ? currentUser.getFullName() : "", Optional.ofNullable(currentUser), true);
    }

    public static SubjectContext forManager(User currentUser, User manager) {
        String mgrName = manager != null ? manager.getFullName() : "Trưởng phòng";
        return new SubjectContext(currentUser, SubjectType.MANAGER, mgrName, Optional.ofNullable(manager), false);
    }

    public static SubjectContext forSpecificPerson(User currentUser, String name, User person, boolean authorized) {
        return new SubjectContext(currentUser, SubjectType.SPECIFIC_PERSON, name, Optional.ofNullable(person), authorized);
    }

    public static SubjectContext forDepartmentTeam(User currentUser, boolean authorized) {
        return new SubjectContext(currentUser, SubjectType.DEPARTMENT_TEAM, "Phòng ban", Optional.empty(), authorized);
    }
}
