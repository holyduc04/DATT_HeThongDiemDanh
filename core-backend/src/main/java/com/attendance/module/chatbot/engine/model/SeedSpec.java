package com.attendance.module.chatbot.engine.model;

/**
 * Định nghĩa hạt giống bắt đầu của chuỗi truy vấn quan hệ.
 */
public record SeedSpec(
        SeedType type,
        String nameFilter
) {
    public static SeedSpec self() {
        return new SeedSpec(SeedType.SELF, null);
    }

    public static SeedSpec namedUser(String name) {
        return new SeedSpec(SeedType.NAMED_USER, name);
    }

    public static SeedSpec namedDepartment(String deptName) {
        return new SeedSpec(SeedType.NAMED_DEPARTMENT, deptName);
    }

    public static SeedSpec namedBranch(String branchName) {
        return new SeedSpec(SeedType.NAMED_BRANCH, branchName);
    }

    public static SeedSpec myAuthorizedScope() {
        return new SeedSpec(SeedType.MY_AUTHORIZED_SCOPE, null);
    }

    public static SeedSpec allTenant() {
        return new SeedSpec(SeedType.ALL_TENANT, null);
    }

    public static SeedSpec contextUser() {
        return new SeedSpec(SeedType.CONTEXT_USER, null);
    }

    public static SeedSpec contextDepartment() {
        return new SeedSpec(SeedType.CONTEXT_DEPARTMENT, null);
    }

    public static SeedSpec contextBranch() {
        return new SeedSpec(SeedType.CONTEXT_BRANCH, null);
    }
}
