package com.attendance.module.chatbot.engine.model;

/** A typed entity relation, separate from Boolean attribute predicates. */
public record RelationCondition(EntityType fromType, RelationOperator operator,
                                RelationOp relation, EntityType toType) {
    public RelationCondition {
        if (fromType == null || operator == null || relation == null
                || operator != relation.operator() || toType != relation.targetType()
                || !relation.sourceTypes().contains(fromType)) {
            throw new IllegalArgumentException("Invalid relation condition");
        }
    }
}
