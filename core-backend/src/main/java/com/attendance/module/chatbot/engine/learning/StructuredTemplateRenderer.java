package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import org.springframework.stereotype.Component;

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

    public record RenderResult(String text, RenderOutcome outcome, Map<String, String> extractedFacts) {}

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
            Map.entry("trạng thái chấm công", "ATTENDANCE.status")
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
        boolean hasUnauthorized = result.unauthorizedUserIds() != null && !result.unauthorizedUserIds().isEmpty();
        boolean hasMatching = result.matchingUserIds() != null && !result.matchingUserIds().isEmpty();

        // B2 (UNAUTHORIZED toàn phần): không tìm thấy ai được phép xem nhưng có đối tượng bị chặn quyền -> bỏ qua template!
        if (!hasMatching && hasUnauthorized) {
            return Optional.empty();
        }
        // Bảo vệ bổ sung nếu text trả về từ Core là thông báo chặn phân quyền toàn phần
        if (isPureUnauthorizedAnswer(rawAnswer)) {
            return Optional.empty();
        }

        // B1 (EMPTY_RESULT): DB thật sự không có bản ghi nào
        if (!hasMatching && !hasUnauthorized) {
            return renderNoData(templateSpec.noDataTemplate(), targetName, timeWindowLabel);
        }
        if (rawAnswer.isBlank() || isPureEmptyAnswer(rawAnswer)) {
            return renderNoData(templateSpec.noDataTemplate(), targetName, timeWindowLabel);
        }

        // Trường hợp A (HAS_DATA): tách dữ kiện thật và điền vào hasDataTemplate
        return renderHasData(result, templateSpec.hasDataTemplate(), rawAnswer, targetName, timeWindowLabel, hasUnauthorized);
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
        String lower = text.toLowerCase(Locale.ROOT);
        return (lower.contains("không có quyền") || lower.contains("không được phép") || lower.contains("bị hạn chế theo phân quyền"))
                && !text.contains("\n- ");
    }

    private boolean isPureEmptyAnswer(String text) {
        if (text == null || text.isBlank()) return true;
        String lower = text.toLowerCase(Locale.ROOT);
        return (lower.startsWith("không tìm thấy") || lower.startsWith("hiện chưa có dữ liệu") || lower.startsWith("chưa ghi nhận"))
                && !text.contains("\n- ");
    }
}
