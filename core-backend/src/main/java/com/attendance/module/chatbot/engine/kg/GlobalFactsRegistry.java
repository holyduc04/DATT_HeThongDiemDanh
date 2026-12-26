package com.attendance.module.chatbot.engine.kg;

import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.service.PolicyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tầng Tri thức Quy chuẩn Toàn Hệ thống ({@code Global Runtime Facts Registry}) trong Knowledge Graph:
 * <p>
 * Nguồn sự thật duy nhất (Single Source of Truth) chia sẻ cho MỌI miền ({@code PAYROLL}, {@code POLICY},
 * {@code ATTENDANCE}, {@code LEAVE}, {@code SCHEDULE}, {@code OVERVIEW}):
 * <ul>
 *   <li>{@code statutory_insurance_rules}: tỷ lệ BHXH/BHYT/BHTN của NLĐ &amp; DN, trần đóng BHXH/BHYT, căn cứ pháp lý.</li>
 *   <li>{@code branch_wage_rules} {@code LEFT JOIN} {@code branches}: lương tối thiểu vùng &amp; trần BHTN theo chi nhánh.</li>
 *   <li>{@code overtime_rate_policies} {@code LEFT JOIN} {@code policies}: hệ số OT ngày/đêm cho ngày thường/cuối tuần/lễ kèm văn bản nguồn.</li>
 *   <li>Thông số vận hành thực tế từ {@link PolicyService#getLiveParameters()} (ân hạn đi muộn, giờ làm chuẩn, hạn mức tạm ứng).</li>
 * </ul>
 * Được cache trong RAM theo {@code refDate} (TTL 60s) và tự động xóa khi {@link GraphMutationListener} bắt sự kiện commit.
 */
@Slf4j
@Component
public class GlobalFactsRegistry {

    private static final long CACHE_TTL_MS = 60_000L;

    public record StatutoryInsuranceFact(
            Long id,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            BigDecimal employeeSocialRate,
            BigDecimal employeeHealthRate,
            BigDecimal employeeUnemploymentRate,
            BigDecimal employerSocialRate,
            BigDecimal employerHealthRate,
            BigDecimal employerUnemploymentRate,
            BigDecimal socialHealthMaximumBasis,
            String legalReference
    ) {
        public BigDecimal employeeTotalRate() {
            return nz(employeeSocialRate).add(nz(employeeHealthRate)).add(nz(employeeUnemploymentRate));
        }

        public BigDecimal employerTotalRate() {
            return nz(employerSocialRate).add(nz(employerHealthRate)).add(nz(employerUnemploymentRate));
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            if (id != null) m.put("ruleId", id);
            if (effectiveFrom != null) m.put("effectiveFrom", effectiveFrom.toString());
            if (effectiveTo != null) m.put("effectiveTo", effectiveTo.toString());
            m.put("employeeRatesPercent", Map.of(
                    "socialInsurance", toPercent(employeeSocialRate),
                    "healthInsurance", toPercent(employeeHealthRate),
                    "unemploymentInsurance", toPercent(employeeUnemploymentRate),
                    "total", toPercent(employeeTotalRate())
            ));
            m.put("employerRatesPercent", Map.of(
                    "socialInsurance", toPercent(employerSocialRate),
                    "healthInsurance", toPercent(employerHealthRate),
                    "unemploymentInsurance", toPercent(employerUnemploymentRate),
                    "total", toPercent(employerTotalRate())
            ));
            if (socialHealthMaximumBasis != null) {
                m.put("socialHealthMaxBasisVnd", socialHealthMaximumBasis);
            }
            if (legalReference != null && !legalReference.isBlank()) {
                m.put("legalReference", legalReference);
            }
            m.put("basisFormula", "Tính trên mức lương đóng bảo hiểm (lương cơ bản hợp đồng + phụ cấp thuộc diện đóng BH), có áp trần theo luật, KHÔNG tính trên 'lương cơ sở' chung.");
            return m;
        }
    }

    public record BranchWageFact(
            Long id,
            Long branchId,
            String branchName,
            BigDecimal minimumMonthlyWage,
            BigDecimal unemploymentMaximumBasis,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            String legalReference
    ) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            if (branchId != null) m.put("branchId", branchId);
            if (branchName != null && !branchName.isBlank()) m.put("branchName", branchName);
            if (minimumMonthlyWage != null) m.put("minimumMonthlyWageVnd", minimumMonthlyWage);
            if (unemploymentMaximumBasis != null) m.put("unemploymentMaxBasisVnd", unemploymentMaximumBasis);
            if (effectiveFrom != null) m.put("effectiveFrom", effectiveFrom.toString());
            if (legalReference != null && !legalReference.isBlank()) m.put("legalReference", legalReference);
            return m;
        }
    }

    public record OvertimeRateFact(
            Long id,
            String dayType,
            String timeBand,
            BigDecimal multiplier,
            Long sourcePolicyId,
            String sourcePolicyTitle,
            String sourceNote
    ) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("dayType", dayType);
            m.put("timeBand", timeBand);
            m.put("multiplier", multiplier);
            m.put("percent", toPercent(multiplier));
            if (sourcePolicyId != null) m.put("sourcePolicyId", sourcePolicyId);
            if (sourcePolicyTitle != null && !sourcePolicyTitle.isBlank()) m.put("sourcePolicyTitle", sourcePolicyTitle);
            return m;
        }
    }

    public record SystemFactsSnapshot(
            LocalDate refDate,
            StatutoryInsuranceFact insuranceRule,
            Map<Long, BranchWageFact> branchWageByBranchId,
            List<OvertimeRateFact> overtimeRates,
            PolicyDTO.LiveParametersResponse liveParameters,
            long loadedAtMs
    ) {
        public boolean isExpired(long nowMs) {
            return (nowMs - loadedAtMs) >= CACHE_TTL_MS;
        }

        public boolean hasAnyFact() {
            return insuranceRule != null
                    || (branchWageByBranchId != null && !branchWageByBranchId.isEmpty())
                    || (overtimeRates != null && !overtimeRates.isEmpty())
                    || liveParameters != null;
        }
    }

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Lazy
    @Autowired(required = false)
    private PolicyService policyService;

    private final ConcurrentHashMap<LocalDate, SystemFactsSnapshot> snapshotCache = new ConcurrentHashMap<>();

    public GlobalFactsRegistry() {
    }

    public GlobalFactsRegistry(JdbcTemplate jdbcTemplate, PolicyService policyService) {
        this.jdbcTemplate = jdbcTemplate;
        this.policyService = policyService;
    }

    public void invalidate() {
        snapshotCache.clear();
    }

    /** Cho phép nạp trực tiếp snapshot trong unit test thuần mà không cần JDBC. */
    public void putSnapshotForTest(LocalDate refDate, SystemFactsSnapshot snapshot) {
        if (refDate != null && snapshot != null) {
            snapshotCache.put(refDate, snapshot);
        }
    }

    public SystemFactsSnapshot getSnapshot(LocalDate refDate) {
        LocalDate effectiveDate = refDate != null ? refDate : LocalDate.now();
        long now = System.currentTimeMillis();
        SystemFactsSnapshot cached = snapshotCache.get(effectiveDate);
        if (cached != null && !cached.isExpired(now)) {
            return cached;
        }
        StatutoryInsuranceFact ins = loadInsuranceRule(effectiveDate);
        Map<Long, BranchWageFact> branchWages = loadBranchWageRules(effectiveDate);
        List<OvertimeRateFact> otRates = loadOvertimeRates(effectiveDate);
        PolicyDTO.LiveParametersResponse liveParams = loadLiveParameters();
        SystemFactsSnapshot fresh = new SystemFactsSnapshot(
                effectiveDate, ins, branchWages, otRates, liveParams, now);
        if (snapshotCache.size() > 32) {
            snapshotCache.clear();
        }
        snapshotCache.put(effectiveDate, fresh);
        return fresh;
    }

    /**
     * Xây dựng khối văn bản {@code [THÔNG SỐ ĐANG ÁP DỤNG THỰC TẾ TRONG HỆ THỐNG]} thống nhất
     * dùng chung cho cả nhánh Quy chế ({@code POLICY}) lẫn các miền nghiệp vụ.
     */
    public String formatLiveParametersHeader(LocalDate refDate) {
        SystemFactsSnapshot snap = getSnapshot(refDate);
        if (snap == null || !snap.hasAnyFact()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("[THÔNG SỐ ĐANG ÁP DỤNG THỰC TẾ TRONG HỆ THỐNG]");
        PolicyDTO.LiveParametersResponse live = snap.liveParameters();
        if (live != null) {
            if (live.getGracePeriodMinutes() != null) {
                sb.append("\n- Thời gian linh hoạt đầu giờ (ân hạn đi muộn): ")
                        .append(live.getGracePeriodMinutes()).append(" phút");
            }
            if (live.getStandardWorkHoursPerDay() != null) {
                sb.append("\n- Giờ làm chuẩn/ngày: ")
                        .append(live.getStandardWorkHoursPerDay()).append(" giờ");
            }
        }
        if (snap.insuranceRule() != null) {
            StatutoryInsuranceFact r = snap.insuranceRule();
            sb.append("\n- Tỷ lệ đóng bảo hiểm bắt buộc đang áp dụng");
            if (r.effectiveFrom() != null) {
                sb.append(" (hiệu lực từ ").append(r.effectiveFrom()).append(")");
            }
            sb.append(":");
            sb.append("\n  + Người lao động đóng tổng ").append(formatPercent(r.employeeTotalRate()))
                    .append(": BHXH ").append(formatPercent(r.employeeSocialRate()))
                    .append(" | BHYT ").append(formatPercent(r.employeeHealthRate()))
                    .append(" | BHTN ").append(formatPercent(r.employeeUnemploymentRate()));
            sb.append("\n  + Doanh nghiệp đóng tổng ").append(formatPercent(r.employerTotalRate()))
                    .append(": BHXH ").append(formatPercent(r.employerSocialRate()))
                    .append(" | BHYT ").append(formatPercent(r.employerHealthRate()))
                    .append(" | BHTN ").append(formatPercent(r.employerUnemploymentRate()));
            sb.append("\n  + Căn cứ đóng bảo hiểm: Lương cơ bản hợp đồng + phụ cấp thuộc diện đóng BH (KHÔNG phải lương cơ sở).");
            if (r.socialHealthMaximumBasis() != null) {
                sb.append(" Trần lương đóng BHXH/BHYT: ").append(formatVnd(r.socialHealthMaximumBasis())).append(" VNĐ/tháng.");
            }
            if (r.legalReference() != null && !r.legalReference().isBlank()) {
                sb.append(" Căn cứ pháp lý: ").append(r.legalReference()).append(".");
            }
        }
        if (snap.branchWageByBranchId() != null && !snap.branchWageByBranchId().isEmpty()) {
            sb.append("\n- Lương tối thiểu vùng & trần đóng BHTN theo chi nhánh:");
            for (BranchWageFact bw : snap.branchWageByBranchId().values()) {
                sb.append("\n  + ")
                        .append(bw.branchName() != null ? bw.branchName() : "Chi nhánh #" + bw.branchId())
                        .append(": lương tối thiểu vùng ").append(formatVnd(bw.minimumMonthlyWage())).append(" VNĐ")
                        .append(", trần đóng BHTN ").append(formatVnd(bw.unemploymentMaximumBasis())).append(" VNĐ");
            }
        }
        if (snap.overtimeRates() != null && !snap.overtimeRates().isEmpty()) {
            sb.append("\n- Hệ số tăng ca (OT) đang áp dụng trong bảng quy chuẩn:");
            for (OvertimeRateFact ot : snap.overtimeRates()) {
                sb.append("\n  + ").append(formatOtLabel(ot.dayType(), ot.timeBand()))
                        .append(": x").append(ot.multiplier().stripTrailingZeros().toPlainString())
                        .append(" (").append(formatPercent(ot.multiplier())).append(")");
                if (ot.sourcePolicyTitle() != null && !ot.sourcePolicyTitle().isBlank()) {
                    sb.append(" [Nguồn: ").append(ot.sourcePolicyTitle()).append("]");
                }
            }
        } else if (live != null && (live.getOtWeekdayRate() != null || live.getOtWeekendRate() != null || live.getOtHolidayRate() != null)) {
            sb.append("\n- Hệ số tăng ca (OT) đang áp dụng:");
            if (live.getOtWeekdayRate() != null) sb.append(" Ngày thường x").append(live.getOtWeekdayRate());
            if (live.getOtWeekendRate() != null) sb.append(" | Cuối tuần x").append(live.getOtWeekendRate());
            if (live.getOtHolidayRate() != null) sb.append(" | Ngày lễ x").append(live.getOtHolidayRate());
        }
        if (live != null && (live.getAdvanceMaxPerRequest() != null || live.getAdvanceMaxPerMonth() != null)) {
            sb.append("\n- Hạn mức tạm ứng tháng ").append(live.getMonth()).append("/").append(live.getYear()).append(":");
            if (live.getAdvanceMaxPerRequest() != null) {
                sb.append(" tối đa ").append(formatVnd(live.getAdvanceMaxPerRequest())).append(" VNĐ/đơn");
            }
            if (live.getAdvanceMaxPerMonth() != null) {
                sb.append(", tối đa ").append(formatVnd(live.getAdvanceMaxPerMonth())).append(" VNĐ/tháng");
            }
        }
        return sb.toString();
    }

    /**
     * Xuất cấu trúc {@code systemFacts} chọn lọc đúng theo nhóm miền đang truy vấn trên Đồ thị
     * để toàn bộ các miền ({@code PAYROLL}, {@code POLICY}, {@code ATTENDANCE}, {@code SCHEDULE}, {@code LEAVE})
     * đều chia sẻ chung một tầng Facts, không bị lệ thuộc riêng vào {@code POLICY}.
     */
    public Map<String, Object> toDomainFacts(LocalDate refDate, Collection<String> focusDomains, Long branchId) {
        SystemFactsSnapshot snap = getSnapshot(refDate);
        if (snap == null || !snap.hasAnyFact() || focusDomains == null || focusDomains.isEmpty()) {
            return Map.of();
        }
        Set<String> normFocus = new HashSet<>();
        for (String d : focusDomains) {
            if (d != null) normFocus.add(d.trim().toUpperCase(Locale.ROOT));
        }
        Map<String, Object> out = new LinkedHashMap<>();

        boolean needsPayrollFacts = normFocus.contains("PAYROLL") || normFocus.contains("POLICY");
        boolean needsAttendanceOrOtFacts = normFocus.contains("ATTENDANCE")
                || normFocus.contains("SCHEDULE")
                || normFocus.contains("LEAVE")
                || normFocus.contains("POLICY")
                || normFocus.contains("PAYROLL");

        if (needsPayrollFacts && snap.insuranceRule() != null) {
            out.put("statutoryInsuranceRule", snap.insuranceRule().toMap());
        }
        if (needsPayrollFacts && snap.branchWageByBranchId() != null && !snap.branchWageByBranchId().isEmpty()) {
            if (branchId != null && snap.branchWageByBranchId().containsKey(branchId)) {
                out.put("branchWageRule", snap.branchWageByBranchId().get(branchId).toMap());
            } else {
                out.put("branchWageRules", snap.branchWageByBranchId().values().stream()
                        .map(BranchWageFact::toMap).toList());
            }
        }
        if (needsAttendanceOrOtFacts && snap.overtimeRates() != null && !snap.overtimeRates().isEmpty()) {
            out.put("overtimeRatePolicies", snap.overtimeRates().stream()
                    .map(OvertimeRateFact::toMap).toList());
        }
        if (snap.liveParameters() != null && (normFocus.contains("ATTENDANCE")
                || normFocus.contains("POLICY") || normFocus.contains("PAYROLL") || normFocus.contains("SCHEDULE"))) {
            PolicyDTO.LiveParametersResponse live = snap.liveParameters();
            Map<String, Object> op = new LinkedHashMap<>();
            if (live.getGracePeriodMinutes() != null) op.put("gracePeriodMinutes", live.getGracePeriodMinutes());
            if (live.getStandardWorkHoursPerDay() != null) op.put("standardWorkHoursPerDay", live.getStandardWorkHoursPerDay());
            if (live.getAdvanceMaxPerRequest() != null) op.put("advanceMaxPerRequestVnd", live.getAdvanceMaxPerRequest());
            if (live.getAdvanceMaxPerMonth() != null) op.put("advanceMaxPerMonthVnd", live.getAdvanceMaxPerMonth());
            if (!op.isEmpty()) {
                out.put("operationalParameters", op);
            }
        }
        return out;
    }

    /**
     * Kiểm tra câu hỏi truy vấn văn bản quy chế có thuộc nhóm chủ đề đã có thông số cấu hình
     * trong {@code GlobalFactsRegistry} hay không (để không trả rỗng {@code NO_POLICY_MATCH}
     * khi PDF không ghi nhưng DB quy chuẩn đang có đầy đủ tỷ lệ/thông số).
     */
    public boolean coversQueryTopic(String query) {
        if (query == null || query.isBlank()) return false;
        String q = query.toLowerCase(Locale.ROOT);
        return q.contains("bảo hiểm") || q.contains("bao hiem")
                || q.contains("bhxh") || q.contains("bhyt") || q.contains("bhtn")
                || q.contains("tỷ lệ") || q.contains("ty le") || q.contains("phần trăm") || q.contains("%")
                || q.contains("lương tối thiểu") || q.contains("luong toi thieu") || q.contains("trần đóng")
                || q.contains("tăng ca") || q.contains("tang ca") || q.contains("ot") || q.contains("làm thêm")
                || q.contains("tạm ứng") || q.contains("tam ung")
                || q.contains("ân hạn") || q.contains("linh hoạt") || q.contains("đi muộn") || q.contains("giờ chuẩn");
    }

    private StatutoryInsuranceFact loadInsuranceRule(LocalDate refDate) {
        if (jdbcTemplate == null) return null;
        try {
            Date sqlDate = Date.valueOf(refDate);
            List<StatutoryInsuranceFact> list = jdbcTemplate.query(
                    "SELECT id, effective_from, effective_to, "
                            + "employee_social_rate, employee_health_rate, employee_unemployment_rate, "
                            + "employer_social_rate, employer_health_rate, employer_unemployment_rate, "
                            + "social_health_maximum_basis, legal_reference "
                            + "FROM statutory_insurance_rules "
                            + "WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?) "
                            + "ORDER BY effective_from DESC, id DESC LIMIT 1",
                    (rs, rn) -> new StatutoryInsuranceFact(
                            rs.getLong("id"),
                            toLocalDate(rs.getDate("effective_from")),
                            toLocalDate(rs.getDate("effective_to")),
                            rs.getBigDecimal("employee_social_rate"),
                            rs.getBigDecimal("employee_health_rate"),
                            rs.getBigDecimal("employee_unemployment_rate"),
                            rs.getBigDecimal("employer_social_rate"),
                            rs.getBigDecimal("employer_health_rate"),
                            rs.getBigDecimal("employer_unemployment_rate"),
                            rs.getBigDecimal("social_health_maximum_basis"),
                            rs.getString("legal_reference")
                    ),
                    sqlDate, sqlDate);
            return list.isEmpty() ? null : list.get(0);
        } catch (Exception e) {
            log.debug("[KG_GLOBAL_FACTS] Không nạp được statutory_insurance_rules: {}", e.getMessage());
            return null;
        }
    }

    private Map<Long, BranchWageFact> loadBranchWageRules(LocalDate refDate) {
        if (jdbcTemplate == null) return Map.of();
        try {
            Date sqlDate = Date.valueOf(refDate);
            // Driving table: branch_wage_rules lọc theo ngày hiệu lực, LEFT JOIN branches theo FK branch_id
            List<BranchWageFact> rows = jdbcTemplate.query(
                    "SELECT bwr.id, bwr.branch_id, b.branch_name, bwr.minimum_monthly_wage, "
                            + "bwr.unemployment_maximum_basis, bwr.effective_from, bwr.effective_to, bwr.legal_reference "
                            + "FROM branch_wage_rules bwr "
                            + "LEFT JOIN branches b ON b.id = bwr.branch_id "
                            + "WHERE bwr.effective_from <= ? AND (bwr.effective_to IS NULL OR bwr.effective_to >= ?) "
                            + "ORDER BY bwr.branch_id ASC, bwr.effective_from DESC, bwr.id DESC",
                    (rs, rn) -> new BranchWageFact(
                            rs.getLong("id"),
                            rs.getLong("branch_id"),
                            rs.getString("branch_name"),
                            rs.getBigDecimal("minimum_monthly_wage"),
                            rs.getBigDecimal("unemployment_maximum_basis"),
                            toLocalDate(rs.getDate("effective_from")),
                            toLocalDate(rs.getDate("effective_to")),
                            rs.getString("legal_reference")
                    ),
                    sqlDate, sqlDate);
            Map<Long, BranchWageFact> map = new LinkedHashMap<>();
            for (BranchWageFact bw : rows) {
                if (bw.branchId() != null) {
                    map.putIfAbsent(bw.branchId(), bw);
                }
            }
            return Collections.unmodifiableMap(map);
        } catch (Exception e) {
            log.debug("[KG_GLOBAL_FACTS] Không nạp được branch_wage_rules: {}", e.getMessage());
            return Map.of();
        }
    }

    private List<OvertimeRateFact> loadOvertimeRates(LocalDate refDate) {
        if (jdbcTemplate == null) return List.of();
        try {
            Date sqlDate = Date.valueOf(refDate);
            // Driving table: overtime_rate_policies lọc theo ngày hiệu lực, LEFT JOIN policies theo FK source_policy_id
            return jdbcTemplate.query(
                    "SELECT orp.id, orp.day_type, orp.time_band, orp.multiplier, "
                            + "orp.source_policy_id, p.title AS source_policy_title, orp.source_note "
                            + "FROM overtime_rate_policies orp "
                            + "LEFT JOIN policies p ON p.id = orp.source_policy_id "
                            + "WHERE orp.effective_from <= ? AND (orp.effective_to IS NULL OR orp.effective_to >= ?) "
                            + "ORDER BY orp.id ASC",
                    (rs, rn) -> new OvertimeRateFact(
                            rs.getLong("id"),
                            rs.getString("day_type"),
                            rs.getString("time_band"),
                            rs.getBigDecimal("multiplier"),
                            rs.getObject("source_policy_id") instanceof Number n ? n.longValue() : null,
                            rs.getString("source_policy_title"),
                            rs.getString("source_note")
                    ),
                    sqlDate, sqlDate);
        } catch (Exception e) {
            log.debug("[KG_GLOBAL_FACTS] Không nạp được overtime_rate_policies: {}", e.getMessage());
            return List.of();
        }
    }

    private PolicyDTO.LiveParametersResponse loadLiveParameters() {
        if (policyService == null) return null;
        try {
            return policyService.getLiveParameters();
        } catch (Exception e) {
            return null;
        }
    }

    private static LocalDate toLocalDate(Date d) {
        return d != null ? d.toLocalDate() : null;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private static BigDecimal toPercent(BigDecimal rate) {
        if (rate == null) return BigDecimal.ZERO;
        return rate.multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static String formatPercent(BigDecimal rate) {
        if (rate == null) return "0%";
        return toPercent(rate).toPlainString() + "%";
    }

    private static String formatVnd(Number value) {
        if (value == null) return "0";
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        sym.setGroupingSeparator('.');
        DecimalFormat df = new DecimalFormat("#,##0", sym);
        return df.format(value instanceof BigDecimal bd ? bd.setScale(0, RoundingMode.HALF_UP) : value.longValue());
    }

    private static String formatOtLabel(String dayType, String timeBand) {
        String d = switch (dayType != null ? dayType.toUpperCase(Locale.ROOT) : "") {
            case "WORKDAY" -> "Ngày thường";
            case "REST_DAY" -> "Ngày nghỉ hằng tuần";
            case "HOLIDAY" -> "Ngày lễ, tết";
            default -> dayType != null ? dayType : "Khác";
        };
        String t = "NIGHT".equalsIgnoreCase(timeBand) ? "ban đêm (22:00-06:00)" : "ban ngày";
        return d + " - " + t;
    }
}
