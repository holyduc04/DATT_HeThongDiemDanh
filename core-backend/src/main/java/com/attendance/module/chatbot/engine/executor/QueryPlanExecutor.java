package com.attendance.module.chatbot.engine.executor;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.model.*;
import com.attendance.module.chatbot.engine.resolver.SubjectPipelineResolver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Component
public class QueryPlanExecutor {

    private final SemanticConditionCompiler compiler;
    private final SubjectPipelineResolver resolver;
    private final ConditionTreeEvaluator evaluator;
    private final AttributeDataProvider dataProvider;
    private final UserRepository userRepository;
    private final DataScopeService dataScopeService;
    private ConversationEntityMemory conversationEntityMemory;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String EXPIRED_CONTEXT_MESSAGE =
            "Hiện chưa có ngữ cảnh đối tượng hoặc phòng ban từ câu hỏi trước đó (hoặc phiên hội thoại đã hết hạn). Vui lòng nêu rõ họ tên nhân sự hoặc tên phòng ban cần tra cứu.";

    public record ExecutionResult(
            StructuredQueryPlan plan,
            Set<Long> candidateUserIds,
            Set<Long> matchingUserIds,
            Set<Long> unauthorizedUserIds,
            String renderedAnswer
    ) {}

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
                                : new ConversationEntityMemory())
        );
    }

    @Autowired
    public QueryPlanExecutor(
            SemanticConditionCompiler compiler,
            SubjectPipelineResolver resolver,
            ConditionTreeEvaluator evaluator,
            AttributeDataProvider dataProvider,
            UserRepository userRepository,
            @Autowired(required = false) DataScopeService dataScopeService,
            @Autowired(required = false) ConversationEntityMemory conversationEntityMemory) {
        this.compiler = compiler;
        this.resolver = resolver;
        this.evaluator = evaluator;
        this.dataProvider = dataProvider;
        this.userRepository = userRepository;
        this.dataScopeService = dataScopeService;
        this.conversationEntityMemory = conversationEntityMemory != null ? conversationEntityMemory : new ConversationEntityMemory();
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

    public ExecutionResult execute(String rawQuery, User currentUser) {
        StructuredQueryPlan plan = compiler.compile(rawQuery, currentUser);
        return execute(plan, currentUser);
    }

    public ExecutionResult execute(StructuredQueryPlan plan, User currentUser) {
        if (plan == null) {
            return new ExecutionResult(null, Collections.emptySet(), Collections.emptySet(), Collections.emptySet(), "Không có kế hoạch truy vấn.");
        }

        // 1. Resolve pipeline subjects
        SubjectPipelineResolver.PipelineResolutionResult resolvedTarget = resolver.resolve(plan.subjectPipeline(), currentUser);
        Set<Long> candidateUserIds = resolvedTarget != null && resolvedTarget.resolvedUserIds() != null
                ? resolvedTarget.resolvedUserIds()
                : Collections.emptySet();
        Set<EntityRef> initialSeeds = resolvedTarget != null && resolvedTarget.initialSeedEntities() != null
                ? resolvedTarget.initialSeedEntities()
                : Collections.emptySet();

        // 1b. Kiểm tra nếu Seed là đại từ ngữ cảnh (CONTEXT_USER / CONTEXT_DEPARTMENT / CONTEXT_BRANCH) nhưng bộ nhớ rỗng hoặc đã hết hạn TTL
        if (plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null) {
            SeedType seedType = plan.subjectPipeline().seed().type();
            if ((seedType == SeedType.CONTEXT_USER || seedType == SeedType.CONTEXT_DEPARTMENT || seedType == SeedType.CONTEXT_BRANCH)
                    && initialSeeds.isEmpty() && candidateUserIds.isEmpty()) {
                return new ExecutionResult(
                        plan,
                        Collections.emptySet(),
                        Collections.emptySet(),
                        Collections.emptySet(),
                        EXPIRED_CONTEXT_MESSAGE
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
        recordTurnContext(currentUser, resolvedTarget, memoryTargetIds, projections);

        return new ExecutionResult(plan, candidateUserIds, matchingUserIds, unauthorizedUserIds, renderedAnswer);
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
        if (attr == AttributeKey.BASE_SALARY && val instanceof Number num) {
            return com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.formatCurrency(num.doubleValue());
        }
        if (attr == AttributeKey.MONTHLY_LATE_COUNT && val instanceof Number num) {
            return formatNumberClean(num.doubleValue()) + " lần";
        }
        if ((attr == AttributeKey.LEAVE_BALANCE || attr == AttributeKey.MONTHLY_WORKING_DAYS || attr == AttributeKey.STANDARD_WORKING_DAYS)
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
                        if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getBranch() != null) {
                            Branch b = u.getDepartmentEntity().getBranch();
                            inferredBranch = EntityRef.branch(b.getId(), b.getBranchName());
                        } else if (u.getBranch() != null) {
                            Branch b = u.getBranch();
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

        // A0. Nếu câu hỏi đang tra cứu thông tin / đầu mối liên hệ của một Phòng ban (Department Directory Inquiry)
        if (op == QueryOp.ASK && plan.conditionTree() == null && isDepartmentDirectoryInquiry(plan, resolvedTarget)) {
            return renderDepartmentDirectoryAnswer(plan, resolvedTarget, candidateUserIds, currentUser);
        }

        StringBuilder sb = new StringBuilder();

        // A. COUNT
        if (op == QueryOp.COUNT) {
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
            if (matchingUserIds.isEmpty() && unauthorizedUserIds.isEmpty()) {
                return "Không tìm thấy nhân sự nào phù hợp với yêu cầu.";
            }

            if (!matchingUserIds.isEmpty()) {
                sb.append(String.format("Tìm thấy **%d** nhân sự phù hợp:\n", matchingUserIds.size()));
                for (Long uid : matchingUserIds) {
                    appendPublicUserLine(sb, uid);
                    for (ProjectionClause proj : projections) {
                        AttributeKey pAttr = proj.attribute();
                        if (pAttr != null && pAttr != AttributeKey.USER_FULL_NAME) {
                            if (isAuthorizedForAttribute(uid, pAttr, currentUser)) {
                                Object val = dataProvider.getAttributeValue(uid, pAttr, proj.timeWindow());
                                if (val != null) {
                                    sb.append("   - ").append(pAttr.semanticDescription()).append(": **")
                                            .append(formatAttributeValue(pAttr, val)).append("**\n");
                                }
                            } else {
                                sb.append("   - ").append(pAttr.semanticDescription())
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
                return "Không tìm thấy nhân sự nào phù hợp với yêu cầu.";
            }
            Long targetUserId = candidateUserIds.iterator().next();
            return renderSingleUserDetail(targetUserId, projections, currentUser);
        }

        // Trường hợp nhiều ứng viên nhưng truy vấn ASK / VERIFY thông thường
        if (!matchingUserIds.isEmpty()) {
            sb.append("Thông tin tra cứu:\n");
            for (Long uid : matchingUserIds) {
                appendPublicUserLine(sb, uid);
                for (ProjectionClause proj : projections) {
                    AttributeKey pAttr = proj.attribute();
                    if (pAttr != null && pAttr != AttributeKey.USER_FULL_NAME) {
                        if (isAuthorizedForAttribute(uid, pAttr, currentUser)) {
                            Object val = dataProvider.getAttributeValue(uid, pAttr, proj.timeWindow());
                            if (val != null) {
                                sb.append("   - ").append(pAttr.semanticDescription()).append(": **")
                                        .append(formatAttributeValue(pAttr, val)).append("**\n");
                            }
                        } else {
                            sb.append("   - ").append(pAttr.semanticDescription())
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
                appendPublicDirectoryBlock(sb, fullName, email, deptName);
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
        List<String> allowedParts = new ArrayList<>();
        List<String> deniedParts = new ArrayList<>();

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
            appendPublicDirectoryBlock(sb, fullName, email, deptName);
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

        LocalDate today = (proj != null && proj.timeWindow() != null && proj.timeWindow().date() != null)
                ? proj.timeWindow().date() : LocalDate.now();
        TimeWindow window = proj != null ? proj.timeWindow() : null;

        if (attr == AttributeKey.TODAY_CHECKIN_STATUS || attr == AttributeKey.CHECKIN_TIME || attr == AttributeKey.CHECKOUT_TIME) {
            Object statusObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.TODAY_CHECKIN_STATUS, window);
            Object inObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.CHECKIN_TIME, window);
            Object outObj = dataProvider.getAttributeValue(targetUserId, AttributeKey.CHECKOUT_TIME, window);

            String statusStr = statusObj instanceof com.attendance.enums.AttendanceStatus st
                    ? dataProvider.formatAttendanceStatus(st)
                    : (statusObj != null ? statusObj.toString() : "Chưa chấm công");
            String inStr = inObj != null ? inObj.toString() : "Chưa check-in";
            String outStr = outObj != null ? outObj.toString() : "Chưa check-out";

            if (isSelf) {
                if ("Chưa chấm công".equals(statusStr) || "Chưa check-in".equals(inStr)) {
                    return String.format("Chào %s,\n\nHôm nay (%s), hệ thống ghi nhận bạn **chưa chấm công** (chưa check-in). Hãy nhớ điểm danh đúng quy định nhé!",
                            fullName, today.format(DATE_FMT));
                }
                return String.format("Chào %s,\n\nHôm nay (%s), bạn đã check-in lúc **%s** (Trạng thái: **%s**)%s.",
                        fullName, today.format(DATE_FMT), inStr, statusStr,
                        !"Chưa check-out".equals(outStr) ? " và check-out lúc **" + outStr + "**" : " (hiện tại bạn **chưa check-out**)");
            } else {
                return String.format("Thông tin điểm danh ngày %s của **%s**:\n- Trạng thái: **%s**\n- Giờ vào: **%s**\n- Giờ ra: **%s**",
                        today.format(DATE_FMT), fullName, statusStr, inStr, outStr);
            }
        }

        if (attr == AttributeKey.LEAVE_BALANCE) {
            Object balance = dataProvider.getAttributeValue(targetUserId, AttributeKey.LEAVE_BALANCE, window);
            return String.format("Dữ liệu quản lý phép năm %d của **%s**:\n- Số ngày phép năm khả dụng: **%s ngày**",
                    today.getYear(), fullName, balance != null ? balance.toString() : "0");
        }

        if (attr == AttributeKey.MONTHLY_LATE_COUNT || attr == AttributeKey.MONTHLY_WORKING_DAYS) {
            Object lateCount = dataProvider.getAttributeValue(targetUserId, AttributeKey.MONTHLY_LATE_COUNT, window);
            Object workDays = dataProvider.getAttributeValue(targetUserId, AttributeKey.MONTHLY_WORKING_DAYS, window);
            return String.format("Thống kê chấm công tháng %d/%d của **%s**:\n- Số ngày đã đi làm: **%s ngày**\n- Số lần đi muộn: **%s lần**",
                    today.getMonthValue(), today.getYear(), fullName, workDays, lateCount);
        }

        if (attr == AttributeKey.LINE_MANAGER) {
            Object mgr = dataProvider.getAttributeValue(targetUserId, AttributeKey.LINE_MANAGER, window);
            User u = userRepository.findById(targetUserId).orElse(null);
            User mgrEntity = (u != null && u.getDepartmentEntity() != null) ? u.getDepartmentEntity().getManager() : null;
            String mgrName = (mgrEntity != null && mgrEntity.getFullName() != null)
                    ? mgrEntity.getFullName()
                    : (mgr != null ? mgr.toString() : "Chưa cập nhật");
            String mgrEmail = (mgrEntity != null && mgrEntity.getEmail() != null && !mgrEntity.getEmail().isBlank())
                    ? mgrEntity.getEmail()
                    : "";
            if (!mgrEmail.isEmpty()) {
                return String.format("Quản lý trực tiếp (Trưởng phòng) của **%s** tại **%s** là:\n- **Họ và tên:** %s\n- **Email liên hệ:** %s",
                        fullName, deptName, mgrName, mgrEmail);
            }
            return String.format("Quản lý trực tiếp (Trưởng phòng) của **%s** tại **%s** là: **%s**.",
                    fullName, deptName, mgrName);
        }

        if (attr == AttributeKey.USER_FULL_NAME || attr == AttributeKey.USER_EMAIL || attr == AttributeKey.DEPARTMENT_NAME) {
            User u = userRepository.findById(targetUserId).orElse(null);
            String email = (u != null && u.getEmail() != null && !u.getEmail().isBlank()) ? u.getEmail() : "Chưa cập nhật";
            return String.format("Thông tin danh bạ công vụ của **%s**:\n- **Họ và tên:** %s\n- **Email liên hệ:** %s\n- **Phòng ban:** %s",
                    fullName, fullName, email, deptName);
        }

        Object val = dataProvider.getAttributeValue(targetUserId, attr, window);
        return String.format("Thông tin **%s** của **%s**:\n**%s**",
                attr.semanticDescription(), fullName, val != null ? formatAttributeValue(attr, val) : "Chưa có thông tin");
    }

    private boolean isDepartmentDirectoryInquiry(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget) {
        if (plan == null || plan.subjectPipeline() == null) {
            return false;
        }
        List<RelationOp> steps = plan.subjectPipeline().steps() != null ? plan.subjectPipeline().steps() : Collections.emptyList();
        if (steps.contains(RelationOp.MANAGER_OF) || steps.contains(RelationOp.SUBORDINATES_OF) || steps.contains(RelationOp.COLLEAGUES_OF)) {
            return false;
        }
        boolean hasDeptEntity = false;
        if (resolvedTarget != null) {
            if (resolvedTarget.finalEntities() != null) {
                hasDeptEntity = resolvedTarget.finalEntities().stream().anyMatch(e -> e.type() == EntityType.DEPARTMENT);
            }
            if (!hasDeptEntity && resolvedTarget.initialSeedEntities() != null && steps.isEmpty()) {
                hasDeptEntity = resolvedTarget.initialSeedEntities().stream().anyMatch(e -> e.type() == EntityType.DEPARTMENT);
            }
        }
        if (!hasDeptEntity) {
            SeedType st = plan.subjectPipeline().seed() != null ? plan.subjectPipeline().seed().type() : null;
            hasDeptEntity = (st == SeedType.NAMED_DEPARTMENT || st == SeedType.CONTEXT_DEPARTMENT) && steps.isEmpty();
        }
        return hasDeptEntity;
    }

    private String renderDepartmentDirectoryAnswer(
            StructuredQueryPlan plan,
            SubjectPipelineResolver.PipelineResolutionResult resolvedTarget,
            Set<Long> candidateUserIds,
            User currentUser) {
        Department dept = null;
        Long deptId = null;
        String deptName = null;

        if (resolvedTarget != null) {
            Set<EntityRef> entities = (resolvedTarget.finalEntities() != null && !resolvedTarget.finalEntities().isEmpty())
                    ? resolvedTarget.finalEntities()
                    : resolvedTarget.initialSeedEntities();
            if (entities != null) {
                for (EntityRef ref : entities) {
                    if (ref.type() == EntityType.DEPARTMENT) {
                        deptId = ref.id();
                        deptName = ref.displayName();
                        break;
                    }
                }
            }
        }

        if (deptId != null && resolver != null && resolver.getDepartmentRepository() != null) {
            dept = resolver.getDepartmentRepository().findById(deptId).orElse(null);
        }
        if (dept == null && candidateUserIds != null && userRepository != null) {
            for (Long uid : candidateUserIds) {
                User u = userRepository.findById(uid).orElse(null);
                if (u != null && u.getDepartmentEntity() != null) {
                    dept = u.getDepartmentEntity();
                    break;
                }
            }
        }

        if (dept != null && dept.getDepartmentName() != null) {
            deptName = dept.getDepartmentName();
        } else if (deptName == null && plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null) {
            deptName = plan.subjectPipeline().seed().nameFilter();
        }
        if (deptName == null || deptName.isBlank()) {
            deptName = "Phòng ban";
        }

        String greetingName = (currentUser != null && currentUser.getFullName() != null && !currentUser.getFullName().isBlank())
                ? currentUser.getFullName()
                : "bạn";

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Chào %s,\n\nThông tin danh bạ công vụ của **%s**:\n", greetingName, deptName));
        sb.append(String.format("- **Tên bộ phận:** %s\n", deptName));

        if (dept != null && dept.getDescription() != null && !dept.getDescription().isBlank()) {
            sb.append(String.format("- **Chức năng phụ trách:** %s\n", dept.getDescription().trim()));
        }

        User mgr = (dept != null) ? dept.getManager() : null;
        if (mgr != null && mgr.getFullName() != null) {
            String mgrEmail = (mgr.getEmail() != null && !mgr.getEmail().isBlank()) ? mgr.getEmail() : "Chưa cập nhật";
            sb.append(String.format("- **Trưởng bộ phận (Người phụ trách):** **%s** (Email: %s)\n", mgr.getFullName(), mgrEmail));
        } else {
            sb.append("- **Trưởng bộ phận (Người phụ trách):** Chưa cập nhật\n");
        }

        if (candidateUserIds != null && !candidateUserIds.isEmpty() && userRepository != null) {
            sb.append("\n**Nhân sự liên hệ trực thuộc bộ phận:**");
            for (Long uid : candidateUserIds) {
                User u = userRepository.findById(uid).orElse(null);
                if (u != null) {
                    String name = u.getFullName() != null ? u.getFullName() : "Cán bộ nhân viên";
                    String email = (u.getEmail() != null && !u.getEmail().isBlank()) ? u.getEmail() : "Chưa cập nhật";
                    sb.append(String.format("\n- **%s** (Email: %s)", name, email));
                }
            }
        }

        sb.append("\n\nBạn có thể gửi email hoặc liên hệ trực tiếp với Trưởng bộ phận / nhân sự phụ trách để được hỗ trợ nhé!");
        return sb.toString();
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

    private String formatAttributeValue(AttributeKey attr, Object val) {
        if (val == null) return "Chưa có thông tin";
        if (attr == AttributeKey.BASE_SALARY && val instanceof Number num) {
            return com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.formatCurrency(num.doubleValue());
        }
        if (val instanceof com.attendance.enums.AttendanceStatus st) {
            String formatted = dataProvider.formatAttendanceStatus(st);
            return formatted != null ? formatted : st.name();
        }
        return val.toString();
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

    private void appendPublicDirectoryBlock(StringBuilder sb, String fullName, String email, String deptName) {
        sb.append("Thông tin danh bạ công vụ công khai:\n");
        sb.append(String.format("- **Họ và tên:** %s\n", fullName));
        sb.append(String.format("- **Email công vụ:** %s\n", email));
        sb.append(String.format("- **Phòng ban:** %s\n\n", deptName));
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
}
