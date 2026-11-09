package com.attendance.module.chatbot.engine.relation;

import com.attendance.module.chatbot.engine.subject.EntityType;

/**
 * Điều kiện quan hệ có kiểu giữa 2 thực thể.
 */
public record RelationCondition(
        EntityType fromType,
        RelationOperator operator,
        RelationOp relation,
        EntityType toType
) {
    public RelationCondition {
        boolean validOp = (operator == relation.operator())
                || ((relation == RelationOp.MEMBERS || relation == RelationOp.DEPARTMENTS)
                    && (operator == RelationOperator.IN || operator == RelationOperator.OF));
        if (fromType == null || operator == null || relation == null
                || !validOp || toType != relation.targetType()
                || !relation.sourceTypes().contains(fromType)) {
            throw new IllegalArgumentException("Invalid relation condition");
        }
    }
}
