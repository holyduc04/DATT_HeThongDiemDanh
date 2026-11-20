package com.attendance.module.chatbot.engine.compiler;

import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.security.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StructuredQueryPlanDecoderTest {
    private final StructuredQueryPlanDecoder decoder = new StructuredQueryPlanDecoder(new ObjectMapper());

    @Test
    void decodesNestedBooleanTreeAndIndependentTimeWindows() {
        String json = """
                {"seedType":"NAMED_DEPARTMENT","seedName":"Phòng Kỹ thuật",
                 "pipelineSteps":["MEMBERS"],
                 "conditionTree":{"kind":"AND","children":[
                   {"kind":"PREDICATE","attribute":"MONTHLY_LATE_COUNT","operator":"GT","targetValue":3,
                    "timeWindow":{"scope":"MONTH","date":"2026-10-31"}},
                   {"kind":"NOT","child":{"kind":"PREDICATE","attribute":"LEAVE_REQUESTS","operator":"IS_NOT_EMPTY","targetValue":null,
                    "timeWindow":{"scope":"SPECIFIC","date":"2026-10-15"}}}]},
                 "projections":[{"attribute":"USER_FULL_NAME","queryOp":"LIST","claimedValue":null,"topLimit":1,"timeWindow":null},
                                {"attribute":"MONTHLY_LATE_COUNT","queryOp":"ASK","claimedValue":null,"topLimit":1,
                                 "timeWindow":{"scope":"MONTH","date":"2026-10-31"}}]}
                """;
        StructuredQueryPlan plan = decoder.decode(json, "Ai đi muộn hơn 3 lần và không có đơn?");
        assertNotNull(plan);
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("Phòng Kỹ thuật", plan.subjectPipeline().seed().nameFilter());
        assertEquals(1, plan.subjectPipeline().steps().size());
        assertEquals(2, plan.projections().size());
        assertInstanceOf(ConditionNode.LogicalGroupNode.class, plan.conditionTree());
        ConditionNode.LogicalGroupNode group = (ConditionNode.LogicalGroupNode) plan.conditionTree();
        assertInstanceOf(ConditionNode.NotNode.class, group.children().get(1));
        ConditionNode.AtomicPredicateNode predicate = (ConditionNode.AtomicPredicateNode) group.children().get(0);
        assertEquals(3, predicate.targetValue());
        assertEquals("2026-10-31", predicate.timeWindow().date().toString());
        assertEquals("2026-10-31", plan.projections().get(1).timeWindow().date().toString());
    }

    @Test
    void rejectsMissingSubjectInsteadOfDefaultingToSelf() {
        assertNull(decoder.decode("{\"pipelineSteps\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"USER_FULL_NAME\",\"queryOp\":\"ASK\"}]}", "q"));
    }

    @Test
    void rejectsMissingProjectionInsteadOfInventingAnswerTarget() {
        assertNull(decoder.decode("{\"seedType\":\"SELF\",\"pipelineSteps\":[],\"conditionTree\":null,\"projections\":[]}", "q"));
    }

    @Test
    void rejectsBrokenNotAndMissingClaim() {
        String prefix = "{\"seedType\":\"SELF\",\"pipelineSteps\":[],";
        String projection = "\"projections\":[{\"attribute\":\"USER_FULL_NAME\",\"queryOp\":\"ASK\"}]}";
        assertNull(decoder.decode(prefix + "\"conditionTree\":{\"kind\":\"NOT\"}," + projection, "q"));
        assertNull(decoder.decode(prefix + "\"conditionTree\":null,\"projections\":[{\"attribute\":\"BASE_SALARY\",\"queryOp\":\"VERIFY\"}]}", "q"));
    }

    @Test
    void rejectsMoreThanFiveRelationHopsAndInvalidDates() {
        String base = "{\"seedType\":\"SELF\",\"pipelineSteps\":[\"MANAGER\",\"MANAGER\",\"MANAGER\",\"MANAGER\",\"MANAGER\",\"MANAGER\"],\"conditionTree\":null,\"projections\":[{\"attribute\":\"USER_FULL_NAME\",\"queryOp\":\"ASK\"}]}";
        assertNull(decoder.decode(base, "q"));
        String invalidDate = "{\"seedType\":\"SELF\",\"pipelineSteps\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"CHECKIN_TIME\",\"queryOp\":\"ASK\",\"timeWindow\":{\"scope\":\"SPECIFIC\",\"date\":\"2026-02-30\"}}]}";
        assertNull(decoder.decode(invalidDate, "q"));
    }

    @Test
    void acceptsFencedJsonButRejectsExplanatoryText() {
        String json = "{\"seedType\":\"SELF\",\"pipelineSteps\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"LEAVE_BALANCE\",\"queryOp\":\"ASK\"}]}";
        assertNotNull(decoder.decode("```json\n" + json + "\n```", "phép của tôi"));
        assertNull(decoder.decode("Đây là kết quả: " + json, "phép của tôi"));
    }

    @Test
    void decodesSeparateCeoAndBranchManagerProjections() {
        String json = """
                {"seedType":"SELF","seedName":null,"pipelineSteps":[],"conditionTree":null,
                 "projections":[{"attribute":"COMPANY_CEO","queryOp":"ASK"},
                                {"attribute":"BRANCH_MANAGER","queryOp":"ASK"}]}
                """;
        StructuredQueryPlan plan = decoder.decode(json, "Tổng giám đốc hoặc giám đốc chi nhánh của tôi?");
        assertNotNull(plan);
        assertEquals(2, plan.projections().size());
        assertEquals(AttributeKey.COMPANY_CEO, plan.projections().get(0).attribute());
        assertEquals(AttributeKey.BRANCH_MANAGER, plan.projections().get(1).attribute());
        assertTrue(decoder.instruction().contains("Phân biệt LINE_MANAGER"));
    }

    @Test
    void keepsOfSeparateFromAttributeConditionsAndValidatesEdgeTypes() {
        String valid = """
                {"seedType":"SELF","relationConditions":[
                  {"fromType":"USER","operator":"OF","relation":"BRANCH","toType":"BRANCH"},
                  {"fromType":"BRANCH","operator":"OF","relation":"BRANCH_MANAGER","toType":"USER"}],
                 "conditionTree":null,"projections":[{"attribute":"USER_FULL_NAME","queryOp":"ASK"}]}
                """;
        StructuredQueryPlan plan = decoder.decode(valid, "Giám đốc chi nhánh của tôi là ai?");
        assertNotNull(plan);
        assertEquals(2, plan.subjectPipeline().relationConditions().size());
        assertEquals(RelationOperator.OF, plan.subjectPipeline().relationConditions().get(1).operator());
        assertNull(plan.conditionTree());

        assertNull(decoder.decode(valid.replace("\"fromType\":\"BRANCH\",\"operator\":\"OF\",\"relation\":\"BRANCH_MANAGER\"",
                "\"fromType\":\"USER\",\"operator\":\"OF\",\"relation\":\"BRANCH_MANAGER\""), "q"));
        assertNull(decoder.decode(valid.replace("\"operator\":\"OF\",\"relation\":\"BRANCH_MANAGER\"",
                "\"operator\":\"IN\",\"relation\":\"BRANCH_MANAGER\""), "q"));
    }

    @Test
    void decodesGenericMonthTimeWindowForArbitraryMonth() {
        String json = """
                {"seedType":"SELF","seedName":null,"pipelineSteps":[],"conditionTree":null,
                 "projections":[{"attribute":"PAYSLIP_SUMMARY","queryOp":"ASK","timeWindow":{"scope":"MONTH","date":"2026-09-01"}}]}
                """;
        StructuredQueryPlan plan = decoder.decode(json, "cho tôi xin phiếu lương tháng 9");
        assertNotNull(plan);
        var tw = plan.projections().get(0).timeWindow();
        assertNotNull(tw);
        assertEquals("MONTH", tw.scope());
        assertEquals(java.time.LocalDate.of(2026, 9, 1), tw.startDate());
        assertEquals(java.time.LocalDate.of(2026, 9, 30), tw.endDate());
    }

    @Test
    void decodesUnifiedBaseAndRelativeTimeWindowAndNormalizesVerifyQuantifier() {
        String lastYearJson = """
                {"seedType":"SELF","seedName":null,"quantifier":"UNIVERSAL_ALL","relationConditions":[],"conditionTree":null,
                 "projections":[{"attribute":"BASE_SALARY","queryOp":"VERIFY","claimedValue":20000000,"timeWindow":{"unit":"YEAR","offset":-1,"time":null}}]}
                """;
        StructuredQueryPlan plan = decoder.decode(lastYearJson, "lương cơ bản năm trước của tôi có phải 20 triệu không");
        assertNotNull(plan);
        assertEquals(QuantifierType.INDIVIDUAL_LIST, plan.quantifier());
        var tw = plan.projections().get(0).timeWindow();
        int prevYear = java.time.LocalDate.now().getYear() - 1;
        assertEquals(java.time.LocalDate.of(prevYear, 1, 1), tw.startDate());
        assertEquals(java.time.LocalDate.of(prevYear, 12, 31), tw.endDate());
        assertTrue(tw.isFullYear());

        String explicitRangeJson = """
                {"seedType":"SELF","relationConditions":[],"conditionTree":null,
                 "projections":[{"attribute":"ASSIGNED_SHIFT","queryOp":"ASK","timeWindow":{"startDate":"2026-11-01","endDate":"2026-11-08"}}]}
                """;
        StructuredQueryPlan rangePlan = decoder.decode(explicitRangeJson, "lịch từ 01/11 đến 08/11");
        assertNotNull(rangePlan);
        assertEquals(java.time.LocalDate.of(2026, 11, 1), rangePlan.projections().get(0).timeWindow().startDate());
        assertEquals(java.time.LocalDate.of(2026, 11, 8), rangePlan.projections().get(0).timeWindow().endDate());
    }

    @Test
    void coversAllRelativeTimeUnitsReversedRangeSingleDateAndLabels() {
        var now = java.time.LocalDate.now();

        var yesterday = TimeWindow.relative("DAY", -1, java.time.LocalTime.of(8, 15));
        assertTrue(yesterday.isYesterday());
        assertTrue(yesterday.isSingleDay());
        assertEquals(now.minusDays(1), yesterday.startDate());
        assertEquals(java.time.LocalTime.of(8, 15), yesterday.time());
        assertTrue(yesterday.describeDateLabel().startsWith("Hôm qua"));

        var lastWeek = TimeWindow.relative("WEEK", -1, null);
        assertTrue(lastWeek.isRange());
        assertFalse(lastWeek.isSingleDay());
        assertEquals(java.time.DayOfWeek.MONDAY, lastWeek.startDate().getDayOfWeek());
        assertEquals(java.time.DayOfWeek.SUNDAY, lastWeek.endDate().getDayOfWeek());
        assertTrue(lastWeek.describeDateLabel().contains("tuần trước"));

        var nextMonth = TimeWindow.relative("MONTH", 1, null);
        assertTrue(nextMonth.isFullMonth());
        assertEquals(1, nextMonth.startDate().getDayOfMonth());
        assertEquals(nextMonth.endDate().lengthOfMonth(), nextMonth.endDate().getDayOfMonth());
        assertTrue(nextMonth.describeDateLabel().contains("trong tháng"));

        var thisYear = TimeWindow.relative("YEAR", 0, null);
        assertTrue(thisYear.isFullYear());
        assertTrue(thisYear.describeDateLabel().contains("trong năm " + now.getYear()));

        // Swapped startDate/endDate must normalize cleanly
        String swappedJson = """
                {"seedType":"SELF","relationConditions":[],"conditionTree":null,
                 "projections":[{"attribute":"ASSIGNED_SHIFT","queryOp":"ASK","timeWindow":{"startDate":"2026-11-10","endDate":"2026-11-01"}}]}
                """;
        StructuredQueryPlan swappedPlan = decoder.decode(swappedJson, "lịch từ 10/11 đến 01/11");
        assertNotNull(swappedPlan);
        assertEquals(java.time.LocalDate.of(2026, 11, 1), swappedPlan.projections().get(0).timeWindow().startDate());
        assertEquals(java.time.LocalDate.of(2026, 11, 10), swappedPlan.projections().get(0).timeWindow().endDate());

        // Single-day explicit startDate only
        String singleDateJson = """
                {"seedType":"SELF","relationConditions":[],"conditionTree":null,
                 "projections":[{"attribute":"CHECKIN_TIME","queryOp":"ASK","timeWindow":{"startDate":"2026-11-05","time":"08:30"}}]}
                """;
        StructuredQueryPlan singlePlan = decoder.decode(singleDateJson, "giờ check in ngày 5/11");
        assertNotNull(singlePlan);
        assertTrue(singlePlan.projections().get(0).timeWindow().isSingleDay());
        assertEquals(java.time.LocalTime.of(8, 30), singlePlan.projections().get(0).timeWindow().time());
    }

    @Test
    void enforcesSinglePersonQuantifierNormalizationWhilePreservingGroupAndCountQuantifiers() {
        String namedUserVerify = """
                {"seedType":"NAMED_USER","seedName":"Nguyễn Văn A","quantifier":"EXISTS_ANY","relationConditions":[],"conditionTree":null,
                 "projections":[{"attribute":"BASE_SALARY","queryOp":"VERIFY","claimedValue":15000000}]}
                """;
        assertEquals(QuantifierType.INDIVIDUAL_LIST, decoder.decode(namedUserVerify, "lương A có phải 15tr").quantifier());

        String contextUserAsk = """
                {"seedType":"CONTEXT_USER","quantifier":"UNIVERSAL_ALL","relationConditions":[],"conditionTree":null,
                 "projections":[{"attribute":"CHECKIN_STATUS","queryOp":"ASK"}]}
                """;
        assertEquals(QuantifierType.INDIVIDUAL_LIST, decoder.decode(contextUserAsk, "người này đã check in chưa").quantifier());

        String selfCount = """
                {"seedType":"SELF","quantifier":"COUNT","relationConditions":[],"conditionTree":null,
                 "projections":[{"attribute":"MONTHLY_LATE_COUNT","queryOp":"COUNT"}]}
                """;
        assertEquals(QuantifierType.COUNT, decoder.decode(selfCount, "tôi đi muộn bao nhiêu lần").quantifier());

        String groupUniversal = """
                {"seedType":"NAMED_DEPARTMENT","seedName":"Phòng Kỹ thuật","quantifier":"UNIVERSAL_ALL",
                 "relationConditions":[{"fromType":"DEPARTMENT","operator":"IN","relation":"MEMBERS","toType":"USER"}],
                 "conditionTree":{"kind":"PREDICATE","attribute":"CHECKIN_STATUS","operator":"EQ","targetValue":"CHECKED_IN"},
                 "projections":[{"attribute":"USER_FULL_NAME","queryOp":"LIST"}]}
                """;
        assertEquals(QuantifierType.UNIVERSAL_ALL, decoder.decode(groupUniversal, "tất cả phòng kỹ thuật đã điểm danh chưa").quantifier());
    }
}
