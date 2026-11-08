package com.attendance.module.chatbot.engine.logic;

import com.attendance.module.chatbot.engine.temporal.TimeWindow;

/**
 * Mệnh đề trích xuất / đối chiếu dữ liệu của câu truy vấn.
 */
public record ProjectionClause(
        AttributeKey attribute,
        QueryOp queryOp,
        Object claimedValue,
        TimeWindow timeWindow,
        int topLimit
) {
    public ProjectionClause {
        if (topLimit <= 0) {
            topLimit = 1;
        }
    }

    public ProjectionClause(
            AttributeKey attribute,
            QueryOp queryOp,
            Object claimedValue,
            TimeWindow timeWindow) {
        this(attribute, queryOp, claimedValue, timeWindow, 1);
    }

    public static ProjectionClause ask(AttributeKey attr) {
        return new ProjectionClause(attr, QueryOp.ASK, null, TimeWindow.today(), 1);
    }

    public static ProjectionClause ask(AttributeKey attr, TimeWindow timeWindow) {
        return new ProjectionClause(attr, QueryOp.ASK, null, timeWindow, 1);
    }

    public static ProjectionClause verify(AttributeKey attr, Object claimed) {
        return new ProjectionClause(attr, QueryOp.VERIFY, claimed, TimeWindow.today(), 1);
    }

    public static ProjectionClause list(AttributeKey attr) {
        return new ProjectionClause(attr, QueryOp.LIST, null, TimeWindow.today(), 1);
    }

    public static ProjectionClause count(AttributeKey attr) {
        return new ProjectionClause(attr, QueryOp.COUNT, null, TimeWindow.today(), 1);
    }

    public static ProjectionClause eligibility(AttributeKey attr, Object claimedTime) {
        return new ProjectionClause(attr, QueryOp.ELIGIBILITY, claimedTime, TimeWindow.today(), 1);
    }

    public static ProjectionClause max(AttributeKey attr) {
        return max(attr, 1);
    }

    public static ProjectionClause max(AttributeKey attr, int topLimit) {
        return new ProjectionClause(attr, QueryOp.MAX, null, TimeWindow.today(), topLimit);
    }

    public static ProjectionClause min(AttributeKey attr) {
        return min(attr, 1);
    }

    public static ProjectionClause min(AttributeKey attr, int topLimit) {
        return new ProjectionClause(attr, QueryOp.MIN, null, TimeWindow.today(), topLimit);
    }
}
