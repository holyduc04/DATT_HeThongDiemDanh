package com.attendance.module.chatbot.context;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.subject.SubjectForm;
import java.util.Optional;

/**
 * Ngữ cảnh Chủ thể truy vấn (Subject Context):
 * Kết hợp 2 trục Gốc: Hình thái chủ thể (SubjectForm) và Quan hệ ngữ nghĩa (RelationOp).
 */
public record SubjectContext(
        User currentUser,
        SubjectType targetType,
        String targetName,
        Optional<User> targetPerson,
        boolean isAuthorized,
        SubjectForm form,
        Optional<RelationOp> relationOp
) {
    public SubjectContext(User currentUser, SubjectType targetType, String targetName, Optional<User> targetPerson, boolean isAuthorized) {
        this(
                currentUser,
                targetType,
                targetName,
                targetPerson,
                isAuthorized,
                targetType == SubjectType.DEPARTMENT_TEAM ? SubjectForm.COLLECTIVE : SubjectForm.INDIVIDUAL,
                targetType == SubjectType.MANAGER ? Optional.of(RelationOp.MANAGER) : Optional.empty()
        );
    }

    public boolean isSelf() {
        return targetType == SubjectType.SELF;
    }

    public boolean isSinglePerson() {
        return form == SubjectForm.INDIVIDUAL;
    }

    public boolean isCollective() {
        return form == SubjectForm.COLLECTIVE;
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
