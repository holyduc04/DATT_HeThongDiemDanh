package com.attendance.module.chatbot.engine.compiler;

import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.security.*;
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
        return instruction(null, null);
    }

    public String instruction(com.attendance.module.chatbot.engine.context.ConversationEntityMemory.TurnSnapshot focus) {
        return instruction(focus, null);
    }

    public String instruction(
            com.attendance.module.chatbot.engine.context.ConversationEntityMemory.TurnSnapshot focus,
            String dynamicExemplarsBlock) {
        String base = """
                Bạn là bộ phân tích câu hỏi nhân sự. Chỉ xuất một JSON object, không markdown.
                Không đoán dữ liệu hoặc quyền của người hỏi. Chỉ phân tích cú pháp câu hỏi.
                Schema:
                {"seedType":"SELF|NAMED_USER|NAMED_DEPARTMENT|NAMED_BRANCH|MY_AUTHORIZED_SCOPE|ALL_TENANT|CONTEXT_USER|CONTEXT_DEPARTMENT|CONTEXT_BRANCH",
                 "seedName":null hoặc tên nguyên văn,
                 "quantifier":"INDIVIDUAL_LIST|COUNT|EXISTS_ANY|UNIVERSAL_ALL",
                 "targetCardinality":null hoặc số nguyên (ví dụ: 2 khi có "2 người này", "cả hai"),
                 "relationConditions":[{"fromType":"USER|DEPARTMENT|BRANCH|TENANT","operator":"OF|IN","relation":"MANAGER|SUBORDINATES|DEPARTMENT|BRANCH|DEPARTMENTS|MEMBERS|COLLEAGUES|BRANCH_MANAGER","toType":"USER|DEPARTMENT|BRANCH|TENANT"}],
                 "conditionTree":null hoặc node,
                 "projections":[{"attribute":"AttributeKey enum", "queryOp":"ASK|VERIFY|LIST|COUNT|ELIGIBILITY|MAX|MIN",
                                 "claimedValue":null hoặc giá trị người hỏi khẳng định,"timeWindow":null hoặc timeWindow,"topLimit":1}]}
                node = {"kind":"AND|OR","children":[node,node,...]}
                    hoặc {"kind":"NOT","child":node}
                    hoặc {"kind":"RELATION","seedType":"...","seedName":null hoặc tên,"relationConditions":[...]}
                    hoặc {"kind":"PREDICATE","attribute":"AttributeKey enum",
                           "operator":"EQ|NEQ|GT|GTE|LT|LTE|IN|IS_EMPTY|IS_NOT_EMPTY",
                           "targetValue":null hoặc giá trị,"timeWindow":null hoặc timeWindow}
                timeWindow = {"scope":"TODAY|YESTERDAY|TOMORROW|THIS_WEEK|NEXT_WEEK|LAST_WEEK|THIS_MONTH|MONTH|SPECIFIC|RANGE","date":"YYYY-MM-DD","time":null hoặc "HH:mm","startDate":null hoặc "YYYY-MM-DD","endDate":null hoặc "YYYY-MM-DD"}.
                Dùng THIS_WEEK cho "tuần này", NEXT_WEEK cho "tuần sau/tuần tới", LAST_WEEK cho "tuần trước". Dùng RANGE cho dải ngày tùy biến (ví dụ từ ngày X đến ngày Y).
                Thuộc tính hợp lệ: %s
                quantifier mặc định là INDIVIDUAL_LIST. Dùng UNIVERSAL_ALL khi câu hỏi có "tất cả/toàn bộ... đã... chưa", EXISTS_ANY khi hỏi "có ai... không", COUNT khi hỏi "bao nhiêu người".
                relationConditions là chuỗi quan hệ có kiểu; operator OF/IN đứng riêng, không nằm trong tên relation.
                conditionTree chỉ chứa AND/OR/NOT và thuộc tính lọc.
                Phân biệt LINE_MANAGER (quản lý trực tiếp/trưởng phòng), BRANCH_MANAGER (giám đốc/người phụ trách/lãnh đạo chi nhánh), COMPANY_CEO (Tổng giám đốc/CEO).
                Câu hỏi "Giám đốc chi nhánh của tôi là ai" có seed SELF, relationConditions USER-OF-BRANCH-BRANCH rồi BRANCH-OF-BRANCH_MANAGER-USER, projection USER_FULL_NAME.
                Câu hỏi "Tổng giám đốc hoặc giám đốc chi nhánh của tôi" cần hai projections COMPANY_CEO và BRANCH_MANAGER, seed SELF, relationConditions rỗng.
                Không suy diễn CEO từ chức danh giám đốc chi nhánh hoặc từ quyền ROLE_DIRECTOR.
                Ngày hiện tại: %s. Giữ nguyên mọi điều kiện AND/OR/NOT và từng vế cần trả lời.

                === CÁC VÍ DỤ MẪU (FEW-SHOT EXAMPLES) ===
                Ví dụ 1: "cho tôi xin thông tin của trụ sở chính"
                JSON: {"seedType":"NAMED_BRANCH","seedName":"Trụ sở chính","quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,"projections":[{"attribute":"BRANCH_NAME","queryOp":"ASK","claimedValue":null,"timeWindow":null,"topLimit":1}]}

                Ví dụ 2: "cho tôi xin lịch làm việc từ ngày 01/11 đến ngày 08/11/2026"
                JSON: {"seedType":"SELF","seedName":null,"quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,"projections":[{"attribute":"ASSIGNED_SHIFT","queryOp":"ASK","claimedValue":null,"timeWindow":{"scope":"RANGE","date":"2026-11-01","startDate":"2026-11-01","endDate":"2026-11-08"},"topLimit":1}]}

                Ví dụ 3: "hôm nay tôi có đi muộn không"
                JSON: {"seedType":"SELF","seedName":null,"quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,"projections":[{"attribute":"CHECKIN_STATUS","queryOp":"ASK","claimedValue":null,"timeWindow":{"scope":"TODAY","date":"%s"},"topLimit":1}]}

                Nếu không hiểu chắc cấu trúc, trả về JSON {"cannotParse":true}.
                """.formatted(java.util.Arrays.toString(AttributeKey.values()), LocalDate.now(), LocalDate.now());

        StringBuilder sb = new StringBuilder(base);
        if (focus != null) {
            sb.append("\n=== TIÊU ĐIỂM NGỮ CẢNH HỘI THOẠI HIỆN TẠI (CONVERSATION FOCUS) ===\n");
            if (focus.resolvedBranch() != null) {
                sb.append("- Chi nhánh tiêu điểm gần nhất: ")
                  .append(focus.resolvedBranch().displayName() != null ? focus.resolvedBranch().displayName() : "Chi nhánh")
                  .append(" (ID: ").append(focus.resolvedBranch().id()).append(") -> Sử dụng cho CONTEXT_BRANCH\n");
            }
            if (focus.resolvedDepartment() != null) {
                sb.append("- Phòng ban tiêu điểm gần nhất: ")
                  .append(focus.resolvedDepartment().displayName() != null ? focus.resolvedDepartment().displayName() : "Phòng ban")
                  .append(" (ID: ").append(focus.resolvedDepartment().id()).append(") -> Sử dụng cho CONTEXT_DEPARTMENT\n");
            }
            if (focus.resolvedUsers() != null && !focus.resolvedUsers().isEmpty()) {
                sb.append("- Nhân sự tiêu điểm gần nhất: ")
                  .append(focus.resolvedUsers().get(0).displayName() != null ? focus.resolvedUsers().get(0).displayName() : "Nhân sự")
                  .append(" (ID: ").append(focus.resolvedUsers().get(0).id()).append(") -> Sử dụng cho CONTEXT_USER\n");
            }
            sb.append("""
            QUY TẮC BẮT BUỘC KHI CÂU HỎI CÓ ĐẠI TỪ CHỈ ĐỊNH / NỐI TIẾP:
            1. Nếu câu hỏi dùng đại từ chỉ địa điểm ("trong này", "ở đây", "tại đây", "bên trong nó", "trong đó", "ở đó", "tại đó", "của nó", "chi nhánh này/đó/ấy"...) mà có Chi nhánh tiêu điểm: BẮT BUỘC dùng seedType = "CONTEXT_BRANCH". TUYỆT ĐỐI KHÔNG dùng ALL_TENANT.
            2. Khi hỏi các phòng ban trực thuộc chi nhánh tiêu điểm ("các phòng ban", "phòng ban trong này", "phòng ban bên trong nó", "danh sách phòng ban", hoặc câu hỏi cụt: "phòng ban ??", "chi nhánh ?"):
               seedType = "CONTEXT_BRANCH",
               relationConditions = [{"fromType":"BRANCH","operator":"IN","relation":"DEPARTMENTS","toType":"DEPARTMENT"}],
               projections = [{"attribute":"DEPARTMENT_NAME","queryOp":"LIST"}]
            3. Nếu câu hỏi dùng đại từ chỉ phòng ban ("phòng này", "phòng đó", "bộ phận này"...): dùng seedType = "CONTEXT_DEPARTMENT".
            4. Nếu câu hỏi dùng đại từ chỉ người ("người này", "người đó", "anh ấy", "chị ấy"...): dùng seedType = "CONTEXT_USER".

            Ví dụ nối tiếp: Người hỏi nói "thông tin các phòng ban trong này" hoặc "phòng ban ??"
            JSON: {"seedType":"CONTEXT_BRANCH","seedName":null,"quantifier":"INDIVIDUAL_LIST","relationConditions":[{"fromType":"BRANCH","operator":"IN","relation":"DEPARTMENTS","toType":"DEPARTMENT"}],"conditionTree":null,"projections":[{"attribute":"DEPARTMENT_NAME","queryOp":"LIST","claimedValue":null,"timeWindow":null,"topLimit":10}]}
            """);
        }

        if (dynamicExemplarsBlock != null && !dynamicExemplarsBlock.isBlank()) {
            sb.append("\n").append(dynamicExemplarsBlock).append("\n");
        }
        return sb.toString();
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

            JsonNode stepsNode = root.has("relationConditions") ? root.get("relationConditions") : root.get("pipelineSteps");
            List<RelationOp> steps = new ArrayList<>();
            if (stepsNode != null && stepsNode.isArray()) {
                if (stepsNode.size() > SubjectPipeline.MAX_HOPS) return null;
                for (JsonNode step : stepsNode) {
                    if (root.has("relationConditions")) {
                        if (!step.isObject()) return null;
                        EntityType from = requiredEnum(step, "fromType", EntityType.class);
                        RelationOperator operator = requiredEnum(step, "operator", RelationOperator.class);
                        RelationOp relation = requiredEnum(step, "relation", RelationOp.class);
                        EntityType to = requiredEnum(step, "toType", EntityType.class);
                        new RelationCondition(from, operator, relation, to);
                        steps.add(relation);
                    } else {
                        steps.add(RelationOp.valueOf(step.asText()));
                    }
                }
            }
            SubjectPipeline pipeline = new SubjectPipeline(new SeedSpec(seedType, seedName), steps);
            List<RelationCondition> typedRelations = pipeline.relationConditions();
            if (root.has("relationConditions") && stepsNode != null && stepsNode.isArray()) {
                for (int i = 0; i < typedRelations.size(); i++) {
                    JsonNode edge = stepsNode.get(i);
                    if (typedRelations.get(i).fromType() != requiredEnum(edge, "fromType", EntityType.class)
                            || typedRelations.get(i).operator() != requiredEnum(edge, "operator", RelationOperator.class)
                            || typedRelations.get(i).toType() != requiredEnum(edge, "toType", EntityType.class)) return null;
                }
            }

            JsonNode conditionNode = root.get("conditionTree");
            int[] nodeCount = {0};
            ConditionNode condition = (conditionNode == null || conditionNode.isNull()) ? null : readCondition(conditionNode, 0, nodeCount);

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

            QuantifierType quantifier = QuantifierType.INDIVIDUAL_LIST;
            if (root.has("quantifier") && !root.get("quantifier").isNull()) {
                try {
                    quantifier = requiredEnum(root, "quantifier", QuantifierType.class);
                } catch (Exception ignored) {}
            }

            Integer targetCardinality = null;
            if (root.hasNonNull("targetCardinality")) {
                try {
                    targetCardinality = root.get("targetCardinality").asInt();
                } catch (Exception ignored) {}
            }

            return new StructuredQueryPlan(rawQuery, pipeline, condition, projections, quantifier, targetCardinality);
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
        if ("RELATION".equals(kind)) {
            SeedType seedType = requiredEnum(node, "seedType", SeedType.class);
            String seedName = nullableText(node, "seedName");
            List<RelationOp> steps = new ArrayList<>();
            JsonNode stepsNode = node.has("relationConditions") ? node.get("relationConditions") : node.get("pipelineSteps");
            if (stepsNode != null && stepsNode.isArray()) {
                for (JsonNode step : stepsNode) {
                    if (node.has("relationConditions")) {
                        steps.add(requiredEnum(step, "relation", RelationOp.class));
                    } else {
                        steps.add(RelationOp.valueOf(step.asText()));
                    }
                }
            }
            return new ConditionNode.RelationPredicateNode(new SubjectPipeline(new SeedSpec(seedType, seedName), steps));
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
        if (!List.of("TODAY", "YESTERDAY", "TOMORROW", "THIS_MONTH", "MONTH", "SPECIFIC", "THIS_WEEK", "NEXT_WEEK", "LAST_WEEK", "RANGE").contains(scope)) throw new IllegalArgumentException("Unknown time scope: " + scope);
        if ("RANGE".equalsIgnoreCase(scope)) {
            LocalDate start = node.hasNonNull("startDate") ? LocalDate.parse(node.get("startDate").asText()) : null;
            LocalDate end = node.hasNonNull("endDate") ? LocalDate.parse(node.get("endDate").asText()) : null;
            if (start != null && end != null) {
                return TimeWindow.range("RANGE", start, end);
            }
        }
        if ("THIS_WEEK".equalsIgnoreCase(scope)) return TimeWindow.thisWeek();
        if ("NEXT_WEEK".equalsIgnoreCase(scope)) return TimeWindow.nextWeek();
        if ("LAST_WEEK".equalsIgnoreCase(scope)) return TimeWindow.lastWeek();
        if ("THIS_MONTH".equalsIgnoreCase(scope)) return TimeWindow.thisMonth();
        if ("YESTERDAY".equalsIgnoreCase(scope)) return TimeWindow.yesterday();
        if ("TOMORROW".equalsIgnoreCase(scope)) return TimeWindow.tomorrow();
        if ("TODAY".equalsIgnoreCase(scope)) return TimeWindow.today();
        LocalDate date = node.hasNonNull("date") ? LocalDate.parse(node.get("date").asText()) : null;
        if (date == null) throw new IllegalArgumentException("Missing reference date");
        LocalTime time = node.hasNonNull("time") ? LocalTime.parse(node.get("time").asText()) : null;
        return new TimeWindow(scope, date, time);
    }

    public String encode(StructuredQueryPlan plan) {
        if (plan == null || plan.subjectPipeline() == null || plan.subjectPipeline().seed() == null) {
            return null;
        }
        try {
            var root = objectMapper.createObjectNode();
            root.put("seedType", plan.subjectPipeline().seed().type().name());
            if (plan.subjectPipeline().seed().nameFilter() != null) {
                root.put("seedName", plan.subjectPipeline().seed().nameFilter());
            } else {
                root.putNull("seedName");
            }
            root.put("quantifier", plan.quantifier() != null ? plan.quantifier().name() : QuantifierType.INDIVIDUAL_LIST.name());
            if (plan.targetCardinality() != null) {
                root.put("targetCardinality", plan.targetCardinality());
            } else {
                root.putNull("targetCardinality");
            }

            var stepsNode = root.putArray("relationConditions");
            var relations = plan.subjectPipeline().relationConditions();
            if (relations != null) {
                for (var r : relations) {
                    var rNode = stepsNode.addObject();
                    rNode.put("fromType", r.fromType().name());
                    rNode.put("operator", r.operator().name());
                    rNode.put("relation", r.relation().name());
                    rNode.put("toType", r.toType().name());
                }
            }

            root.putNull("conditionTree");

            var projArray = root.putArray("projections");
            if (plan.projections() != null) {
                for (var p : plan.projections()) {
                    var pNode = projArray.addObject();
                    pNode.put("attribute", p.attribute().name());
                    pNode.put("queryOp", p.queryOp().name());
                    if (p.claimedValue() != null) {
                        pNode.put("claimedValue", String.valueOf(p.claimedValue()));
                    } else {
                        pNode.putNull("claimedValue");
                    }
                    if (p.timeWindow() != null) {
                        var twNode = pNode.putObject("timeWindow");
                        twNode.put("scope", p.timeWindow().scope());
                        if (p.timeWindow().date() != null) twNode.put("date", p.timeWindow().date().toString());
                        if (p.timeWindow().startDate() != null) twNode.put("startDate", p.timeWindow().startDate().toString());
                        if (p.timeWindow().endDate() != null) twNode.put("endDate", p.timeWindow().endDate().toString());
                    } else {
                        pNode.putNull("timeWindow");
                    }
                    pNode.put("topLimit", p.topLimit());
                }
            }
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            return null;
        }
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
