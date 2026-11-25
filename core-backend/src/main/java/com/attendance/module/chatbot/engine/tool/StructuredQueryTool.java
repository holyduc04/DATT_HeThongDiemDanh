package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.compiler.StructuredQueryPlanDecoder;
import com.attendance.module.chatbot.engine.context.DraftSlot;
import com.attendance.module.chatbot.engine.context.SituationalContextResolver;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.learning.ResponseTemplateSpec;
import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ConditionNode;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.logic.QuantifierType;
import com.attendance.module.chatbot.engine.logic.QueryOp;
import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.relation.SubjectPipeline;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.subject.DomainScopePolicy;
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
import java.util.regex.Pattern;

/**
 * Tool #1: Truy vấn dữ liệu nhân sự, lịch làm việc, chấm công, nghỉ phép, lương, danh bạ công vụ (Read-Only + RBAC).
 * [VERTICAL_STRUCTURED_TOOL] Ưu tiên nhận trực tiếp tham số cấu trúc trục dọc (entity, targetName, aspects, timeScope)
 * từ Online Model để truy vấn thẳng QueryPlanExecutor mà KHÔNG phải dịch ngược qua regex; chỉ fallback sang `question` khi cần.
 */
@Component
@RequiredArgsConstructor
public class StructuredQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "execute_structured_query";

    private static final Pattern CONTEXT_PRONOUN_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)(?:phòng\\s*(?:ban\\s*)?(?:này|đó|ấy)|phong\\s*(?:ban\\s*)?(?:nay|do|ay)"
                    + "|chi\\s*nhánh\\s*(?:này|đó|ấy)|chi\\s*nhanh\\s*(?:nay|do|ay)"
                    + "|người\\s*(?:này|đó|ấy)|nguoi\\s*(?:nay|do|ay)"
                    + "|anh\\s*(?:này|đó|ấy)|chị\\s*(?:này|đó|ấy)|chi\\s*(?:nay|do|ay)"
                    + "|nhân\\s*sự\\s*(?:này|đó|ấy)|nhân\\s*viên\\s*(?:này|đó|ấy)"
                    + "|của\\s*(?:anh|chị|người|phòng|chi\\s*nhánh)\\s*(?:này|đó|ấy))(?=\\s|[?!.,;:]|$)"
    );

    private static final Pattern MEMBER_OR_CONTACT_CUE = Pattern.compile(
            "(?iu)(?:liên\\s*hệ|lien\\s*he|(?:^|\\s)ai(?=\\s|[?!.,;:]|$)|nhân\\s*sự|nhan\\s*su|nhân\\s*viên|nhan\\s*vien|thành\\s*viên|thanh\\s*vien|danh\\s*sách|danh\\s*sach)"
    );

    @Autowired(required = false)
    private QueryPlanExecutor queryPlanExecutor;

    @Autowired(required = false)
    private StructuredQueryPlanDecoder planDecoder;

    @Autowired(required = false)
    private StructuredTemplateRenderer templateRenderer;

    @Autowired(required = false)
    private SituationalContextResolver situationalContextResolver;

    @Autowired(required = false)
    private EntitySchemaRegistry entitySchemaRegistry;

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
                "description", "Domain thực thể đích cần lấy dữ liệu: mọi câu hỏi về CON NGƯỜI (nhân viên, trưởng phòng, giám đốc chi nhánh, lãnh đạo đơn vị, chuyên viên...) LUÔN dùng entity='USER' kèm filter; chỉ dùng DEPARTMENT/BRANCH khi hỏi thuộc tính của chính đơn vị (địa chỉ, chức năng, danh sách phòng/chi nhánh)."
        ));
        Map<String, Object> filterProps = new LinkedHashMap<>();
        filterProps.put("self", Map.of(
                "type", "boolean",
                "description", "Chỉ đặt true khi người dùng hỏi dữ liệu của CHÍNH BẢN THÂN ('của tôi', 'của mình'). Mặc định false."
        ));
        filterProps.put("userName", Map.of(
                "type", "string",
                "description", "CHỈ điền khi câu hỏi nêu đích danh tên người (vd: 'Nguyễn Minh Anh'). TUYỆT ĐỐI KHÔNG tự đoán tên người từ lịch sử chat khi câu hỏi chỉ nêu chức danh/đơn vị."
        ));
        filterProps.put("departmentName", Map.of(
                "type", "string",
                "description", "Lọc theo tên phòng ban cụ thể (vd: 'Tài chính Kế toán', 'Phòng Kinh doanh')."
        ));
        filterProps.put("branchName", Map.of(
                "type", "string",
                "description", "Lọc theo tên chi nhánh cụ thể (vd: 'Chi nhánh Hà Nội', 'Trụ sở chính')."
        ));
        filterProps.put("jobTitle", Map.of(
                "type", "string",
                "description", "Lọc theo chức danh / vai trò của nhân sự trên entity='USER' (vd: 'Giám đốc Chi nhánh', 'Trưởng phòng', 'Tổng Giám đốc', 'Nhân viên', 'lãnh đạo')."
        ));
        props.put("filter", Map.of(
                "type", "object",
                "properties", filterProps,
                "description", "Bộ lọc theo Domain (tùy chọn). Bỏ trống filter {} khi hỏi toàn bộ danh sách của Domain đó (vd: toàn bộ nhân viên trong công ty, tất cả phòng ban/chi nhánh)."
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

        // 2. Ưu tiên 2: Tham số cấu trúc trục dọc (entity + filter + aspects) trực tiếp từ Online Model -> bỏ qua regex!
        if (result == null && (safeArgs.containsKey("entity") || safeArgs.containsKey("aspects") || safeArgs.containsKey("filter"))) {
            String fullUserMessage = context != null ? context.getUserMessage() : null;
            StructuredQueryPlan directPlan = buildPlanFromStructuredArgs(safeArgs, question, fullUserMessage, entitySchemaRegistry);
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

        // [BẢN NHÁP HỘI TỤ 2 NHỊP — NHỊP 1: PRIMARY EVIDENCE & CHỐT KIỂM CHỨNG 1, 2]
        StructuredTemplateRenderer renderer = templateRenderer != null
                ? templateRenderer
                : new StructuredTemplateRenderer();
        String targetName = safeArgs.get("targetName") != null ? String.valueOf(safeArgs.get("targetName")) : null;
        String rawTimeScope = safeArgs.get("timeScope") != null ? String.valueOf(safeArgs.get("timeScope")) : null;
        String timeScopeLabel = formatTimeScopeLabel(rawTimeScope);
        String entityName = resolveBlockEntityName(safeArgs, result);
        ResponseTemplateSpec spec = safeArgs.containsKey("responseTemplate")
                ? ResponseTemplateSpec.fromObject(safeArgs.get("responseTemplate")).orElse(null)
                : null;
        ToolExecutionContext.CallMeta callMeta = context.currentCallMeta();

        DraftSlot slot = context.getDraftBoard().openSlot(
                callMeta.callId(),
                callMeta.orderIndex(),
                DraftSlot.SlotDomainType.DATABASE_QUERY,
                entityName,
                question
        );

        var blockOpt = renderer.renderBlock(
                callMeta.callId(), callMeta.orderIndex(), entityName, result, spec, targetName, timeScopeLabel);

        SituationalContextResolver resolver = resolveSituationalResolver(context);
        String effectiveUserMsg = (context.getUserMessage() != null && !context.getUserMessage().isBlank())
                ? context.getUserMessage()
                : question;

        var blockOutcome = blockOpt.map(StructuredTemplateRenderer.RenderedBlock::outcome)
                .orElse(StructuredTemplateRenderer.BlockOutcome.HAS_DATA);
        var boundary = blockOutcome.isSafetyBypass()
                ? SituationalContextResolver.BoundaryDetectionResult.none(entityName)
                : resolver.detectBoundaryState(entityName, result, composed, effectiveUserMsg, question);

        String primaryText = (blockOutcome == StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL && blockOpt.isPresent())
                ? blockOpt.get().bodyText()
                : composed;
        slot.fillPrimaryEvidence(
                blockOutcome,
                primaryText,
                blockOpt.orElse(null),
                boundary.hitBoundaryState(),
                boundary.signalCode(),
                false
        );

        // [VÒNG LẶP HỘI TỤ 2 NHỊP: FAST SEAL Ở NHỊP 1 HOẶC BỒI PHỤ THUỘC HÀNH ĐỘNG Ở NHỊP 2]
        context.getDraftBoard().convergeSlot(slot, unsealedSlot ->
                resolver.enrichAndSealSlotAtPass2(unsealedSlot, context.getCurrentUser(), effectiveUserMsg));

        if (blockOpt.isPresent()) {
            var convergedBlock = slot.getRenderedBlock() != null ? slot.getRenderedBlock() : blockOpt.get();
            // Chốt Zero-Oracle (Chốt Kiểm Chứng 2): nếu bị chặn phân quyền toàn phần, KHÔNG truyền dữ liệu nhạy cảm lên LLM lượt 2
            // và chỉ ghi câu từ chối trung tính của sys (đã Fast Seal ở Nhịp 1).
            if (convergedBlock.outcome() == StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL) {
                context.recordRenderedBlock(convergedBlock);
                context.addDatabaseFact(convergedBlock.bodyText());
                return convergedBlock.bodyText();
            }
            String finalEvidence = slot.composeFinalSlotText();
            context.addDatabaseFact(finalEvidence);
            if (spec != null || convergedBlock.outcome().isSafetyBypass()) {
                context.recordRenderedBlock(convergedBlock);
            }
            return finalEvidence;
        }

        String finalEvidence = slot.composeFinalSlotText();
        context.addDatabaseFact(finalEvidence);
        return finalEvidence;
    }

    private SituationalContextResolver resolveSituationalResolver(ToolExecutionContext context) {
        if (situationalContextResolver != null) {
            return situationalContextResolver;
        }
        if (context != null && context.getSituationalContextResolver() != null) {
            return context.getSituationalContextResolver();
        }
        return new SituationalContextResolver();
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
        return buildPlanFromStructuredArgs(args, rawQuestion, null, null);
    }

    public static StructuredQueryPlan buildPlanFromStructuredArgs(
            Map<String, Object> args,
            String rawQuestion,
            String fullUserMessage) {
        return buildPlanFromStructuredArgs(args, rawQuestion, fullUserMessage, null);
    }

    @SuppressWarnings("unchecked")
    public static StructuredQueryPlan buildPlanFromStructuredArgs(
            Map<String, Object> args,
            String rawQuestion,
            String fullUserMessage,
            EntitySchemaRegistry registry) {
        try {
            EntityType entityType = parseEntityType(args.get("entity"));
            String combinedQuestion = combineQuestions(rawQuestion, fullUserMessage);

            // 1. Đọc bộ lọc Domain chuẩn: filter { self, userName, departmentName, branchName, jobTitle }
            //    (vẫn tương thích ngược với targetName / origin từ các test hoặc exemplar cũ)
            Map<String, Object> filterMap = args.get("filter") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m
                    : Map.of();
            boolean filterSelf = Boolean.TRUE.equals(filterMap.get("self"))
                    || "true".equalsIgnoreCase(String.valueOf(filterMap.get("self")));
            String rawUserName = DomainScopePolicy.sanitizeExplicitTargetName(asNonBlankString(filterMap.get("userName")));
            String rawDeptName = DomainScopePolicy.sanitizeExplicitTargetName(asNonBlankString(filterMap.get("departmentName")));
            String rawBranchName = DomainScopePolicy.sanitizeExplicitTargetName(asNonBlankString(filterMap.get("branchName")));
            String rawJobTitle = DomainScopePolicy.sanitizeJobTitleFilter(asNonBlankString(filterMap.get("jobTitle")));
            String legacyTargetName = DomainScopePolicy.sanitizeExplicitTargetName(asNonBlankString(args.get("targetName")));

            // Phân loại lại toàn bộ giá trị trong filter theo dữ liệu thật của EntitySchemaRegistry (4 bảng: BRANCH, DEPARTMENT, USER, JOB_TITLE).
            // Không khớp bảng nào -> giữ nguyên ô ban đầu, tuyệt đối không fallback đoán mò bằng regex tiền tố.
            ReboundFilter rebound = rebindFilterByEntityRegistry(
                    rawUserName, rawDeptName, rawBranchName, rawJobTitle, legacyTargetName, registry);
            String filterUserName = rebound.userName();
            String filterDeptName = rebound.departmentName();
            String filterBranchName = rebound.branchName();
            String filterJobTitle = rebound.jobTitle();
            legacyTargetName = rebound.unmatchedLegacyTarget();

            // Chốt Grounding userName: nếu LLM tự bịa userName không có trong câu hỏi gốc trong khi câu hỏi nêu đơn vị/chức danh
            // -> loại bỏ userName đoán mò để đi đúng vào đơn vị + chức danh trên tập USER.
            if (filterUserName != null
                    && !DomainScopePolicy.isUserNameGroundedInQuestion(filterUserName, combinedQuestion)
                    && (filterBranchName != null || filterDeptName != null || filterJobTitle != null
                            || DomainScopePolicy.isUnitHeadRoleCue(combinedQuestion))) {
                filterUserName = null;
            }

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
                // Nếu LLM đã truyền rõ aspects nhưng không có aspect nào khớp schema, trả null để fallback sang deterministic parser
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

            // 2. Xác định SeedSpec theo chuẩn Domain (không bao giờ mặc định SELF cho Catalog Domain)
            SeedSpec seed;
            if (filterUserName != null) {
                seed = SeedSpec.namedUser(filterUserName);
            } else if (filterDeptName != null) {
                seed = SeedSpec.namedDepartment(filterDeptName);
            } else if (filterBranchName != null) {
                seed = SeedSpec.namedBranch(filterBranchName);
            } else if (legacyTargetName != null) {
                EntityType seedTargetType = (entityType == EntityType.DEPARTMENT || entityType == EntityType.BRANCH)
                        ? entityType
                        : EntityType.USER;
                seed = new SeedSpec(SeedOrigin.EXPLICIT_NAME, seedTargetType, legacyTargetName);
            } else if (filterSelf) {
                seed = SeedSpec.self();
            } else {
                SeedOrigin origin = parseSeedOrigin(args.get("origin"), null, entityType, op, combinedQuestion);
                if (origin == SeedOrigin.SELF) {
                    seed = SeedSpec.self();
                } else {
                    EntityType seedTargetType = (entityType == EntityType.DEPARTMENT || entityType == EntityType.BRANCH)
                            ? entityType
                            : EntityType.USER;
                    seed = new SeedSpec(origin, seedTargetType, null);
                }
            }

            // 3. Cầu nối quan hệ & lọc chức danh (jobTitle) trên USER:
            //    - Nếu hỏi lãnh đạo / người đứng đầu đơn vị (BRANCH / DEPARTMENT) -> đi thẳng tới người đứng đầu (trả đủ thông tin USER).
            //    - Nếu lọc chức danh cụ thể bất kỳ (jobTitle) -> dựng ConditionTree lọc trực tiếp trên tập USER.
            boolean asksUnitHead = DomainScopePolicy.isUnitHeadRoleCue(filterJobTitle)
                    || (filterJobTitle == null && DomainScopePolicy.isUnitHeadRoleCue(combinedQuestion));
            List<RelationOp> steps;
            ConditionNode conditionTree = null;
            if (seed.targetType() == EntityType.BRANCH
                    && (seed.origin() == SeedOrigin.EXPLICIT_NAME || seed.origin() == SeedOrigin.CONVERSATION_CONTEXT)
                    && asksUnitHead) {
                steps = List.of(RelationOp.BRANCH_MANAGER);
            } else if (seed.targetType() == EntityType.DEPARTMENT
                    && (seed.origin() == SeedOrigin.EXPLICIT_NAME || seed.origin() == SeedOrigin.CONVERSATION_CONTEXT)
                    && asksUnitHead) {
                steps = List.of(RelationOp.MANAGER);
            } else {
                steps = DomainScopePolicy.resolveCrossDomainSteps(
                        seed, entityType, projections, combinedQuestion);
                if (filterJobTitle != null) {
                    conditionTree = ConditionNode.AtomicPredicateNode.eq(AttributeKey.JOB_TITLE, filterJobTitle);
                }
            }

            // 4. Nâng QueryOp & topLimit tự động khi truy vấn tập thể (ALL / AUTHORIZED_SCOPE / MEMBERS)
            boolean isCollectiveResult = seed.origin() == SeedOrigin.ALL
                    || seed.origin() == SeedOrigin.AUTHORIZED_SCOPE
                    || steps.contains(RelationOp.MEMBERS);
            if (isCollectiveResult) {
                QueryOp effectiveOp = (op == QueryOp.COUNT) ? QueryOp.COUNT : QueryOp.LIST;
                int effectiveLimit = (effectiveOp == QueryOp.LIST) ? 50 : 1;
                if (steps.contains(RelationOp.MEMBERS)
                        && !aspectsExplicitlyProvided
                        && !DomainScopePolicy.hasStaffOrPersonalProjection(projections)) {
                    projections = List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, effectiveOp, null, window, effectiveLimit));
                } else {
                    List<ProjectionClause> upgraded = new ArrayList<>(projections.size());
                    for (ProjectionClause p : projections) {
                        upgraded.add(new ProjectionClause(p.attribute(), effectiveOp, p.claimedValue(), p.timeWindow(), effectiveLimit));
                    }
                    projections = upgraded;
                }
            }

            return new StructuredQueryPlan(
                    rawQuestion != null ? rawQuestion : "",
                    new SubjectPipeline(seed, steps),
                    conditionTree,
                    projections,
                    QuantifierType.INDIVIDUAL_LIST,
                    null
            );
        } catch (Exception e) {
            return null;
        }
    }

    private record ReboundFilter(
            String userName,
            String departmentName,
            String branchName,
            String jobTitle,
            String unmatchedLegacyTarget
    ) {}

    private static ReboundFilter rebindFilterByEntityRegistry(
            String rawUserName,
            String rawDeptName,
            String rawBranchName,
            String rawJobTitle,
            String legacyTargetName,
            EntitySchemaRegistry registry) {
        if (registry == null) {
            return new ReboundFilter(rawUserName, rawDeptName, rawBranchName, rawJobTitle, legacyTargetName);
        }
        String resolvedUser = null;
        String resolvedDept = null;
        String resolvedBranch = null;
        String resolvedJobTitle = null;
        String unmatchedLegacy = null;

        record SlotEntry(String originalSlot, String value) {}
        List<SlotEntry> entries = new ArrayList<>(5);
        if (rawUserName != null) entries.add(new SlotEntry("userName", rawUserName));
        if (rawDeptName != null) entries.add(new SlotEntry("departmentName", rawDeptName));
        if (rawBranchName != null) entries.add(new SlotEntry("branchName", rawBranchName));
        if (rawJobTitle != null) entries.add(new SlotEntry("jobTitle", rawJobTitle));
        if (legacyTargetName != null) entries.add(new SlotEntry("legacyTarget", legacyTargetName));

        List<EntityType> candidateTypes = List.of(
                EntityType.BRANCH, EntityType.DEPARTMENT, EntityType.USER, EntityType.JOB_TITLE);

        for (SlotEntry entry : entries) {
            EntitySchemaRegistry.EntityLookupResult best = null;
            int bestLen = -1;
            for (EntityType type : candidateTypes) {
                var matchOpt = registry.findEntity(type, entry.value());
                if (matchOpt.isPresent()) {
                    var m = matchOpt.get();
                    int len = m.displayName() != null ? m.displayName().length() : 0;
                    if (len > bestLen) {
                        bestLen = len;
                        best = m;
                    }
                }
            }
            if (best != null) {
                switch (best.type()) {
                    case BRANCH -> {
                        if (resolvedBranch == null) resolvedBranch = best.displayName();
                    }
                    case DEPARTMENT -> {
                        if (resolvedDept == null) resolvedDept = best.displayName();
                    }
                    case USER -> {
                        if (resolvedUser == null) resolvedUser = best.displayName();
                    }
                    case JOB_TITLE -> {
                        if (resolvedJobTitle == null) resolvedJobTitle = best.displayName();
                    }
                    default -> {
                    }
                }
            } else {
                // Không khớp bảng thật nào trên RAM -> giữ nguyên đúng ô ban đầu (0 đoán mò)
                switch (entry.originalSlot()) {
                    case "userName" -> {
                        if (resolvedUser == null) resolvedUser = entry.value();
                    }
                    case "departmentName" -> {
                        if (resolvedDept == null) resolvedDept = entry.value();
                    }
                    case "branchName" -> {
                        if (resolvedBranch == null) resolvedBranch = entry.value();
                    }
                    case "jobTitle" -> {
                        if (resolvedJobTitle == null) resolvedJobTitle = entry.value();
                    }
                    case "legacyTarget" -> {
                        if (unmatchedLegacy == null) unmatchedLegacy = entry.value();
                    }
                    default -> {
                    }
                }
            }
        }
        return new ReboundFilter(resolvedUser, resolvedDept, resolvedBranch, resolvedJobTitle, unmatchedLegacy);
    }

    private static String asNonBlankString(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }

    private static String combineQuestions(String rawQuestion, String fullUserMessage) {
        String r = rawQuestion != null ? rawQuestion.trim() : "";
        String f = fullUserMessage != null ? fullUserMessage.trim() : "";
        if (r.isEmpty()) return f;
        if (f.isEmpty() || r.equalsIgnoreCase(f)) return r;
        return r + " | " + f;
    }

    private static EntityType parseEntityType(Object raw) {
        if (raw == null) return null;
        try {
            return EntityType.valueOf(String.valueOf(raw).trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }

    static SeedOrigin parseSeedOrigin(Object raw, String targetName, EntityType entityType, String rawQuestion) {
        return parseSeedOrigin(raw, targetName, entityType, QueryOp.ASK, rawQuestion);
    }

    static SeedOrigin parseSeedOrigin(Object raw, String targetName, EntityType entityType, QueryOp queryOp, String combinedQuestion) {
        String sanitized = DomainScopePolicy.sanitizeExplicitTargetName(targetName);
        if (sanitized != null) {
            return SeedOrigin.EXPLICIT_NAME;
        }
        SeedOrigin parsedRaw = null;
        if (raw != null) {
            try {
                parsedRaw = SeedOrigin.valueOf(String.valueOf(raw).trim().toUpperCase(Locale.ROOT));
            } catch (Exception ignored) {
            }
        }
        if (parsedRaw == SeedOrigin.CONVERSATION_CONTEXT) {
            return SeedOrigin.CONVERSATION_CONTEXT;
        }
        if (DomainScopePolicy.hasContextPronounCue(combinedQuestion)) {
            return SeedOrigin.CONVERSATION_CONTEXT;
        }
        if (parsedRaw == SeedOrigin.ALL || parsedRaw == SeedOrigin.AUTHORIZED_SCOPE) {
            return parsedRaw;
        }
        if (parsedRaw == SeedOrigin.SELF) {
            // Chặn LLM lỡ gửi SELF cho câu tập thể tường minh (vd "toàn bộ nhân viên trong công ty")
            if (DomainScopePolicy.hasCollectiveCue(combinedQuestion) && !DomainScopePolicy.hasFirstPersonCue(combinedQuestion)) {
                return DomainScopePolicy.isCatalogDomain(entityType) ? SeedOrigin.ALL : SeedOrigin.AUTHORIZED_SCOPE;
            }
            return SeedOrigin.SELF;
        }
        // Không truyền origin -> quyết định theo bản chất Domain (Catalog -> ALL, Personal Ledger -> SELF/AUTHORIZED_SCOPE)
        return DomainScopePolicy.resolveDefaultOriginForDomain(entityType, queryOp, combinedQuestion);
    }

    static String formatTimeScopeLabel(String rawTimeScope) {
        if (rawTimeScope == null || rawTimeScope.isBlank()) {
            return null;
        }
        return switch (rawTimeScope.trim().toUpperCase(Locale.ROOT)) {
            case "TODAY" -> "hôm nay";
            case "TOMORROW" -> "ngày mai";
            case "YESTERDAY" -> "hôm qua";
            case "THIS_WEEK" -> "tuần này";
            case "THIS_MONTH" -> "tháng này";
            default -> rawTimeScope.trim();
        };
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
