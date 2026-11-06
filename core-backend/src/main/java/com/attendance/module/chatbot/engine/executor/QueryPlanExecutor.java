package com.attendance.module.chatbot.engine.executor;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.model.*;
import com.attendance.module.chatbot.engine.resolver.SubjectPipelineResolver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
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

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record ExecutionResult(
            StructuredQueryPlan plan,
            Set<Long> candidateUserIds,
            Set<Long> matchingUserIds,
            Set<Long> unauthorizedUserIds,
            String renderedAnswer
    ) {}

    @Autowired
    public QueryPlanExecutor(
            SemanticConditionCompiler compiler,
            SubjectPipelineResolver resolver,
            ConditionTreeEvaluator evaluator,
            AttributeDataProvider dataProvider,
            UserRepository userRepository,
            @Autowired(required = false) DataScopeService dataScopeService) {
        this.compiler = compiler;
        this.resolver = resolver;
        this.evaluator = evaluator;
        this.dataProvider = dataProvider;
        this.userRepository = userRepository;
        this.dataScopeService = dataScopeService;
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
        Set<Long> candidateUserIds = resolvedTarget.resolvedUserIds();

        // 2. Evaluate condition tree with RBAC Pre-filter
        ConditionTreeEvaluator.EvaluationResult evalResult = evaluator.evaluate(plan.conditionTree(), candidateUserIds, currentUser);
        Set<Long> matchingUserIds = evalResult.matchingUserIds();
        Set<Long> unauthorizedUserIds = evalResult.unauthorizedUserIds();

        // 3. Render Answer with Two-Tier Visibility & Rule 9 compliance
        String renderedAnswer = renderAnswer(plan, candidateUserIds, matchingUserIds, unauthorizedUserIds, currentUser);

        return new ExecutionResult(plan, candidateUserIds, matchingUserIds, unauthorizedUserIds, renderedAnswer);
    }

    private String renderAnswer(
            StructuredQueryPlan plan,
            Set<Long> candidateUserIds,
            Set<Long> matchingUserIds,
            Set<Long> unauthorizedUserIds,
            User currentUser) {

        List<ProjectionClause> projections = (plan.projections() != null && !plan.projections().isEmpty())
                ? plan.projections()
                : List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null));

        ProjectionClause primaryProj = projections.get(0);
        QueryOp op = primaryProj.queryOp();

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
            return String.format("Quản lý trực tiếp (Trưởng phòng) của **%s** tại **%s** là: **%s**.",
                    fullName, deptName, mgr != null ? mgr.toString() : "Chưa cập nhật");
        }

        Object val = dataProvider.getAttributeValue(targetUserId, attr, window);
        return String.format("Thông tin **%s** của **%s**:\n**%s**",
                attr.semanticDescription(), fullName, val != null ? formatAttributeValue(attr, val) : "Chưa có thông tin");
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
