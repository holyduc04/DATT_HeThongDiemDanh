package com.attendance.module.chatbot.engine.compiler;

import com.attendance.module.chatbot.engine.model.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Validates model output before it reaches the resolver, RBAC evaluator or database. */
@Component
public class StructuredQueryPlanDecoder {
    private static final int MAX_DEPTH = 8;
    private static final int MAX_NODES = 32;
    private final ObjectMapper objectMapper;

    public StructuredQueryPlanDecoder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String instruction() {
        return """
                Bạn là bộ phân tích câu hỏi nhân sự. Chỉ xuất một JSON object, không markdown.
                Không đoán dữ liệu hoặc quyền của người hỏi. Chỉ phân tích cú pháp câu hỏi.
                Schema:
                {"seedType":"SELF|NAMED_USER|NAMED_DEPARTMENT|NAMED_BRANCH|MY_AUTHORIZED_SCOPE|ALL_TENANT|CONTEXT_USER|CONTEXT_DEPARTMENT|CONTEXT_BRANCH",
                 "seedName":null hoặc tên nguyên văn,
                 "pipelineSteps":["MANAGER_OF|SUBORDINATES_OF|DEPARTMENT_OF|BRANCH_OF|DEPARTMENTS_IN|MEMBERS_OF|COLLEAGUES_OF"],
                 "conditionTree":null hoặc node,
                 "projections":[{"attribute":"AttributeKey enum", "queryOp":"ASK|VERIFY|LIST|COUNT|ELIGIBILITY|MAX|MIN",
                                 "claimedValue":null hoặc giá trị người hỏi khẳng định,"timeWindow":null hoặc timeWindow,"topLimit":1}]}
                node = {"kind":"AND|OR","children":[node,node,...]}
                    hoặc {"kind":"NOT","child":node}
                    hoặc {"kind":"PREDICATE","attribute":"AttributeKey enum",
                           "operator":"EQ|NEQ|GT|GTE|LT|LTE|IN|IS_EMPTY|IS_NOT_EMPTY",
                           "targetValue":null hoặc giá trị,"timeWindow":null hoặc timeWindow}
                timeWindow = {"scope":"TODAY|THIS_MONTH|MONTH|SPECIFIC","date":"YYYY-MM-DD","time":null hoặc "HH:mm"}.
                Dùng ngày cuối tháng cho truy vấn tháng đã qua; ngày hôm nay cho tháng hiện tại.
                Thuộc tính hợp lệ: %s
                Phân biệt LINE_MANAGER (quản lý trực tiếp/trưởng phòng), BRANCH_MANAGER (giám đốc hoặc người phụ trách chi nhánh), COMPANY_CEO (Tổng giám đốc/CEO).
                Câu hỏi "Tổng giám đốc hoặc giám đốc chi nhánh của tôi" cần hai projections COMPANY_CEO và BRANCH_MANAGER, seed SELF, pipelineSteps rỗng.
                Không suy diễn CEO từ chức danh giám đốc chi nhánh hoặc từ quyền ROLE_DIRECTOR.
                Ngày hiện tại: %s. Giữ nguyên mọi điều kiện AND/OR/NOT và từng vế cần trả lời.
                Nếu không hiểu chắc cấu trúc, trả về JSON {"cannotParse":true}.
                """.formatted(java.util.Arrays.toString(AttributeKey.values()), LocalDate.now());
    }

