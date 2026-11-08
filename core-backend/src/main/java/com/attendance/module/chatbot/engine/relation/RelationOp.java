package com.attendance.module.chatbot.engine.relation;

import com.attendance.module.chatbot.engine.subject.EntityType;
import lombok.Getter;
import java.util.Set;

/**
 * Các phép toán quan hệ bắc cầu trong đồ thị tổ chức nhân sự.
 */
@Getter
public enum RelationOp {
    MANAGER("Người quản lý trực tiếp, sếp, trưởng phòng của đối tượng"),
    SUBORDINATES("Nhân viên cấp dưới, quân số thuộc quyền quản lý của đối tượng"),
    DEPARTMENT("Phòng ban, đơn vị của đối tượng"),
    BRANCH("Chi nhánh, cơ sở làm việc của đối tượng"),
    DEPARTMENTS("Các phòng ban trực thuộc chi nhánh"),
    MEMBERS("Toàn bộ nhân sự trực thuộc phòng ban, chi nhánh hoặc tổ chức"),
    COLLEAGUES("Các đồng nghiệp cùng phòng ban với đối tượng"),
    BRANCH_MANAGER("Giám đốc, người phụ trách được gán cho chi nhánh");

    private final String description;

    RelationOp(String description) {
        this.description = description;
    }

    public RelationOperator operator() {
        return this == DEPARTMENTS ? RelationOperator.IN : RelationOperator.OF;
    }

    public Set<EntityType> sourceTypes() {
        return switch (this) {
            case MANAGER, SUBORDINATES -> Set.of(EntityType.USER, EntityType.DEPARTMENT);
            case DEPARTMENT, COLLEAGUES -> Set.of(EntityType.USER);
            case BRANCH -> Set.of(EntityType.USER, EntityType.DEPARTMENT);
            case DEPARTMENTS, BRANCH_MANAGER -> Set.of(EntityType.BRANCH);
            case MEMBERS -> Set.of(EntityType.DEPARTMENT, EntityType.BRANCH, EntityType.TENANT);
        };
    }

    public EntityType targetType() {
        return switch (this) {
            case DEPARTMENT, DEPARTMENTS -> EntityType.DEPARTMENT;
            case BRANCH -> EntityType.BRANCH;
            default -> EntityType.USER;
        };
    }
}
