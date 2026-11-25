package com.attendance.module.chatbot.engine.subject;

import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.logic.QueryOp;
import com.attendance.module.chatbot.engine.relation.RelationOp;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Chính sách Phạm vi Domain Thống Nhất ({@code DomainScopePolicy}) dùng chung cho cả Online ({@code StructuredQueryTool})
 * và Offline ({@code SemanticConditionCompiler}):
 * <ul>
 *   <li><b>Nhóm A — Domain Danh mục / Tổ chức</b> ({@code USER, DEPARTMENT, BRANCH, SHIFT, POLICY, JOB_TITLE, TENANT}):
 *       khi không có bộ lọc cụ thể và không có ngôi thứ nhất, mặc định phạm vi là {@link SeedOrigin#ALL} ({@link QueryOp#LIST}),
 *       tuyệt đối không tự rơi về {@link SeedOrigin#SELF}.</li>
 *   <li><b>Nhóm B — Domain Nghiệp vụ Cá nhân</b> ({@code ATTENDANCE, LEAVE, PAYROLL, ADJUSTMENT}):
 *       mặc định {@link SeedOrigin#SELF} khi hỏi cá nhân; tự chuyển {@link SeedOrigin#AUTHORIZED_SCOPE} ({@link QueryOp#LIST})
 *       khi có tín hiệu tập thể hoặc phép toán liệt kê/đếm.</li>
 *   <li><b>Chốt lọc danh từ chung ({@link #sanitizeExplicitTargetName(String)}):</b>
 *       không bao giờ coi danh từ loại thực thể / lượng từ chung ({@code "nhân viên"}, {@code "toàn bộ nhân viên"},
 *       {@code "phòng ban"}, {@code "chi nhánh"}, {@code "công ty"}...) là tên riêng {@link SeedOrigin#EXPLICIT_NAME}.</li>
 * </ul>
 */
public final class DomainScopePolicy {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private static final Pattern COLLECTIVE_SCOPE_CUE = Pattern.compile(
            "(?iu)(?:toàn\\s*bộ|toan\\s*bo|tất\\s*cả|tat\\s*ca|danh\\s*sách|danh\\s*sach|liệt\\s*kê|liet\\s*ke"
                    + "|trong\\s+công\\s*ty|trong\\s+cong\\s*ty|toàn\\s+công\\s*ty|toan\\s+cong\\s*ty|toàn\\s*thể|toan\\s*the"
                    + "|mọi\\s+(?:nhân\\s*viên|người)|moi\\s+(?:nhan\\s*vien|nguoi)"
                    + "|các\\s+(?:nhân\\s*viên|phòng\\s*ban|chi\\s*nhánh|ca\\s*làm)|cac\\s+(?:nhan\\s*vien|phong\\s*ban|chi\\s*nhanh|ca\\s*lam)"
                    + "|những\\s+ai|nhung\\s+ai|bao\\s+nhiêu|bao\\s+nhieu|có\\s+mấy|co\\s+may"
                    + "|(?:^|\\s)ai\\s+(?:đi\\s*muộn|vắng|nghỉ|làm|chưa\\s+chấm|chưa\\s+điểm|thuộc))"
    );

    private static final Pattern FIRST_PERSON_SUBJECT_CUE = Pattern.compile(
            "(?iu)(?:của\\s+(?:tôi|mình|em)|cua\\s+(?:toi|minh|em)|bản\\s+thân\\s+(?:tôi|mình)"
                    + "|(?:^|\\s)(?:tôi|mình|em)\\s+(?:đã|còn|có\\s+ca|có\\s+lịch|có\\s+đơn|bị|thuộc\\s+phòng|thuộc\\s+chi\\s+nhánh|ở\\s+phòng|ở\\s+chi\\s+nhánh|đi\\s+muộn|nghỉ))"
    );

    private static final Pattern CONTEXT_PRONOUN_CUE = Pattern.compile(
            "(?iu)(?:anh\\s+(?:ấy|này|đó)|chị\\s+(?:ấy|này|đó)|người\\s+(?:này|đó|ấy)"
                    + "|nhân\\s+viên\\s+(?:này|đó|ấy)|bạn\\s+(?:này|đó|ấy)"
                    + "|phòng\\s+(?:ban\\s+)?(?:này|đó|ấy)|bộ\\s+phận\\s+(?:này|đó|ấy)"
                    + "|chi\\s+nhánh\\s+(?:này|đó|ấy)|cơ\\s+sở\\s+(?:này|đó|ấy))"
    );

    private static final Pattern MEMBER_OR_CONTACT_CUE = Pattern.compile(
            "(?iu)(?:liên\\s*hệ|lien\\s*he|(?:^|\\s)ai(?=\\s|[?!.,;:]|$)|nhân\\s*sự|nhan\\s*su|nhân\\s*viên|nhan\\s*vien|thành\\s*viên|thanh\\s*vien|danh\\s*sách|danh\\s*sach)"
    );

    private static final Pattern UNIT_HEAD_ROLE_CUE = Pattern.compile(
            "(?iu)(?:lãnh\\s*đạo|lanh\\s*dao|người\\s*đứng\\s*đầu|nguoi\\s*dung\\s*dau|người\\s*phụ\\s*trách|nguoi\\s*phu\\s*trach|phụ\\s*trách|phu\\s*trach"
                    + "|giám\\s*đốc\\s*chi\\s*nhánh|giam\\s*doc\\s*chi\\s*nhanh|trưởng\\s*chi\\s*nhánh|truong\\s*chi\\s*nhanh"
                    + "|trưởng\\s*phòng|truong\\s*phong|quản\\s*lý\\s*(?:phòng|chi\\s*nhánh)|quan\\s*ly\\s*(?:phong|chi\\s*nhanh))"
    );

    private static final Pattern LEADING_ENTITY_PREFIX = Pattern.compile(
            "(?iu)^(?:toàn\\s*bộ|toan\\s*bo|tất\\s*cả|tat\\s*ca|danh\\s*sách|danh\\s*sach|các|cac|mọi|moi|những|nhung"
                    + "|phòng\\s*ban|phong\\s*ban|phòng|phong|bộ\\s*phận|bo\\s*phan"
                    + "|chi\\s*nhánh|chi\\s*nhanh|cơ\\s*sở|co\\s*so"
                    + "|nhân\\s*viên|nhan\\s*vien|nhân\\s*sự|nhan\\s*su|thành\\s*viên|thanh\\s*vien|công\\s*ty|cong\\s*ty)\\s+"
    );

    private static final Pattern TRAILING_SCOPE_SUFFIX = Pattern.compile(
            "(?iu)\\s+(?:trong\\s+công\\s*ty|trong\\s+cong\\s*ty|của\\s+công\\s*ty|cua\\s+cong\\s*ty|toàn\\s+công\\s*ty|toan\\s+cong\\s*ty|hiện\\s+tại|hien\\s+tai)$"
    );

    private static final Set<String> GENERIC_DOMAIN_NOUNS = Set.of(
            "nhan vien", "nhan su", "thanh vien", "nguoi", "moi nguoi", "toan bo nhan vien",
            "tat ca nhan vien", "danh sach nhan vien", "nhan vien cong ty", "nhan vien trong cong ty",
            "phong", "phong ban", "bo phan", "cac phong ban", "toan bo phong ban", "tat ca phong ban",
            "chi nhanh", "co so", "cac chi nhanh", "toan bo chi nhanh", "tat ca chi nhanh",
            "cong ty", "doanh nghiep", "to chuc", "he thong", "ca lam", "ca lam viec",
            "luong", "phep", "don tu", "quy che", "quy dinh", "self", "all", "null", "none", "company"
    );

    private DomainScopePolicy() {
    }

    public static boolean isCatalogDomain(EntityType entityType) {
        if (entityType == null) {
            return true;
        }
        return switch (entityType) {
            case USER, DEPARTMENT, BRANCH, SHIFT, POLICY, JOB_TITLE, TENANT -> true;
            default -> false;
        };
    }

    public static boolean isPersonalLedgerDomain(EntityType entityType) {
        if (entityType == null) {
            return false;
        }
        return switch (entityType) {
            case ATTENDANCE, LEAVE, PAYROLL, ADJUSTMENT -> true;
            default -> false;
        };
    }

    public static boolean hasCollectiveCue(String text) {
        return text != null && !text.isBlank() && COLLECTIVE_SCOPE_CUE.matcher(text).find();
    }

    public static boolean hasFirstPersonCue(String text) {
        return text != null && !text.isBlank() && FIRST_PERSON_SUBJECT_CUE.matcher(text).find();
    }

    public static boolean hasContextPronounCue(String text) {
        return text != null && !text.isBlank() && CONTEXT_PRONOUN_CUE.matcher(text).find();
    }

    public static boolean hasMemberOrContactCue(String text) {
        return text != null && !text.isBlank() && MEMBER_OR_CONTACT_CUE.matcher(text).find();
    }

    /**
     * Kiểm tra chuỗi chức danh hoặc câu hỏi có mang nghĩa vai trò lãnh đạo / người đứng đầu đơn vị
     * ({@code "lãnh đạo"}, {@code "người phụ trách"}, {@code "giám đốc chi nhánh"}, {@code "trưởng phòng"}...) hay không.
     */
    public static boolean isUnitHeadRoleCue(String text) {
        return text != null && !text.isBlank() && UNIT_HEAD_ROLE_CUE.matcher(text).find();
    }

    /**
     * Chuẩn hóa giá trị lọc {@code jobTitle} trên thực thể {@code USER}.
     */
    public static String sanitizeJobTitleFilter(String rawJobTitle) {
        if (rawJobTitle == null || rawJobTitle.isBlank()) {
            return null;
        }
        String trimmed = rawJobTitle.trim().replaceAll("[?!.,;:]+$", "").trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed) || "all".equalsIgnoreCase(trimmed)) {
            return null;
        }
        return trimmed;
    }

    /**
     * Chốt Grounding chống LLM tự đoán nhầm {@code filter.userName} từ lịch sử chat:
     * trả {@code true} khi ít nhất một phần có nghĩa của tên người thực sự xuất hiện trong câu hỏi
     * (so khớp không dấu để chịu được gõ thiếu dấu tiếng Việt).
     */
    public static boolean isUserNameGroundedInQuestion(String userName, String combinedQuestion) {
        if (userName == null || userName.isBlank()) {
            return false;
        }
        if (combinedQuestion == null || combinedQuestion.isBlank()) {
            return true;
        }
        String foldedName = foldVietnamese(userName);
        String foldedQuestion = foldVietnamese(combinedQuestion);
        if (foldedName.isEmpty()) {
            return false;
        }
        if (foldedQuestion.contains(foldedName)) {
            return true;
        }
        String[] parts = foldedName.split("\\s+");
        if (parts.length >= 2) {
            String lastTwo = parts[parts.length - 2] + " " + parts[parts.length - 1];
            if (foldedQuestion.contains(lastTwo)) {
                return true;
            }
        }
        String givenName = parts[parts.length - 1];
        return givenName.length() >= 2
                && Pattern.compile("(?iu)(?:^|\\s)" + Pattern.quote(givenName) + "(?:\\s|[?!.,;:]|$)")
                .matcher(foldedQuestion)
                .find();
    }

    /**
     * Chốt lọc danh từ chung cho mọi {@code nameFilter} (cả Online lẫn Offline):
     * trả {@code null} nếu chuỗi chỉ là danh từ loại thực thể / lượng từ chung ({@code "nhân viên"},
     * {@code "toàn bộ nhân viên"}, {@code "phòng ban"}, {@code "chi nhánh"}...).
     * Nếu là tên riêng có tiền tố hợp lệ (vd {@code "Phòng Tài chính Kế toán"}), giữ nguyên tên có nghĩa.
     */
    public static String sanitizeExplicitTargetName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return null;
        }
        String trimmed = rawName.trim().replaceAll("[?!.,;:]+$", "").trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String normFull = foldVietnamese(trimmed);
        if (GENERIC_DOMAIN_NOUNS.contains(normFull)) {
            return null;
        }

        // Gọt lặp các tiền tố lượng từ / loại thực thể và hậu tố "trong công ty" để kiểm tra xem còn tên riêng không
        String stripped = trimmed;
        for (int i = 0; i < 3; i++) {
            String next = LEADING_ENTITY_PREFIX.matcher(stripped).replaceFirst("").trim();
            next = TRAILING_SCOPE_SUFFIX.matcher(next).replaceFirst("").trim();
            if (next.equals(stripped)) {
                break;
            }
            stripped = next;
        }
        String normStripped = foldVietnamese(stripped);
        if (normStripped.isEmpty() || GENERIC_DOMAIN_NOUNS.contains(normStripped)) {
            return null;
        }
        return trimmed;
    }

    /**
     * Kiểm tra một danh sách projection có yêu cầu dữ liệu gắn với nhân sự ({@code USER} hoặc Nhóm B) hay không.
     */
    public static boolean hasStaffOrPersonalProjection(List<ProjectionClause> projections) {
        if (projections == null || projections.isEmpty()) {
            return false;
        }
        return projections.stream().anyMatch(p -> {
            if (p == null || p.attribute() == null) {
                return false;
            }
            EntityType root = p.attribute().getRootEntity();
            return root == EntityType.USER || isPersonalLedgerDomain(root) || root == EntityType.SHIFT;
        });
    }

    public static boolean isOnlyLeaderProjection(List<ProjectionClause> projections) {
        return projections != null && !projections.isEmpty() && projections.stream().allMatch(p ->
                p != null && (p.attribute() == AttributeKey.DEPARTMENT_MANAGER
                        || p.attribute() == AttributeKey.BRANCH_MANAGER));
    }

    /**
     * Quyết định {@link SeedOrigin} mặc định theo đúng bản chất Domain khi không có bộ lọc tường minh
     * ({@code self=false}, không có {@code userName/departmentName/branchName}).
     */
    public static SeedOrigin resolveDefaultOriginForDomain(
            EntityType entityType,
            QueryOp queryOp,
            String combinedQuestion) {
        if (hasContextPronounCue(combinedQuestion)) {
            return SeedOrigin.CONVERSATION_CONTEXT;
        }
        if (hasFirstPersonCue(combinedQuestion)) {
            return SeedOrigin.SELF;
        }
        boolean collective = hasCollectiveCue(combinedQuestion)
                || queryOp == QueryOp.LIST
                || queryOp == QueryOp.COUNT;
        if (collective) {
            return isCatalogDomain(entityType) ? SeedOrigin.ALL : SeedOrigin.AUTHORIZED_SCOPE;
        }
        if (isCatalogDomain(entityType)) {
            return SeedOrigin.ALL;
        }
        return SeedOrigin.SELF;
    }

    /**
     * Cầu nối quan hệ chéo Domain:
     * - Container ({@code DEPARTMENT/BRANCH}) hỏi trường của {@code USER}/Nhóm B -> {@link RelationOp#MEMBERS}.
     * - {@code SELF} hỏi phòng/chi nhánh của chính mình -> {@link RelationOp#DEPARTMENT} / {@link RelationOp#BRANCH}.
     */
    public static List<RelationOp> resolveCrossDomainSteps(
            SeedSpec seed,
            EntityType requestedEntity,
            List<ProjectionClause> projections,
            String combinedQuestion) {
        if (seed == null) {
            return List.of();
        }
        if (seed.origin() == SeedOrigin.SELF
                && (requestedEntity == EntityType.DEPARTMENT || requestedEntity == EntityType.BRANCH)) {
            return List.of(requestedEntity == EntityType.DEPARTMENT ? RelationOp.DEPARTMENT : RelationOp.BRANCH);
        }
        if ((seed.targetType() == EntityType.DEPARTMENT || seed.targetType() == EntityType.BRANCH)
                && (seed.origin() == SeedOrigin.EXPLICIT_NAME || seed.origin() == SeedOrigin.CONVERSATION_CONTEXT)) {
            boolean needsMembers = (requestedEntity != seed.targetType())
                    || hasStaffOrPersonalProjection(projections)
                    || (hasMemberOrContactCue(combinedQuestion) && !isOnlyLeaderProjection(projections));
            if (needsMembers && !isOnlyLeaderProjection(projections)) {
                return List.of(RelationOp.MEMBERS);
            }
        }
        return List.of();
    }

    public static String foldVietnamese(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String normalized = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        normalized = COMBINING_MARKS.matcher(normalized).replaceAll("")
                .replace('đ', 'd')
                .replaceAll("\\s+", " ")
                .trim();
        return normalized;
    }
}
