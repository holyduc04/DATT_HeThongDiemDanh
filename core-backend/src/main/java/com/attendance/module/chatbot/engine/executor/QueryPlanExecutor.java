package com.attendance.module.chatbot.engine.executor;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.SituationalContextResolver;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.security.*;
import com.attendance.module.chatbot.service.contract.CoreFactEnvelope;
import com.attendance.module.chatbot.service.contract.FactOutcome;
import com.attendance.module.chatbot.service.contract.QueryExecutionPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

@Slf4j
@Component
public class QueryPlanExecutor implements QueryExecutionPort {

    private final SemanticConditionCompiler compiler;
    private final SubjectPipelineResolver resolver;
    private final ConditionTreeEvaluator evaluator;
    private final AttributeDataProvider dataProvider;
    private final UserRepository userRepository;
    private final DataScopeService dataScopeService;
    private final com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry entitySchemaRegistry;
    private ConversationEntityMemory conversationEntityMemory;
    @Autowired(required = false)
    private DepartmentRepository departmentRepository;
    @Autowired(required = false)
    private BranchRepository branchRepository;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String EXPIRED_CONTEXT_MESSAGE =
            "Hiện chưa có ngữ cảnh đối tượng hoặc phòng ban từ câu hỏi trước đó (hoặc phiên hội thoại đã hết hạn). Vui lòng nêu rõ họ tên nhân sự hoặc tên phòng ban cần tra cứu.";
    private static final Pattern SELF_REFERENCE = Pattern.compile("(?iu)(?:^|\\s)(?:tôi|mình|em|tớ|tao|tui|của t|của tôi|của mình)(?=\\s|[?!.,;:]|$)");
    private static final Pattern CONTEXT_REFERENCE = Pattern.compile("(?iu)(?:^|\\s)(?:đó|ấy|này|vừa nói|trước đó|do|ay|nay)(?=\\s|[?!.,;:]|$)");
    // Pattern phân tách câu hỏi đa mệnh đề (Subqueries):
    // LƯU Ý: Tuyệt đối KHÔNG tách ngây thơ tại từ nối "và" trong các cụm danh từ ("chế độ và phúc lợi", "quy chế và tiền lương").
    // Chỉ tách khi có dấu chấm phẩy, hoặc các liên từ mệnh đề độc lập rõ rệt ("đồng thời", "trong khi đó", "mặt khác", "sau đó"),
    // hoặc "và" đi kèm đại từ/chủ ngữ cụ thể ("và tôi", "và phòng ban").
    private static final Pattern MULTI_SUBQUERY_SPLIT_PATTERN = Pattern.compile(
            "(?iu)(?:\\s*[,;]+\\s*|\\s+(?:đồng thời|trong khi đó|mặt khác|sau đó)\\s+|\\s+và\\s+(?=(?:tôi|em|mình|người đó|các\\s+phòng|phòng|chi\\s+nhánh)\\b))(?=(?:các\\s+|những\\s+|danh\\s+sách\\s+)?(?:phòng|chi\\s+nhánh|trụ\\s+sở|ca\\s+|quy\\s+chế|quy\\s+định|người\\s+đó|tôi|em|mình|[A-ZÀÁẢÃẠĂẮẰẲẴẶÂẤẦẨẪẬÈÉẺẼẸÊẾỀỂỄỆÌÍỈĨỊÒÓỎÕỌÔỐỒỔỖỘƠỚỜỞỠỢÙÚỦŨỤƯỨỪỬỮỰỲÝỶỸỴĐ][a-zàáảãạăắằẳẵặâấầẩẫậèéẻẽẹêếềểễệìíỉĩịòóỏõọôốồổỗộơớờởỡợùúủũụưứừửữựỳýỷỹỵđ]+)\\b)"
    );
    private static final Pattern DIRECTORY_MEMBER_REFERENCE = Pattern.compile(
            "(?iu)(?:(?:danh sách|các|những|ai|liệt kê|danh sach|nhung|liet ke|còn|co|còn có|con co|có|co)\\s+(?:nhân viên|nhân sự|thành viên|người|ai|nhan vien|nhan su|thanh vien|nguoi)"
                    + "|(?:nhân viên|nhân sự|thành viên|nhan vien|nhan su|thanh vien)\\s+(?:của|trong|thuộc|phòng|nào|khác|cua|thuoc|phong|nao|khac))");
    private static final Pattern LEADERSHIP_REFERENCE = Pattern.compile(
            "(?iu)(?:^|\\s)(?:lãnh đạo|lanh dao|trưởng phòng|truong phong|quản lý|quan ly|sếp|sep|giám đốc chi nhánh|giam doc chi nhanh)(?=\\s|[?!.,;:]|$)");
    private static final Pattern COMPANY_LEADERSHIP_REFERENCE = Pattern.compile(
            "(?iu)(?:^|\\s)(?:tổng giám đốc|tong giam doc|ceo)(?=\\s|[?!.,;:]|$)");
    private static final Pattern DISAMBIGUATION_CONTINUE_PATTERN = Pattern.compile(
            "(?iu)(?:hiển thị nốt|hien thi not|xem tiếp|xem tiep|xem nốt|xem not|gửi nốt|gui not|gửi tiếp|gui tiep"
                    + "|còn lại|con lai|những người khác|nhung nguoi khac|chưa có|chua co|không có trong danh sách"
                    + "|khong co trong danh sach|không thấy|khong thay|không phải ai|khong phai ai|trang sau|tiếp theo|tiep theo|kế tiếp|ke tiep|danh sách còn|danh sach con)");

    public enum ResolutionStatus { ANSWER, CLARIFICATION, DATA_CONFLICT }

    public record ExecutionResult(
            StructuredQueryPlan plan,
            Set<Long> candidateUserIds,
            Set<Long> matchingUserIds,
            Set<Long> unauthorizedUserIds,
            String renderedAnswer,
            ResolutionStatus status
    ) {
        public ExecutionResult(StructuredQueryPlan plan, Set<Long> candidateUserIds,
                               Set<Long> matchingUserIds, Set<Long> unauthorizedUserIds,
                               String renderedAnswer) {
            this(plan, candidateUserIds, matchingUserIds, unauthorizedUserIds,
                    renderedAnswer, ResolutionStatus.ANSWER);
        }
    }

    private record RankedCandidate(Long userId, Object rawValue) {}

    public QueryPlanExecutor(
            SemanticConditionCompiler compiler,
            SubjectPipelineResolver resolver,
            ConditionTreeEvaluator evaluator,
            AttributeDataProvider dataProvider,
            UserRepository userRepository,
            DataScopeService dataScopeService) {
        this(
                compiler,
                resolver,
                evaluator,
                dataProvider,
                userRepository,
                dataScopeService,
                (resolver != null && resolver.getConversationEntityMemory() != null)
                        ? resolver.getConversationEntityMemory()
                        : (compiler != null && compiler.getConversationEntityMemory() != null
                                ? compiler.getConversationEntityMemory()
                                : new ConversationEntityMemory()),
                null
        );
    }

    public QueryPlanExecutor(
            SemanticConditionCompiler compiler,
            SubjectPipelineResolver resolver,
            ConditionTreeEvaluator evaluator,
            AttributeDataProvider dataProvider,
            UserRepository userRepository,
            DataScopeService dataScopeService,
            ConversationEntityMemory conversationEntityMemory) {
        this(compiler, resolver, evaluator, dataProvider, userRepository, dataScopeService, conversationEntityMemory, null);
    }

    @Autowired
    public QueryPlanExecutor(
            SemanticConditionCompiler compiler,
            SubjectPipelineResolver resolver,
            ConditionTreeEvaluator evaluator,
            AttributeDataProvider dataProvider,
            UserRepository userRepository,
            @Autowired(required = false) DataScopeService dataScopeService,
            @Autowired(required = false) ConversationEntityMemory conversationEntityMemory,
            @Autowired(required = false) com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry entitySchemaRegistry) {
        this.compiler = compiler;
        this.resolver = resolver;
        this.evaluator = evaluator;
        this.dataProvider = dataProvider;
        this.userRepository = userRepository;
        this.dataScopeService = dataScopeService;
        this.conversationEntityMemory = conversationEntityMemory != null ? conversationEntityMemory : new ConversationEntityMemory();
        if (entitySchemaRegistry != null) {
            this.entitySchemaRegistry = entitySchemaRegistry;
        } else if (resolver != null) {
            this.entitySchemaRegistry = new com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry(
                    resolver.getBranchRepository(),
                    resolver.getDepartmentRepository(),
                    userRepository,
                    dataScopeService
            );
        } else {
            this.entitySchemaRegistry = null;
        }
        if (this.compiler != null) {
            this.compiler.setConversationEntityMemory(this.conversationEntityMemory);
        }
        if (this.resolver != null) {
            this.resolver.setConversationEntityMemory(this.conversationEntityMemory);
        }
    }

    public ConversationEntityMemory getConversationEntityMemory() {
        return conversationEntityMemory;
    }

    public void setConversationEntityMemory(ConversationEntityMemory conversationEntityMemory) {
        if (conversationEntityMemory != null) {
            this.conversationEntityMemory = conversationEntityMemory;
            if (this.compiler != null) {
                this.compiler.setConversationEntityMemory(conversationEntityMemory);
            }
            if (this.resolver != null) {
                this.resolver.setConversationEntityMemory(conversationEntityMemory);
            }
        }
    }

    public void setDepartmentRepository(DepartmentRepository departmentRepository) {
        this.departmentRepository = departmentRepository;
    }

    public void setBranchRepository(BranchRepository branchRepository) {
        this.branchRepository = branchRepository;
    }

    // [TX_BOUNDARY] Giữ JPA Session cục bộ ~20ms cho toàn bộ bước đọc thực thể/lazy proxy (JobTitle, Department, Branch...)
    // mà KHÔNG giữ connection MySQL lúc chờ HTTP LLM bên ngoài.
    @Transactional(readOnly = true)
    public ExecutionResult execute(String rawQuery, User currentUser) {
        if (currentUser != null && currentUser.getId() != null && conversationEntityMemory != null
                && rawQuery != null && DISAMBIGUATION_CONTINUE_PATTERN.matcher(rawQuery).find()) {
            var pendingOpt = conversationEntityMemory.getPendingDisambiguation(currentUser.getId());
            if (pendingOpt.isPresent()) {
                return continueDisambiguation(pendingOpt.get(), currentUser);
            }
        }
        if (dataProvider != null && currentUser != null && currentUser.getId() != null && rawQuery != null) {
            String lower = rawQuery.toLowerCase();
            boolean isHypothetical = SituationalContextResolver.isSituationalInquiry(rawQuery)
                    || lower.contains("vs ca") || lower.contains("với ca") || lower.contains("ví dụ");
            boolean isExplicitSelfOnly = SELF_REFERENCE.matcher(rawQuery).find()
                    && !CONTEXT_REFERENCE.matcher(rawQuery).find()
                    && !LEADERSHIP_REFERENCE.matcher(rawQuery).find()
                    && !COMPANY_LEADERSHIP_REFERENCE.matcher(rawQuery).find();
            if (!isHypothetical && isExplicitSelfOnly
                    && (lower.contains("muộn") || lower.contains("checkin") || lower.contains("check in") || lower.contains("điểm danh"))
                    && !lower.contains("danh sách") && !lower.contains("nhân viên") && !lower.contains("phòng") && !lower.contains("chi nhánh")) {
                var preResult = dataProvider.getAttributeValueWithPreconditions(currentUser.getId(), AttributeKey.CHECKIN_STATUS, TimeWindow.today());
                if (preResult != null && preResult.shortCircuited()) {
                    log.info("[CROSS_DOMAIN_SHORT_CIRCUIT] DomainCapabilityGraph ngắt mạch sớm cho User ID={}: {}",
                            currentUser.getId(), preResult.haltReason());
                    return new ExecutionResult(
                            null,
                            Set.of(currentUser.getId()),
                            Set.of(currentUser.getId()),
                            Collections.emptySet(),
                            preResult.haltReason(),
                            ResolutionStatus.ANSWER
                    );
                }
            }
        }
        if (rawQuery != null && compiler != null) {
            String[] parts = MULTI_SUBQUERY_SPLIT_PATTERN.split(rawQuery);
            if (parts.length > 1) {
                List<ExecutionResult> subResults = new ArrayList<>();
                Set<Long> allCandidates = new LinkedHashSet<>();
                Set<Long> allMatching = new LinkedHashSet<>();
                Set<SubjectPipeline> distinctPipelines = new HashSet<>();

                for (String part : parts) {
                    String trimmed = part.trim();
                    if (trimmed.length() < 3) continue;
                    StructuredQueryPlan subPlan = compiler.compile(trimmed, currentUser);
                    if (subPlan != null && subPlan.subjectPipeline() != null) {
                        distinctPipelines.add(subPlan.subjectPipeline());
                    }
                    ExecutionResult subRes = execute(subPlan, currentUser);
                    if (subRes != null && subRes.renderedAnswer() != null && !subRes.renderedAnswer().isBlank()) {
                        subResults.add(subRes);
                        if (subRes.candidateUserIds() != null) allCandidates.addAll(subRes.candidateUserIds());
                        if (subRes.matchingUserIds() != null) allMatching.addAll(subRes.matchingUserIds());
                    }
                }
                if (subResults.size() > 1 && distinctPipelines.size() > 1) {
                    String combined = subResults.stream()
                            .map(ExecutionResult::renderedAnswer)
                            .collect(java.util.stream.Collectors.joining("\n\n"));
                    return new ExecutionResult(
                            subResults.get(0).plan(),
                            allCandidates,
                            allMatching,
                            Collections.emptySet(),
                            combined,
                            ResolutionStatus.ANSWER
                    );
                }
            }
        }
        StructuredQueryPlan plan = compiler.compile(rawQuery, currentUser);
        return execute(plan, currentUser);
    }

    /**
     * Thực thi truy vấn CSDL hoàn toàn nội bộ (KHÔNG gọi LLM lồng nhau trong compiler).
     * Dùng cho StructuredQueryTool (Online Tool Calling) và luồng Offline tốc độ cao.
     */
    @Transactional(readOnly = true)
    public ExecutionResult executeDeterministic(String rawQuery, User currentUser) {
        if (compiler == null) {
            return execute(rawQuery, currentUser);
        }
        if (currentUser != null && currentUser.getId() != null && conversationEntityMemory != null
                && rawQuery != null && DISAMBIGUATION_CONTINUE_PATTERN.matcher(rawQuery).find()) {
            var pendingOpt = conversationEntityMemory.getPendingDisambiguation(currentUser.getId());
            if (pendingOpt.isPresent()) {
                return continueDisambiguation(pendingOpt.get(), currentUser);
            }
        }
        StructuredQueryPlan plan = compiler.compileDeterministic(rawQuery, currentUser);
        return execute(plan, currentUser);
    }

