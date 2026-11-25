package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.QueryOp;
import com.attendance.module.chatbot.engine.subject.EntityType;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kết xuất câu trả lời 1-pass từ {@link ResponseTemplateSpec} kết hợp dữ kiện thật sau RBAC của {@link QueryPlanExecutor}.
 *
 * Quy tắc an toàn tuyệt đối:
 * - B2 (UNAUTHORIZED toàn phần), B3 (CLARIFICATION), B4 (DATA_CONFLICT): bỏ qua template -> trả Optional.empty() để sys dùng câu chuẩn.
 * - B1 (EMPTY_RESULT): dùng {@code noDataTemplate.emptyText} + {@code suggestion}, điền {@code {{TARGET_NAME}}}, {@code {{TIME_WINDOW}}}.
 * - A (HAS_DATA - Full / Partial / Partial-RBAC): điền giá trị thật vào từng mảnh {@code clauses[aspect]},
 *   tự nối thêm dữ kiện thật nếu Model quên khai báo clause (Zero-Fact-Loss), bỏ qua field bị chặn RBAC và gắn thông báo phân quyền.
 * - Van an toàn cuối: nếu còn bất kỳ placeholder {@code {{...}}} chưa thay được -> trả Optional.empty() để fallback về renderer chuẩn của sys.
 */