    public StructuredQueryPlan decode(String response, String rawQuery) {
        try {
            if (response == null || response.isBlank() || response.length() > 32_000) return null;
            String json = response.trim();
            if (json.startsWith("```")) {
                int newline = json.indexOf('\n');
                if (newline < 0 || !json.endsWith("```")) return null;
                json = json.substring(newline + 1, json.length() - 3).trim();
            }
            JsonNode root = objectMapper.readTree(json);
            if (!root.isObject() || root.path("cannotParse").asBoolean(false)) return null;

            SeedType seedType = requiredEnum(root, "seedType", SeedType.class);
            String seedName = nullableText(root, "seedName");
            if (isNamed(seedType) && (seedName == null || seedName.isBlank())) return null;
            if (seedName != null && seedName.length() > 200) return null;

            JsonNode stepsNode = root.get("pipelineSteps");
            if (stepsNode == null || !stepsNode.isArray() || stepsNode.size() > SubjectPipeline.MAX_HOPS) return null;
            List<RelationOp> steps = new ArrayList<>();
            for (JsonNode step : stepsNode) steps.add(RelationOp.valueOf(step.asText()));

            JsonNode conditionNode = root.get("conditionTree");
            if (conditionNode == null) return null;
            int[] nodeCount = {0};
            ConditionNode condition = conditionNode.isNull() ? null : readCondition(conditionNode, 0, nodeCount);

            JsonNode projectionsNode = root.get("projections");
            if (projectionsNode == null || !projectionsNode.isArray()
                    || projectionsNode.isEmpty() || projectionsNode.size() > 12) return null;
            List<ProjectionClause> projections = new ArrayList<>();
            for (JsonNode p : projectionsNode) {
                if (!p.isObject()) return null;
                AttributeKey attr = requiredEnum(p, "attribute", AttributeKey.class);
                QueryOp op = requiredEnum(p, "queryOp", QueryOp.class);
                Object claim = scalar(p, "claimedValue");
                if (op == QueryOp.VERIFY && claim == null) return null;
                int topLimit = p.path("topLimit").asInt(1);
                if (topLimit < 1 || topLimit > 100) return null;
                projections.add(new ProjectionClause(attr, op, claim, readWindow(p.get("timeWindow")), topLimit));
            }
            return new StructuredQueryPlan(rawQuery, new SubjectPipeline(new SeedSpec(seedType, seedName), steps),
                    condition, projections);
        } catch (Exception ignored) {
            return null;
        }
    }

    private ConditionNode readCondition(JsonNode node, int depth, int[] count) {
        if (!node.isObject() || depth >= MAX_DEPTH || ++count[0] > MAX_NODES) throw new IllegalArgumentException("Invalid condition tree");
        String kind = requiredText(node, "kind");
        if ("NOT".equals(kind)) {
            JsonNode child = node.get("child");
            if (child == null) throw new IllegalArgumentException("Missing NOT child");
            return new ConditionNode.NotNode(readCondition(child, depth + 1, count));
        }
        if ("AND".equals(kind) || "OR".equals(kind)) {
            JsonNode children = node.get("children");
            if (children == null || !children.isArray() || children.size() < 2) throw new IllegalArgumentException("Missing group children");
            List<ConditionNode> parsed = new ArrayList<>();
            for (JsonNode child : children) parsed.add(readCondition(child, depth + 1, count));
            return new ConditionNode.LogicalGroupNode(LogicalOp.valueOf(kind), parsed);
        }
        if (!"PREDICATE".equals(kind)) throw new IllegalArgumentException("Unknown condition kind");
        AttributeKey attr = requiredEnum(node, "attribute", AttributeKey.class);
        ComparisonOp op = requiredEnum(node, "operator", ComparisonOp.class);
        Object value = scalar(node, "targetValue");
        if (op != ComparisonOp.IS_EMPTY && op != ComparisonOp.IS_NOT_EMPTY && value == null) {
            throw new IllegalArgumentException("Missing predicate value");
        }
        return new ConditionNode.AtomicPredicateNode(attr, op, value, readWindow(node.get("timeWindow")));
    }

    private TimeWindow readWindow(JsonNode node) {
        if (node == null || node.isNull()) return null;
        if (!node.isObject()) throw new IllegalArgumentException("Invalid time window");
        String scope = requiredText(node, "scope");
        if (!List.of("TODAY", "THIS_MONTH", "MONTH", "SPECIFIC").contains(scope)) throw new IllegalArgumentException("Unknown time scope");
        LocalDate date = node.hasNonNull("date") ? LocalDate.parse(node.get("date").asText()) : null;
        if (date == null) throw new IllegalArgumentException("Missing reference date");
        LocalTime time = node.hasNonNull("time") ? LocalTime.parse(node.get("time").asText()) : null;
        return new TimeWindow(scope, date, time);
    }

    private static boolean isNamed(SeedType type) {
        return type == SeedType.NAMED_USER || type == SeedType.NAMED_DEPARTMENT || type == SeedType.NAMED_BRANCH;
    }

    private static String nullableText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.isTextual() ? value.asText().trim() : null;
    }

    private static String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) throw new IllegalArgumentException("Missing " + field);
        return value.asText();
    }

    private static <E extends Enum<E>> E requiredEnum(JsonNode node, String field, Class<E> type) {
        return Enum.valueOf(type, requiredText(node, field));
    }

    private static Object scalar(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        if (value.isTextual()) return value.asText();
        if (value.isNumber()) return value.numberValue();
        if (value.isBoolean()) return value.booleanValue();
        throw new IllegalArgumentException("Invalid scalar");
    }
}
