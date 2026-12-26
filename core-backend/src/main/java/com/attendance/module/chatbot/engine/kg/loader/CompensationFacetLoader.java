package com.attendance.module.chatbot.engine.kg.loader;

import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.BranchWageFact;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.StatutoryInsuranceFact;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.SystemFactsSnapshot;
import com.attendance.module.chatbot.engine.kg.GraphFacetLoader;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.service.CompensationPolicyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/**
 * Hybrid Facet Loader cho miền {@code COMPENSATION} (Đãi ngộ, Phụ cấp, Hợp đồng lao động, Bảo hiểm, Tạm ứng):
 * <ol>
 *   <li><b>Schema Edge (tự động):</b> gọi {@link SchemaDrivenFacetLoader} nạp toàn bộ cột thực tế của các bảng
 *       thuộc miền {@code PAYROLL} ({@code contract_salary_versions}, {@code employment_profiles},
 *       {@code employee_insurance_enrollments}, {@code employment_assignment_versions}, {@code salary_advances}).</li>
 *   <li><b>Computed Edge (công thức chuẩn nghiệp vụ):</b> gọi {@link CompensationPolicyService#resolveAt}
 *       và nối {@code role_compensation_policies} + {@code branch_wage_rules} để luôn trả chính xác
 *       phụ cấp theo vai trò/miền, phụ cấp hợp đồng, lương đóng bảo hiểm và mức đóng BHXH/BHYT/BHTN
 *       (độc lập với việc kỳ lương tháng đã chốt hay chưa).</li>
 * </ol>
 */
@Slf4j
@Component
public class CompensationFacetLoader implements GraphFacetLoader {

    public static final String FACET = "COMPENSATION";

    @Autowired(required = false)
    private SchemaDrivenFacetLoader schemaDrivenFacetLoader;

    @Autowired(required = false)
    private CompensationPolicyService compensationPolicyService;

    @Autowired(required = false)
    private ContractSalaryVersionRepository contractSalaryVersionRepository;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private GlobalFactsRegistry globalFactsRegistry;

    public CompensationFacetLoader() {
    }

    public CompensationFacetLoader(
            SchemaDrivenFacetLoader schemaDrivenFacetLoader,
            CompensationPolicyService compensationPolicyService,
            ContractSalaryVersionRepository contractSalaryVersionRepository,
            JdbcTemplate jdbcTemplate) {
        this(schemaDrivenFacetLoader, compensationPolicyService, contractSalaryVersionRepository, jdbcTemplate, null);
    }

    public CompensationFacetLoader(
            SchemaDrivenFacetLoader schemaDrivenFacetLoader,
            CompensationPolicyService compensationPolicyService,
            ContractSalaryVersionRepository contractSalaryVersionRepository,
            JdbcTemplate jdbcTemplate,
            GlobalFactsRegistry globalFactsRegistry) {
        this.schemaDrivenFacetLoader = schemaDrivenFacetLoader;
        this.compensationPolicyService = compensationPolicyService;
        this.contractSalaryVersionRepository = contractSalaryVersionRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.globalFactsRegistry = globalFactsRegistry;
    }

    @Override
    public String facet() {
        return FACET;
    }

