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
        return instruction(null, null, null);
    }

    public String instruction(com.attendance.module.chatbot.engine.context.ConversationEntityMemory.TurnSnapshot focus) {
        return instruction(focus, null, null);
    }

    public String instruction(
            com.attendance.module.chatbot.engine.context.ConversationEntityMemory.TurnSnapshot focus,
            String dynamicExemplarsBlock) {
        return instruction(focus, null, dynamicExemplarsBlock);
    }

    public String instruction(
            com.attendance.module.chatbot.engine.context.ConversationEntityMemory.TurnSnapshot focus,
            List<com.attendance.module.chatbot.dto.ChatTurnItem> recentTurns,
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
                timeWindow = {"startDate":"YYYY-MM-DD","endDate":"YYYY-MM-DD","time":null hoặc "HH:mm"}
                             hoặc {"unit":"DAY|WEEK|MONTH|YEAR","offset":số_nguyên,"time":null hoặc "HH:mm"}.
                Dùng unit + offset cho mốc tương đối (0 là hiện tại, -1 là trước, +1 là sau: vd "tuần trước" -> unit="WEEK", offset=-1; "năm trước" -> unit="YEAR", offset=-1). Dùng startDate/endDate cho ngày cụ thể hoặc khoảng ngày tùy biến (1 ngày thì startDate == endDate).
                Thuộc tính hợp lệ: %s
                quantifier mặc định là INDIVIDUAL_LIST. Dùng UNIVERSAL_ALL khi hỏi tập thể nhiều người ("tất cả/toàn bộ... đã... chưa"), EXISTS_ANY khi hỏi "có ai... không", COUNT khi hỏi "bao nhiêu người". Với câu hỏi về 1 cá nhân (SELF, NAMED_USER, CONTEXT_USER) kể cả dạng Có/Không hay xác minh ("có phải... không", "đúng không"), quantifier LUÔN là INDIVIDUAL_LIST.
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
                JSON: {"seedType":"SELF","seedName":null,"quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,"projections":[{"attribute":"ASSIGNED_SHIFT","queryOp":"ASK","claimedValue":null,"timeWindow":{"startDate":"2026-11-01","endDate":"2026-11-08","time":null},"topLimit":1}]}

                Ví dụ 3: "hôm nay tôi có đi muộn không"
                JSON: {"seedType":"SELF","seedName":null,"quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,"projections":[{"attribute":"CHECKIN_STATUS","queryOp":"ASK","claimedValue":null,"timeWindow":{"unit":"DAY","offset":0,"time":null},"topLimit":1}]}

                Nếu không hiểu chắc cấu trúc, trả về JSON {"cannotParse":true}.
                """.formatted(
                java.util.Arrays.stream(AttributeKey.values())
                        .filter(k -> !k.isLegacyAlias())
                        .map(k -> k.name() + " (" + k.verticalPath() + ")")
                        .toList(),
                LocalDate.now());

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
               - Nếu hỏi thành viên / nhân viên / nhân sự trong phòng ("còn nhân viên nào không", "có những ai", "danh sách nhân viên", "ai làm ở đây"):
                 relationConditions = [{"fromType":"DEPARTMENT","operator":"IN","relation":"MEMBERS","toType":"USER"}],
                 projections = [{"attribute":"USER_FULL_NAME","queryOp":"LIST"}]
            4. Nếu câu hỏi dùng đại từ chỉ người ("người này", "người đó", "anh ấy", "chị ấy"...): dùng seedType = "CONTEXT_USER".

            Ví dụ nối tiếp: Người hỏi nói "thông tin các phòng ban trong này" hoặc "phòng ban ??"
            JSON: {"seedType":"CONTEXT_BRANCH","seedName":null,"quantifier":"INDIVIDUAL_LIST","relationConditions":[{"fromType":"BRANCH","operator":"IN","relation":"DEPARTMENTS","toType":"DEPARTMENT"}],"conditionTree":null,"projections":[{"attribute":"DEPARTMENT_NAME","queryOp":"LIST","claimedValue":null,"timeWindow":null,"topLimit":10}]}
            """);
        }

        if (recentTurns != null && !recentTurns.isEmpty()) {
            sb.append("\n=== LỊCH SỬ TRAO ĐỔI GẦN NHẤT (RECENT CONVERSATION TURNS) ===\n");
            int start = Math.max(0, recentTurns.size() - 3);
            for (int i = start; i < recentTurns.size(); i++) {
                com.attendance.module.chatbot.dto.ChatTurnItem turn = recentTurns.get(i);
                String userQ = turn.userMessage() != null ? turn.userMessage().trim() : "";
                String botA = turn.botReply() != null ? turn.botReply().trim() : "";
                if (botA.length() > 200) botA = botA.substring(0, 200) + "...";
                sb.append(String.format("Lượt %d:\n- Người hỏi: %s\n- Trợ lý: %s\n", (i - recentTurns.size()), userQ, botA));
            }
        }

        sb.append("""
        \n=== QUY TẮC BẮT BUỘC VỀ NGỮ CẢNH NGHIỆP VỤ (CONTEXT-FIRST RULES) ===
        Mọi từ ngữ (dù là từ có vẻ chỉ có 1 nghĩa) ĐỀU PHẢI ĐƯỢC DIỄN GIẢI TRONG TOÀN BỘ NGỮ CẢNH:
        1. PHÂN BIỆT RÕ LỊCH PHÂN CA (ASSIGNED_SHIFT) VÀ ĐƠN XIN NGHỈ PHÉP (LEAVE_REQUESTS):
           - Các câu hỏi / thắc mắc / đính chính về việc nghỉ, không đi làm, không có ca, hoặc xác nhận lịch trình:
             (Ví dụ: "nhưng mà mai tôi nghỉ mà ??", "mai tôi nghỉ", "mai tôi có đi làm đâu", "mai có ca không", "mai được nghỉ đúng không", "sao bảo mai tôi phải làm gì")
             -> BẮT BUỘC dùng seedType = "SELF", projections = [{"attribute":"ASSIGNED_SHIFT", "queryOp":"ASK", "timeWindow":{"unit":"DAY","offset":1}}] (hoặc timeWindow tương ứng).
             TUYỆT ĐỐI KHÔNG gán thành LEAVE_REQUESTS!
           - CHỈ KHI người hỏi rõ ràng đề cập đến HÀNH ĐỘNG/QUY TRÌNH NỘP ĐƠN / TÌNH TRẠNG DUYỆT ĐƠN NGHỈ PHÉP:
             (Ví dụ: "tôi muốn nộp đơn xin nghỉ", "đơn nghỉ phép của tôi đã được duyệt chưa", "xem danh sách đơn xin nghỉ phép")
             -> MỚI dùng projections = [{"attribute":"LEAVE_REQUESTS", "queryOp":"ASK"}].
        2. TRUY VẤN PHÒNG BAN THEO CHỨC NĂNG / NHIỆM VỤ / TRÁCH NHIỆM:
           - CHỈ KHI câu hỏi hỏi rõ về PHÒNG BAN / BỘ PHẬN phụ trách nhiệm vụ gì (có từ "phòng", "bộ phận", "ban"):
             (Ví dụ: "cho tôi xin thông tin của phòng làm nhiệm vụ tính lương", "phòng nào phụ trách tuyển dụng", "bộ phận làm về quản trị nhân lực")
             -> BẮT BUỘC coi đây là tra cứu phòng ban (DEPARTMENT_NAME / DEPARTMENT_DESCRIPTION).
             SeedType = "NAMED_DEPARTMENT", seedName = null, projections = [{"attribute":"DEPARTMENT_NAME", "queryOp":"ASK"}].
             TUYỆT ĐỐI KHÔNG áp dụng quy tắc này khi người dùng hỏi về "phiếu lương", "bảng lương", "tiền lương" của cá nhân!
        3. PHÂN BIỆT RẠCH RÒI LƯƠNG CƠ BẢN HỢP ĐỒNG (BASE_SALARY) VÀ PHIẾU LƯƠNG / KỲ LƯƠNG THEO THÁNG (PAYSLIP_SUMMARY):
           - Khi câu hỏi hỏi về phiếu lương, bảng lương, tiền lương, thu nhập theo tháng (dù có hay không có chữ "của tôi"):
             + Dùng chung timeWindow theo tháng:
               * Tháng hiện tại / "tháng này" / không nêu tháng: {"unit":"MONTH","offset":0}
               * Bất kỳ tháng nào khác ("tháng trước" -> {"unit":"MONTH","offset":-1}; "tháng 9" / "tháng 8/2025" -> {"startDate":"YYYY-MM-01","endDate":"YYYY-MM-DD"} của tháng đó).
             + BẮT BUỘC dùng seedType = "SELF", projections = [{"attribute":"PAYSLIP_SUMMARY", "queryOp":"ASK", "timeWindow":...}].
           - CHỈ KHI người hỏi rõ ràng hỏi về mức lương thỏa thuận trong hợp đồng lao động:
             (Ví dụ: "mức lương cơ bản của tôi là bao nhiêu", "lương cứng theo hợp đồng", "lương thỏa thuận")
             -> MỚI dùng projections = [{"attribute":"BASE_SALARY", "queryOp":"ASK"}].
        4. CÂU HỎI HỘI THOẠI, ĐÍNH CHÍNH, PHẢN HỒI, GẶNG HỎI HOẶC THẮC MẮC:
           - Nếu câu hỏi ngắn mang tính đính chính chủ thể cho câu hỏi dữ liệu vừa hỏi ở lượt ngay trước (ví dụ: "phiếu lương của tôi mà ??", "của tháng 9 cơ mà"):
             -> Giữ nguyên thuộc tính dữ liệu (PAYSLIP_SUMMARY...) và KẾ THỪA đúng timeWindow của lượt trước (ví dụ "2026-10-01" nếu lượt trước hỏi "tháng trước").
           - Các câu hỏi thuần hội thoại/phản biện/gặng hỏi không có thuộc tính tra cứu CSDL mới ("không còn nhân viên nào khác à", "chỉ có mỗi người này thôi à", "sao lại như thế"):
             -> Trả về {"cannotParse":true} để Bộ não Hội thoại xử lý từ bối cảnh.
        """);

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
                    RelationOperator expectedOp = typedRelations.get(i).operator();
                    RelationOperator actualOp = requiredEnum(edge, "operator", RelationOperator.class);
                    boolean opMatches = (expectedOp == actualOp)
                            || ((typedRelations.get(i).relation() == RelationOp.MEMBERS || typedRelations.get(i).relation() == RelationOp.DEPARTMENTS)
                                && (actualOp == RelationOperator.IN || actualOp == RelationOperator.OF));
                    if (typedRelations.get(i).fromType() != requiredEnum(edge, "fromType", EntityType.class)
                            || !opMatches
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
                AttributeKey attr = requiredAttributeKey(p);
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

            boolean isSinglePersonTarget = (seedType == SeedType.SELF
                    || seedType == SeedType.NAMED_USER
                    || seedType == SeedType.CONTEXT_USER) && steps.isEmpty();
            boolean isPureVerify = condition == null
                    && projections.stream().anyMatch(p -> p.queryOp() == QueryOp.VERIFY);
            if ((isSinglePersonTarget && quantifier != QuantifierType.COUNT) || isPureVerify) {
                quantifier = QuantifierType.INDIVIDUAL_LIST;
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

    public boolean isExplicitlyCannotParse(String response) {
        if (response == null || response.isBlank()) return false;
        try {
            String json = response.trim();
            if (json.startsWith("```")) {
                int newline = json.indexOf('\n');
                if (newline >= 0 && json.endsWith("```")) {
                    json = json.substring(newline + 1, json.length() - 3).trim();
                }
            }
            JsonNode root = objectMapper.readTree(json);
            return root.isObject() && root.path("cannotParse").asBoolean(false);
        } catch (Exception ignored) {
            return false;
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
        AttributeKey attr = requiredAttributeKey(node);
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
        LocalTime time = node.hasNonNull("time") ? LocalTime.parse(node.get("time").asText()) : null;

        // 1. Mô hình tương đối chuẩn: {"unit":"DAY|WEEK|MONTH|YEAR", "offset": -1|0|+1}
        if (node.hasNonNull("unit")) {
            String unit = node.get("unit").asText();
            int offset = node.hasNonNull("offset") ? node.get("offset").asInt(0) : 0;
            return TimeWindow.relative(unit, offset, time);
        }

        // 2. Mô hình 1 base chuẩn: {"startDate":"YYYY-MM-DD", "endDate":"YYYY-MM-DD", "time":...}
        LocalDate start = node.hasNonNull("startDate") ? LocalDate.parse(node.get("startDate").asText()) : null;
        LocalDate end = node.hasNonNull("endDate") ? LocalDate.parse(node.get("endDate").asText()) : null;
        if (start != null || end != null) {
            return TimeWindow.of(start, end, time);
        }

        // 3. Tương thích ngược JSON legacy (scope / date)
        String scope = requiredText(node, "scope");
        if (!List.of("TODAY", "YESTERDAY", "TOMORROW", "THIS_MONTH", "MONTH", "SPECIFIC", "THIS_WEEK", "NEXT_WEEK", "LAST_WEEK", "RANGE").contains(scope)) {
            throw new IllegalArgumentException("Unknown time scope: " + scope);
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
        if ("MONTH".equalsIgnoreCase(scope)) {
            return TimeWindow.monthOf(date);
        }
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

    private static AttributeKey requiredAttributeKey(JsonNode node) {
        String rawAttr = nullableText(node, "attribute");
        if (rawAttr != null && !rawAttr.isBlank()) {
            return AttributeKey.fromLegacyOrVertical(rawAttr)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown attribute: " + rawAttr));
        }
        String entity = nullableText(node, "entity");
        String aspect = nullableText(node, "aspect");
        if (entity != null && !entity.isBlank() && aspect != null && !aspect.isBlank()) {
            return AttributeKey.fromLegacyOrVertical(entity, aspect)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown vertical attribute: " + entity + "." + aspect));
        }
        throw new IllegalArgumentException("Missing attribute");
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
