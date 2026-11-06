package com.attendance.module.chatbot.engine.model;

/**
 * Mệnh đề trích xuất / đối chiếu dữ liệu của câu truy vấn.
 */
public record ProjectionClause(
        AttributeKey attribute,
        QueryOp queryOp,
        Object claimedValue,
        TimeWindow timeWindow
) {
    public static ProjectionClause ask(AttributeKey attr) {
        return new ProjectionClause(attr, QueryOp.ASK, null, TimeWindow.today());
    }

    public static ProjectionClause verify(AttributeKey attr, Object claimed) {
        return new ProjectionClause(attr, QueryOp.VERIFY, claimed, TimeWindow.today());
    }

    public static ProjectionClause list(AttributeKey attr) {
        return new ProjectionClause(attr, QueryOp.LIST, null, TimeWindow.today());
    }

    public static ProjectionClause count(AttributeKey attr) {
        return new ProjectionClause(attr, QueryOp.COUNT, null, TimeWindow.today());
    }

    public static ProjectionClause eligibility(AttributeKey attr, Object claimedTime) {
        return new ProjectionClause(attr, QueryOp.ELIGIBILITY, claimedTime, TimeWindow.today());
    }
}