    /** Canonicalize equivalent plans before every downstream stage sees them. */
    private StructuredQueryPlan normalizePlan(StructuredQueryPlan plan) {
        SubjectPipeline pipeline = plan.subjectPipeline();
        if (pipeline == null) return plan;
        List<RelationOp> steps = pipeline.steps();
        if (pipeline.seed() != null && plan.conditionTree() == null
                && plan.projections() != null && plan.projections().size() == 1
                && plan.projections().get(0).attribute() == AttributeKey.BRANCH_MANAGER && steps.isEmpty()) {
            List<RelationOp> branchPath = switch (pipeline.seed().type()) {
                case NAMED_BRANCH, CONTEXT_BRANCH -> List.of(RelationOp.BRANCH_MANAGER);
                case NAMED_DEPARTMENT, CONTEXT_DEPARTMENT -> List.of(RelationOp.BRANCH, RelationOp.BRANCH_MANAGER);
                case SELF, NAMED_USER, CONTEXT_USER -> List.of(RelationOp.BRANCH, RelationOp.BRANCH_MANAGER);
                default -> List.of();
            };
            if (!branchPath.isEmpty()) {
                pipeline = new SubjectPipeline(pipeline.seed(), branchPath);
                ProjectionClause original = plan.projections().get(0);
                return new StructuredQueryPlan(plan.rawQuery(), pipeline, null,
                        List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, original.queryOp(), null,
                                original.timeWindow(), original.topLimit())),
                        plan.quantifier(), plan.targetCardinality());
            }
        }
        if (pipeline.seed() != null && (pipeline.seed().type() == SeedType.NAMED_BRANCH || pipeline.seed().type() == SeedType.CONTEXT_BRANCH)
                && steps.contains(RelationOp.DEPARTMENT)) {
            List<RelationOp> fixedSteps = steps.stream()
                    .map(op -> op == RelationOp.DEPARTMENT ? RelationOp.DEPARTMENTS : op)
                    .toList();
            pipeline = new SubjectPipeline(pipeline.seed(), fixedSteps);
            steps = pipeline.steps();
        }
        boolean allOrgProjections = plan.projections() != null && !plan.projections().isEmpty()
                && plan.projections().stream().allMatch(p ->
                        p != null && p.attribute() != null
                                && (p.attribute().getRootEntity() == EntityType.DEPARTMENT
                                        || p.attribute().getRootEntity() == EntityType.BRANCH));
        if (pipeline.seed() != null && (pipeline.seed().type() == SeedType.NAMED_DEPARTMENT
                || pipeline.seed().type() == SeedType.CONTEXT_DEPARTMENT
                || pipeline.seed().type() == SeedType.NAMED_BRANCH
                || pipeline.seed().type() == SeedType.CONTEXT_BRANCH)
                && steps.equals(List.of(RelationOp.MEMBERS))
                && plan.conditionTree() == null
                && (plan.quantifier() == null || plan.quantifier() == QuantifierType.INDIVIDUAL_LIST)
                && allOrgProjections) {
            pipeline = new SubjectPipeline(pipeline.seed(), List.of());
            steps = pipeline.steps();
        }
        List<ProjectionClause> original = plan.projections();
        if (original == null || original.isEmpty()) {
            return new StructuredQueryPlan(plan.rawQuery(), pipeline, plan.conditionTree(), original, plan.quantifier(), plan.targetCardinality());
        }
        boolean managerIsAlreadyTarget = !steps.isEmpty() && steps.get(steps.size() - 1) == RelationOp.MANAGER;
        LinkedHashSet<ProjectionClause> canonical = new LinkedHashSet<>();
        for (ProjectionClause projection : original) {
            if (managerIsAlreadyTarget && projection.attribute() == AttributeKey.LINE_MANAGER
                    && projection.queryOp() == QueryOp.ASK) {
                canonical.add(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK,
                        null, projection.timeWindow(), projection.topLimit()));
            } else {
                canonical.add(projection);
            }
        }
        return new StructuredQueryPlan(plan.rawQuery(), pipeline, plan.conditionTree(), List.copyOf(canonical), plan.quantifier(), plan.targetCardinality());
    }

    public ExecutionResult execute(StructuredQueryPlan plan, User currentUser) {
        if (plan == null) {
            return new ExecutionResult(null, Collections.emptySet(), Collections.emptySet(), Collections.emptySet(), "Không có kế hoạch truy vấn.");
        }
        StructuredQueryPlan parsedPlan = plan;
        plan = normalizePlan(plan);
        log.info("CHATBOT_EXECUTION_PLAN normalized={} query={} quantifier={} targetCardinality={} seed={} steps={} conditions={} projections={}",
                !plan.equals(parsedPlan), oneLine(plan.rawQuery()), plan.quantifier(), plan.targetCardinality(),
                plan.subjectPipeline() != null ? plan.subjectPipeline().seed() : null,
                plan.subjectPipeline() != null ? plan.subjectPipeline().steps() : null,
                plan.conditionTree(), plan.projections());
        if (plan.subjectPipeline() == null) {
            return new ExecutionResult(plan, Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                    "Không xác định được đối tượng cần tra cứu từ câu hỏi này.", ResolutionStatus.CLARIFICATION);
        }
        try {
            log.info("CHATBOT_RELATIONS edges={}", plan.subjectPipeline().relationConditions());
        } catch (IllegalArgumentException invalidRelation) {
            log.warn("CHATBOT_RELATIONS_REJECTED seed={} steps={} reason={}",
                    plan.subjectPipeline().seed(), plan.subjectPipeline().steps(), invalidRelation.getMessage());
            return new ExecutionResult(plan, Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                    "Không xác định được quan hệ cần tra cứu từ câu hỏi này.", ResolutionStatus.CLARIFICATION);
        }

        // Một chủ thể được nêu rõ mở ngữ cảnh mới. Chỉ seed CONTEXT_* được phép nối focus lượt trước.
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null
                && plan.subjectPipeline().seed() != null) {
            SeedType seedType = plan.subjectPipeline().seed().type();
            if (seedType != SeedType.CONTEXT_USER && seedType != SeedType.CONTEXT_DEPARTMENT
                    && seedType != SeedType.CONTEXT_BRANCH) {
                conversationEntityMemory.clearEntityFocus(currentUser.getId());
            }
        }

        // 1. Resolve pipeline subjects
        SubjectPipelineResolver.PipelineResolutionResult resolvedTarget = resolver.resolve(plan.subjectPipeline(), currentUser);
        Set<Long> candidateUserIds = resolvedTarget != null && resolvedTarget.resolvedUserIds() != null
                ? resolvedTarget.resolvedUserIds()
                : Collections.emptySet();
        Set<EntityRef> initialSeeds = resolvedTarget != null && resolvedTarget.initialSeedEntities() != null
                ? resolvedTarget.initialSeedEntities()
                : Collections.emptySet();

        String clarification = clarifyDirectoryTarget(plan, resolvedTarget, currentUser);
        if (clarification != null) {
            return new ExecutionResult(plan, Collections.emptySet(), Collections.emptySet(),
                    Collections.emptySet(), clarification, ResolutionStatus.CLARIFICATION);
        }
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            conversationEntityMemory.clearPendingDisambiguation(currentUser.getId());
        }
        if (plan.subjectPipeline().steps().contains(RelationOp.BRANCH_MANAGER)
                && resolvedTarget != null && resolvedTarget.finalEntities() != null
                && resolvedTarget.finalEntities().size() == 1) {
            EntityRef person = resolvedTarget.finalEntities().iterator().next();
            User assigned = person.type() == EntityType.USER
                    ? userRepository.findById(person.id()).orElse(null) : null;
            if (assigned != null && hasConflictingDirectorTitle(assigned)) {
                return new ExecutionResult(plan, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(),
                        "Dữ liệu chi nhánh đang gán người phụ trách có chức danh không khớp giám đốc chi nhánh. Chưa thể xác định giám đốc; cần xác minh dữ liệu tổ chức.",
                        ResolutionStatus.DATA_CONFLICT);
            }
        }
        if (plan.subjectPipeline() != null && plan.subjectPipeline().steps().contains(RelationOp.MANAGER)
                && initialSeeds.size() == 1 && resolvedTarget != null
                && resolvedTarget.finalEntities() != null && resolvedTarget.finalEntities().size() == 1) {
            EntityRef source = initialSeeds.iterator().next();
            EntityRef target = resolvedTarget.finalEntities().iterator().next();
            if (source.type() == EntityType.USER && target.type() == EntityType.USER
                    && Objects.equals(source.id(), target.id())) {
                return new ExecutionResult(plan, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(),
                        "Dữ liệu hiện gán người này làm quản lý của chính mình. Mình chưa thể xác nhận quản lý trực tiếp; bạn có thể nêu phòng ban hoặc người cần tra cứu cụ thể hơn.",
                        ResolutionStatus.DATA_CONFLICT);
            }
        }

        // 1b. Kiểm tra nếu Seed là đại từ ngữ cảnh (CONTEXT_USER / CONTEXT_DEPARTMENT / CONTEXT_BRANCH) nhưng bộ nhớ rỗng hoặc đã hết hạn TTL
        if (plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null) {
            SeedType seedType = plan.subjectPipeline().seed().type();
            if ((seedType == SeedType.CONTEXT_USER || seedType == SeedType.CONTEXT_DEPARTMENT || seedType == SeedType.CONTEXT_BRANCH)
                    && initialSeeds.isEmpty() && candidateUserIds.isEmpty()) {
                ConversationEntityMemory.MemoryStatus memStatus = conversationEntityMemory != null
                        ? conversationEntityMemory.getStatus(currentUser != null ? currentUser.getId() : null)
                        : ConversationEntityMemory.MemoryStatus.COLD_START;

                String message = (memStatus == ConversationEntityMemory.MemoryStatus.EXPIRED)
                        ? EXPIRED_CONTEXT_MESSAGE
                        : renderColdStartClarification(currentUser);

                return new ExecutionResult(
                        plan,
                        Collections.emptySet(),
                        Collections.emptySet(),
                        Collections.emptySet(),
                        message,
                        ResolutionStatus.CLARIFICATION
                );
            }
        }

        // 1c. Kiểm tra ràng buộc số lượng đối tượng quy chiếu (Exact Cardinality Constraint: "2 người này", "cả hai")
        if (plan.targetCardinality() != null && plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null
                && (plan.subjectPipeline().seed().type() == SeedType.CONTEXT_USER || plan.subjectPipeline().seed().type() == SeedType.CONTEXT_DEPARTMENT)) {
            int requestedK = plan.targetCardinality();
            int actualCount = candidateUserIds.size();

            if (actualCount != requestedK && actualCount > 0) {
                String cardinalityClarification;
                String existingNames = getNamesString(candidateUserIds);
                if (actualCount < requestedK) {
                    cardinalityClarification = String.format("Trong ngữ cảnh câu hỏi trước chỉ có %d nhân sự (%s). Bạn muốn tra cứu thêm thông tin của nhân sự nào nữa?",
                            actualCount, existingNames);
                } else {
                    cardinalityClarification = String.format("Danh sách ở câu hỏi trước có %d nhân sự (%s). Bạn muốn tra cứu thông tin của %d nhân sự cụ thể nào?",
                            actualCount, existingNames, requestedK);
                }
                return new ExecutionResult(
                        plan,
                        Collections.emptySet(),
                        Collections.emptySet(),
                        Collections.emptySet(),
                        cardinalityClarification,
                        ResolutionStatus.CLARIFICATION
                );
            }
        }

        // 2. Evaluate condition tree with RBAC Pre-filter
        ConditionTreeEvaluator.EvaluationResult evalResult = evaluator.evaluate(plan.conditionTree(), candidateUserIds, currentUser);
        Set<Long> matchingUserIds = evalResult != null && evalResult.matchingUserIds() != null
                ? new LinkedHashSet<>(evalResult.matchingUserIds())
                : new LinkedHashSet<>(candidateUserIds);
        Set<Long> unauthorizedUserIds = evalResult != null && evalResult.unauthorizedUserIds() != null
                ? new LinkedHashSet<>(evalResult.unauthorizedUserIds())
                : new LinkedHashSet<>();

        log.info("CHATBOT_LOGIC_EVAL candidates={} matching={} unauthorized={} quantifier={} targetCardinality={}",
                candidateUserIds.size(), matchingUserIds.size(), unauthorizedUserIds.size(),
                plan.quantifier(), plan.targetCardinality());

        List<ProjectionClause> projections = (plan.projections() != null && !plan.projections().isEmpty())
                ? plan.projections()
                : List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null));

        ProjectionClause primaryProj = projections.get(0);

        // 3. Nếu là truy vấn Xếp hạng cực trị (QueryOp.MAX hoặc QueryOp.MIN)
        if (primaryProj.queryOp() == QueryOp.MAX || primaryProj.queryOp() == QueryOp.MIN) {
            Set<Long> poolToRank = (plan.conditionTree() != null) ? matchingUserIds : candidateUserIds;
            return executeExtremumRanking(plan, resolvedTarget, candidateUserIds, poolToRank, unauthorizedUserIds, primaryProj, projections, currentUser);
        }

        // 4. Render Answer with Two-Tier Visibility & Rule 9 compliance
        String renderedAnswer = renderAnswer(plan, resolvedTarget, candidateUserIds, matchingUserIds, unauthorizedUserIds, currentUser);

        // 5. Ghi nhận ngữ cảnh thực thể vào ConversationEntityMemory cho lượt hội thoại kế tiếp
        Set<Long> memoryTargetIds = (plan.conditionTree() != null
                || primaryProj.queryOp() == QueryOp.LIST
                || primaryProj.queryOp() == QueryOp.COUNT)
                ? (!matchingUserIds.isEmpty() ? matchingUserIds : candidateUserIds)
                : candidateUserIds;
        boolean mentionsCeo = projections.stream().anyMatch(p -> p.attribute() == AttributeKey.COMPANY_CEO);
        boolean mentionsBranchManager = projections.stream().anyMatch(p -> p.attribute() == AttributeKey.BRANCH_MANAGER);
        if (plan.conditionTree() == null && (mentionsCeo || mentionsBranchManager)) {
            Set<Long> mentionedLeaders = new LinkedHashSet<>();
            if (mentionsCeo) {
                List<User> ceos = userRepository.findByJobTitleEntity_TitleCodeIgnoreCase("CEO");
                if (ceos != null) {
                    for (User ceo : ceos) {
                        if (ceo != null && ceo.getId() != null && ceo.getFullName() != null
                                && !ceo.getFullName().isBlank()) mentionedLeaders.add(ceo.getId());
                    }
                }
            }
            if (mentionsBranchManager) {
                for (Long id : candidateUserIds) {
                    User candidate = userRepository.findById(id).orElse(null);
                    Branch branch = candidate == null ? null : candidate.getBranch() != null
                            ? candidate.getBranch() : candidate.getDepartmentEntity() != null
                            ? candidate.getDepartmentEntity().getBranch() : null;
                    if (branch != null && branch.getManager() != null
                            && branch.getManager().getId() != null
                            && !hasConflictingDirectorTitle(branch.getManager())) {
                        mentionedLeaders.add(branch.getManager().getId());
                    }
                }
            }
            memoryTargetIds = mentionedLeaders;
        }
        recordTurnContext(currentUser, resolvedTarget, memoryTargetIds, projections);

        return new ExecutionResult(plan, candidateUserIds, matchingUserIds, unauthorizedUserIds, renderedAnswer);
    }

    private String clarifyDirectoryTarget(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            User currentUser) {
        if (plan.subjectPipeline() == null || plan.subjectPipeline().seed() == null
                || plan.projections().isEmpty()) return null;

        SeedSpec seed = plan.subjectPipeline().seed();
        String query = plan.rawQuery() != null ? plan.rawQuery() : "";
        Set<EntityRef> seeds = resolvedTarget != null && resolvedTarget.initialSeedEntities() != null
                ? resolvedTarget.initialSeedEntities() : Collections.emptySet();
        if (seed.type() == SeedType.NAMED_DEPARTMENT && resolver.getDepartmentRepository() != null) {
            long aliasMatches = resolver.getDepartmentRepository().findAll().stream()
                    .filter(d -> !containsEntityName(query, d.getDepartmentName())
                            && (containsEntityName(query, d.getDomain())
                            || containsEntityName(query, d.getDepartmentCode())))
                    .count();
            if (aliasMatches > 1) {
                return "Có nhiều phòng ban cùng khớp tên viết tắt. Bạn vui lòng nêu tên đầy đủ hoặc chi nhánh cần tra cứu.";
            }
        }
        if (seeds.size() > 1 && (seed.type() == SeedType.NAMED_USER
                || seed.type() == SeedType.NAMED_DEPARTMENT || seed.type() == SeedType.NAMED_BRANCH)) {
            int maxDisplay = 5;
            List<EntityRef> orderedSeeds = List.copyOf(seeds);
            if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
                conversationEntityMemory.recordPendingDisambiguation(
                        currentUser.getId(), seed.type(), orderedSeeds, Math.min(maxDisplay, orderedSeeds.size()));
            }
            return renderDisambiguationPage(seed.type(), orderedSeeds, 0, maxDisplay);
        }
        // [BASE_CLARIFICATION] Quy tắc chung duy nhất trên gốc SeedOrigin.CONVERSATION_CONTEXT + EntityType (không tách nhánh từng loại):
        // Nếu ngữ cảnh lượt trước có > 1 thực thể cùng EntityType mà lượt sau hỏi số ít (ASK) -> hỏi lại kèm tên ứng viên.
        if (seed.origin() == SeedOrigin.CONVERSATION_CONTEXT
                && plan.targetCardinality() == null
                && plan.quantifier() != QuantifierType.UNIVERSAL_ALL
                && plan.quantifier() != QuantifierType.EXISTS_ANY
                && plan.projections().stream().anyMatch(p -> p.queryOp() == QueryOp.ASK)) {
            List<EntityRef> candidates = resolveContextCandidatesByType(currentUser, seed.targetType(), seeds);
            if (candidates.size() > 1) {
                String names = candidates.stream()
                        .map(EntityRef::displayName)
                        .filter(n -> n != null && !n.isBlank())
                        .distinct()
                        .limit(5)
                        .collect(java.util.stream.Collectors.joining(", "));
                String typeLabel = entityTypeVietnameseLabel(seed.targetType());
                return "Câu trước có nhiều " + typeLabel
                        + (names.isBlank() ? "" : " (" + names + ")")
                        + ". Bạn muốn hỏi cụ thể " + typeLabel + " nào? Vui lòng nêu tên cụ thể.";
            }
        }

        boolean hasRelation = !plan.subjectPipeline().steps().isEmpty();
        boolean asksLeader = hasRelation && plan.subjectPipeline().steps().contains(RelationOp.MANAGER)
                || plan.projections().stream().anyMatch(p -> p.attribute() == AttributeKey.LINE_MANAGER
                        || p.attribute() == AttributeKey.BRANCH_MANAGER)
                || (LEADERSHIP_REFERENCE.matcher(query).find()
                    && !COMPANY_LEADERSHIP_REFERENCE.matcher(query).find());
        if (!asksLeader) return null;

        if ((seed.type() == SeedType.CONTEXT_USER || seed.type() == SeedType.CONTEXT_DEPARTMENT
                || seed.type() == SeedType.CONTEXT_BRANCH) && !CONTEXT_REFERENCE.matcher(query).find()) {
            return "Bạn muốn hỏi lãnh đạo của phòng ban, chi nhánh hay công ty nào? Vui lòng nêu rõ đơn vị.";
        }
        if (seed.type() == SeedType.SELF && !SELF_REFERENCE.matcher(query).find()) {
            return "Bạn muốn hỏi người quản lý của mình hay lãnh đạo của một đơn vị cụ thể? Vui lòng nêu rõ đơn vị.";
        }
        if ((seed.type() == SeedType.NAMED_USER || seed.type() == SeedType.NAMED_DEPARTMENT
                || seed.type() == SeedType.NAMED_BRANCH) && !isNamedSeedGrounded(query, seed, seeds)) {
            return "Bạn muốn hỏi lãnh đạo của đơn vị nào? Vui lòng nêu tên phòng ban hoặc chi nhánh.";
        }
        return null;
    }

    private List<EntityRef> resolveContextCandidatesByType(User currentUser, EntityType targetType, Collection<EntityRef> fallbackSeeds) {
        // Chỉ đọc snapshot khi bộ nhớ đang ACTIVE (tránh getSnapshot() xóa sớm entry đã EXPIRED trước bước kiểm tra TTL)
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null && targetType != null
                && conversationEntityMemory.getStatus(currentUser.getId()) == ConversationEntityMemory.MemoryStatus.ACTIVE) {
            var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
            if (snapOpt.isPresent()) {
                List<EntityRef> fromMap = snapOpt.get().resolvedEntities().get(targetType);
                if (fromMap != null && !fromMap.isEmpty()) {
                    return fromMap;
                }
            }
        }
        return fallbackSeeds != null ? List.copyOf(fallbackSeeds) : Collections.emptyList();
    }

    private String entityTypeVietnameseLabel(EntityType type) {
        if (type == null) return "đối tượng";
        return switch (type) {
            case USER -> "nhân sự";
            case DEPARTMENT -> "phòng ban";
            case BRANCH -> "chi nhánh";
            case SHIFT -> "ca làm việc";
            case POLICY -> "quy chế";
            case LEAVE_TYPE -> "loại nghỉ phép";
            case JOB_TITLE -> "chức danh";
            case ANNUAL_LEAVE_PERIOD -> "kỳ phép năm";
            default -> "đối tượng";
        };
    }

    private ExecutionResult continueDisambiguation(
            ConversationEntityMemory.PendingDisambiguation pending,
            User currentUser) {
        List<EntityRef> all = pending.allCandidates();
        int offset = pending.nextOffset();
        int maxDisplay = 5;
        String entityNoun = disambiguationNoun(pending.seedType());
        if (offset >= all.size()) {
            conversationEntityMemory.clearPendingDisambiguation(currentUser.getId());
            String exhausted = String.format(
                    "Đã hiển thị toàn bộ **%d** %s phù hợp rồi. Nếu vẫn chưa thấy người hoặc đơn vị bạn cần tìm, có thể tên nhập chưa khớp hoặc nằm ngoài phạm vi danh bạ; bạn vui lòng cung cấp **email công vụ** hoặc **họ tên + phòng ban/chi nhánh** chính xác hơn.",
                    all.size(), entityNoun);
            return new ExecutionResult(null, Collections.emptySet(), Collections.emptySet(),
                    Collections.emptySet(), exhausted, ResolutionStatus.CLARIFICATION);
        }
        int nextOffset = Math.min(offset + maxDisplay, all.size());
        conversationEntityMemory.recordPendingDisambiguation(
                currentUser.getId(), pending.seedType(), all, nextOffset);
        String pageText = renderDisambiguationPage(pending.seedType(), all, offset, maxDisplay);
        return new ExecutionResult(null, Collections.emptySet(), Collections.emptySet(),
                Collections.emptySet(), pageText, ResolutionStatus.CLARIFICATION);
    }

    private String disambiguationNoun(SeedType seedType) {
        return switch (seedType) {
            case NAMED_USER -> "nhân sự";
            case NAMED_DEPARTMENT -> "phòng ban";
            case NAMED_BRANCH -> "chi nhánh";
            default -> "mục";
        };
    }

    private String renderDisambiguationPage(SeedType seedType, List<EntityRef> orderedSeeds, int offset, int maxDisplay) {
        String entityNoun = disambiguationNoun(seedType);
        int total = orderedSeeds.size();
        int end = Math.min(offset + maxDisplay, total);
        List<String> lines = orderedSeeds.subList(offset, end).stream()
                .map(ref -> formatDisambiguationCandidate(seedType, ref))
                .filter(s -> s != null && !s.isBlank())
                .toList();
        if (lines.isEmpty()) {
            return String.format("Có nhiều %s phù hợp. Bạn vui lòng cho biết tên đầy đủ hoặc chi nhánh/phòng ban cần tra cứu.", entityNoun);
        }
        String header;
        if (offset == 0) {
            header = total > maxDisplay
                    ? String.format("Có **%d** %s phù hợp (hiển thị %d/%d %s đầu tiên):\n", total, entityNoun, lines.size(), total, entityNoun)
                    : String.format("Có **%d** %s phù hợp:\n", total, entityNoun);
        } else {
            header = String.format("Hiển thị tiếp **%d–%d/%d** %s phù hợp:\n", offset + 1, end, total, entityNoun);
        }
        int remaining = total - end;
        String tail = remaining > 0
                ? String.format("\n*(... và **%d** %s khác — bạn có thể nhắn \"xem tiếp\" để hiển thị thêm)*", remaining, entityNoun)
                : "";
        return header + String.join("\n", lines) + tail
                + "\n\nBạn vui lòng cho biết tên đầy đủ, email công vụ hoặc chi nhánh/phòng ban cần tra cứu.";
    }

    private String formatDisambiguationCandidate(SeedType seedType, EntityRef ref) {
        if (ref == null) return null;
        String name = ref.displayName() != null ? ref.displayName() : "Không rõ tên";
        if (seedType == SeedType.NAMED_USER && userRepository != null && ref.id() != null) {
            User u = userRepository.findById(ref.id()).orElse(null);
            if (u != null) {
                List<String> meta = new ArrayList<>();
                if (u.getJobTitle() != null && !u.getJobTitle().isBlank()) meta.add(u.getJobTitle());
                if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getDepartmentName() != null) {
                    meta.add(u.getDepartmentEntity().getDepartmentName());
                } else if (u.getDepartment() != null && !u.getDepartment().isBlank()) {
                    meta.add(u.getDepartment());
                }
                Branch b = u.getBranch() != null ? u.getBranch()
                        : (u.getDepartmentEntity() != null ? u.getDepartmentEntity().getBranch() : null);
                if (b != null && b.getBranchName() != null) meta.add(b.getBranchName());
                String emailPart = (u.getEmail() != null && !u.getEmail().isBlank()) ? " (" + u.getEmail() + ")" : "";
                String metaPart = meta.isEmpty() ? "" : " — " + String.join(", ", meta);
                return "- **" + name + "**" + metaPart + emailPart;
            }
        }
        if (seedType == SeedType.NAMED_DEPARTMENT && resolver.getDepartmentRepository() != null && ref.id() != null) {
            Department d = resolver.getDepartmentRepository().findById(ref.id()).orElse(null);
            if (d != null) {
                List<String> meta = new ArrayList<>();
                if (d.getDepartmentCode() != null && !d.getDepartmentCode().isBlank()) meta.add("Mã: " + d.getDepartmentCode());
                if (d.getBranch() != null && d.getBranch().getBranchName() != null) meta.add(d.getBranch().getBranchName());
                return "- **" + name + "**" + (meta.isEmpty() ? "" : " (" + String.join(", ", meta) + ")");
            }
        }
        if (seedType == SeedType.NAMED_BRANCH && resolver.getBranchRepository() != null && ref.id() != null) {
            Branch b = resolver.getBranchRepository().findById(ref.id()).orElse(null);
            if (b != null && b.getBranchCode() != null && !b.getBranchCode().isBlank()) {
                return "- **" + name + "** (Mã: " + b.getBranchCode() + ")";
            }
        }
        return "- **" + name + "**";
    }

    private boolean isNamedSeedGrounded(String query, SeedSpec seed, Set<EntityRef> seeds) {
        if (containsEntityName(query, seed.nameFilter())) return true;
        for (EntityRef ref : seeds) {
            if (containsEntityName(query, ref.displayName())) return true;
            if (ref.type() == EntityType.DEPARTMENT && resolver.getDepartmentRepository() != null) {
                Department department = resolver.getDepartmentRepository().findById(ref.id()).orElse(null);
                if (department != null && (containsEntityName(query, department.getDomain())
                        || containsEntityName(query, department.getDepartmentCode()))) return true;
            }
        }
        return false;
    }

    private boolean containsEntityName(String query, String name) {
        if (name == null || name.isBlank()) return false;
        String normalizedQuery = normalizeDirectoryText(query);
        String normalizedName = normalizeDirectoryText(name);
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(normalizedName) + "(?![a-z0-9])")
                .matcher(normalizedQuery).find();
    }

    private String normalizeDirectoryText(String text) {
        return Normalizer.normalize(text != null ? text.toLowerCase(Locale.ROOT).replace('đ', 'd') : "",
                Normalizer.Form.NFD).replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replaceAll("\\s+", " ").trim();
    }

    private String oneLine(String text) {
        if (text == null) return null;
        String cleaned = text.replaceAll("[\\r\\n\\t]+", " ");
        return cleaned.length() <= 500 ? cleaned : cleaned.substring(0, 500) + "…";
    }

    private boolean hasConflictingDirectorTitle(User user) {
        if (user.getJobTitleEntity() != null) return !user.getJobTitleEntity().isDirector();
        String title = normalizeDirectoryText(user.getJobTitle());
        return !title.isBlank() && !title.contains("giam doc") && !title.contains("phu trach chi nhanh");
    }

    private ExecutionResult executeExtremumRanking(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            Set<Long> candidateUserIds,
            Set<Long> poolToRank,
            Set<Long> baseUnauthorizedIds,
            ProjectionClause primaryProj,
            List<ProjectionClause> allProjections,
            User currentUser) {

        AttributeKey attr = primaryProj.attribute() != null ? primaryProj.attribute() : AttributeKey.MONTHLY_LATE_COUNT;
        QueryOp op = primaryProj.queryOp();
        int topLimit = Math.max(1, primaryProj.topLimit());

        Set<Long> authorizedPool = new LinkedHashSet<>();
        Set<Long> unauthorizedOnRanking = new LinkedHashSet<>(baseUnauthorizedIds);

        for (Long uid : poolToRank) {
            if (isAuthorizedForAttribute(uid, attr, currentUser)) {
                authorizedPool.add(uid);
            } else {
                unauthorizedOnRanking.add(uid);
            }
        }

        if (authorizedPool.isEmpty()) {
            if (!unauthorizedOnRanking.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                sb.append(String.format("Bạn không có quyền truy cập dữ liệu riêng tư để xếp hạng **%s** của các nhân sự trong phạm vi này.\n",
                        attr.semanticDescription()));
                sb.append("\nThông tin công vụ công khai của các nhân sự trong phạm vi:");
                for (Long uid : unauthorizedOnRanking) {
                    appendPublicUserLine(sb, uid);
                }
                sb.append("\n*(Dữ liệu ").append(attr.semanticDescription())
                        .append(" được bảo mật theo chính sách phân quyền)*");
                recordTurnContext(currentUser, resolvedTarget, Collections.emptySet(), allProjections);
                return new ExecutionResult(plan, candidateUserIds, Collections.emptySet(), unauthorizedOnRanking, sb.toString().trim());
            }
            return new ExecutionResult(plan, candidateUserIds, Collections.emptySet(), unauthorizedOnRanking,
                    "Không tìm thấy nhân sự nào phù hợp để xếp hạng.");
        }

        List<RankedCandidate> candidatesWithValues = new ArrayList<>();
        for (Long uid : authorizedPool) {
            Object val = dataProvider.getAttributeValue(uid, attr, primaryProj.timeWindow());
            if (val != null) {
                candidatesWithValues.add(new RankedCandidate(uid, val));
            }
        }

        if (candidatesWithValues.isEmpty()) {
            return new ExecutionResult(
                    plan,
                    candidateUserIds,
                    Collections.emptySet(),
                    unauthorizedOnRanking,
                    String.format("Hiện chưa có dữ liệu **%s** của các nhân sự trong phạm vi tra cứu để xếp hạng.", attr.semanticDescription())
            );
        }

        // Trường hợp đặc biệt: hỏi ai đi muộn nhiều nhất (MAX MONTHLY_LATE_COUNT) nhưng tất cả đều = 0
        if (attr == AttributeKey.MONTHLY_LATE_COUNT && op == QueryOp.MAX) {
            boolean allZero = candidatesWithValues.stream()
                    .allMatch(c -> {
                        double d = toDouble(c.rawValue());
                        return !Double.isNaN(d) && d <= 0.0;
                    });
            if (allZero) {
                recordTurnContext(currentUser, resolvedTarget, Collections.emptySet(), allProjections);
                return new ExecutionResult(
                        plan,
                        candidateUserIds,
                        Collections.emptySet(),
                        unauthorizedOnRanking,
                        "Không có nhân sự nào vi phạm đi muộn trong phạm vi tra cứu (tất cả đều có **0 lần** đi muộn)."
                );
            }
        }

        // Sắp xếp theo toán tử MAX (giảm dần) hoặc MIN (tăng dần)
        candidatesWithValues.sort((a, b) -> {
            int cmp = compareValuesForRanking(a.rawValue(), b.rawValue());
            return (op == QueryOp.MAX) ? -cmp : cmp;
        });

        // Lựa chọn kết quả có xử lý đồng hạng (Tie-handling) và giới hạn topLimit
        List<RankedCandidate> winners = new ArrayList<>();
        if (topLimit == 1) {
            Object bestVal = candidatesWithValues.get(0).rawValue();
            for (RankedCandidate rc : candidatesWithValues) {
                if (compareValuesForRanking(rc.rawValue(), bestVal) == 0) {
                    winners.add(rc);
                } else {
                    break;
                }
            }
        } else {
            int cutoffIdx = Math.min(topLimit, candidatesWithValues.size()) - 1;
            Object cutoffVal = candidatesWithValues.get(cutoffIdx).rawValue();
            for (int i = 0; i < candidatesWithValues.size(); i++) {
                RankedCandidate rc = candidatesWithValues.get(i);
                if (i <= cutoffIdx || compareValuesForRanking(rc.rawValue(), cutoffVal) == 0) {
                    winners.add(rc);
                } else {
                    break;
                }
            }
        }

        Set<Long> winnerUserIds = new LinkedHashSet<>();
        for (RankedCandidate w : winners) {
            winnerUserIds.add(w.userId());
        }

        String opLabel = resolveExtremumLabel(attr, op, topLimit);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Kết quả xếp hạng **%s** (%s):", attr.semanticDescription(), opLabel));

        for (RankedCandidate w : winners) {
            appendPublicUserLine(sb, w.userId());
            sb.append(": **").append(formatRankedValueWithUnit(attr, w.rawValue())).append("**");
        }

        if (!unauthorizedOnRanking.isEmpty()) {
            sb.append(String.format("\n\n*(Lưu ý: Có %d nhân sự nằm ngoài phạm vi quyền hạn của bạn nên không được đưa vào bảng xếp hạng này)*",
                    unauthorizedOnRanking.size()));
        }

        // Cập nhật ngữ cảnh thực thể với danh sách những người đạt cực trị (winnerUserIds)
        recordTurnContext(currentUser, resolvedTarget, winnerUserIds, allProjections);

        return new ExecutionResult(plan, candidateUserIds, winnerUserIds, unauthorizedOnRanking, sb.toString().trim());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private int compareValuesForRanking(Object v1, Object v2) {
        if (v1 == null && v2 == null) return 0;
        if (v1 == null) return -1;
        if (v2 == null) return 1;

        double d1 = toDouble(v1);
        double d2 = toDouble(v2);
        if (!Double.isNaN(d1) && !Double.isNaN(d2) && !(v1 instanceof LocalTime) && !(v2 instanceof LocalTime)) {
            return Double.compare(d1, d2);
        }

        if (v1 instanceof LocalTime t1 && v2 instanceof LocalTime t2) {
            return t1.compareTo(t2);
        }

        if (v1 instanceof Comparable c1 && v2 instanceof Comparable c2 && c1.getClass().isInstance(c2)) {
            return c1.compareTo(c2);
        }

        return v1.toString().compareToIgnoreCase(v2.toString());
    }

    private String resolveExtremumLabel(AttributeKey attr, QueryOp op, int topLimit) {
        String base;
        if (attr == AttributeKey.CHECKIN_TIME || attr == AttributeKey.CHECKOUT_TIME) {
            base = (op == QueryOp.MAX) ? "muộn nhất" : "sớm nhất";
        } else if (attr == AttributeKey.BASE_SALARY) {
            base = (op == QueryOp.MAX) ? "cao nhất" : "thấp nhất";
        } else {
            base = (op == QueryOp.MAX) ? "nhiều nhất" : "ít nhất";
        }
        return topLimit > 1 ? ("Top " + topLimit + " " + base) : base;
    }

    private String formatRankedValueWithUnit(AttributeKey attr, Object val) {
        if (val == null) return "Chưa có thông tin";
        AttributeKey canonical = attr != null ? attr.canonical() : null;
        if ((canonical == AttributeKey.BASE_SALARY || canonical == AttributeKey.PAYSLIP_SUMMARY) && val instanceof Number num) {
            return formatVnCurrency(num.doubleValue());
        }
        if (canonical == AttributeKey.LATE_COUNT && val instanceof Number num) {
            return formatNumberClean(num.doubleValue()) + " lần";
        }
        if ((canonical == AttributeKey.LEAVE_BALANCE || canonical == AttributeKey.WORKING_DAYS || canonical == AttributeKey.STANDARD_WORKING_DAYS)
                && val instanceof Number num) {
            return formatNumberClean(num.doubleValue()) + " ngày";
        }
        return formatAttributeValue(attr, val);
    }

    private String formatNumberClean(double d) {
        if (d == Math.floor(d) && !Double.isInfinite(d)) {
            return String.valueOf((long) d);
        }
        return String.valueOf(d);
    }

    private void recordTurnContext(
            User currentUser,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            Set<Long> targetUserIds,
            List<ProjectionClause> projections) {
        if (conversationEntityMemory == null || currentUser == null || currentUser.getId() == null) {
            return;
        }

        List<EntityRef> userRefs = new ArrayList<>();
        EntityRef inferredDept = null;
        EntityRef inferredBranch = null;

        if (resolvedTarget != null) {
            if (resolvedTarget.initialSeedEntities() != null) {
                for (EntityRef ref : resolvedTarget.initialSeedEntities()) {
                    if (ref.type() == EntityType.DEPARTMENT && inferredDept == null) {
                        inferredDept = ref;
                    } else if (ref.type() == EntityType.BRANCH && inferredBranch == null) {
                        inferredBranch = ref;
                    }
                }
            }
            if (resolvedTarget.finalEntities() != null) {
                for (EntityRef ref : resolvedTarget.finalEntities()) {
                    if (ref.type() == EntityType.DEPARTMENT && inferredDept == null) {
                        inferredDept = ref;
                    } else if (ref.type() == EntityType.BRANCH && inferredBranch == null) {
                        inferredBranch = ref;
                    }
                }
            }
        }

        if (targetUserIds != null && userRepository != null) {
            for (Long uid : targetUserIds) {
                User u = userRepository.findById(uid).orElse(null);
                if (u != null) {
                    userRefs.add(EntityRef.user(u.getId(), u.getFullName()));
                    if (inferredDept == null && u.getDepartmentEntity() != null) {
                        Department d = u.getDepartmentEntity();
                        inferredDept = EntityRef.department(d.getId(), d.getDepartmentName());
                    }
                    if (inferredBranch == null) {
                        if (u.getBranch() != null) {
                            Branch b = u.getBranch();
                            inferredBranch = EntityRef.branch(b.getId(), b.getBranchName());
                        } else if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getBranch() != null) {
                            Branch b = u.getDepartmentEntity().getBranch();
                            inferredBranch = EntityRef.branch(b.getId(), b.getBranchName());
                        }
                    }
                }
            }
        }

        var prevSnap = conversationEntityMemory.getSnapshot(currentUser.getId());
        if (inferredDept == null && prevSnap.isPresent()) {
            inferredDept = prevSnap.get().resolvedDepartment();
        }
        if (inferredBranch == null && prevSnap.isPresent()) {
            inferredBranch = prevSnap.get().resolvedBranch();
        }
        if (userRefs.isEmpty() && prevSnap.isPresent()) {
            userRefs = prevSnap.get().resolvedUsers();
        }

        conversationEntityMemory.recordTurn(currentUser.getId(), userRefs, inferredDept, inferredBranch, projections);
    }

    private String renderAnswer(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            Set<Long> candidateUserIds,
            Set<Long> matchingUserIds,
            Set<Long> unauthorizedUserIds,
            User currentUser) {

        List<ProjectionClause> projections = (plan.projections() != null && !plan.projections().isEmpty())
                ? plan.projections()
                : List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null));

        ProjectionClause primaryProj = projections.get(0);
        QueryOp op = primaryProj.queryOp();

        if (op == QueryOp.ASK && plan.conditionTree() == null
                && projections.stream().allMatch(p -> p.attribute() == AttributeKey.COMPANY_CEO
                        || p.attribute() == AttributeKey.BRANCH_MANAGER)) {
            return renderLeadershipDirectory(projections, candidateUserIds, currentUser);
        }

        // A0. Unified Dynamic Entity-Schema Dispatcher
        // Tự động phân giải và kết xuất cho mọi Thực thể có Schema trong hệ thống (Branch, Department, Shift, LeaveType, Policy, JobTitle, v.v.)
        if (plan.conditionTree() == null && canHandleWithEntitySchema(plan, resolvedTarget)) {
            return renderEntitySchemaAnswer(plan, resolvedTarget, candidateUserIds, currentUser);
        }

        StringBuilder sb = new StringBuilder();

        boolean isPureVerifyProjection = plan.conditionTree() == null
                && projections != null
                && projections.stream().anyMatch(p -> p.queryOp() == QueryOp.VERIFY);

        // 0. UNIVERSAL_ALL ("tất cả... đã... chưa?")
        if (plan.quantifier() == QuantifierType.UNIVERSAL_ALL && !isPureVerifyProjection) {
            if (candidateUserIds.isEmpty()) {
                return "Không tìm thấy nhân sự nào thuộc phạm vi tra cứu.";
            }
            Set<Long> notMatching = new LinkedHashSet<>(candidateUserIds);
            notMatching.removeAll(matchingUserIds);
            notMatching.removeAll(unauthorizedUserIds);

            boolean isRegularEmployee = currentUser != null && "ROLE_EMPLOYEE".equalsIgnoreCase(currentUser.getRole());
            if (isRegularEmployee && !unauthorizedUserIds.isEmpty()) {
                if (matchingUserIds.contains(currentUser.getId())) {
                    return "Bạn đã check-in đúng giờ. Dữ liệu chấm công của các đồng nghiệp còn lại trong danh sách được bảo mật do bạn không có quyền quản lý.";
                } else {
                    return "Dữ liệu chấm công của nhóm này được bảo mật. Với vai trò Nhân viên, bạn chỉ có thể tra cứu thông tin chấm công của chính mình.";
                }
            }

            if (notMatching.isEmpty()) {
                if (unauthorizedUserIds.isEmpty()) {
                    sb.append(String.format("Đúng vậy, **tất cả** nhân sự trong nhóm (%d người) đều thỏa mãn điều kiện:\n", candidateUserIds.size()));
                    for (Long uid : candidateUserIds) {
                        appendPublicUserLine(sb, uid);
                    }
                } else {
                    sb.append(String.format("Trong phạm vi bạn có quyền xem (%d nhân sự), tất cả đều thỏa mãn điều kiện:\n", matchingUserIds.size()));
                    for (Long uid : matchingUserIds) {
                        appendPublicUserLine(sb, uid);
                    }
                    sb.append(String.format("\n*(Lưu ý: Có %d nhân sự không thể xác minh do nằm ngoài phạm vi quyền hạn của bạn)*", unauthorizedUserIds.size()));
                }
            } else {
                sb.append(String.format("Chưa đủ. Hiện tại có **%d/%d** nhân sự thỏa mãn điều kiện. Còn **%d** nhân sự chưa thỏa mãn:\n",
                        matchingUserIds.size(), candidateUserIds.size() - unauthorizedUserIds.size(), notMatching.size()));
                for (Long uid : notMatching) {
                    appendPublicUserLine(sb, uid);
                }
                if (!unauthorizedUserIds.isEmpty()) {
                    sb.append(String.format("\n*(Lưu ý: Có %d nhân sự không thể xác minh do nằm ngoài phạm vi quyền hạn của bạn)*", unauthorizedUserIds.size()));
                }
            }
            return sb.toString().trim();
        }

        // 0b. EXISTS_ANY ("có ai... không?")
        if (plan.quantifier() == QuantifierType.EXISTS_ANY && !isPureVerifyProjection) {
            if (matchingUserIds.isEmpty()) {
                if (unauthorizedUserIds.isEmpty()) {
                    return "Không có nhân sự nào trong nhóm thỏa mãn điều kiện.";
                } else {
                    return String.format("Không phát hiện nhân sự nào thỏa mãn điều kiện trong số các nhân sự bạn có quyền xem (có %d người ngoài phạm vi quyền).",
                            unauthorizedUserIds.size());
                }
            }
            sb.append(String.format("Có, hiện có **%d** nhân sự thỏa mãn điều kiện:\n", matchingUserIds.size()));
            for (Long uid : matchingUserIds) {
                appendPublicUserLine(sb, uid);
            }
            if (!unauthorizedUserIds.isEmpty()) {
                sb.append("\n*(Lưu ý: Có ").append(unauthorizedUserIds.size())
                        .append(" nhân sự khác nằm ngoài phạm vi quyền hạn của bạn)*");
            }
            return sb.toString().trim();
        }

        // A. COUNT
        if (op == QueryOp.COUNT || plan.quantifier() == QuantifierType.COUNT) {
            if (matchingUserIds.isEmpty()) {
                if (unauthorizedUserIds.isEmpty()) {
                    return "Hiện tại hệ thống không ghi nhận nhân sự nào thuộc diện này trong phạm vi tra cứu.";
                } else {
                    return String.format("Không phát hiện nhân sự nào thuộc diện này trong số các nhân sự bạn có quyền xem (có %d người ngoài phạm vi quyền).",
                            unauthorizedUserIds.size());
                }
            }
            sb.append(String.format("Có tổng cộng **%d** nhân sự thỏa mãn điều kiện.", matchingUserIds.size()));
            if (!matchingUserIds.isEmpty()) {
                sb.append("\n\nDanh sách:");
                for (Long uid : matchingUserIds) {
                    appendPublicUserLine(sb, uid);
                }
            }
            if (!unauthorizedUserIds.isEmpty()) {
                sb.append("\n\n*(Lưu ý: Có ").append(unauthorizedUserIds.size())
                        .append(" nhân sự không thể xác minh dữ liệu chuyên sâu do nằm ngoài phạm vi quyền hạn của bạn)*");
            }
            return sb.toString();
        }

        // B. LIST
        if (op == QueryOp.LIST) {
            List<RelationOp> steps = (plan.subjectPipeline() != null && plan.subjectPipeline().steps() != null)
                    ? plan.subjectPipeline().steps() : Collections.emptyList();
            SeedType seedType = (plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null)
                    ? plan.subjectPipeline().seed().type() : null;
            boolean isIndividualTarget = steps.isEmpty() && (seedType == SeedType.SELF
                    || seedType == SeedType.NAMED_USER || seedType == SeedType.CONTEXT_USER);
            // Nếu chỉ có 1 ứng viên cá nhân cụ thể (bản thân hoặc đích danh) và không có cây điều kiện lọc tập thể
            if (isIndividualTarget && candidateUserIds.size() == 1 && plan.conditionTree() == null) {
                Long targetUserId = candidateUserIds.iterator().next();
                return renderSingleUserDetail(targetUserId, projections, currentUser);
            }

            if (matchingUserIds.isEmpty() && unauthorizedUserIds.isEmpty()) {
                if (candidateUserIds.size() == 1 && currentUser != null && candidateUserIds.contains(currentUser.getId())) {
                    return "Không có dữ liệu bất thường nào phát sinh đối với tài khoản của bạn.";
                }
                return "Hiện tại hệ thống không tìm thấy nhân sự nào thuộc diện tra cứu theo yêu cầu.";
            }

            if (!matchingUserIds.isEmpty()) {
                sb.append(String.format("Tìm thấy **%d** nhân sự phù hợp:\n", matchingUserIds.size()));
                for (Long uid : matchingUserIds) {
                    appendPublicUserLine(sb, uid);
                    for (ProjectionClause proj : projections) {
                        AttributeKey pAttr = proj.attribute();
                        if (pAttr != null && pAttr != AttributeKey.USER_FULL_NAME
                                && pAttr != AttributeKey.USER_EMAIL) {
                            if (isAuthorizedForAttribute(uid, pAttr, currentUser)) {
                                Object val = dataProvider.getAttributeValue(uid, pAttr, proj.timeWindow());
                                if (val != null) {
                                    sb.append("   - ").append(projectionLabel(pAttr)).append(": **")
                                            .append(formatAttributeValue(pAttr, val)).append("**\n");
                                }
                            } else {
                                sb.append("   - ").append(projectionLabel(pAttr))
                                        .append(": *(Không có quyền truy cập dữ liệu riêng tư)*\n");
                            }
                        }
                    }
                }
            } else {
                sb.append("Không có nhân sự nào trong danh sách được phép thỏa mãn điều kiện.\n");
            }

            if (!unauthorizedUserIds.isEmpty()) {
                sb.append("\n*(Thông tin công vụ của các nhân sự ngoài phạm vi kiểm tra chuyên sâu:*\n");
                for (Long uid : unauthorizedUserIds) {
                    appendPublicUserLine(sb, uid);
                }
                sb.append("*(Dữ liệu chấm công / lương / phép của các nhân sự này được bảo mật theo chính sách quyền hạn)*\n");
            }

            return sb.toString().trim();
        }

        // C. ASK / VERIFY / ELIGIBILITY (Thông tin đối tượng cụ thể hoặc bản thân)
        if (candidateUserIds.size() == 1) {
            if (plan.conditionTree() != null && matchingUserIds.isEmpty() && unauthorizedUserIds.isEmpty()) {
                Long targetUserId = candidateUserIds.iterator().next();
                if (currentUser != null && targetUserId.equals(currentUser.getId())) {
                    return renderSingleUserDetail(targetUserId, projections, currentUser);
                }
                return "Hệ thống ghi nhận nhân sự này hiện không thuộc diện điều kiện nêu trên.";
            }
            Long targetUserId = candidateUserIds.iterator().next();
            if (plan.subjectPipeline().steps().contains(RelationOp.BRANCH_MANAGER)
                    && projections.size() == 1 && projections.get(0).attribute() == AttributeKey.USER_FULL_NAME) {
                User director = userRepository.findById(targetUserId).orElse(null);
                if (director == null) return "Hệ thống chưa có bản ghi xác định giám đốc chi nhánh này.";
                String email = director.getEmail() != null && !director.getEmail().isBlank()
                        ? director.getEmail() : "Chưa cập nhật";
                String title = director.getJobTitle() != null && !director.getJobTitle().isBlank()
                        ? director.getJobTitle() : "Chưa cập nhật";
                return "**Giám đốc chi nhánh:** " + director.getFullName()
                        + "\n- **Email công vụ:** " + email + "\n- **Chức danh:** " + title;
            }
            return renderSingleUserDetail(targetUserId, projections, currentUser);
        }

        if (plan.subjectPipeline().steps().contains(RelationOp.BRANCH_MANAGER)
                && candidateUserIds.isEmpty()) {
            return "Hệ thống chưa có bản ghi xác định giám đốc chi nhánh này.";
        }

        // Trường hợp nhiều ứng viên nhưng truy vấn ASK / VERIFY thông thường
        if (!matchingUserIds.isEmpty()) {
            sb.append("Thông tin tra cứu:\n");
            for (Long uid : matchingUserIds) {
                appendPublicUserLine(sb, uid);
                for (ProjectionClause proj : projections) {
                    AttributeKey pAttr = proj.attribute();
                    if (pAttr != null && pAttr != AttributeKey.USER_FULL_NAME
                            && pAttr != AttributeKey.USER_EMAIL) {
                        if (isAuthorizedForAttribute(uid, pAttr, currentUser)) {
                            Object val = dataProvider.getAttributeValue(uid, pAttr, proj.timeWindow());
                            if (val != null) {
                                sb.append("   - ").append(projectionLabel(pAttr)).append(": **")
                                        .append(formatAttributeValue(pAttr, val)).append("**\n");
                            }
                        } else {
                            sb.append("   - ").append(projectionLabel(pAttr))
                                    .append(": *(Không có quyền truy cập dữ liệu riêng tư)*\n");
                        }
                    }
                }
            }
        }

        if (!unauthorizedUserIds.isEmpty()) {
            sb.append("\n*(Các nhân sự ngoài phạm vi quyền xem thông tin cá nhân:*\n");
            for (Long uid : unauthorizedUserIds) {
                appendPublicUserLine(sb, uid);
            }
            sb.append("*(Thông tin chấm công và lương được bảo mật theo quy định)*\n");
        }

        return sb.isEmpty() ? "Không có dữ liệu phù hợp." : sb.toString().trim();
    }

    private String renderLeadershipDirectory(List<ProjectionClause> projections, Set<Long> candidateUserIds, User currentUser) {
        StringBuilder answer = new StringBuilder();
        for (ProjectionClause projection : projections) {
            if (!answer.isEmpty()) answer.append("\n\n");
            if (projection.attribute() == AttributeKey.COMPANY_CEO) {
                Object ceo = currentUser != null
                        ? dataProvider.getAttributeValue(currentUser.getId(), AttributeKey.COMPANY_CEO, null) : null;
                answer.append(ceo != null ? "**Tổng giám đốc:** " + ceo
                        : "Hệ thống chưa có bản ghi xác định **Tổng giám đốc** để cung cấp thông tin liên hệ.");
                continue;
            }

            Set<Long> branchIds = new LinkedHashSet<>();
            Long representativeId = null;
            for (Long id : candidateUserIds) {
                User candidate = userRepository.findById(id).orElse(null);
                if (candidate == null) continue;
                Branch branch = candidate.getBranch() != null ? candidate.getBranch()
                        : candidate.getDepartmentEntity() != null ? candidate.getDepartmentEntity().getBranch() : null;
                if (branch != null && branch.getId() != null) {
                    branchIds.add(branch.getId());
                    representativeId = id;
                }
            }
            if (branchIds.size() > 1) {
                answer.append("Bạn muốn tra cứu người phụ trách chi nhánh nào? Vui lòng cho biết tên chi nhánh.");
            } else if (representativeId == null) {
                answer.append("Chưa xác định được chi nhánh cần tra cứu người phụ trách.");
            } else {
                User representative = userRepository.findById(representativeId).orElse(null);
                Branch branch = representative == null ? null : representative.getBranch() != null
                        ? representative.getBranch()
                        : representative.getDepartmentEntity() != null
                        ? representative.getDepartmentEntity().getBranch() : null;
                if (branch != null && branch.getManager() != null
                        && hasConflictingDirectorTitle(branch.getManager())) {
                    answer.append("Dữ liệu chi nhánh đang gán người phụ trách có chức danh không khớp giám đốc chi nhánh. Chưa thể xác định giám đốc; cần xác minh dữ liệu tổ chức.");
                    continue;
                }
                Object manager = dataProvider.getAttributeValue(representativeId, AttributeKey.BRANCH_MANAGER, null);
                answer.append(manager != null ? "**Người phụ trách chi nhánh:** " + manager
                        : "Hệ thống chưa có bản ghi người phụ trách chi nhánh này.");
            }
        }
        return answer.toString();
    }

    private String renderSingleUserDetail(Long targetUserId, List<ProjectionClause> projections, User currentUser) {
        User target = userRepository.findById(targetUserId).orElse(null);
        if (target == null) {
            return "Không tìm thấy thông tin nhân sự.";
        }

        boolean isSelf = (currentUser != null && targetUserId.equals(currentUser.getId()));
        String fullName = target.getFullName() != null ? target.getFullName() : "Cán bộ nhân viên";
        String email = target.getEmail() != null ? target.getEmail() : "";
        String deptName = (target.getDepartmentEntity() != null && target.getDepartmentEntity().getDepartmentName() != null)
                ? target.getDepartmentEntity().getDepartmentName()
                : (target.getDepartment() != null ? target.getDepartment() : "Chưa phân bổ");

        // Nếu chỉ có 1 ProjectionClause: giữ định dạng chuẩn mực, đồng thời hỗ trợ VERIFY
        if (projections.size() == 1) {
            ProjectionClause proj = projections.get(0);
            AttributeKey attr = proj.attribute() != null ? proj.attribute() : AttributeKey.USER_FULL_NAME;
            boolean hasAccess = isAuthorizedForAttribute(targetUserId, attr, currentUser);

            if (!hasAccess) {
                StringBuilder sb = new StringBuilder();
                sb.append(String.format("Bạn không có quyền truy cập dữ liệu riêng tư về %s của **%s**.\n\n",
                        attr.semanticDescription(), fullName));
                appendPublicDirectoryBlock(sb, target, fullName, email, deptName);
                sb.append("*(Nếu cần xem thêm dữ liệu này, vui lòng liên hệ Trưởng phòng hoặc Quản trị viên để được cấp quyền)*");
                return sb.toString();
            }

            if (proj.queryOp() == QueryOp.VERIFY && proj.claimedValue() != null) {
                return renderVerifyClause(targetUserId, fullName, attr, proj);
            }

            return renderAllowedSingleProjection(targetUserId, fullName, deptName, isSelf, attr, proj);
        }

        // Multi-Projection: Duyệt qua toàn bộ các ProjectionClause và kiểm tra quyền độc lập cho từng vế
        StringBuilder sb = new StringBuilder();
        Set<String> allowedParts = new LinkedHashSet<>();
        Set<String> deniedParts = new LinkedHashSet<>();

        for (ProjectionClause proj : projections) {
            AttributeKey attr = proj.attribute() != null ? proj.attribute() : AttributeKey.USER_FULL_NAME;
            boolean hasAccess = isAuthorizedForAttribute(targetUserId, attr, currentUser);

            if (hasAccess) {
                if (proj.queryOp() == QueryOp.VERIFY && proj.claimedValue() != null) {
                    allowedParts.add(renderVerifyClause(targetUserId, fullName, attr, proj));
                } else {
                    allowedParts.add(renderAllowedSingleProjection(targetUserId, fullName, deptName, isSelf, attr, proj));
                }
            } else {
                deniedParts.add(String.format("Bạn không có quyền truy cập dữ liệu riêng tư về %s của **%s**.",
                        attr.semanticDescription(), fullName));
            }
        }

        for (String allowed : allowedParts) {
            sb.append(allowed).append("\n\n");
        }

        if (!deniedParts.isEmpty()) {
            for (String denied : deniedParts) {
                sb.append(denied).append("\n");
            }
            sb.append("\n");
            if (allowedParts.stream().noneMatch(part -> part.startsWith("Thông tin danh bạ công vụ của **"))) {
                appendPublicDirectoryBlock(sb, target, fullName, email, deptName);
            }
            sb.append("*(Nếu cần xem thêm dữ liệu bảo mật này, vui lòng liên hệ Trưởng phòng hoặc Quản trị viên để được cấp quyền)*");
        }

        return sb.toString().trim();
    }

    private String renderAllowedSingleProjection(
            Long targetUserId,
            String fullName,
            String deptName,
            boolean isSelf,
            AttributeKey attr,
            ProjectionClause proj) {

        LocalDate queryDate = (proj != null && proj.timeWindow() != null && proj.timeWindow().date() != null)
                ? proj.timeWindow().date() : LocalDate.now();
        TimeWindow window = proj != null ? proj.timeWindow() : null;
        String dateLabel = window != null ? window.describeDateLabel() : ("Ngày " + queryDate.format(DATE_FMT));

        if (attr == AttributeKey.CHECKIN_STATUS || attr == AttributeKey.TODAY_CHECKIN_STATUS
                || attr == AttributeKey.CHECKIN_TIME || attr == AttributeKey.CHECKOUT_TIME) {

            // Temporal Reasoning: Nếu ngày được hỏi là tương lai (> hôm nay)
            if (queryDate.isAfter(LocalDate.now())) {
                Object shiftObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.ASSIGNED_SHIFT, window);
                if (isSelf) {
                    if (shiftObj != null && !"Không có ca".equals(shiftObj.toString())) {
                        return String.format("Chào %s,\n\n%s chưa diễn ra nên bạn chưa thể điểm danh. Theo lịch phân ca, bạn được phân công: **%s**. Bạn nhớ check-in đúng giờ nha!",
                                fullName, dateLabel, shiftObj);
                    } else {
                        String timeUnitStr = (window != null && window.isRange()) ? "vào khoảng thời gian này" : "vào ngày này";
                        String capDateLabel = dateLabel != null && !dateLabel.isBlank()
                                ? Character.toUpperCase(dateLabel.charAt(0)) + dateLabel.substring(1)
                                : dateLabel;
                        return String.format("Chào %s,\n\n%s chưa diễn ra nên chưa có dữ liệu điểm danh. Hệ thống cũng chưa ghi nhận ca làm việc nào được phân công cho bạn %s.",
                                fullName, capDateLabel, timeUnitStr);
                    }
                } else {
                    return String.format("%s chưa diễn ra nên chưa có dữ liệu điểm danh của **%s**.",
                            dateLabel, fullName);
                }
            }

            Object statusObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.CHECKIN_STATUS, window);
            if (statusObj == null) {
                statusObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.TODAY_CHECKIN_STATUS, window);
            }
            if (window != null && window.isRange() && statusObj instanceof String rangeReport) {
                String capDateLabel = dateLabel != null && !dateLabel.isBlank()
                        ? Character.toUpperCase(dateLabel.charAt(0)) + dateLabel.substring(1)
                        : dateLabel;
                if (isSelf) {
                    return String.format("Chào %s,\n\nBáo cáo trạng thái chấm công của bạn %s như sau:\n%s",
                            fullName, capDateLabel, rangeReport);
                } else {
                    return String.format("Báo cáo trạng thái chấm công của **%s** %s như sau:\n%s",
                            fullName, capDateLabel, rangeReport);
                }
            }
            Object inObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.CHECKIN_TIME, window);
            Object outObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.CHECKOUT_TIME, window);

            String statusStr = statusObj instanceof com.attendance.enums.AttendanceStatus st
                    ? dataProvider.formatAttendanceStatus(st)
                    : (statusObj != null ? statusObj.toString() : "Chưa chấm công");
            String inStr = inObj != null ? inObj.toString() : "Chưa check-in";
            String outStr = outObj != null ? outObj.toString() : "Chưa check-out";

            if (isSelf) {
                if ("Chưa chấm công".equals(statusStr) || "Chưa check-in".equals(inStr)) {
                    // CÂY QUYẾT ĐỊNH LIÊN MIỀN (CROSS-DOMAIN DECISION TREE):
                    // 1. Kiểm tra Lịch phân ca (SCHEDULE)
                    Object shiftObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.ASSIGNED_SHIFT, window);
                    boolean hasShift = shiftObj != null && !"Không có ca".equals(shiftObj.toString());

                    // 2. Kiểm tra Đơn nghỉ phép (LEAVE)
                    Object leaveObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.LEAVE_REQUESTS, window);
                    boolean onLeave = isUserOnApprovedLeave(leaveObj, queryDate);

                    String capDateLabel = dateLabel != null && !dateLabel.isBlank()
                            ? Character.toUpperCase(dateLabel.charAt(0)) + dateLabel.substring(1)
                            : dateLabel;

                    if (!hasShift) {
                        if (window != null && window.isRange()) {
                            return String.format("Chào %s,\n\n%s bạn không có ca làm việc nào được phân công trên hệ thống, nên không phát sinh dữ liệu chấm công.",
                                    fullName, capDateLabel);
                        } else if (queryDate.equals(LocalDate.now())) {
                            return String.format("Chào %s,\n\n%s bạn không có ca làm việc được phân công trên hệ thống, nên chưa phát sinh dữ liệu chấm công và không cần thực hiện check-in.",
                                    fullName, capDateLabel);
                        } else {
                            return String.format("Chào %s,\n\n%s bạn không có ca làm việc được phân công trên hệ thống, nên không có dữ liệu chấm công.",
                                    fullName, capDateLabel);
                        }
                    }

                    if (onLeave) {
                        return String.format("Chào %s,\n\n%s bạn đang trong lịch nghỉ phép đã được phê duyệt, nên không cần thực hiện check-in.",
                                fullName, capDateLabel);
                    }

                    if (window != null && window.isRange()) {
                        return String.format("Chào %s,\n\n%s, bạn có lịch ca làm việc **%s** nhưng hệ thống ghi nhận **chưa chấm công**.",
                                fullName, capDateLabel, shiftObj);
                    } else if (queryDate.equals(LocalDate.now())) {
                        return String.format("Chào %s,\n\n%s, bạn được phân công ca làm việc **%s** nhưng hệ thống ghi nhận bạn **chưa chấm công** (chưa check-in). Hãy nhớ điểm danh đúng quy định nhé!",
                                fullName, capDateLabel, shiftObj);
                    } else {
                        return String.format("Chào %s,\n\n%s, bạn có ca làm việc **%s** nhưng hệ thống ghi nhận **chưa chấm công** (chưa điểm danh hoặc vắng mặt).",
                                fullName, capDateLabel, shiftObj);
                    }
                }
                return String.format("Chào %s,\n\n%s, bạn đã check-in lúc **%s** (Trạng thái: **%s**)%s.",
                        fullName, dateLabel, inStr, statusStr,
                        !"Chưa check-out".equals(outStr) ? " và check-out lúc **" + outStr + "**" : " (hiện tại bạn **chưa check-out**)");
            } else {
                if ("Chưa chấm công".equals(statusStr) || "Chưa check-in".equals(inStr)) {
                    Object shiftObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.ASSIGNED_SHIFT, window);
                    boolean hasShift = shiftObj != null && !"Không có ca".equals(shiftObj.toString());
                    if (!hasShift) {
                        return String.format("%s, **%s** không có ca làm việc được phân công trên hệ thống.",
                                dateLabel, fullName);
                    }
                }
                return String.format("Thông tin điểm danh %s của **%s**:\n- Trạng thái: **%s**\n- Giờ vào: **%s**\n- Giờ ra: **%s**",
                        dateLabel, fullName, statusStr, inStr, outStr);
            }
        }

        if (attr == AttributeKey.ASSIGNED_SHIFT) {
            Object shift = dataProvider.getAttributeValue(targetUserId, AttributeKey.ASSIGNED_SHIFT, window);
            Object leaveObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.LEAVE_REQUESTS, window);
            boolean onLeave = isUserOnApprovedLeave(leaveObj, queryDate);

            String shiftDesc = shift != null ? shift.toString() : "Không có ca";
            String capDateLabel = dateLabel != null && !dateLabel.isBlank()
                    ? Character.toUpperCase(dateLabel.charAt(0)) + dateLabel.substring(1)
                    : dateLabel;
            if (isSelf) {
                if (window != null && window.isRange()) {
                    return String.format("Chào %s,\n\nLịch phân ca của bạn %s như sau:\n%s",
                            fullName, capDateLabel, shiftDesc);
                }
                if ("Không có ca".equals(shiftDesc)) {
                    return String.format("Chào %s,\n\n%s bạn không có ca làm việc nào được phân công trên hệ thống. Đây là **ngày nghỉ theo lịch** của bạn, nên bạn được nghỉ ngơi thoải mái mà không cần phải xin phép ai nhé!",
                            fullName, capDateLabel);
                }
                if (onLeave) {
                    return String.format("Chào %s,\n\nTheo lịch phân ca, %s bạn được phân công: **%s**. Tuy nhiên, bạn đang trong lịch nghỉ phép đã được phê duyệt nên không phải đi làm.",
                            fullName, dateLabel, shiftDesc);
                }
                return String.format("Chào %s,\n\nTheo lịch phân ca, %s bạn được phân công: **%s**.",
                        fullName, dateLabel, shiftDesc);
            } else {
                if (window != null && window.isRange()) {
                    return String.format("Lịch phân ca của **%s** %s như sau:\n%s",
                            fullName, capDateLabel, shiftDesc);
                }
                if ("Không có ca".equals(shiftDesc)) {
                    return String.format("%s, **%s** không có ca làm việc nào được phân công trên hệ thống.",
                            capDateLabel, fullName);
                }
                if (onLeave) {
                    return String.format("%s, **%s** được phân công ca **%s** nhưng đang trong lịch nghỉ phép đã được phê duyệt.",
                            dateLabel, fullName, shiftDesc);
                }
                return String.format("%s, ca làm việc của **%s** là: **%s**.",
                        dateLabel, fullName, shiftDesc);
            }
        }

        if (attr == AttributeKey.LEAVE_BALANCE) {
            Object balance = dataProvider.getAttributeValue(targetUserId, AttributeKey.LEAVE_BALANCE, window);
            Object leaveObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.LEAVE_REQUESTS, window);
            int pendingDays = countPendingLeaveDays(leaveObj, queryDate.getYear());

            String balStr = balance != null ? balance.toString() : "0";
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Dữ liệu quản lý phép năm %d của **%s**:\n- Số ngày phép năm khả dụng: **%s ngày**",
                    queryDate.getYear(), fullName, balStr));
            if (pendingDays > 0) {
                sb.append(String.format("\n- Số ngày đang giữ chỗ (chờ duyệt): **%d ngày**", pendingDays));
            }
            return sb.toString();
        }

        if (attr == AttributeKey.MONTHLY_LATE_COUNT || attr == AttributeKey.MONTHLY_WORKING_DAYS) {
            Object lateCount = dataProvider.getAttributeValue(targetUserId, AttributeKey.MONTHLY_LATE_COUNT, window);
            Object workDays = dataProvider.getAttributeValue(targetUserId, AttributeKey.MONTHLY_WORKING_DAYS, window);
            Object adjObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.ADJUSTMENT_REQUESTS, window);

            int lateNum = lateCount instanceof Number n ? n.intValue() : 0;
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Thống kê chấm công tháng %d/%d của **%s**:\n- Số ngày đã đi làm: **%s ngày**\n- Số lần đi muộn: **%s lần**",
                    queryDate.getMonthValue(), queryDate.getYear(), fullName, workDays != null ? workDays : "0", lateCount != null ? lateCount : "0"));

            if (lateNum > 0 && adjObj instanceof List<?> list && !list.isEmpty()) {
                int approvedAdj = 0;
                int pendingAdj = 0;
                for (Object item : list) {
                    if (item instanceof com.attendance.module.attendance.model.AttendanceCorrection corr) {
                        if (corr.getStatus() == com.attendance.enums.ApprovalStatus.APPROVED) approvedAdj++;
                        else if (corr.getStatus() == com.attendance.enums.ApprovalStatus.PENDING) pendingAdj++;
                    }
                }
                if (approvedAdj > 0 || pendingAdj > 0) {
                    sb.append(String.format(" *(Trong đó: %d đơn giải trình đã duyệt, %d đơn đang chờ duyệt)*",
                            approvedAdj, pendingAdj));
                }
            }
            return sb.toString();
        }

        if (attr == AttributeKey.BASE_SALARY || attr == AttributeKey.PAYSLIP_SUMMARY) {
            Object salary = dataProvider.getAttributeValue(targetUserId, AttributeKey.BASE_SALARY, window);
            Object workDays = dataProvider.getAttributeValue(targetUserId, AttributeKey.MONTHLY_WORKING_DAYS, window);
            Object standardDays = dataProvider.getAttributeValue(targetUserId, AttributeKey.STANDARD_WORKING_DAYS, window);

            int std = standardDays instanceof Number n ? n.intValue() : 22;
            String wd = workDays != null ? workDays.toString() : "0";

            if (attr == AttributeKey.BASE_SALARY) {
                if (salary != null) {
                    String salStr = formatAttributeValue(AttributeKey.BASE_SALARY, salary);
                    return String.format("Mức lương cơ bản theo hợp đồng của **%s** là **%s**.", fullName, salStr);
                }
                return String.format("Hiện tại hệ thống chưa ghi nhận mức lương cơ bản theo hợp đồng của **%s**.\n*(Bạn có thể liên hệ Phòng Kế toán - Tài chính hoặc Phòng Nhân sự để được hỗ trợ cập nhật hợp đồng lao động)*", fullName);
            }

            if (attr == AttributeKey.PAYSLIP_SUMMARY || (window != null && window.isFullMonth())) {
                Object payslipObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.PAYSLIP_SUMMARY, window);
                if (payslipObj != null && payslipObj.toString().contains("Thực nhận (Net):")) {
                    return String.format("Thông tin **%s** của **%s**:\n%s\n- Số ngày công thực tế ghi nhận: **%s ngày** (định mức công chuẩn hành chính: %d ngày).",
                            payslipObj.toString().startsWith("Phiếu lương") ? "phiếu lương" : "kỳ lương",
                            fullName, payslipObj, wd, std);
                }
                boolean isPastMonth = java.time.YearMonth.of(queryDate.getYear(), queryDate.getMonthValue()).isBefore(java.time.YearMonth.now());
                String periodStatus = isPastMonth
                        ? "Chưa có phiếu lương được chốt/phát hành trên hệ thống"
                        : "Đang trong kỳ tính công (chưa chốt sổ cuối tháng)";
                if (salary != null) {
                    String salStr = formatAttributeValue(AttributeKey.BASE_SALARY, salary);
                    return String.format("Thông tin kỳ lương tháng %d/%d của **%s**:\n- Mức lương hợp đồng: **%s**.\n- Số ngày công thực tế ghi nhận: **%s ngày** (định mức công chuẩn hành chính: %d ngày).\n- Trạng thái kỳ lương: **%s**.",
                            queryDate.getMonthValue(), queryDate.getYear(), fullName, salStr, wd, std, periodStatus);
                } else {
                    return String.format("Thông tin kỳ lương tháng %d/%d của **%s**:\n- Mức lương cơ bản theo hợp đồng: **Chưa được cập nhật trên hồ sơ hệ thống**.\n- Số ngày công thực tế ghi nhận: **%s ngày** (định mức công chuẩn hành chính: %d ngày).\n- Trạng thái kỳ lương: **%s**.\n\n*(Lưu ý: Để cập nhật mức lương cơ bản hợp đồng hoặc giải đáp chi tiết về bảng lương, bạn có thể liên hệ Phòng Kế toán - Tài chính hoặc Phòng Nhân sự)*",
                            queryDate.getMonthValue(), queryDate.getYear(), fullName, wd, std, periodStatus);
                }
            }
        }

        if (attr == AttributeKey.LINE_MANAGER) {
            Object mgr = dataProvider.getAttributeValue(targetUserId, AttributeKey.LINE_MANAGER, window);
            User u = userRepository.findById(targetUserId).orElse(null);
            User mgrEntity = (u != null && u.getDepartmentEntity() != null) ? u.getDepartmentEntity().getManager() : null;
            if (mgrEntity != null && Objects.equals(mgrEntity.getId(), targetUserId)) mgrEntity = null;
            String mgrName = (mgrEntity != null && mgrEntity.getFullName() != null)
                    ? mgrEntity.getFullName()
                    : (mgr != null ? mgr.toString() : "Chưa cập nhật");
            String mgrEmail = (mgrEntity != null && mgrEntity.getEmail() != null && !mgrEntity.getEmail().isBlank())
                    ? mgrEntity.getEmail()
                    : "";

            // Cross-Domain Decision Tree: Nếu hỏi liên hệ ai để xin nghỉ vào một ngày không có ca
            Object shiftObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.ASSIGNED_SHIFT, window);
            boolean hasShift = shiftObj != null && !"Không có ca".equals(shiftObj.toString());
            boolean isTomorrowDate = window.isTomorrow() || queryDate.equals(LocalDate.now().plusDays(1));
            if (!hasShift && (isTomorrowDate || window.isSingleDay())) {
                String targetDateStr = isTomorrowDate ? "ngày mai (" + queryDate + ")" : "ngày " + queryDate;
                if (!mgrEmail.isEmpty()) {
                    return String.format("Chào %s,\n\nTheo lịch phân ca, %s bạn **không có ca làm việc nào** (đây là **ngày nghỉ theo lịch** của bạn), nên bạn **không cần phải làm đơn hay xin phép ai** để nghỉ cả.\n\nTuy nhiên, vào những ngày có ca làm việc mà bạn muốn xin nghỉ phép, bạn hãy gửi đơn trên hệ thống cho quản lý trực tiếp của bạn:\n- **Quản lý trực tiếp:** %s\n- **Email:** %s",
                            fullName, targetDateStr, mgrName, mgrEmail);
                } else {
                    return String.format("Chào %s,\n\nTheo lịch phân ca, %s bạn **không có ca làm việc nào** (đây là **ngày nghỉ theo lịch** của bạn), nên bạn **không cần phải làm đơn hay xin phép ai** để nghỉ cả.\n\nTuy nhiên, vào những ngày có ca làm việc mà bạn muốn xin nghỉ phép, quản lý trực tiếp của bạn là: **%s**.",
                            fullName, targetDateStr, mgrName);
                }
            }

            if (!mgrEmail.isEmpty()) {
                return String.format("Quản lý trực tiếp (Trưởng phòng) của **%s** tại **%s** là:\n- **Họ và tên:** %s\n- **Email liên hệ:** %s",
                        fullName, deptName, mgrName, mgrEmail);
            }
            return String.format("Quản lý trực tiếp (Trưởng phòng) của **%s** tại **%s** là: **%s**.",
                    fullName, deptName, mgrName);
        }

        if (attr == AttributeKey.LEAVE_REQUESTS) {
            Object leaveObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.LEAVE_REQUESTS, window);
            Object shiftObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.ASSIGNED_SHIFT, window);
            boolean hasShift = shiftObj != null && !"Không có ca".equals(shiftObj.toString());
            boolean isTomorrowDate = window.isTomorrow() || queryDate.equals(LocalDate.now().plusDays(1));
            boolean isTodayDate = window.isToday() || queryDate.equals(LocalDate.now());

            // Cross-Domain Decision Tree: Nếu ngày tra cứu không có ca làm việc nào (ngày nghỉ theo lịch)
            if (!hasShift && (isTomorrowDate || isTodayDate || window.isSingleDay())) {
                String capDateLabel = dateLabel != null && !dateLabel.isBlank()
                        ? Character.toUpperCase(dateLabel.charAt(0)) + dateLabel.substring(1)
                        : dateLabel;
                if (isSelf) {
                    return String.format("Chào %s,\n\nTheo lịch phân ca, %s bạn **không có ca làm việc nào** được phân công trên hệ thống. Đây là **ngày nghỉ theo lịch** của bạn, nên bạn được nghỉ tự nhiên mà không cần phải gửi đơn xin nghỉ phép hay xin phép ai cả!",
                            fullName, dateLabel);
                } else {
                    return String.format("Theo lịch phân ca, %s **%s** không có ca làm việc nào được phân công (đây là ngày nghỉ theo lịch).",
                            capDateLabel, fullName);
                }
            }

            if (leaveObj instanceof List<?> list) {
                if (list.isEmpty()) {
                    if (isSelf) {
                        return String.format("Chào %s,\n\nHiện tại bạn chưa có đơn xin nghỉ phép nào trong tiến trình phê duyệt.", fullName);
                    } else {
                        return String.format("Hiện tại **%s** chưa có đơn xin nghỉ phép nào trong tiến trình phê duyệt.", fullName);
                    }
                }
                StringBuilder sb = new StringBuilder();
                sb.append(String.format("Danh sách đơn xin nghỉ phép của **%s**:\n", fullName));
                int count = 0;
                for (Object item : list) {
                    if (item instanceof com.attendance.module.leave.model.LeaveRequest lr) {
                        count++;
                        String typeName = lr.getType() != null ? lr.getType() : "Nghỉ phép";
                        String statusName = lr.getStatus() != null ? lr.getStatus().name() : "PENDING";
                        String viStatus = switch (statusName) {
                            case "APPROVED" -> "Đã duyệt";
                            case "REJECTED" -> "Bị từ chối";
                            case "CANCELLED" -> "Đã hủy";
                            default -> "Chờ duyệt";
                        };
                        sb.append(String.format("- Đơn #%d (%s): Từ %s đến %s (Trạng thái: **%s**)\n",
                                lr.getId(), typeName, lr.getStartDate(), lr.getEndDate(), viStatus));
                        if (count >= 5) break;
                    }
                }
                return sb.toString().trim();
            }
        }

        if (attr == AttributeKey.BRANCH_MANAGER || attr == AttributeKey.COMPANY_CEO) {
            Object contact = dataProvider.getAttributeValue(targetUserId, attr, window);
            String label = attr == AttributeKey.BRANCH_MANAGER ? "Người phụ trách chi nhánh" : "Tổng giám đốc";
            return contact != null
                    ? String.format("**%s:** %s", label, contact)
                    : String.format("Hệ thống chưa có bản ghi xác định **%s** để cung cấp thông tin liên hệ.", label);
        }

        if (attr == AttributeKey.USER_FULL_NAME || attr == AttributeKey.USER_EMAIL
                || attr == AttributeKey.JOB_TITLE || attr == AttributeKey.DEPARTMENT_NAME
                || attr == AttributeKey.BRANCH_NAME) {
            User u = userRepository.findById(targetUserId).orElse(null);
            String email = (u != null && u.getEmail() != null && !u.getEmail().isBlank()) ? u.getEmail() : "Chưa cập nhật";
            String title = u != null && u.getJobTitle() != null ? u.getJobTitle() : "Chưa cập nhật";
            Object branch = dataProvider.getAttributeValue(targetUserId, AttributeKey.BRANCH_NAME, window);
            StringBuilder directory = new StringBuilder(String.format(
                    "Thông tin danh bạ công vụ của **%s**:\n- **Họ và tên:** %s\n- **Email công vụ:** %s\n- **Chức danh:** %s\n- **Phòng ban:** %s\n- **Chi nhánh:** %s",
                    fullName, fullName, email, title, deptName, branch != null ? branch : "Chưa cập nhật"));
            appendPublicManagers(directory, u);
            return directory.toString();
        }

        Object val = dataProvider.getAttributeValue(targetUserId, attr, window);
        return String.format("Thông tin **%s** của **%s**:\n**%s**",
                attr.semanticDescription(), fullName, val != null ? formatAttributeValue(attr, val) : "Chưa có thông tin");
    }

    private boolean canHandleWithEntitySchema(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget) {
        if (plan == null || plan.conditionTree() != null || entitySchemaRegistry == null) {
            return false;
        }
        List<RelationOp> steps = (plan.subjectPipeline() != null && plan.subjectPipeline().steps() != null)
                ? plan.subjectPipeline().steps() : Collections.emptyList();
        // Nếu có bước nhảy quan hệ sang nhân sự (MEMBERS, SUBORDINATES, COLLEAGUES), đây là truy vấn nhân sự, không phải tra cứu schema thực thể
        if (steps.contains(RelationOp.MEMBERS) || steps.contains(RelationOp.SUBORDINATES) || steps.contains(RelationOp.COLLEAGUES)) {
            return false;
        }
        EntityType type = resolveTargetEntityType(plan, resolvedTarget);
        return type != null && type != EntityType.USER && entitySchemaRegistry.getSchema(type) != null;
    }

    private EntityType resolveTargetEntityType(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget) {
        if (resolvedTarget != null) {
            Set<EntityRef> entities = resolvedTarget.finalEntities() != null && !resolvedTarget.finalEntities().isEmpty()
                    ? resolvedTarget.finalEntities() : resolvedTarget.initialSeedEntities();
            if (entities != null) {
                for (EntityRef ref : entities) {
                    if (ref.type() != null && ref.type() != EntityType.USER) {
                        return ref.type();
                    }
                }
            }
        }
        if (plan != null && plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null) {
            SeedType st = plan.subjectPipeline().seed().type();
            if (st == SeedType.NAMED_BRANCH || st == SeedType.CONTEXT_BRANCH) return EntityType.BRANCH;
            if (st == SeedType.NAMED_DEPARTMENT || st == SeedType.CONTEXT_DEPARTMENT) return EntityType.DEPARTMENT;
        }
        return null;
    }

    private Long resolveTargetEntityId(
            EntityType type,
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            User currentUser) {
        if (resolvedTarget != null) {
            Set<EntityRef> entities = resolvedTarget.finalEntities() != null && !resolvedTarget.finalEntities().isEmpty()
                    ? resolvedTarget.finalEntities() : resolvedTarget.initialSeedEntities();
            if (entities != null) {
                for (EntityRef ref : entities) {
                    if (ref.type() == type && ref.id() != null) {
                        return ref.id();
                    }
                }
            }
        }

        // Tự động phân giải qua EntitySchemaRegistry tổng quát
        String nameFilter = (plan != null && plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null)
                ? plan.subjectPipeline().seed().nameFilter() : null;
        if (nameFilter != null && entitySchemaRegistry != null) {
            Long resolvedId = entitySchemaRegistry.resolveEntityId(type, nameFilter);
            if (resolvedId != null) return resolvedId;
        }

        // Hoặc tìm kiếm trực tiếp trong toàn bộ câu hỏi (Full Raw Query)
        if (plan != null && plan.rawQuery() != null && entitySchemaRegistry != null) {
            Long resolvedId = entitySchemaRegistry.resolveEntityId(type, plan.rawQuery());
            if (resolvedId != null) return resolvedId;
        }

        // Khôi phục từ ConversationEntityMemory theo type
        if (conversationEntityMemory != null && currentUser != null) {
            var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
            if (snapOpt.isPresent()) {
                var snap = snapOpt.get();
                if (type == EntityType.BRANCH && snap.resolvedBranch() != null) {
                    return snap.resolvedBranch().id();
                } else if (type == EntityType.DEPARTMENT && snap.resolvedDepartment() != null) {
                    return snap.resolvedDepartment().id();
                }
            }
        }
        return null;
    }

    private String renderEntitySchemaAnswer(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            Set<Long> candidateUserIds,
            User currentUser) {
        List<RelationOp> steps = (plan != null && plan.subjectPipeline() != null && plan.subjectPipeline().steps() != null)
                ? plan.subjectPipeline().steps() : Collections.emptyList();

        if (steps.contains(RelationOp.DEPARTMENTS)) {
            return renderDepartmentsOfBranch(plan, resolvedTarget, currentUser);
        }

        EntityType type = resolveTargetEntityType(plan, resolvedTarget);
        if (type == null) {
            return "Không xác định được loại đối tượng cần tra cứu.";
        }
        Long entityId = resolveTargetEntityId(type, plan, resolvedTarget, currentUser);
        if (entityId == null) {
            var schema = entitySchemaRegistry != null ? entitySchemaRegistry.getSchema(type) : null;
            String typeName = schema != null ? schema.getTypeName() : "đối tượng";
            return String.format("Hệ thống chưa tìm thấy thông tin %s được yêu cầu.", typeName);
        }

        // Ghi nhận ngữ cảnh đối tượng tiêu điểm vào ConversationEntityMemory
        recordEntitySchemaContext(type, entityId, plan, currentUser);

        // Kết xuất tổng quát qua EntitySchemaRegistry (hỗ trợ cả hỏi trường cụ thể hoặc hỏi tổng thể)
        String answer = entitySchemaRegistry.renderEntityAnswer(type, entityId, plan.rawQuery(), currentUser);

        // Bổ sung danh bạ liên hệ trực thuộc nếu có (luôn kèm cho phòng ban nếu có nhân sự, hoặc chi nhánh khi có từ khóa nhân sự)
        if (candidateUserIds != null && !candidateUserIds.isEmpty() && userRepository != null
                && (type == EntityType.DEPARTMENT
                || (type == EntityType.BRANCH && DIRECTORY_MEMBER_REFERENCE.matcher(plan.rawQuery() != null ? plan.rawQuery() : "").find()))) {
            StringBuilder sb = new StringBuilder(answer);
            sb.append("\n\n**Nhân sự liên hệ trực thuộc:**");
            for (Long uid : candidateUserIds) {
                User u = userRepository.findById(uid).orElse(null);
                if (u != null) {
                    String name = u.getFullName() != null ? u.getFullName() : "Cán bộ nhân viên";
                    String email = (u.getEmail() != null && !u.getEmail().isBlank()) ? u.getEmail() : "Chưa cập nhật";
                    sb.append(String.format("\n- **%s** (Email: %s)", name, email));
                }
            }
            return sb.toString();
        }

        return answer;
    }

    private String renderDepartmentsOfBranch(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            User currentUser) {
        Long branchId = null;
        String branchName = "Chi nhánh";

        if (resolvedTarget != null && resolvedTarget.initialSeedEntities() != null) {
            for (EntityRef ref : resolvedTarget.initialSeedEntities()) {
                if (ref.type() == EntityType.BRANCH && ref.id() != null) {
                    branchId = ref.id();
                    if (ref.displayName() != null) branchName = ref.displayName();
                    break;
                }
            }
        }
        if (branchId == null && conversationEntityMemory != null && currentUser != null) {
            var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
            if (snapOpt.isPresent() && snapOpt.get().resolvedBranch() != null) {
                branchId = snapOpt.get().resolvedBranch().id();
                branchName = snapOpt.get().resolvedBranch().displayName();
            }
        }
        if (branchId == null) {
            branchId = resolveTargetEntityId(EntityType.BRANCH, plan, resolvedTarget, currentUser);
        }

        if (branchId != null) {
            if (branchRepository != null) {
                Branch b = branchRepository.findById(branchId).orElse(null);
                if (b != null && b.getBranchName() != null) {
                    branchName = b.getBranchName();
                }
            } else if (entitySchemaRegistry != null) {
                var branchSchema = entitySchemaRegistry.getSchema(EntityType.BRANCH);
                if (branchSchema != null && branchSchema.getEntityFinder() != null) {
                    Object b = branchSchema.getEntityFinder().apply(branchId);
                    if (b instanceof Branch branchEntity && branchEntity.getBranchName() != null) {
                        branchName = branchEntity.getBranchName();
                    }
                }
            }
        }

        if (branchId == null) {
            return "Hệ thống chưa xác định được chi nhánh để tra cứu các phòng ban trực thuộc.";
        }

        List<Department> departments = findDepartmentsByBranchId(branchId);
        if (departments.isEmpty()) {
            return String.format("Chi nhánh **%s** hiện chưa có phòng ban trực thuộc nào trong hệ thống.", branchName);
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Danh sách các phòng ban trực thuộc **%s**:\n", branchName));
        for (Department d : departments) {
            String mgrName = (d.getManager() != null && d.getManager().getFullName() != null)
                    ? d.getManager().getFullName()
                    : "Chưa bổ nhiệm";
            String mgrEmail = (d.getManager() != null && d.getManager().getEmail() != null && !d.getManager().getEmail().isBlank())
                    ? " (" + d.getManager().getEmail() + ")"
                    : "";
            sb.append(String.format("- **%s** (Mã: %s) - Trưởng phòng: %s%s\n",
                    d.getDepartmentName(), d.getDepartmentCode(), mgrName, mgrEmail));
        }
        return sb.toString().trim();
    }

    private List<Department> findDepartmentsByBranchId(Long branchId) {
        if (branchId == null) return Collections.emptyList();
        if (departmentRepository != null) {
            return departmentRepository.findAll().stream()
                    .filter(d -> d.getBranch() != null && Objects.equals(d.getBranch().getId(), branchId))
                    .toList();
        }
        if (entitySchemaRegistry != null) {
            var schema = entitySchemaRegistry.getSchema(EntityType.DEPARTMENT);
            if (schema != null && schema.getAllEntitiesProvider() != null) {
                List<?> all = schema.getAllEntitiesProvider().get();
                List<Department> res = new ArrayList<>();
                for (Object o : all) {
                    if (o instanceof Department d) {
                        if (d.getBranch() != null && Objects.equals(d.getBranch().getId(), branchId)) {
                            res.add(d);
                        }
                    }
                }
                return res;
            }
        }
        return Collections.emptyList();
    }

    private void recordEntitySchemaContext(EntityType type, Long entityId, StructuredQueryPlan plan, User currentUser) {
        if (conversationEntityMemory == null || currentUser == null) return;
        var schema = entitySchemaRegistry != null ? entitySchemaRegistry.getSchema(type) : null;
        Object entity = schema != null && schema.getEntityFinder() != null ? schema.getEntityFinder().apply(entityId) : null;
        String displayName = schema != null && entity != null ? schema.getTypeName() : "Thực thể";

        if (type == EntityType.BRANCH) {
            Branch b = entity instanceof Branch ? (Branch) entity : null;
            conversationEntityMemory.recordTurn(
                    currentUser.getId(),
                    List.of(),
                    null,
                    b != null ? EntityRef.branch(b.getId(), b.getBranchName()) : EntityRef.branch(entityId, displayName),
                    plan.projections() != null ? plan.projections() : List.of()
            );
        } else if (type == EntityType.DEPARTMENT) {
            Department d = entity instanceof Department ? (Department) entity : null;
            conversationEntityMemory.recordTurn(
                    currentUser.getId(),
                    List.of(),
                    d != null ? EntityRef.department(d.getId(), d.getDepartmentName()) : EntityRef.department(entityId, displayName),
                    (d != null && d.getBranch() != null) ? EntityRef.branch(d.getBranch().getId(), d.getBranch().getBranchName()) : null,
                    plan.projections() != null ? plan.projections() : List.of()
            );
        }
    }

    private String renderVerifyClause(Long targetUserId, String fullName, AttributeKey attr, ProjectionClause proj) {
        Object actualVal = dataProvider.getAttributeValue(targetUserId, attr, proj.timeWindow());
        Object claimedVal = proj.claimedValue();

        if (actualVal == null) {
            return String.format("Hiện tại chưa có dữ liệu **%s** của **%s** trên hệ thống để đối chiếu với thông tin **%s**.",
                    attr.semanticDescription(), fullName, formatAttributeValue(attr, claimedVal));
        }

        boolean matches = compareClaimedWithActual(attr, actualVal, claimedVal, targetUserId, proj.timeWindow());
        String actualFormatted = formatAttributeValue(attr, actualVal);
        String claimedFormatted = formatAttributeValue(attr, claimedVal);

        if (matches) {
            return String.format("Chính xác bạn nhé! Thông tin **%s** của **%s** trên hệ thống đúng là **%s**.",
                    attr.semanticDescription(), fullName, actualFormatted);
        } else {
            return String.format("Thông tin chưa chính xác bạn nhé! Thực tế **%s** của **%s** trên hệ thống là **%s** (chứ không phải %s).",
                    attr.semanticDescription(), fullName, actualFormatted, claimedFormatted);
        }
    }

    private boolean compareClaimedWithActual(AttributeKey attr, Object actualVal, Object claimedVal, Long targetUserId, TimeWindow window) {
        if (actualVal == null || claimedVal == null) {
            return false;
        }
        try {
            double actualNum = toDouble(actualVal);
            double claimedNum = toDouble(claimedVal);
            if (!Double.isNaN(actualNum) && !Double.isNaN(claimedNum)) {
                double tolerance = (attr == AttributeKey.BASE_SALARY) ? 1000.0 : 0.01;
                return Math.abs(actualNum - claimedNum) < tolerance;
            }
        } catch (Exception ignored) {}

        if (dataProvider.evaluatePredicate(targetUserId, attr, ComparisonOp.EQ, claimedVal, window)) {
            return true;
        }
        return actualVal.toString().trim().equalsIgnoreCase(claimedVal.toString().trim());
    }

    private double toDouble(Object obj) {
        if (obj instanceof Number n) {
            return n.doubleValue();
        }
        if (obj != null) {
            String clean = obj.toString().replaceAll("[^\\d.,-]", "").replace(",", ".");
            if (!clean.isEmpty()) {
                return Double.parseDouble(clean);
            }
        }
        return Double.NaN;
    }

    private String projectionLabel(AttributeKey attr) {
        if (attr == null) return "Thông tin";
        return switch (attr.canonical()) {
            case USER_FULL_NAME -> "Họ và tên";
            case USER_EMAIL -> "Email công vụ";
            case JOB_TITLE -> "Chức danh";
            case DEPARTMENT_NAME -> "Phòng ban";
            case DEPARTMENT_CODE -> "Mã phòng ban";
            case DEPARTMENT_DESCRIPTION -> "Chức năng phòng ban";
            case DEPARTMENT_MANAGER -> "Trưởng phòng";
            case DEPARTMENT_BRANCH -> "Cơ sở trực thuộc";
            case DEPARTMENT_MEMBER_COUNT -> "Quân số phòng ban";
            case BRANCH_NAME -> "Chi nhánh";
            case BRANCH_ADDRESS -> "Địa chỉ chi nhánh";
            case BRANCH_MANAGER -> "Người phụ trách chi nhánh";
            case BRANCH_DEPARTMENTS -> "Các phòng ban trực thuộc";
            case LINE_MANAGER -> "Quản lý trực tiếp";
            case COMPANY_CEO -> "Tổng giám đốc";
            default -> attr.semanticDescription();
        };
    }

    private String formatAttributeValue(AttributeKey attr, Object val) {
        if (val == null) return "Chưa có thông tin";
        if ((attr == AttributeKey.BASE_SALARY || attr == AttributeKey.PAYSLIP_SUMMARY) && val instanceof Number num) {
            return formatVnCurrency(num.doubleValue());
        }
        if (val instanceof com.attendance.enums.AttendanceStatus st) {
            String formatted = dataProvider.formatAttendanceStatus(st);
            return formatted != null ? formatted : st.name();
        }
        return val.toString();
    }

    private static String formatVnCurrency(double amount) {
        java.text.DecimalFormatSymbols symbols = new java.text.DecimalFormatSymbols(Locale.getDefault());
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        java.text.DecimalFormat fmt = new java.text.DecimalFormat("#,##0", symbols);
        return fmt.format(amount) + " VNĐ";
    }

    private boolean isAuthorizedForAttribute(Long targetUserId, AttributeKey attr, User currentUser) {
        if (targetUserId == null || attr == null) return false;
        boolean evalAuth = (evaluator != null && evaluator.isAuthorizedToAccess(targetUserId, attr, currentUser));
        if (evalAuth) {
            return true;
        }
        if (currentUser != null && targetUserId.equals(currentUser.getId())) {
            return true;
        }
        if (attr.visibility() == VisibilityTier.PUBLIC) {
            return true;
        }
        if (dataScopeService != null && attr.permissionCodes() != null) {
            for (String p : attr.permissionCodes()) {
                if (dataScopeService.canAccessUser(targetUserId, p)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void appendPublicDirectoryBlock(StringBuilder sb, User target, String fullName, String email, String deptName) {
        sb.append("Thông tin danh bạ công vụ công khai:\n");
        sb.append(String.format("- **Họ và tên:** %s\n", fullName));
        sb.append(String.format("- **Email công vụ:** %s\n", email));
        sb.append(String.format("- **Chức danh:** %s\n", target.getJobTitle() != null ? target.getJobTitle() : "Chưa cập nhật"));
        sb.append(String.format("- **Phòng ban:** %s\n", deptName));
        Object branch = dataProvider.getAttributeValue(target.getId(), AttributeKey.BRANCH_NAME, null);
        sb.append(String.format("- **Chi nhánh:** %s\n", branch != null ? branch : "Chưa cập nhật"));
        appendPublicManagers(sb, target);
        sb.append("\n");
    }

    private void appendPublicManagers(StringBuilder sb, User user) {
        if (user == null) return;
        User lineManager = user.getDepartmentEntity() != null ? user.getDepartmentEntity().getManager() : null;
        Branch branch = user.getBranch() != null ? user.getBranch()
                : user.getDepartmentEntity() != null ? user.getDepartmentEntity().getBranch() : null;
        User branchManager = branch != null ? branch.getManager() : null;
        if (lineManager != null && !Objects.equals(lineManager.getId(), user.getId())
                && lineManager.getFullName() != null) {
            sb.append("\n- **Quản lý trực tiếp:** ").append(lineManager.getFullName());
            if (lineManager.getEmail() != null && !lineManager.getEmail().isBlank()) {
                sb.append(" (").append(lineManager.getEmail()).append(")");
            }
        }
        if (branchManager != null && !Objects.equals(branchManager.getId(), user.getId())
                && branchManager.getFullName() != null) {
            sb.append("\n- **Người phụ trách chi nhánh:** ").append(branchManager.getFullName());
            if (branchManager.getEmail() != null && !branchManager.getEmail().isBlank()) {
                sb.append(" (").append(branchManager.getEmail()).append(")");
            }
        }
    }

    private String renderColdStartClarification(User currentUser) {
        StringBuilder sb = new StringBuilder();
        sb.append("Hiện chưa có ngữ cảnh đối tượng hoặc phòng ban từ câu hỏi trước đó. ");
        if (currentUser != null && currentUser.getDepartmentEntity() != null
                && currentUser.getDepartmentEntity().getDepartmentName() != null) {
            String deptName = currentUser.getDepartmentEntity().getDepartmentName();
            sb.append(String.format("Bạn muốn kiểm tra thông tin cho nhóm nhân sự nào (ví dụ: các đồng nghiệp trong **%s** hay một phòng ban/chi nhánh cụ thể)?", deptName));
        } else {
            sb.append("Bạn muốn kiểm tra thông tin cho nhóm nhân sự nào (ví dụ: phòng ban, chi nhánh của bạn hay một bộ phận cụ thể)?");
        }
        return sb.toString();
    }

    private String getNamesString(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        for (Long uid : userIds) {
            User u = userRepository.findById(uid).orElse(null);
            if (u != null && u.getFullName() != null && !u.getFullName().isBlank()) {
                names.add(u.getFullName());
            }
        }
        return String.join(", ", names);
    }

    private void appendPublicUserLine(StringBuilder sb, Long userId) {
        User u = userRepository.findById(userId).orElse(null);
        if (u != null) {
            String name = u.getFullName() != null ? u.getFullName() : "Cán bộ nhân viên";
            String email = u.getEmail() != null ? u.getEmail() : "";
            String dept = (u.getDepartmentEntity() != null && u.getDepartmentEntity().getDepartmentName() != null)
                    ? u.getDepartmentEntity().getDepartmentName()
                    : (u.getDepartment() != null ? u.getDepartment() : "");

            // RULE 9: TUYỆT ĐỐI KHÔNG HIỂN THỊ MÃ NV HOẶC ID CẠNH TÊN
            sb.append(String.format("\n- **%s** (%s - %s)", name, email, dept));
        }
    }

    private boolean isUserOnApprovedLeave(Object leaveObj, LocalDate queryDate) {
        if (!(leaveObj instanceof List<?> list) || list.isEmpty() || queryDate == null) {
            return false;
        }
        for (Object item : list) {
            if (item instanceof com.attendance.module.leave.model.LeaveRequest req) {
                if (req.getStatus() == com.attendance.enums.ApprovalStatus.APPROVED
                        && req.getStartDate() != null && req.getEndDate() != null) {
                    LocalDate start = req.getStartDate().toLocalDate();
                    LocalDate end = req.getEndDate().toLocalDate();
                    if (!queryDate.isBefore(start) && !queryDate.isAfter(end)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private int countPendingLeaveDays(Object leaveObj, int year) {
        if (!(leaveObj instanceof List<?> list) || list.isEmpty()) return 0;
        int total = 0;
        for (Object item : list) {
            if (item instanceof com.attendance.module.leave.model.LeaveRequest req) {
                if (req.getStatus() == com.attendance.enums.ApprovalStatus.PENDING
                        && req.getStartDate() != null && req.getEndDate() != null) {
                    LocalDate start = req.getStartDate().toLocalDate();
                    LocalDate end = req.getEndDate().toLocalDate();
                    if (start.getYear() == year || end.getYear() == year) {
                        long days = java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1;
                        total += (int) Math.max(1, days);
                    }
                }
            }
        }
        return total;
    }

    @Override
    public CoreFactEnvelope toFactEnvelope(ExecutionResult result, User currentUser) {
        if (result == null) {
            return CoreFactEnvelope.ofOutcome(FactOutcome.NO_DATA, "NO_RESULT", Collections.emptyMap(), null);
        }
        String summaryKey = result.plan() != null && result.plan().rawQuery() != null
                ? result.plan().rawQuery() : "QUERY_EXECUTION";

        if (result.status() == ResolutionStatus.DATA_CONFLICT) {
            return CoreFactEnvelope.ofOutcome(
                    FactOutcome.DATA_CONFLICT,
                    summaryKey,
                    Map.of("conflictReason", result.renderedAnswer() != null ? result.renderedAnswer() : "Xung đột dữ liệu tổ chức"),
                    result.renderedAnswer()
            );
        }

        if (result.status() == ResolutionStatus.CLARIFICATION) {
            if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
                var pendingOpt = conversationEntityMemory.getPendingDisambiguation(currentUser.getId());
                if (pendingOpt.isPresent() && !pendingOpt.get().allCandidates().isEmpty()) {
                    var pending = pendingOpt.get();
                    List<Map<String, String>> publicList = pending.allCandidates().stream()
                            .limit(30)
                            .map(ref -> extractPublicMetadata(pending.seedType(), ref))
                            .toList();
                    return CoreFactEnvelope.ambiguous(
                            summaryKey,
                            publicList,
                            pending.allCandidates().size(),
                            result.renderedAnswer()
                    );
                }
            }
            return CoreFactEnvelope.ofOutcome(
                    FactOutcome.MISSING_CONTEXT,
                    summaryKey,
                    Map.of("clarificationPrompt", result.renderedAnswer() != null ? result.renderedAnswer() : ""),
                    result.renderedAnswer()
            );
        }

        boolean hasUnauthorized = result.unauthorizedUserIds() != null && !result.unauthorizedUserIds().isEmpty();
        boolean hasMatching = result.matchingUserIds() != null && !result.matchingUserIds().isEmpty();
        if (hasUnauthorized && !hasMatching) {
            return CoreFactEnvelope.ofOutcome(
                    FactOutcome.ACCESS_DENIED,
                    summaryKey,
                    Map.of("unauthorizedCount", result.unauthorizedUserIds().size(),
                            "notice", result.renderedAnswer() != null ? result.renderedAnswer() : "Không có quyền truy cập dữ liệu riêng tư."),
                    result.renderedAnswer()
            );
        }

        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("candidateCount", result.candidateUserIds() != null ? result.candidateUserIds().size() : 0);
        facts.put("matchingCount", result.matchingUserIds() != null ? result.matchingUserIds().size() : 0);
        if (hasUnauthorized) {
            facts.put("unauthorizedCount", result.unauthorizedUserIds().size());
        }
        return CoreFactEnvelope.resolved(summaryKey, facts, result.renderedAnswer());
    }

    private Map<String, String> extractPublicMetadata(SeedType seedType, EntityRef ref) {
        Map<String, String> meta = new LinkedHashMap<>();
        if (ref == null) return meta;
        if (ref.displayName() != null) meta.put("name", ref.displayName());
        if (seedType == SeedType.NAMED_USER && userRepository != null && ref.id() != null) {
            User u = userRepository.findById(ref.id()).orElse(null);
            if (u != null) {
                if (u.getJobTitle() != null && !u.getJobTitle().isBlank()) meta.put("jobTitle", u.getJobTitle());
                if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getDepartmentName() != null) {
                    meta.put("department", u.getDepartmentEntity().getDepartmentName());
                } else if (u.getDepartment() != null && !u.getDepartment().isBlank()) {
                    meta.put("department", u.getDepartment());
                }
                Branch b = u.getBranch() != null ? u.getBranch()
                        : (u.getDepartmentEntity() != null ? u.getDepartmentEntity().getBranch() : null);
                if (b != null && b.getBranchName() != null) meta.put("branch", b.getBranchName());
                if (u.getEmail() != null && !u.getEmail().isBlank()) meta.put("email", u.getEmail());
            }
        } else if (seedType == SeedType.NAMED_DEPARTMENT && resolver != null && resolver.getDepartmentRepository() != null && ref.id() != null) {
            Department d = resolver.getDepartmentRepository().findById(ref.id()).orElse(null);
            if (d != null) {
                if (d.getDepartmentCode() != null) meta.put("code", d.getDepartmentCode());
                if (d.getBranch() != null && d.getBranch().getBranchName() != null) meta.put("branch", d.getBranch().getBranchName());
            }
        } else if (seedType == SeedType.NAMED_BRANCH && resolver != null && resolver.getBranchRepository() != null && ref.id() != null) {
            Branch b = resolver.getBranchRepository().findById(ref.id()).orElse(null);
            if (b != null && b.getBranchCode() != null) meta.put("code", b.getBranchCode());
        }
        return meta;
    }
}
