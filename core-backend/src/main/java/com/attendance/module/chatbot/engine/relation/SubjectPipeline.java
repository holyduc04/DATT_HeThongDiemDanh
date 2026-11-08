package com.attendance.module.chatbot.engine.relation;

import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.subject.SeedSpec;

import java.util.Collections;
import java.util.List;

/**
 * Chuỗi quan hệ bắc cầu N bước từ hạt giống SeedSpec qua các RelationOp.
 * Giới hạn an toàn MAX_HOPS = 5 để chống lặp vô hạn.
 */
public record SubjectPipeline(
        SeedSpec seed,
        List<RelationOp> steps
) {
    public static final int MAX_HOPS = 5;

    public SubjectPipeline {
        if (steps == null) {
            steps = Collections.emptyList();
        } else if (steps.size() > MAX_HOPS) {
            steps = steps.subList(0, MAX_HOPS);
        }
    }

    public static SubjectPipeline of(SeedSpec seed, RelationOp... ops) {
        return new SubjectPipeline(seed, (ops != null && ops.length > 0) ? List.of(ops) : Collections.emptyList());
    }

    public static SubjectPipeline self() {
        return new SubjectPipeline(SeedSpec.self(), Collections.emptyList());
    }

    /** Kiểm tra tính hợp lệ và xuất danh sách các quan hệ giữa các thực thể */
    public List<RelationCondition> relationConditions() {
        if (seed == null || seed.targetType() == null) throw new IllegalArgumentException("Missing seed");
        EntityType current = seed.targetType();
        java.util.ArrayList<RelationCondition> relations = new java.util.ArrayList<>();
        for (RelationOp step : steps) {
            RelationCondition relation = new RelationCondition(current, step.operator(), step, step.targetType());
            relations.add(relation);
            current = relation.toType();
        }
        return List.copyOf(relations);
    }
}