    @Override
    public void hydrate(MaterializedSubgraph subgraph) {
        if (subgraph == null || subgraph.isEmpty()) {
            return;
        }
        // 1. Nạp tự động toàn bộ Schema Edges của miền PAYROLL (kể cả cột mới thêm sau này)
        if (schemaDrivenFacetLoader != null) {
            schemaDrivenFacetLoader.hydrateDomain(subgraph, "PAYROLL");
        }

        LocalDate refDate = subgraph.getFocusDate() != null ? subgraph.getFocusDate() : LocalDate.now();
        int month = refDate.getMonthValue();
        int year = refDate.getYear();

        for (UserNodeState node : subgraph.allNodes()) {
            Map<String, Object> summary = buildComputedCompensation(node, refDate, month, year);
            if (!summary.isEmpty()) {
                node.putDynamicFacet("compensation", summary);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildComputedCompensation(UserNodeState node, LocalDate refDate, int month, int year) {
        Map<String, Object> comp = new LinkedHashMap<>();

        // A. Lương cơ bản & phụ cấp hợp đồng (ưu tiên bản đã phê duyệt có hiệu lực)
        BigDecimal contractBase = null;
        BigDecimal contractAllowance = BigDecimal.ZERO;
        LocalDate contractEffectiveDate = null;
        String decisionRef = null;
        if (contractSalaryVersionRepository != null) {
            List<ContractSalaryVersion> approved = contractSalaryVersionRepository.findEffectiveApproved(node.getUserId(), refDate);
            ContractSalaryVersion active = (approved != null && !approved.isEmpty())
                    ? approved.get(0)
                    : contractSalaryVersionRepository.findByUserIdOrderByVersionNumberDesc(node.getUserId()).stream()
                            .filter(v -> v.getBaseSalary() != null)
                            .findFirst().orElse(null);
            if (active != null) {
                contractBase = active.getBaseSalary();
                contractAllowance = active.getAllowance() != null ? active.getAllowance() : BigDecimal.ZERO;
                contractEffectiveDate = active.getEffectiveDate();
                decisionRef = active.getDecisionReference();
            }
        } else if (node.getDynamicFacet("contractSalaryRecord") instanceof Map<?, ?> rec) {
            contractBase = toBigDecimal(rec.get("baseSalary"));
            BigDecimal a = toBigDecimal(rec.get("allowance"));
            contractAllowance = a != null ? a : BigDecimal.ZERO;
            if (rec.get("effectiveDate") != null) {
                try { contractEffectiveDate = LocalDate.parse(String.valueOf(rec.get("effectiveDate"))); } catch (Exception ignored) { }
            }
            if (rec.get("decisionReference") != null) decisionRef = String.valueOf(rec.get("decisionReference"));
        }

        // B. Thử gọi CompensationPolicyService.resolveAt (Single Source of Truth cho công thức phụ cấp + bảo hiểm)
        CompensationPolicyService.Compensation resolvedPolicy = null;
        if (compensationPolicyService != null && node.getUser() != null) {
            try {
                resolvedPolicy = compensationPolicyService.resolveAt(node.getUser(), refDate);
            } catch (Exception e) {
                log.debug("[KG_COMPENSATION] resolveAt chưa đủ điều kiện cho user {}: {}", node.getUserId(), e.getMessage());
            }
        }

        // C. Phụ cấp theo vai trò & miền (role_compensation_policies) — luôn lấy kể cả khi thiếu hồ sơ BH
        BigDecimal roleAllowance = resolvedPolicy != null ? resolvedPolicy.allowance() : null;
        Boolean roleAllowanceInInsurance = null;
        String assignmentDomain = null;
        Integer assignmentRoleLevel = null;
        if (node.getDynamicFacet("assignmentVersion") instanceof Map<?, ?> assignMap) {
            assignmentDomain = assignMap.get("domain") != null ? String.valueOf(assignMap.get("domain")) : null;
            if (assignMap.get("roleLevel") instanceof Number n) assignmentRoleLevel = n.intValue();
            Long roleId = assignMap.get("roleId") instanceof Number n ? n.longValue() : null;
            if (jdbcTemplate != null && roleId != null && assignmentRoleLevel != null) {
                Map<String, Object> rcp = queryRoleAllowancePolicy(roleId, assignmentRoleLevel, assignmentDomain, refDate);
                if (rcp != null) {
                    if (roleAllowance == null) {
                        roleAllowance = toBigDecimal(rcp.get("monthly_amount"));
                    }
                    Object inc = rcp.get("included_in_insurance_basis");
                    if (inc instanceof Boolean b) roleAllowanceInInsurance = b;
                    else if (inc instanceof Number n) roleAllowanceInInsurance = n.intValue() != 0;
                    if (rcp.get("domain") != null) assignmentDomain = String.valueOf(rcp.get("domain"));
                }
            }
        }

        BigDecimal effectiveRoleAllowance = roleAllowance != null ? roleAllowance : BigDecimal.ZERO;
        BigDecimal effectiveTotalAllowance = effectiveRoleAllowance.compareTo(BigDecimal.ZERO) > 0
                ? effectiveRoleAllowance.add(contractAllowance)
                : contractAllowance;

        // 1. Khối Lương hợp đồng
        Map<String, Object> contractInfo = new LinkedHashMap<>();
        if (contractBase != null) {
            contractInfo.put("configured", true);
            contractInfo.put("contractBaseSalaryVnd", contractBase);
            contractInfo.put("contractAllowanceVnd", contractAllowance);
            if (contractEffectiveDate != null) contractInfo.put("effectiveDate", contractEffectiveDate.toString());
            if (decisionRef != null && !decisionRef.isBlank()) contractInfo.put("decisionReference", decisionRef);
            contractInfo.put("meaning", "Mức lương cơ bản thỏa thuận theo hợp đồng lao động (cố định theo tháng, độc lập với việc kỳ lương đã chốt phiếu lương hay chưa).");
        } else {
            contractInfo.put("configured", false);
            contractInfo.put("meaning", "Nhân sự chưa được thiết lập quyết định lương hợp đồng đã phê duyệt trên hệ thống.");
        }
        comp.put("contractSalary", contractInfo);

        // 2. Khối Phụ cấp cố định (độc lập với việc chốt phiếu lương tháng)
        Map<String, Object> allowanceInfo = new LinkedHashMap<>();
        allowanceInfo.put("effectiveMonthlyAllowanceVnd", effectiveTotalAllowance);
        allowanceInfo.put("rolePolicyAllowanceVnd", effectiveRoleAllowance);
        allowanceInfo.put("contractAllowanceVnd", contractAllowance);
        if (assignmentDomain != null) allowanceInfo.put("policyDomain", assignmentDomain);
        if (assignmentRoleLevel != null) allowanceInfo.put("roleLevel", assignmentRoleLevel);
        if (roleAllowanceInInsurance != null) allowanceInfo.put("includedInInsuranceBasis", roleAllowanceInInsurance);
        allowanceInfo.put("meaning", "Phụ cấp cố định hàng tháng theo chính sách vai trò-miền (role_compensation_policies) và hợp đồng, áp dụng độc lập với việc kỳ lương tháng đã chốt hay chưa.");
        comp.put("allowance", allowanceInfo);

        // 3. Khối Bảo hiểm & Hợp đồng lao động (từ Schema Edge + Computed Edge + GlobalFactsRegistry)
        Map<String, Object> insuranceInfo = new LinkedHashMap<>();
        Boolean hasSocial = null;
        Boolean hasHealth = null;
        Boolean hasUnemployment = null;
        if (node.getDynamicFacet("insuranceEnrollment") instanceof Map<?, ?> insMap) {
            putIfPresent(insuranceInfo, "contractKind", insMap.get("contractKind"));
            putIfPresent(insuranceInfo, "contractReference", insMap.get("contractReference"));
            putIfPresent(insuranceInfo, "contractStartDate", insMap.get("contractStartDate"));
            putIfPresent(insuranceInfo, "contractEndDate", insMap.get("contractEndDate"));
            putIfPresent(insuranceInfo, "citizenship", insMap.get("citizenship"));
            putIfPresent(insuranceInfo, "pensionRecipient", toBooleanObj(insMap.get("pensionRecipient")));
            hasSocial = toBooleanObj(insMap.get("socialInsurance"));
            hasHealth = toBooleanObj(insMap.get("healthInsurance"));
            hasUnemployment = toBooleanObj(insMap.get("unemploymentInsurance"));
            putIfPresent(insuranceInfo, "socialInsurance", hasSocial);
            putIfPresent(insuranceInfo, "healthInsurance", hasHealth);
            putIfPresent(insuranceInfo, "unemploymentInsurance", hasUnemployment);
            putIfPresent(insuranceInfo, "legalReference", insMap.get("legalReference"));

            List<String> enrolledTypes = new ArrayList<>();
            List<String> exemptTypes = new ArrayList<>();
            if (Boolean.TRUE.equals(hasSocial)) enrolledTypes.add("Bảo hiểm xã hội (BHXH)");
            else if (Boolean.FALSE.equals(hasSocial)) exemptTypes.add("Bảo hiểm xã hội (BHXH)");
            if (Boolean.TRUE.equals(hasHealth)) enrolledTypes.add("Bảo hiểm y tế (BHYT)");
            else if (Boolean.FALSE.equals(hasHealth)) exemptTypes.add("Bảo hiểm y tế (BHYT)");
            if (Boolean.TRUE.equals(hasUnemployment)) enrolledTypes.add("Bảo hiểm thất nghiệp (BHTN)");
            else if (Boolean.FALSE.equals(hasUnemployment)) exemptTypes.add("Bảo hiểm thất nghiệp (BHTN)");
            if (!enrolledTypes.isEmpty()) insuranceInfo.put("enrolledTypes", enrolledTypes);
            if (!exemptTypes.isEmpty()) insuranceInfo.put("exemptTypes", exemptTypes);
        }
        if (resolvedPolicy != null) {
            insuranceInfo.put("insuranceBasisVnd", resolvedPolicy.insuranceBasis());
            insuranceInfo.put("employeeInsuranceMonthlyVnd", resolvedPolicy.employeeInsurance());
            insuranceInfo.put("employerInsuranceMonthlyVnd", resolvedPolicy.employerInsurance());
        }

        // Gắn tỷ lệ % thật & tách riêng tiền từng quỹ BH từ GlobalFactsRegistry (0ms RAM hit)
        if (globalFactsRegistry != null) {
            SystemFactsSnapshot globalSnap = globalFactsRegistry.getSnapshot(refDate);
            StatutoryInsuranceFact insRule = globalSnap != null ? globalSnap.insuranceRule() : null;
            Long userBranchId = node.getBranchId();
            BranchWageFact branchWage = (globalSnap != null && userBranchId != null && globalSnap.branchWageByBranchId() != null)
                    ? globalSnap.branchWageByBranchId().get(userBranchId)
                    : null;
            if (insRule != null) {
                insuranceInfo.put("statutoryRates", insRule.toMap());
                BigDecimal basis = resolvedPolicy != null ? resolvedPolicy.insuranceBasis() : null;
                if (basis != null && basis.signum() > 0) {
                    BigDecimal shBasis = insRule.socialHealthMaximumBasis() != null
                            ? basis.min(insRule.socialHealthMaximumBasis()) : basis;
                    BigDecimal unempBasis = (branchWage != null && branchWage.unemploymentMaximumBasis() != null)
                            ? basis.min(branchWage.unemploymentMaximumBasis()) : basis;
                    boolean sOn = !Boolean.FALSE.equals(hasSocial);
                    boolean hOn = !Boolean.FALSE.equals(hasHealth);
                    boolean uOn = !Boolean.FALSE.equals(hasUnemployment);

                    BigDecimal empSocial = sOn ? roundVnd(shBasis.multiply(nz(insRule.employeeSocialRate()))) : BigDecimal.ZERO;
                    BigDecimal empHealth = hOn ? roundVnd(shBasis.multiply(nz(insRule.employeeHealthRate()))) : BigDecimal.ZERO;
                    BigDecimal empUnemp = uOn ? roundVnd(unempBasis.multiply(nz(insRule.employeeUnemploymentRate()))) : BigDecimal.ZERO;
                    BigDecimal erSocial = sOn ? roundVnd(shBasis.multiply(nz(insRule.employerSocialRate()))) : BigDecimal.ZERO;
                    BigDecimal erHealth = hOn ? roundVnd(shBasis.multiply(nz(insRule.employerHealthRate()))) : BigDecimal.ZERO;
                    BigDecimal erUnemp = uOn ? roundVnd(unempBasis.multiply(nz(insRule.employerUnemploymentRate()))) : BigDecimal.ZERO;

                    insuranceInfo.put("employeeMonthlyBreakdownVnd", Map.of(
                            "socialInsurance", empSocial,
                            "healthInsurance", empHealth,
                            "unemploymentInsurance", empUnemp,
                            "total", empSocial.add(empHealth).add(empUnemp)
                    ));
                    insuranceInfo.put("employerMonthlyBreakdownVnd", Map.of(
                            "socialInsurance", erSocial,
                            "healthInsurance", erHealth,
                            "unemploymentInsurance", erUnemp,
                            "total", erSocial.add(erHealth).add(erUnemp)
                    ));
                }
            }
            if (branchWage != null) {
                insuranceInfo.put("branchWageRule", branchWage.toMap());
            }
        }
        if (!insuranceInfo.isEmpty()) {
            insuranceInfo.put("meaning",
                    "Hồ sơ bảo hiểm và tỷ lệ đóng trích trực tiếp từ DB (employee_insurance_enrollments + statutory_insurance_rules + branch_wage_rules). "
                            + "Tính trên mức lương đóng bảo hiểm (lương cơ bản + phụ cấp tính BH, có áp trần), KHÔNG tính trên 'lương cơ sở'.");
            comp.put("insuranceAndContract", insuranceInfo);
        }

        // 4. Khối Hồ sơ lao động (tự động từ SchemaDrivenFacetLoader — bao gồm cả mọi cột mới thêm sau này)
        if (node.getDynamicFacet("employmentProfile") instanceof Map<?, ?> epMap && !epMap.isEmpty()) {
            comp.put("employmentProfile", epMap);
        }

        // 5. Khối Tạm ứng lương trong kỳ tháng/năm đang hỏi
        if (node.getDynamicFacet("salaryAdvances") instanceof List<?> advList && !advList.isEmpty()) {
            List<Map<String, Object>> periodAdvances = new ArrayList<>();
            long approvedTotal = 0;
            long pendingTotal = 0;
            for (Object item : advList) {
                if (!(item instanceof Map<?, ?> m)) continue;
                Integer mMonth = m.get("month") instanceof Number n ? n.intValue() : null;
                Integer mYear = m.get("year") instanceof Number n ? n.intValue() : null;
                if (Objects.equals(mMonth, month) && Objects.equals(mYear, year)) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    putIfPresent(row, "id", m.get("id"));
                    putIfPresent(row, "amount", m.get("amount"));
                    putIfPresent(row, "status", m.get("status"));
                    putIfPresent(row, "disbursementStatus", m.get("disbursementStatus"));
                    putIfPresent(row, "reason", m.get("reason"));
                    periodAdvances.add(row);
                    long amt = m.get("amount") instanceof Number n ? n.longValue() : 0L;
                    String st = m.get("status") != null ? String.valueOf(m.get("status")) : "";
                    if ("APPROVED".equalsIgnoreCase(st)) approvedTotal += amt;
                    else if ("PENDING".equalsIgnoreCase(st)) pendingTotal += amt;
                }
            }
            if (!periodAdvances.isEmpty()) {
                comp.put("salaryAdvancesInPeriod", Map.of(
                        "count", periodAdvances.size(),
                        "approvedTotalVnd", approvedTotal,
                        "pendingTotalVnd", pendingTotal,
                        "items", periodAdvances
                ));
            }
        }

        return comp;
    }

    private Map<String, Object> queryRoleAllowancePolicy(Long roleId, int roleLevel, String domain, LocalDate refDate) {
        try {
            Date sqlDate = Date.valueOf(refDate);
            if (domain != null && !domain.isBlank()) {
                List<Map<String, Object>> exact = jdbcTemplate.queryForList(
                        "SELECT id, domain, monthly_amount, included_in_insurance_basis FROM role_compensation_policies "
                                + "WHERE role_id = ? AND role_level = ? AND domain = ? AND effective_from <= ? "
                                + "AND (effective_to IS NULL OR effective_to >= ?) ORDER BY effective_from DESC LIMIT 1",
                        roleId, roleLevel, domain, sqlDate, sqlDate);
                if (!exact.isEmpty()) return exact.get(0);
            }
            List<Map<String, Object>> fallbackAll = jdbcTemplate.queryForList(
                    "SELECT id, domain, monthly_amount, included_in_insurance_basis FROM role_compensation_policies "
                            + "WHERE role_id = ? AND role_level = ? AND domain = 'ALL' AND effective_from <= ? "
                            + "AND (effective_to IS NULL OR effective_to >= ?) ORDER BY effective_from DESC LIMIT 1",
                    roleId, roleLevel, sqlDate, sqlDate);
            return fallbackAll.isEmpty() ? null : fallbackAll.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private static BigDecimal toBigDecimal(Object val) {
        if (val == null) return null;
        if (val instanceof BigDecimal bd) return bd;
        if (val instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try { return new BigDecimal(String.valueOf(val)); } catch (Exception e) { return null; }
    }

    private static void putIfPresent(Map<String, Object> target, String key, Object val) {
        if (val != null) target.put(key, val);
    }

    private static Boolean toBooleanObj(Object val) {
        if (val == null) return null;
        if (val instanceof Boolean b) return b;
        if (val instanceof Number n) return n.intValue() != 0;
        String s = String.valueOf(val).trim();
        if ("1".equals(s) || "true".equalsIgnoreCase(s)) return true;
        if ("0".equals(s) || "false".equalsIgnoreCase(s)) return false;
        return null;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private static BigDecimal roundVnd(BigDecimal v) {
        return v != null ? v.setScale(0, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    }
}
