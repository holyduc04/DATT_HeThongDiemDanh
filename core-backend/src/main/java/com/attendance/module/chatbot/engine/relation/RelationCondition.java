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
        if (fromType == null || operator == null || relation == null
                || operator != relation.operator() || toType != relation.targetType()
                || !relation.sourceTypes().contains(fromType)) {
            throw new IllegalArgumentException("Invalid relation condition");
        }
    }
}