@Component
public class StructuredTemplateRenderer {

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{\\s*([^}]+?)\\s*}}");
    private static final Pattern MARKDOWN_BULLET_KV = Pattern.compile("^\\s*[-*•]\\s*(?:\\*\\*)?([^:*\\n]+?)(?::\\s*\\*\\*|\\*\\*\\s*:|:)\\s*(.+?)\\s*$");
    private static final Pattern BOLD_NAME_HEADER = Pattern.compile("\\*\\*([^*\\n]{2,80})\\*\\*");

    public enum RenderOutcome {
        HAS_DATA,
        EMPTY_RESULT,
        BYPASSED_SAFETY
    }

    /**
     * Phân loại 5 trạng thái chuẩn cho từng Block độc lập trong câu hỏi đơn hoặc câu ghép nhiều nội dung.
     * Thứ tự ưu tiên bắt buộc: CLARIFICATION/DATA_CONFLICT -> RBAC Gate (UNAUTHORIZED_FULL / PARTIAL_RBAC) -> EMPTY_RESULT -> HAS_DATA.
     */
    public enum BlockOutcome {
        HAS_DATA,
        PARTIAL_RBAC,
        EMPTY_RESULT,
        UNAUTHORIZED_FULL,
        CLARIFICATION,
        DATA_CONFLICT;

        public boolean isSafetyBypass() {
            return this == UNAUTHORIZED_FULL || this == CLARIFICATION || this == DATA_CONFLICT;
        }

        public RenderOutcome toRenderOutcome() {
            return switch (this) {
                case HAS_DATA, PARTIAL_RBAC -> RenderOutcome.HAS_DATA;
                case EMPTY_RESULT -> RenderOutcome.EMPTY_RESULT;
                case UNAUTHORIZED_FULL, CLARIFICATION, DATA_CONFLICT -> RenderOutcome.BYPASSED_SAFETY;
            };
        }
    }

    public record RenderResult(String text, RenderOutcome outcome, Map<String, String> extractedFacts) {}

    /**
     * Kết quả render của 1 Block độc lập (1 nội dung/chủ thể trong câu ghép), tách riêng {@code bodyText} và {@code outroText}
     * để bộ ghép nối Multi-Block cắt bỏ {@code outro} trung gian và giữ đúng thứ tự gốc {@code orderIndex}.
     */
    public record RenderedBlock(
            String callId,
            int orderIndex,
            String entityType,
            BlockOutcome outcome,
            String bodyText,
            String outroText,
            ResponseTemplateSpec templateSpec
    ) {}

    private static final Map<String, String> LABEL_TO_CANONICAL_KEY = Map.ofEntries(
            Map.entry("họ và tên", "USER.fullName"),
            Map.entry("họ tên", "USER.fullName"),
            Map.entry("email công vụ", "USER.email"),
            Map.entry("email", "USER.email"),
            Map.entry("chức danh", "USER.jobTitle"),
            Map.entry("chức vụ", "USER.jobTitle"),
            Map.entry("phòng ban", "DEPARTMENT.name"),
            Map.entry("mã phòng ban", "DEPARTMENT.code"),
            Map.entry("chức năng nhiệm vụ", "DEPARTMENT.description"),
            Map.entry("trưởng phòng", "DEPARTMENT.manager"),
            Map.entry("chi nhánh", "BRANCH.name"),
            Map.entry("địa chỉ", "BRANCH.address"),
            Map.entry("người phụ trách chi nhánh", "BRANCH.manager"),
            Map.entry("giám đốc chi nhánh", "BRANCH.manager"),
            Map.entry("quản lý trực tiếp", "USER.lineManager"),
            Map.entry("số lượng nhân sự", "DEPARTMENT.memberCount"),
            Map.entry("lương cơ bản", "PAYROLL.baseSalary"),
            Map.entry("số ngày phép còn lại", "LEAVE.balance"),
            Map.entry("ca làm việc", "SHIFT.assignedShift"),
            Map.entry("trạng thái chấm công", "ATTENDANCE.checkinStatus")
    );

    public Optional<RenderResult> render(
            QueryPlanExecutor.ExecutionResult result,
            ResponseTemplateSpec templateSpec,
            String targetName,
            String timeWindowLabel) {
        if (result == null || templateSpec == null || !templateSpec.hasUsableTemplates()) {
            return Optional.empty();
        }

        // B3 (CLARIFICATION) & B4 (DATA_CONFLICT): bỏ qua template hoàn toàn
        if (result.status() == QueryPlanExecutor.ResolutionStatus.CLARIFICATION
                || result.status() == QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT) {
            return Optional.empty();
        }

        String rawAnswer = result.renderedAnswer() != null ? result.renderedAnswer().trim() : "";
        boolean hasUserUnauthorized = result.unauthorizedUserIds() != null && !result.unauthorizedUserIds().isEmpty();
        boolean hasMatching = result.matchingUserIds() != null && !result.matchingUserIds().isEmpty();

        // B2 (UNAUTHORIZED toàn phần): không tìm thấy ai được phép xem nhưng có đối tượng bị chặn quyền -> bỏ qua template!
        if (!hasMatching && hasUserUnauthorized) {
            return Optional.empty();
        }
        // Bảo vệ bổ sung nếu text trả về từ Core là thông báo chặn phân quyền toàn phần
        if (isPureUnauthorizedAnswer(rawAnswer)) {
            return Optional.empty();
        }

        boolean hasUnauthorized = hasUserUnauthorized || hasPartialUnauthorizedNotice(rawAnswer);
        boolean isOrgEntity = isOrgEntityResult(null, result);

        // B1 (EMPTY_RESULT): DB thật sự không có bản ghi nào
        if ((!isOrgEntity && !hasMatching && !hasUnauthorized) || rawAnswer.isBlank() || isPureEmptyAnswer(rawAnswer)) {
            return renderNoData(templateSpec.noDataTemplate(), targetName, timeWindowLabel);
        }

        // Trường hợp A (HAS_DATA): tách dữ kiện thật và điền vào hasDataTemplate
        return renderHasData(result, templateSpec.hasDataTemplate(), rawAnswer, targetName, timeWindowLabel, hasUnauthorized);
    }

    /**
     * Phân loại và kết xuất 1 Block độc lập theo đúng chuẩn 3 bước:
     * 1. CLARIFICATION / DATA_CONFLICT -> bỏ template, dùng câu chuẩn của sys.
     * 2. RBAC Gate TRƯỚC kiểm rỗng -> UNAUTHORIZED_FULL trả câu từ chối trung tính (Zero-Oracle), không xác nhận tồn tại bản ghi.
     * 3. Chỉ sau khi qua RBAC mới xét EMPTY_RESULT (noDataTemplate) hoặc HAS_DATA / PARTIAL_RBAC (hasDataTemplate).
     */
    public Optional<RenderedBlock> renderBlock(
            String callId,
            int orderIndex,
            String entityType,
            QueryPlanExecutor.ExecutionResult result,
            ResponseTemplateSpec templateSpec,
            String targetName,
            String timeWindowLabel) {
        if (result == null) {
            return Optional.empty();
        }
        String normalizedEntity = (entityType != null && !entityType.isBlank())
                ? entityType.trim().toUpperCase(Locale.ROOT)
                : "USER";
        String rawAnswer = result.renderedAnswer() != null ? result.renderedAnswer().trim() : "";

        // Bước 1: CLARIFICATION / DATA_CONFLICT -> bỏ template, không học
        if (result.status() == QueryPlanExecutor.ResolutionStatus.CLARIFICATION) {
            return Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity,
                    BlockOutcome.CLARIFICATION, rawAnswer, null, null));
        }
        if (result.status() == QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT) {
            return Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity,
                    BlockOutcome.DATA_CONFLICT, rawAnswer, null, null));
        }

        boolean hasUserUnauthorized = result.unauthorizedUserIds() != null && !result.unauthorizedUserIds().isEmpty();
        boolean hasMatching = result.matchingUserIds() != null && !result.matchingUserIds().isEmpty();

        // Bước 2: RBAC Gate (ưu tiên cao hơn EMPTY_RESULT -> chống Existence Oracle)
        if ((!hasMatching && hasUserUnauthorized) || isPureUnauthorizedAnswer(rawAnswer)) {
            return Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity,
                    BlockOutcome.UNAUTHORIZED_FULL, buildNeutralUnauthorizedMessage(normalizedEntity), null, null));
        }

        boolean hasUnauthorized = hasUserUnauthorized || hasPartialUnauthorizedNotice(rawAnswer);
        boolean isOrgEntity = isOrgEntityResult(normalizedEntity, result);
        boolean isEmptyResult = rawAnswer.isBlank() || isPureEmptyAnswer(rawAnswer) || (!isOrgEntity && !hasMatching);

        // Không có template -> vẫn trả block chuẩn nếu đang ở ngữ cảnh multi-block
        if (templateSpec == null || !templateSpec.hasUsableTemplates()) {
            BlockOutcome fallbackOutcome = isEmptyResult
                    ? BlockOutcome.EMPTY_RESULT
                    : (hasUnauthorized ? BlockOutcome.PARTIAL_RBAC : BlockOutcome.HAS_DATA);
            return rawAnswer.isBlank()
                    ? Optional.empty()
                    : Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity, fallbackOutcome, rawAnswer, null, null));
        }

        // Bước 3a: EMPTY_RESULT (đã qua RBAC, DB thật sự không có bản ghi)
        if (isEmptyResult) {
            Optional<RenderResult> emptyOpt = renderNoData(templateSpec.noDataTemplate(), targetName, timeWindowLabel);
            if (emptyOpt.isPresent()) {
                return Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity,
                        BlockOutcome.EMPTY_RESULT, emptyOpt.get().text(), null, templateSpec));
            }
            return rawAnswer.isBlank()
                    ? Optional.empty()
                    : Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity,
                    BlockOutcome.EMPTY_RESULT, rawAnswer, null, null));
        }

        // Bước 3b: HAS_DATA hoặc PARTIAL_RBAC (tách riêng bodyText và outroText để Multi-Block cắt outro trung gian)
        ResponseTemplateSpec.HasDataTemplate h = templateSpec.hasDataTemplate();
        String outroResolved = null;
        ResponseTemplateSpec.HasDataTemplate bodyOnlySpec = null;
        if (h != null && h.isUsable()) {
            bodyOnlySpec = new ResponseTemplateSpec.HasDataTemplate(h.intro(), h.clauses(), h.itemClause(), null);
            if (h.outro() != null && !h.outro().isBlank()) {
                Map<String, String> facts = extractFactMap(rawAnswer, targetName, timeWindowLabel);
                String candidateOutro = substituteVariables(h.outro(), facts);
                if (candidateOutro != null && !hasUnresolvedPlaceholder(candidateOutro)) {
                    outroResolved = candidateOutro.trim();
                }
            }
        }

        Optional<RenderResult> bodyOpt = renderHasData(result, bodyOnlySpec, rawAnswer, targetName, timeWindowLabel, hasUnauthorized);
        BlockOutcome outcome = hasUnauthorized ? BlockOutcome.PARTIAL_RBAC : BlockOutcome.HAS_DATA;
        if (bodyOpt.isPresent()) {
            return Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity,
                    outcome, bodyOpt.get().text(), hasUnauthorized ? null : outroResolved, templateSpec));
        }
        // Van an toàn: fallback về rawAnswer chuẩn của sys
        return rawAnswer.isBlank()
                ? Optional.empty()
                : Optional.of(new RenderedBlock(callId, orderIndex, normalizedEntity, outcome, rawAnswer, null, null));
    }

    /**
     * Ghép nối danh sách Block theo đúng thứ tự câu hỏi gốc ({@code orderIndex}):
     * - 1 Block: giữ nguyên body + outro (nếu không bị chặn quyền/nhập nhằng).
     * - Toàn bộ Block đều UNAUTHORIZED_FULL: gộp thành 1 câu từ chối trung tính duy nhất (không lặp).
     * - >= 2 Block pha trộn: cắt bỏ outro trung gian; chỉ gắn tối đa 1 outro chung ở cuối nếu không có block nào bị chặn quyền/nhập nhằng.
     */
    public Optional<String> assembleBlocks(List<RenderedBlock> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return Optional.empty();
        }
        List<RenderedBlock> ordered = blocks.stream()
                .filter(Objects::nonNull)
                .filter(b -> b.bodyText() != null && !b.bodyText().isBlank())
                .sorted(Comparator.comparingInt(RenderedBlock::orderIndex))
                .toList();
        if (ordered.isEmpty()) {
            return Optional.empty();
        }

        // Trường hợp 1 Block duy nhất
        if (ordered.size() == 1) {
            RenderedBlock single = ordered.get(0);
            if (single.outroText() != null && !single.outroText().isBlank() && !single.outcome().isSafetyBypass()) {
                return Optional.of((single.bodyText().trim() + "\n\n" + single.outroText().trim()).trim());
            }
            return Optional.of(single.bodyText().trim());
        }

        // Trường hợp toàn bộ Block đều bị chặn phân quyền -> gộp thành 1 câu từ chối trung tính duy nhất
        boolean allUnauthorized = ordered.stream().allMatch(b -> b.outcome() == BlockOutcome.UNAUTHORIZED_FULL);
        if (allUnauthorized) {
            Set<String> domainLabels = new LinkedHashSet<>();
            for (RenderedBlock b : ordered) {
                domainLabels.add(neutralDomainLabel(b.entityType()));
            }
            String joinedDomains = String.join(", ", domainLabels);
            return Optional.of("Bạn không có quyền truy cập " + joinedDomains + " ngoài phạm vi được cấp phép.");
        }

        // Trường hợp >= 2 Block pha trộn (Có dữ liệu + Không có dữ liệu + Chặn quyền)
        boolean anySafetyBlock = ordered.stream().anyMatch(b -> b.outcome().isSafetyBypass() || b.outcome() == BlockOutcome.PARTIAL_RBAC);
        StringBuilder sb = new StringBuilder();
        String lastSafeOutro = null;

        for (int i = 0; i < ordered.size(); i++) {
            RenderedBlock block = ordered.get(i);
            if (i > 0) {
                sb.append("\n\n");
            }
            sb.append(block.bodyText().trim());
            if (!anySafetyBlock && block.outroText() != null && !block.outroText().isBlank()) {
                lastSafeOutro = block.outroText().trim();
            }
        }

        if (!anySafetyBlock && lastSafeOutro != null) {
            sb.append("\n\n").append(lastSafeOutro);
        }

        String assembled = sb.toString().replaceAll("\\n{3,}", "\n\n").trim();
        return assembled.isBlank() ? Optional.empty() : Optional.of(assembled);
    }

    /**
     * Câu từ chối phân quyền trung tính tuyệt đối (Zero-Oracle):
     * không xác nhận đối tượng hay bản ghi nhạy cảm có tồn tại hay không.
     */
    public String buildNeutralUnauthorizedMessage(String entityType) {
        return "Bạn không có quyền truy cập " + neutralDomainLabel(entityType) + " ngoài phạm vi được cấp phép.";
    }

    private String neutralDomainLabel(String entityType) {
        if (entityType == null) return "thông tin nhạy cảm";
        return switch (entityType.trim().toUpperCase(Locale.ROOT)) {
            case "PAYROLL" -> "thông tin lương";
            case "LEAVE" -> "thông tin nghỉ phép";
            case "ATTENDANCE" -> "dữ liệu chấm công";
            case "SHIFT" -> "lịch phân ca";
            case "ADJUSTMENT" -> "đơn giải trình";
            default -> "thông tin nhạy cảm";
        };
    }

    private Optional<RenderResult> renderNoData(
            ResponseTemplateSpec.NoDataTemplate noData,
            String targetName,
            String timeWindowLabel) {
        if (noData == null || !noData.isUsable()) {
            return Optional.empty();
        }
        Map<String, String> vars = new LinkedHashMap<>();
        if (targetName != null && !targetName.isBlank()) {
            vars.put("TARGET_NAME", targetName.trim());
            vars.put("USER.fullName", targetName.trim());
            vars.put("DEPARTMENT.name", targetName.trim());
            vars.put("BRANCH.name", targetName.trim());
        }
        if (timeWindowLabel != null && !timeWindowLabel.isBlank()) {
            vars.put("TIME_WINDOW", timeWindowLabel.trim());
        }

        String empty = substituteVariables(noData.emptyText(), vars);
        if (empty == null || hasUnresolvedPlaceholder(empty)) {
            return Optional.empty();
        }
        StringBuilder out = new StringBuilder(empty.trim());
        if (noData.suggestion() != null && !noData.suggestion().isBlank()) {
            String sug = substituteVariables(noData.suggestion(), vars);
            if (sug != null && !hasUnresolvedPlaceholder(sug)) {
                out.append("\n\n").append(sug.trim());
            }
        }
        return Optional.of(new RenderResult(out.toString().trim(), RenderOutcome.EMPTY_RESULT, Collections.emptyMap()));
    }

    private Optional<RenderResult> renderHasData(
            QueryPlanExecutor.ExecutionResult result,
            ResponseTemplateSpec.HasDataTemplate hasData,
            String rawAnswer,
            String targetName,
            String timeWindowLabel,
            boolean hasPartialUnauthorized) {
        if (hasData == null || !hasData.isUsable()) {
            return Optional.empty();
        }

        // Bảo vệ kết quả dạng LIST / nhiều nhân sự: giữ nguyên danh sách chuẩn của Core, tránh extractFactMap ghi đè thành 1 dòng
        if (isMultiEntityOrListResult(result, rawAnswer)) {
            return Optional.empty();
        }

        // Chống lệch thực thể ("râu ông nọ cắm cằm bà kia"): nếu targetName được truyền nhưng rawAnswer không khớp tên đối tượng đó
        // -> bỏ intro hardcode của LLM, trả Optional.empty() để fallback về rawAnswer chuẩn của Core.
        if (targetName != null && !targetName.isBlank() && !rawAnswerMatchesTarget(rawAnswer, targetName)) {
            return Optional.empty();
        }

        Map<String, String> facts = extractFactMap(rawAnswer, targetName, timeWindowLabel);
        facts.put("db_facts", rawAnswer);

        StringBuilder out = new StringBuilder();
        if (hasData.intro() != null && !hasData.intro().isBlank()) {
            String intro = substituteVariables(hasData.intro(), facts);
            if (intro != null && !hasUnresolvedPlaceholder(intro)) {
                out.append(intro.trim());
            } else {
                return Optional.empty();
            }
        }

        // Điền từng mảnh clauses[aspect] mà dữ kiện thật có
        Set<String> renderedFactKeys = new LinkedHashSet<>();
        List<String> renderedClauses = new ArrayList<>();
        for (Map.Entry<String, String> entry : hasData.clauses().entrySet()) {
            String canonicalAspect = normalizeAspectKey(entry.getKey());
            String clauseTpl = entry.getValue();
            if (clauseTpl == null || clauseTpl.isBlank()) continue;

            // Nếu dữ kiện thật không có giá trị cho aspect này (vd bị chặn RBAC hoặc null) -> bỏ qua mảnh này, không bịa!
            if (canonicalAspect != null && !facts.containsKey(canonicalAspect)) {
                continue;
            }
            String filled = substituteVariables(clauseTpl, facts);
            if (filled != null && !hasUnresolvedPlaceholder(filled)) {
                String line = filled.trim();
                if (!line.startsWith("-") && !line.startsWith("•")) {
                    line = "- " + line;
                }
                renderedClauses.add(line);
                if (canonicalAspect != null) {
                    renderedFactKeys.add(canonicalAspect);
                }
            }
        }

        // Nếu template không có clauses nào khớp được (vd câu trả lời dạng câu tự do hoặc danh sách đặc thù)
        // -> chỉ dùng intro + rawAnswer + outro nếu intro có nghĩa và không thừa
        if (renderedClauses.isEmpty()) {
            if (out.length() > 0) {
                out.append("\n\n");
            }
            out.append(rawAnswer);
        } else {
            if (out.length() > 0) {
                out.append("\n");
            }
            for (String clause : renderedClauses) {
                out.append(clause).append("\n");
            }
            // Zero-Fact-Loss: nếu rawAnswer có thêm các dòng dữ kiện thật mà Model quên liệt kê trong clauses -> tự nối thêm!
            for (String line : rawAnswer.split("\\r?\\n")) {
                Matcher kv = MARKDOWN_BULLET_KV.matcher(line);
                if (!kv.matches()) continue;
                String label = kv.group(1).trim().toLowerCase(Locale.ROOT);
                String canonical = LABEL_TO_CANONICAL_KEY.get(label);
                if (canonical != null && !renderedFactKeys.contains(canonical) && !"USER.fullName".equals(canonical)) {
                    out.append(line.trim()).append("\n");
                    renderedFactKeys.add(canonical);
                }
            }
        }

        // Partial RBAC: nếu vẫn có đối tượng/trường bị chặn quyền -> gắn thông báo phân quyền chuẩn
        if (hasPartialUnauthorized && !out.toString().toLowerCase(Locale.ROOT).contains("quyền")) {
            out.append("\nLưu ý: Một số thông tin nhạy cảm bị hạn chế theo phạm vi phân quyền của bạn.");
        }

        if (hasData.outro() != null && !hasData.outro().isBlank()) {
            String outro = substituteVariables(hasData.outro(), facts);
            if (outro != null && !hasUnresolvedPlaceholder(outro)) {
                out.append("\n\n").append(outro.trim());
            }
        }

        String finalStr = out.toString().replaceAll("\\n{3,}", "\n\n").trim();
        if (finalStr.isBlank() || hasUnresolvedPlaceholder(finalStr)) {
            return Optional.empty();
        }
        return Optional.of(new RenderResult(finalStr, RenderOutcome.HAS_DATA, Collections.unmodifiableMap(facts)));
    }

    /**
     * Tách bảng dữ kiện thật từ output chuẩn của {@link QueryPlanExecutor} thành Map key trục dọc ({@code Entity.aspect} -> value).
     */
    public Map<String, String> extractFactMap(String rawAnswer, String targetName, String timeWindowLabel) {
        Map<String, String> facts = new LinkedHashMap<>();
        if (targetName != null && !targetName.isBlank()) {
            facts.put("TARGET_NAME", targetName.trim());
        }
        if (timeWindowLabel != null && !timeWindowLabel.isBlank()) {
            facts.put("TIME_WINDOW", timeWindowLabel.trim());
        }
        if (rawAnswer == null || rawAnswer.isBlank()) {
            return facts;
        }

        // 1. Bóc các dòng "- **Nhãn:** Giá trị"
        for (String line : rawAnswer.split("\\r?\\n")) {
            Matcher m = MARKDOWN_BULLET_KV.matcher(line);
            if (m.matches()) {
                String label = m.group(1).trim().toLowerCase(Locale.ROOT);
                String val = m.group(2).trim();
                String canonical = LABEL_TO_CANONICAL_KEY.get(label);
                if (canonical != null && !val.isBlank()) {
                    facts.put(canonical, val);
                }
            }
        }

        // 2. Nếu chưa có USER.fullName / TARGET_NAME, thử bóc tên in đậm đầu tiên trong header
        if (!facts.containsKey("USER.fullName")) {
            Matcher bold = BOLD_NAME_HEADER.matcher(rawAnswer);
            if (bold.find()) {
                String name = bold.group(1).trim();
                facts.put("USER.fullName", name);
                facts.putIfAbsent("TARGET_NAME", name);
            } else if (targetName != null && !targetName.isBlank()) {
                facts.put("USER.fullName", targetName.trim());
            }
        } else {
            facts.putIfAbsent("TARGET_NAME", facts.get("USER.fullName"));
        }

        return facts;
    }

    private String substituteVariables(String template, Map<String, String> vars) {
        if (template == null) return null;
        Matcher m = PLACEHOLDER_PATTERN.matcher(template);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String rawKey = m.group(1).trim();
            String val = lookupVariable(rawKey, vars);
            if (val != null) {
                m.appendReplacement(sb, Matcher.quoteReplacement(val));
            } else {
                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String lookupVariable(String rawKey, Map<String, String> vars) {
        if (vars.containsKey(rawKey)) {
            return vars.get(rawKey);
        }
        String canonical = normalizeAspectKey(rawKey);
        if (canonical != null && vars.containsKey(canonical)) {
            return vars.get(canonical);
        }
        for (Map.Entry<String, String> e : vars.entrySet()) {
            if (e.getKey().equalsIgnoreCase(rawKey)) {
                return e.getValue();
            }
        }
        return null;
    }

    private String normalizeAspectKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) return null;
        return AttributeKey.fromLegacyOrVertical(rawKey.trim())
                .map(AttributeKey::verticalPath)
                .orElse(rawKey.trim());
    }

    private boolean hasUnresolvedPlaceholder(String text) {
        return text != null && text.contains("{{");
    }

    private boolean isPureUnauthorizedAnswer(String text) {
        if (text == null || text.isBlank()) return false;
        String lower = text.trim().toLowerCase(Locale.ROOT);
        // Nếu Core mở đầu trực tiếp bằng thông báo từ chối phân quyền (kể cả khi đính kèm khối danh bạ công vụ "\n- ..." phía dưới)
        // -> bắt buộc phân loại UNAUTHORIZED_FULL (không bọc intro/outro).
        // Trường hợp truy vấn ghép 1 call có dữ liệu công khai hợp lệ đứng trước rồi mới đến phần từ chối quyền sẽ đi nhánh PARTIAL_RBAC.
        if (lower.startsWith("bạn không có quyền") || lower.startsWith("không có quyền")) {
            return true;
        }
        return (lower.contains("không có quyền") || lower.contains("không được phép") || lower.contains("bị hạn chế theo phân quyền"))
                && !text.contains("\n- ");
    }

    private boolean hasPartialUnauthorizedNotice(String text) {
        if (text == null || text.isBlank() || isPureUnauthorizedAnswer(text)) return false;
        String lower = text.trim().toLowerCase(Locale.ROOT);
        return lower.contains("không có quyền truy cập dữ liệu riêng tư")
                || lower.contains("không có quyền")
                || lower.contains("bị hạn chế theo phân quyền");
    }

    private boolean isPureEmptyAnswer(String text) {
        if (text == null || text.isBlank()) return true;
        String lower = text.toLowerCase(Locale.ROOT);
        return (lower.startsWith("không tìm thấy") || lower.startsWith("hiện chưa có dữ liệu") || lower.startsWith("chưa ghi nhận"))
                && !text.contains("\n- ");
    }

    private boolean isOrgEntityResult(String normalizedEntity, QueryPlanExecutor.ExecutionResult result) {
        if ("DEPARTMENT".equals(normalizedEntity) || "BRANCH".equals(normalizedEntity)) {
            return true;
        }
        if (result != null && result.plan() != null
                && result.plan().subjectPipeline() != null
                && result.plan().subjectPipeline().seed() != null
                && (result.plan().subjectPipeline().steps() == null || result.plan().subjectPipeline().steps().isEmpty())) {
            EntityType seedType = result.plan().subjectPipeline().seed().targetType();
            return seedType == EntityType.DEPARTMENT || seedType == EntityType.BRANCH;
        }
        return false;
    }

    private boolean isMultiEntityOrListResult(QueryPlanExecutor.ExecutionResult result, String rawAnswer) {
        if (result != null) {
            if (result.matchingUserIds() != null && result.matchingUserIds().size() > 1) {
                return true;
            }
            if (result.plan() != null && result.plan().projections() != null
                    && result.plan().projections().stream().anyMatch(p -> p != null && p.queryOp() == QueryOp.LIST)) {
                return true;
            }
        }
        if (rawAnswer == null || rawAnswer.isBlank()) {
            return false;
        }
        int numberedOrEntityLines = 0;
        for (String line : rawAnswer.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.matches("^\\d+[.)]\\s+.+")) {
                numberedOrEntityLines++;
            } else if (trimmed.startsWith("- **") && !MARKDOWN_BULLET_KV.matcher(trimmed).matches()) {
                numberedOrEntityLines++;
            }
        }
        return numberedOrEntityLines >= 2;
    }

    private boolean rawAnswerMatchesTarget(String rawAnswer, String targetName) {
        if (rawAnswer == null || rawAnswer.isBlank() || targetName == null || targetName.isBlank()) {
            return true;
        }
        String normRaw = stripAccents(rawAnswer.toLowerCase(Locale.ROOT));
        String normTarget = stripAccents(targetName.trim().toLowerCase(Locale.ROOT));
        if (normRaw.contains(normTarget)) {
            return true;
        }
        String coreTarget = normTarget.replaceAll("^(?:phong\\s+ban|phong|ban|bo\\s+phan|chi\\s+nhanh)\\s+", "").trim();
        return !coreTarget.isBlank() && coreTarget.length() >= 2 && normRaw.contains(coreTarget);
    }

    private static String stripAccents(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
    }
}
