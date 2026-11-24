package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.compiler.StructuredQueryPlanDecoder;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.learning.ResponseTemplateSpec;
import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.logic.QuantifierType;
import com.attendance.module.chatbot.engine.logic.QueryOp;
import com.attendance.module.chatbot.engine.relation.SubjectPipeline;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.subject.SeedOrigin;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.chatbot.service.ConversationReplyComposer;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tool #1: Truy vấn dữ liệu nhân sự, lịch làm việc, chấm công, nghỉ phép, lương, danh bạ công vụ (Read-Only + RBAC).
 * [VERTICAL_STRUCTURED_TOOL] Ưu tiên nhận trực tiếp tham số cấu trúc trục dọc (entity, targetName, aspects, timeScope)
 * từ Online Model để truy vấn thẳng QueryPlanExecutor mà KHÔNG phải dịch ngược qua regex; chỉ fallback sang `question` khi cần.
 */
@Component
@RequiredArgsConstructor
public class StructuredQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "execute_structured_query";

    @Autowired(required = false)
    private QueryPlanExecutor queryPlanExecutor;

    @Autowired(required = false)
    private StructuredQueryPlanDecoder planDecoder;

    @Autowired(required = false)
    private StructuredTemplateRenderer templateRenderer;

    private final ObjectMapper objectMapper;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("question", Map.of(
                "type", "string",
                "description", "Câu hỏi cần tra cứu (dùng làm ngữ cảnh/fallback)."
        ));
        props.put("entity", Map.of(
                "type", "string",
                "enum", List.of("USER", "DEPARTMENT", "BRANCH", "SHIFT", "ATTENDANCE", "LEAVE", "PAYROLL", "ADJUSTMENT"),
                "description", "Thực thể gốc cần tra cứu (khuyến khích điền trực tiếp để bỏ qua phân tích regex)."
        ));
        props.put("origin", Map.of(
                "type", "string",
                "enum", List.of("SELF", "EXPLICIT_NAME", "CONVERSATION_CONTEXT", "AUTHORIZED_SCOPE", "ALL"),
                "description", "Nguồn định vị đối tượng: SELF (người đang hỏi), EXPLICIT_NAME (nêu tên trong targetName), CONVERSATION_CONTEXT (người/phòng vừa nhắc ở lượt trước), AUTHORIZED_SCOPE, ALL."
        ));
        props.put("targetName", Map.of(
                "type", "string",
                "description", "Tên cụ thể của người/phòng ban/chi nhánh khi origin=EXPLICIT_NAME (vd: 'Nguyễn Minh Anh', 'Ban Giám đốc', 'Trụ sở chính')."
        ));
        props.put("aspects", Map.of(
                "type", "array",
                "items", Map.of("type", "string"),
                "description", "Danh sách thuộc tính trục dọc cần lấy (vd: ['USER.fullName', 'USER.jobTitle', 'USER.email', 'DEPARTMENT.name', 'DEPARTMENT.description', 'BRANCH.address', 'ATTENDANCE.checkinStatus', 'LEAVE.balance', 'PAYROLL.baseSalary'])."
        ));
        props.put("queryOp", Map.of(
                "type", "string",
                "enum", List.of("ASK", "LIST", "COUNT", "VERIFY"),
                "description", "Phép toán truy vấn (mặc định ASK)."
        ));
        props.put("timeScope", Map.of(
                "type", "string",
                "enum", List.of("TODAY", "TOMORROW", "YESTERDAY", "THIS_WEEK", "THIS_MONTH"),
                "description", "Khung thời gian (tùy chọn cho chấm công/ca làm/nghỉ phép/lương)."
        ));
        props.put("plan", Map.of(
                "type", "object",
                "description", "Tùy chọn nâng cao: JSON StructuredQueryPlan đầy đủ."
        ));

        Map<String, Object> hasDataProps = new LinkedHashMap<>();
        hasDataProps.put("intro", Map.of(
                "type", "string",
                "description", "Câu mở đầu tự nhiên (vd: 'Dưới đây là thông tin của {{USER.fullName}}:')."
        ));
        hasDataProps.put("clauses", Map.of(
                "type", "object",
                "additionalProperties", Map.of("type", "string"),
                "description", "Map từng mảnh ý theo đúng key trong aspects (vd: {'USER.email': 'Email công vụ: {{USER.email}}', 'USER.jobTitle': 'Chức danh: {{USER.jobTitle}}'})."
        ));
        hasDataProps.put("outro", Map.of(
                "type", "string",
                "description", "Câu kết ngắn gọn, lịch sự (tùy chọn)."
        ));

        Map<String, Object> noDataProps = new LinkedHashMap<>();
        noDataProps.put("emptyText", Map.of(
                "type", "string",
                "description", "Câu báo không có dữ liệu đúng ngữ cảnh (dùng {{TARGET_NAME}}, {{TIME_WINDOW}} nếu cần)."
        ));
        noDataProps.put("suggestion", Map.of(
                "type", "string",
                "description", "Gợi ý bước tiếp theo lịch sự (tùy chọn)."
        ));

        Map<String, Object> responseTemplateProps = new LinkedHashMap<>();
        responseTemplateProps.put("hasDataTemplate", Map.of(
                "type", "object",
                "properties", hasDataProps,
                "required", List.of("intro", "clauses"),
                "description", "Mẫu câu khi CSDL có dữ liệu thật."
        ));
        responseTemplateProps.put("noDataTemplate", Map.of(
                "type", "object",
                "properties", noDataProps,
                "required", List.of("emptyText"),
                "description", "Mẫu câu khi CSDL không có dữ liệu (rỗng)."
        ));

        props.put("responseTemplate", Map.of(
                "type", "object",
                "properties", responseTemplateProps,
                "required", List.of("hasDataTemplate", "noDataTemplate"),
                "description", "BẮT BUỘC truyền kèm gồm 2 nhánh hasDataTemplate và noDataTemplate dùng placeholder chuẩn {{Entity.aspect}}, {{TARGET_NAME}}, {{TIME_WINDOW}} để hệ thống tự điền dữ kiện thật sau RBAC và trả ngay trong 1 lượt."
        ));
        return new ToolSpec(
                TOOL_NAME,
                "Truy vấn CSDL nội bộ theo trục dọc (Entity -> Aspects + TimeWindow) có kiểm quyền RBAC. Luôn truyền trực tiếp entity, origin, targetName, aspects và responseTemplate để trả lời chính xác trong 1 lượt.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("question", "responseTemplate")
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (queryPlanExecutor == null) {
            return "NO_DATA: Bộ thực thi truy vấn CSDL chưa sẵn sàng.";
        }
        Map<String, Object> safeArgs = arguments != null ? arguments : Map.of();
        String question = safeArgs.get("question") != null ? String.valueOf(safeArgs.get("question")) : "";
        QueryPlanExecutor.ExecutionResult result = null;

        // 1. Ưu tiên cao nhất: JSON StructuredQueryPlan tường minh
        if (safeArgs.get("plan") instanceof Map<?, ?> planMap && planDecoder != null) {
            try {
                String json = objectMapper.writeValueAsString(planMap);
                StructuredQueryPlan decoded = planDecoder.decode(json, question);
                if (decoded != null) {
                    result = queryPlanExecutor.execute(decoded, context.getCurrentUser());
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Ưu tiên 2: Tham số cấu trúc trục dọc (entity + targetName/origin + aspects) trực tiếp từ Online Model -> bỏ qua regex!
        if (result == null && (safeArgs.containsKey("entity") || safeArgs.containsKey("aspects"))) {
            StructuredQueryPlan directPlan = buildPlanFromStructuredArgs(safeArgs, question);
            if (directPlan != null) {
                result = queryPlanExecutor.execute(directPlan, context.getCurrentUser());
            }
        }

        // 3. Fallback: biên dịch deterministic từ chuỗi `question` (0 LLM lồng nhau)
        if (result == null && !question.isBlank()) {
            result = queryPlanExecutor.executeDeterministic(question, context.getCurrentUser());
            if (result == null) {
                result = queryPlanExecutor.execute(question, context.getCurrentUser());
            }
        }

        String composed = ConversationReplyComposer.compose(result);
        if (composed == null || composed.isBlank()) {
            return "NO_DATA: Không có dữ liệu phù hợp trong phạm vi quyền hạn của bạn.";
        }

        // [MULTI-BLOCK & ZERO-ORACLE RBAC GATE] Luôn phân loại block theo chuẩn 5 trạng thái
        StructuredTemplateRenderer renderer = templateRenderer != null
                ? templateRenderer
                : new StructuredTemplateRenderer();
        String targetName = safeArgs.get("targetName") != null ? String.valueOf(safeArgs.get("targetName")) : null;
        String timeScope = safeArgs.get("timeScope") != null ? String.valueOf(safeArgs.get("timeScope")) : null;
        String entityName = resolveBlockEntityName(safeArgs, result);
        ResponseTemplateSpec spec = safeArgs.containsKey("responseTemplate")
                ? ResponseTemplateSpec.fromObject(safeArgs.get("responseTemplate")).orElse(null)
                : null;
        ToolExecutionContext.CallMeta callMeta = context.currentCallMeta();

        var blockOpt = renderer.renderBlock(
                callMeta.callId(), callMeta.orderIndex(), entityName, result, spec, targetName, timeScope);
        if (blockOpt.isPresent()) {
            var block = blockOpt.get();
            // Chốt Zero-Oracle: nếu bị chặn phân quyền toàn phần, KHÔNG truyền dữ liệu nhạy cảm lên LLM lượt 2
            // và chỉ ghi câu từ chối trung tính của sys.
            if (block.outcome() == StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL) {
                context.recordRenderedBlock(block);
                context.addDatabaseFact(block.bodyText());
                return block.bodyText();
            }
            context.addDatabaseFact(composed);
            // Ghi nhận RenderedBlock khi Model có gửi responseTemplate hoặc block là CLARIFICATION/DATA_CONFLICT
            if (spec != null || block.outcome().isSafetyBypass()) {
                context.recordRenderedBlock(block);
            }
            return composed;
        }

        context.addDatabaseFact(composed);
        return composed;
    }

    private String resolveBlockEntityName(Map<String, Object> safeArgs, QueryPlanExecutor.ExecutionResult result) {
        if (safeArgs.get("aspects") instanceof List<?> rawAspects && !rawAspects.isEmpty()) {
            for (Object item : rawAspects) {
                if (item == null) continue;
                var keyOpt = AttributeKey.fromLegacyOrVertical(String.valueOf(item).trim());
                if (keyOpt.isPresent() && keyOpt.get().getRootEntity() != null) {
                    EntityType root = keyOpt.get().getRootEntity();
                    if (root != EntityType.USER) {
                        return root.name();
                    }
                }
            }
        }
        if (result != null && result.plan() != null && result.plan().projections() != null) {
            for (ProjectionClause p : result.plan().projections()) {
                if (p != null && p.attribute() != null && p.attribute().getRootEntity() != null) {
                    EntityType root = p.attribute().getRootEntity();
                    if (root != EntityType.USER) {
                        return root.name();
                    }
                }
            }
        }
        return safeArgs.get("entity") != null ? String.valueOf(safeArgs.get("entity")) : "USER";
    }

    public static StructuredQueryPlan buildPlanFromStructuredArgs(Map<String, Object> args, String rawQuestion) {
        try {
            EntityType entityType = parseEntityType(args.get("entity"));
            String targetName = args.get("targetName") != null ? String.valueOf(args.get("targetName")).trim() : null;
            if (targetName != null && (targetName.isBlank() || "null".equalsIgnoreCase(targetName) || "SELF".equalsIgnoreCase(targetName))) {
                targetName = null;
            }
            SeedOrigin origin = parseSeedOrigin(args.get("origin"), targetName);
            EntityType seedTargetType = (entityType == EntityType.DEPARTMENT || entityType == EntityType.BRANCH)
                    ? entityType
                    : EntityType.USER;
            SeedSpec seed = new SeedSpec(origin, seedTargetType, targetName);

            QueryOp op = parseQueryOp(args.get("queryOp"));
            TimeWindow window = parseTimeWindow(args.get("timeScope"));

            boolean aspectsExplicitlyProvided = false;
            List<ProjectionClause> projections = new ArrayList<>();
            if (args.get("aspects") instanceof List<?> rawAspects && !rawAspects.isEmpty()) {
                aspectsExplicitlyProvided = true;
                for (Object item : rawAspects) {
                    if (item == null) continue;
                    String s = String.valueOf(item).trim();
                    AttributeKey key = AttributeKey.fromLegacyOrVertical(s).orElse(null);
                    if (key == null && entityType != null) {
                        key = AttributeKey.fromLegacyOrVertical(entityType.name() + "." + s).orElse(null);
                    }
                    if (key != null) {
                        projections.add(new ProjectionClause(key, op, null, window, op == QueryOp.LIST ? 20 : 1));
                    }
                }
            }
            if (projections.isEmpty()) {
                // Nếu LLM đã truyền rõ aspects nhưng không có aspect nào khớp schema, trả null để fallback sang deterministic parser thay vì âm thầm đổi sang USER_FULL_NAME
                if (aspectsExplicitlyProvided) {
                    return null;
                }
                AttributeKey defaultAttr = switch (entityType != null ? entityType : EntityType.USER) {
                    case DEPARTMENT -> AttributeKey.DEPARTMENT_NAME;
                    case BRANCH -> AttributeKey.BRANCH_NAME;
                    case SHIFT -> AttributeKey.ASSIGNED_SHIFT;
                    case ATTENDANCE -> AttributeKey.CHECKIN_STATUS;
                    case LEAVE -> AttributeKey.LEAVE_BALANCE;
                    case PAYROLL -> AttributeKey.BASE_SALARY;
                    case ADJUSTMENT -> AttributeKey.ADJUSTMENT_REQUESTS;
                    default -> AttributeKey.USER_FULL_NAME;
                };
                projections.add(new ProjectionClause(defaultAttr, op, null, window, op == QueryOp.LIST ? 20 : 1));
            }
            return new StructuredQueryPlan(
                    rawQuestion != null ? rawQuestion : "",
                    new SubjectPipeline(seed, List.of()),
                    null,
                    projections,
                    QuantifierType.INDIVIDUAL_LIST,
                    null
            );
        } catch (Exception e) {
            return null;
        }
    }

    private static EntityType parseEntityType(Object raw) {
        if (raw == null) return null;
        try {
            return EntityType.valueOf(String.valueOf(raw).trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }

    private static SeedOrigin parseSeedOrigin(Object raw, String targetName) {
        if (raw != null) {
            try {
                return SeedOrigin.valueOf(String.valueOf(raw).trim().toUpperCase(Locale.ROOT));
            } catch (Exception ignored) {
            }
        }
        return targetName != null ? SeedOrigin.EXPLICIT_NAME : SeedOrigin.SELF;
    }

    private static QueryOp parseQueryOp(Object raw) {
        if (raw == null) return QueryOp.ASK;
        try {
            return QueryOp.valueOf(String.valueOf(raw).trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return QueryOp.ASK;
        }
    }

    private static TimeWindow parseTimeWindow(Object raw) {
        if (raw == null) return null;
        String scope = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        LocalDate today = LocalDate.now();
        return switch (scope) {
            case "TODAY" -> TimeWindow.today();
            case "TOMORROW" -> TimeWindow.of(today.plusDays(1), today.plusDays(1), null);
            case "YESTERDAY" -> TimeWindow.of(today.minusDays(1), today.minusDays(1), null);
            case "THIS_WEEK" -> TimeWindow.of(today.with(java.time.DayOfWeek.MONDAY), today.with(java.time.DayOfWeek.SUNDAY), null);
            case "THIS_MONTH" -> TimeWindow.thisMonth();
            default -> null;
        };
    }
}
