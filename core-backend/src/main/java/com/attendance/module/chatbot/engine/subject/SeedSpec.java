package com.attendance.module.chatbot.engine.subject;

/**
 * Định nghĩa hạt giống bắt đầu của chuỗi truy vấn quan hệ:
 * Kết hợp 2 trục trực giao: Nguồn định vị (SeedOrigin) và Loại thực thể (EntityType).
 */
public record SeedSpec(
        SeedOrigin origin,
        EntityType targetType,
        String nameFilter
) {
    public SeedSpec(SeedType legacyType, String nameFilter) {
        this(fromLegacyTypeOrigin(legacyType), fromLegacyTypeTarget(legacyType), nameFilter);
    }

    public SeedType type() {
        if (origin == SeedOrigin.SELF) return SeedType.SELF;
        if (origin == SeedOrigin.AUTHORIZED_SCOPE) return SeedType.MY_AUTHORIZED_SCOPE;
        if (origin == SeedOrigin.ALL) return SeedType.ALL_TENANT;
        if (origin == SeedOrigin.CONVERSATION_CONTEXT) {
            return switch (targetType != null ? targetType : EntityType.USER) {
                case DEPARTMENT -> SeedType.CONTEXT_DEPARTMENT;
                case BRANCH -> SeedType.CONTEXT_BRANCH;
                default -> SeedType.CONTEXT_USER;
            };
        }
        return switch (targetType != null ? targetType : EntityType.USER) {
            case DEPARTMENT -> SeedType.NAMED_DEPARTMENT;
            case BRANCH -> SeedType.NAMED_BRANCH;
            default -> SeedType.NAMED_USER;
        };
    }

    private static SeedOrigin fromLegacyTypeOrigin(SeedType type) {
        if (type == null) return SeedOrigin.SELF;
        return switch (type) {
            case SELF -> SeedOrigin.SELF;
            case MY_AUTHORIZED_SCOPE -> SeedOrigin.AUTHORIZED_SCOPE;
            case ALL_TENANT -> SeedOrigin.ALL;
            case CONTEXT_USER, CONTEXT_DEPARTMENT, CONTEXT_BRANCH -> SeedOrigin.CONVERSATION_CONTEXT;
            case NAMED_USER, NAMED_DEPARTMENT, NAMED_BRANCH -> SeedOrigin.EXPLICIT_NAME;
        };
    }

    private static EntityType fromLegacyTypeTarget(SeedType type) {
        if (type == null) return EntityType.USER;
        return switch (type) {
            case NAMED_DEPARTMENT, CONTEXT_DEPARTMENT -> EntityType.DEPARTMENT;
            case NAMED_BRANCH, CONTEXT_BRANCH -> EntityType.BRANCH;
            case ALL_TENANT -> EntityType.TENANT;
            default -> EntityType.USER;
        };
    }

    public static SeedSpec self() {
        return new SeedSpec(SeedOrigin.SELF, EntityType.USER, null);
    }

    public static SeedSpec named(EntityType type, String name) {
        return new SeedSpec(SeedOrigin.EXPLICIT_NAME, type, name);
    }

    public static SeedSpec namedUser(String name) {
        return named(EntityType.USER, name);
    }

    public static SeedSpec namedDepartment(String deptName) {
        return named(EntityType.DEPARTMENT, deptName);
    }

    public static SeedSpec namedBranch(String branchName) {
        return named(EntityType.BRANCH, branchName);
    }

    public static SeedSpec myAuthorizedScope() {
        return new SeedSpec(SeedOrigin.AUTHORIZED_SCOPE, EntityType.USER, null);
    }

    public static SeedSpec allTenant() {
        return new SeedSpec(SeedOrigin.ALL, EntityType.TENANT, null);
    }

    public static SeedSpec context(EntityType type) {
        return new SeedSpec(SeedOrigin.CONVERSATION_CONTEXT, type, null);
    }

    public static SeedSpec contextUser() {
        return context(EntityType.USER);
    }

    public static SeedSpec contextDepartment() {
        return context(EntityType.DEPARTMENT);
    }

    public static SeedSpec contextBranch() {
        return context(EntityType.BRANCH);
    }
}
