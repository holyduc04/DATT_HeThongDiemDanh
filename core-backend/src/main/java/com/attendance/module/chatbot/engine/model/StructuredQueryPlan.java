package com.attendance.module.chatbot.engine.model;

import java.util.Collections;
import java.util.List;

/**
 * Kế hoạch truy vấn có cấu trúc biểu diễn ý đồ người dùng thành biểu thức đại số tập hợp:
 * Result = Project_And_Operate(Filter(Pipeline(Seed), ConditionTree), Projections)
 */
public record StructuredQueryPlan(
        String rawQuery,
        SubjectPipeline subjectPipeline,
        ConditionNode conditionTree,
        List<ProjectionClause> projections,
        QuantifierType quantifier
) {
    public StructuredQueryPlan {
        if (projections == null) {
            projections = Collections.emptyList();
        }
        if (quantifier == null) {
            quantifier = QuantifierType.INDIVIDUAL_LIST;
        }
    }

    public StructuredQueryPlan(
            String rawQuery,
            SubjectPipeline subjectPipeline,
            ConditionNode conditionTree,
            List<ProjectionClause> projections
    ) {
        this(rawQuery, subjectPipeline, conditionTree, projections, QuantifierType.INDIVIDUAL_LIST);
    }
}
