package com.attendance.module.chatbot.engine.ast;

import com.attendance.module.chatbot.engine.logic.ConditionNode;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.logic.QuantifierType;
import com.attendance.module.chatbot.engine.relation.SubjectPipeline;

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
        QuantifierType quantifier,
        Integer targetCardinality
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
            List<ProjectionClause> projections,
            QuantifierType quantifier
    ) {
        this(rawQuery, subjectPipeline, conditionTree, projections, quantifier, null);
    }

    public StructuredQueryPlan(
            String rawQuery,
            SubjectPipeline subjectPipeline,
            ConditionNode conditionTree,
            List<ProjectionClause> projections
    ) {
        this(rawQuery, subjectPipeline, conditionTree, projections, QuantifierType.INDIVIDUAL_LIST, null);
    }

    public static final StructuredQueryPlan CANNOT_PARSE = new StructuredQueryPlan("__CANNOT_PARSE__", null, null, Collections.emptyList(), QuantifierType.INDIVIDUAL_LIST, null);

    public boolean isCannotParse() {
        return "__CANNOT_PARSE__".equals(rawQuery);
    }
}
