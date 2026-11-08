package com.attendance.module.chatbot.engine.logic;

import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.relation.SubjectPipeline;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;

import java.util.List;

/**
 * Cây điều kiện lọc đệ quy đa miền (Condition Tree) hỗ trợ AND, OR, NOT xuyên Domain.
 */
public sealed interface ConditionNode permits
        ConditionNode.LogicalGroupNode,
        ConditionNode.NotNode,
        ConditionNode.AtomicPredicateNode,
        ConditionNode.RelationPredicateNode {

    record LogicalGroupNode(LogicalOp operator, List<ConditionNode> children) implements ConditionNode {
        public static LogicalGroupNode and(ConditionNode... nodes) {
            return new LogicalGroupNode(LogicalOp.AND, List.of(nodes));
        }

        public static LogicalGroupNode or(ConditionNode... nodes) {
            return new LogicalGroupNode(LogicalOp.OR, List.of(nodes));
        }
    }

    record NotNode(ConditionNode child) implements ConditionNode {
        public static NotNode of(ConditionNode node) {
            return new NotNode(node);
        }
    }

    record AtomicPredicateNode(
            AttributeKey attribute,
            ComparisonOp operator,
            Object targetValue,
            TimeWindow timeWindow
    ) implements ConditionNode {
        public static AtomicPredicateNode eq(AttributeKey attr, Object val) {
            return new AtomicPredicateNode(attr, ComparisonOp.EQ, val, TimeWindow.today());
        }

        public static AtomicPredicateNode neq(AttributeKey attr, Object val) {
            return new AtomicPredicateNode(attr, ComparisonOp.NEQ, val, TimeWindow.today());
        }

        public static AtomicPredicateNode gt(AttributeKey attr, Object val) {
            return new AtomicPredicateNode(attr, ComparisonOp.GT, val, TimeWindow.today());
        }

        public static AtomicPredicateNode gte(AttributeKey attr, Object val) {
            return new AtomicPredicateNode(attr, ComparisonOp.GTE, val, TimeWindow.today());
        }

        public static AtomicPredicateNode lt(AttributeKey attr, Object val) {
            return new AtomicPredicateNode(attr, ComparisonOp.LT, val, TimeWindow.today());
        }

        public static AtomicPredicateNode lte(AttributeKey attr, Object val) {
            return new AtomicPredicateNode(attr, ComparisonOp.LTE, val, TimeWindow.today());
        }

        public static AtomicPredicateNode in(AttributeKey attr, Object val) {
            return new AtomicPredicateNode(attr, ComparisonOp.IN, val, TimeWindow.today());
        }
    }

    record RelationPredicateNode(
            SubjectPipeline pipeline
    ) implements ConditionNode {
        public static RelationPredicateNode of(SubjectPipeline pipeline) {
            return new RelationPredicateNode(pipeline);
        }

        public static RelationPredicateNode of(SeedSpec seed, RelationOp... ops) {
            return new RelationPredicateNode(SubjectPipeline.of(seed, ops));
        }
    }
}
