package com.attendance.module.chatbot.engine.tool;

import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.PayrollRevisionState;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.common.PeriodInfo;
import com.attendance.module.chatbot.engine.common.PeriodLookup;
import com.attendance.module.chatbot.engine.common.ToolResponse;
import com.attendance.module.chatbot.engine.kg.KnowledgeGraphEngine;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.SubgraphAnchor;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import com.attendance.module.chatbot.engine.kg.gate.GateDecision;
import com.attendance.module.chatbot.engine.kg.gate.GraphPreQueryGatePipeline;
import com.attendance.module.chatbot.engine.kg.gate.PreQueryContext;
import com.attendance.module.chatbot.engine.kg.loader.CompensationFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.SchemaDrivenFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.SchemaDrivenFacetLoader.DisbursementLink;
import com.attendance.module.chatbot.engine.kg.loader.SchemaDrivenFacetLoader.JoinedRow;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Tool tra cứu lương cơ bản hợp đồng và phiếu lương thực nhận theo đúng kỳ {@code (month, year)} với RBAC cứng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayrollQueryTool implements ChatbotTool, DomainContextContributor {

    public static final String TOOL_NAME = "query_payroll";
    public static final String DOMAIN = "PAYROLL";

    private static final String[] CONTRACT_SALARY_PERMS = {
            "contract:salary_read", "contract:salary_propose", "salary:change_approve",
            "payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve",
            "payroll:read"
    };
    private static final String[] PAYSLIP_PERMS = {
            "payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve",
            "payroll:read"
    };
    private static final Set<PayrollRevisionState> OFFICIAL_ISSUED_STATES = Set.of(
            PayrollRevisionState.APPROVED,
            PayrollRevisionState.PAID
    );
    private static final Set<PayrollRevisionState> IN_REVIEW_STATES = Set.of(
            PayrollRevisionState.CALCULATED,
            PayrollRevisionState.VERIFIED,
            PayrollRevisionState.HR_CONFIRMED
    );

    private record ResolvedPayslip(Long revisionId, PayrollLine line, PayrollRevisionState state, boolean officiallyIssued) {}

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private ContractSalaryVersionRepository contractSalaryVersionRepository;

    @Autowired(required = false)
    private TimesheetPeriodRepository timesheetPeriodRepository;

    @Autowired(required = false)
    private PeriodLookup periodLookup;

    @Autowired(required = false)
    private PayrollRunRepository payrollRunRepository;

    @Autowired(required = false)
    private PayrollRevisionRepository payrollRevisionRepository;

    @Autowired(required = false)
    private PayrollLineRepository payrollLineRepository;

    @Autowired(required = false)
    private BankDisbursementOrderRepository bankDisbursementOrderRepository;

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

    @Autowired(required = false)
    private KnowledgeGraphEngine knowledgeGraphEngine;

    @Autowired(required = false)
    private SchemaDrivenFacetLoader schemaDrivenFacetLoader;

    @Autowired(required = false)
    private GraphPreQueryGatePipeline preQueryGatePipeline;

    @Autowired(required = false)
    private com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator workdayResolutionCoordinator;

    @Autowired(required = false)
    private com.attendance.module.leave.service.WorkingDayService workingDayService;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public boolean exposeToChatAgent() {
        return false;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi lương cơ bản / lương thực nhận / phiếu lương của chính người đang chat."
        ));
        props.put("userId", Map.of(
                "type", "integer",
                "description", "ID nhân sự cần tra cứu lương (khi hỏi theo đại từ/ngữ cảnh)."
        ));
        props.put("userName", Map.of(
                "type", "string",
                "description", "Họ tên nhân sự cần tra cứu lương (ưu tiên truyền userName khi câu hỏi nêu rõ tên người)."
        ));
        props.put("month", Map.of(
                "type", "integer",
                "description", "Tháng kỳ lương (1..12; bỏ trống mặc định tháng hiện tại)."
        ));
        props.put("year", Map.of(
                "type", "integer",
                "description", "Năm kỳ lương (vd: 2026; bỏ trống mặc định năm hiện tại)."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu tách biệt Mức lương cơ bản hợp đồng (contractSalary) và Phiếu lương / Lương thực nhận (payslip.netSalaryVnd) của 1 nhân sự theo kỳ (month, year). Có kiểm quyền RBAC cứng.",
                Map.of(
                        "type", "object",
                        "properties", props
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        User currentUser = context.getCurrentUser();
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
        Integer monthArg = support.parsePositiveInt(args.get("month"));
        Integer yearArg = support.parsePositiveInt(args.get("year"));
        int month = (monthArg != null && monthArg >= 1 && monthArg <= 12) ? monthArg : today.getMonthValue();
        int year = (yearArg != null && yearArg >= 2000 && yearArg <= 2100) ? yearArg : today.getYear();

        // Chốt chặn tập trung (dùng chung GraphPreQueryGatePipeline khi tool bị gọi trực tiếp)
        GraphPreQueryGatePipeline gatePipeline = preQueryGatePipeline != null
                ? preQueryGatePipeline : GraphPreQueryGatePipeline.defaultPipeline();
        GateDecision gateDecision = gatePipeline.evaluate(new PreQueryContext(
                DOMAIN, currentUser, today, args, null, null, month, year));
        if (!gateDecision.allowed()) {
            return support.toJson(gateDecision.toBlockedPayload(DOMAIN));
        }

        String rawScope = support.asString(args.get("scope"));
        boolean collectiveScope = "COMPANY".equalsIgnoreCase(rawScope)
                || "DEPARTMENT".equalsIgnoreCase(rawScope)
                || "BRANCH".equalsIgnoreCase(rawScope);
        ChatbotQuerySupport.TargetResolution targetRes = support.resolveTarget(
                args, currentUser, collectiveScope ? "payroll:read" : null);
        if (!targetRes.isOk()) {
            if (targetRes.isPermissionDenied()) {
                context.markPermissionDenied(targetRes.message());
            }
            return support.toJson(Map.of(
                    "status", targetRes.status(),
                    "message", targetRes.message() != null ? targetRes.message() : "Vui lòng chỉ định rõ nhân sự hoặc đơn vị cần tra cứu lương/phụ cấp."));
        }
        YearMonth requestedYm = YearMonth.of(year, month);
        YearMonth currentYm = YearMonth.from(today);
        LocalDate refDate = requestedYm.equals(currentYm) ? today : requestedYm.atEndOfMonth();

        if (targetRes.isUnit()) {
            return executeUnitCompensationStats(context, targetRes, month, year, refDate);
        }
        User target = targetRes.singleUser();

        log.info("[TOOL:query_payroll] targetUserId={} period={}/{}", target.getId(), month, year);

        boolean canReadContract = support.canAccessPrivateUserAny(target.getId(), currentUser, CONTRACT_SALARY_PERMS);
        boolean canReadPayslip = support.canAccessPrivateUserAny(target.getId(), currentUser, PAYSLIP_PERMS);

        if (!canReadContract && !canReadPayslip) {
            String deniedMsg = "Bạn không có quyền xem dữ liệu lương của nhân sự được yêu cầu.";
            context.markPermissionDenied(deniedMsg);
            return support.toJson(Map.of("status", "PERMISSION_DENIED", "message", deniedMsg));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("user", support.buildUserBrief(target));
        out.put("period", Map.of("month", month, "year", year));
        if (workdayResolutionCoordinator != null) {
            out.put("standardWorkingDays", workdayResolutionCoordinator.countNominalWorkdays(target, month, year));
        }
        if (workingDayService != null) {
            var holidaysInMonth = workingDayService.findActiveHolidaysInMonth(month, year);
            if (!holidaysInMonth.isEmpty()) {
                out.put("publicHolidaysInMonth", holidaysInMonth.stream()
                        .map(h -> Map.of(
                                "name", h.getTitle(),
                                "startDate", h.getStartDate().toString(),
                                "endDate", h.getEndDate().toString(),
                                "paidHoliday", true
                        ))
                        .toList());
            }
        }

        if (canReadContract) {
            // Hydrate trọn vẹn đãi ngộ, phụ cấp (chính sách vai trò-miền + hợp đồng), hợp đồng LĐ, bảo hiểm & hồ sơ từ KnowledgeGraphEngine
            KnowledgeGraphEngine engine = knowledgeGraphEngine != null
                    ? knowledgeGraphEngine
                    : new KnowledgeGraphEngine(null, List.of(
                            new CompensationFacetLoader(null, null, contractSalaryVersionRepository, null)));
            SubgraphAnchor anchor = new SubgraphAnchor(
                    "USER", target.getId(), null, null, null, null,
                    requestedYm.atDay(1).toString(), refDate.toString());
            MaterializedSubgraph subgraph = engine.materialize(
                    currentUser, anchor, List.of(target), requestedYm.atDay(1), refDate, refDate,
                    Set.of(CompensationFacetLoader.FACET));
            UserNodeState node = subgraph.getNode(target.getId());
            if (node != null && node.getDynamicFacet("compensation") instanceof Map<?, ?> compMap) {
                Object contractObj = compMap.get("contractSalary");
                if (contractObj instanceof Map<?, ?> cMap) {
                    out.put("contractSalary", cMap);
                    if (cMap.get("contractBaseSalaryVnd") != null) {
                        out.put("contractBaseSalaryVnd", cMap.get("contractBaseSalaryVnd"));
                    }
                }
                if (compMap.get("allowance") != null) {
                    out.put("allowance", compMap.get("allowance"));
                }
                if (compMap.get("insuranceAndContract") != null) {
                    out.put("insuranceAndContract", compMap.get("insuranceAndContract"));
                }
                if (compMap.get("employmentProfile") != null) {
                    out.put("employmentProfile", compMap.get("employmentProfile"));
                }
                if (compMap.get("salaryAdvancesInPeriod") != null) {
                    out.put("salaryAdvancesInPeriod", compMap.get("salaryAdvancesInPeriod"));
                }
            }
        }

        if (canReadPayslip) {
            Optional<ResolvedPayslip> resolvedOpt = resolvePayslipForPeriod(target.getId(), month, year);
            if (resolvedOpt.isPresent() && resolvedOpt.get().officiallyIssued()) {
                ResolvedPayslip resolved = resolvedOpt.get();
                PayrollLine line = resolved.line();
                Map<String, Object> payslip = new LinkedHashMap<>();
                payslip.put("issued", true);
                payslip.put("status", "ISSUED");
                payslip.put("revisionState", resolved.state().name());
                payslip.put("revisionStateLabel", formatRevisionState(resolved.state()));
                payslip.put("earnedBaseSalaryByWorkdaysVnd", line.getBaseSalary());
                payslip.put("baseSalaryVnd", line.getBaseSalary());
                payslip.put("allowanceVnd", line.getAllowance());
                if (line.getAllowanceNote() != null && !line.getAllowanceNote().isBlank()) {
                    payslip.put("allowanceNote", line.getAllowanceNote());
                }
                payslip.put("otSalaryVnd", line.getOtSalary());
                if (line.getInsuranceBasis() != null) {
                    payslip.put("insuranceBasisVnd", line.getInsuranceBasis());
                }
                payslip.put("employeeInsuranceVnd", line.getEmployeeInsurance());
                if (line.getEmployerInsurance() != null) {
                    payslip.put("employerInsuranceVnd", line.getEmployerInsurance());
                }
                payslip.put("deductionsVnd", line.getDeductions());
                payslip.put("advanceAmountVnd", line.getAdvanceAmount());
                payslip.put("netSalaryVnd", line.getNetSalary());

                // Giai đoạn 1 (FK-Driven LEFT JOIN N->1): đọc quy chuẩn bảo hiểm/vùng gắn trực tiếp theo FK trên payroll_lines
                if (schemaDrivenFacetLoader != null && resolved.revisionId() != null) {
                    List<JoinedRow> joinedLines = schemaDrivenFacetLoader.queryWithManyToOneJoins(
                            "payroll_lines",
                            "payroll_revision_id", resolved.revisionId(),
                            "user_id", List.of(target.getId()),
                            Set.of("statutory_insurance_rules", "branch_wage_rules",
                                    "role_compensation_policies", "employee_insurance_enrollments"));
                    if (!joinedLines.isEmpty()) {
                        JoinedRow jr = joinedLines.get(0);
                        Map<String, Object> frozenRules = new LinkedHashMap<>();
                        if (!jr.linked("statutory_insurance_rules").isEmpty()) {
                            frozenRules.put("statutoryInsuranceRule", jr.linked("statutory_insurance_rules"));
                        }
                        if (!jr.linked("branch_wage_rules").isEmpty()) {
                            frozenRules.put("branchWageRule", jr.linked("branch_wage_rules"));
                        }
                        if (!jr.linked("role_compensation_policies").isEmpty()) {
                            frozenRules.put("allowancePolicy", jr.linked("role_compensation_policies"));
                        }
                        if (!frozenRules.isEmpty()) {
                            payslip.put("linkedRuleSnapshot", frozenRules);
                        }
                    }
                }

                // Giai đoạn 2 (Dependent LEFT JOIN): bank_disbursement_orders LEFT JOIN disbursement_items theo payroll_revision_id
                Map<String, Object> disbInfo = resolveIndividualDisbursement(resolved.revisionId(), target.getId());
                boolean isPaid = resolved.state() == PayrollRevisionState.PAID
                        || (disbInfo != null && ("SUCCESS".equals(disbInfo.get("itemStatus"))
                        || "SUCCESS".equals(disbInfo.get("status"))));
                payslip.put("isPaid", isPaid);
                payslip.put("paymentStatus", isPaid ? "PAID" : "NOT_PAID_YET");
                if (disbInfo != null) {
                    payslip.put("disbursementOrder", disbInfo);
                    String orderLbl = String.valueOf(disbInfo.getOrDefault("statusLabel", "Chưa xác định"));
                    String itemLbl = disbInfo.get("itemStatusLabel") != null
                            ? " (khoản chi cá nhân: " + disbInfo.get("itemStatusLabel") + ")" : "";
                    payslip.put("paymentStatusLabel", isPaid
                            ? "Đã chi trả thành công qua ngân hàng"
                            : "Chưa chi trả qua ngân hàng — Lệnh chi " + disbInfo.get("orderCode")
                            + " đang ở trạng thái: " + orderLbl + itemLbl);
                } else {
                    payslip.put("paymentStatusLabel", isPaid
                            ? "Đã chi trả thành công"
                            : "Chưa chi trả qua ngân hàng (Bảng lương đã phê duyệt nhưng chưa có lệnh chi hoàn tất)");
                }
                payslip.put("meaning", isPaid
                        ? "Phiếu lương đã phát hành và đã chi trả thành công. netSalaryVnd là lương thực nhận."
                        : "Phiếu lương đã phê duyệt/phát hành (revisionState=" + resolved.state().name()
                        + ") NHƯNG CHƯA CHI TRẢ QUA NGÂN HÀNG (isPaid=false). TUYỆT ĐỐI KHÔNG nói 'đã chi trả'; phải nêu rõ trạng thái lệnh chi trong paymentStatusLabel.");
                out.put("payslip", payslip);
            } else if (resolvedOpt.isPresent()) {
                ResolvedPayslip resolved = resolvedOpt.get();
                PayrollLine line = resolved.line();
                Map<String, Object> payslip = new LinkedHashMap<>();
                payslip.put("issued", false);
                payslip.put("status", "IN_REVIEW");
                payslip.put("revisionState", resolved.state().name());
                payslip.put("provisionalEarnedBaseSalaryVnd", line.getBaseSalary());
                payslip.put("provisionalNetSalaryVnd", line.getNetSalary());
                payslip.put("note", "Bảng lương kỳ " + month + "/" + year + " đang trong quy trình thẩm tra/phê duyệt (" + resolved.state().name() + "), chưa phát hành phiếu lương thực nhận chính thức.");
                out.put("payslip", payslip);
            } else {
                boolean isPastMonth = requestedYm.isBefore(currentYm);
                out.put("payslip", Map.of(
                        "issued", false,
                        "status", "NOT_ISSUED",
                        "note", (isPastMonth
                                ? "Chưa có phiếu lương được chốt/phát hành trên hệ thống cho kỳ " + month + "/" + year + "."
                                : "Đang trong chu kỳ tính công tháng " + month + "/" + year + ", chưa chốt phiếu lương.")
                                + " Chưa có số lương thực nhận (Net). KHÔNG dùng mức lương cơ bản hợp đồng thay cho lương thực nhận."
                ));
                if (domainContextCoordinator != null) {
                    Map<String, Object> linked = domainContextCoordinator.resolveCausalPreconditions(
                            context,
                            DOMAIN,
                            Map.of(
                                    DomainContextRequest.KEY_USER_ID, target.getId(),
                                    DomainContextRequest.KEY_MONTH, month,
                                    DomainContextRequest.KEY_YEAR, year));
                    if (!linked.isEmpty()) {
                        out.put("linkedDomainContext", linked);
                    }
                }
            }
        } else {
            out.put("payslip", Map.of(
                    "issued", false,
                    "status", "RESTRICTED",
                    "note", "Tài khoản của bạn có quyền xem mức lương cơ bản hợp đồng nhưng không có quyền xem chi tiết phiếu lương thực nhận của nhân sự này."
            ));
        }

        PeriodInfo periodInfo = periodLookup != null
                ? periodLookup.payrollPeriod(month, year)
                : PeriodInfo.open(null);
        if (periodInfo.dbStatus() != null) {
            out.put("payrollPeriodStatus", periodInfo.dbStatus());
        }
        ToolResponse response = (!periodInfo.exists() && out.containsKey("contractBaseSalaryVnd"))
                ? ToolResponse.ready(out)
                : ToolResponse.from(periodInfo, out);

        String json = support.toJson(response.toMap());
        context.addDatabaseFact(json);
        return json;
    }

    @SuppressWarnings("unchecked")
    private String executeUnitCompensationStats(
            ToolExecutionContext context,
            ChatbotQuerySupport.TargetResolution resolved,
            int month,
            int year,
            LocalDate refDate) {
        List<User> unitUsers = resolved.unitUsers();
        if (unitUsers == null || unitUsers.isEmpty()) {
            return support.toJson(Map.of("status", "EMPTY", "message", "Không có nhân sự nào trong phạm vi được yêu cầu."));
        }
        KnowledgeGraphEngine engine = knowledgeGraphEngine != null
                ? knowledgeGraphEngine
                : new KnowledgeGraphEngine(null, List.of(
                        new CompensationFacetLoader(null, null, contractSalaryVersionRepository, null)));
        YearMonth ym = YearMonth.of(year, month);
        SubgraphAnchor anchor = new SubgraphAnchor(
                resolved.unitScope(), null, resolved.departmentId(), null, resolved.branchId(), null,
                ym.atDay(1).toString(), refDate.toString());
        MaterializedSubgraph subgraph = engine.materialize(
                context.getCurrentUser(), anchor, unitUsers, ym.atDay(1), refDate, refDate,
                Set.of(CompensationFacetLoader.FACET));

        // Nạp bảng lương thực tế kỳ (month, year) bằng 1 batch query duy nhất
        Optional<PayrollRevision> revOpt = resolveBestRevisionForPeriod(month, year);
        Map<Long, PayrollLine> lineByUserId = new HashMap<>();
        if (revOpt.isPresent() && payrollLineRepository != null) {
            List<PayrollLine> lines = payrollLineRepository.findByPayrollRevisionIdAndUserIdIn(
                    revOpt.get().getId(), subgraph.userIds());
            if (lines != null) {
                for (PayrollLine l : lines) {
                    if (l != null && l.getUserId() != null) {
                        lineByUserId.put(l.getUserId(), l);
                    }
                }
            }
        }

        BigDecimal totalContractBase = BigDecimal.ZERO;
        BigDecimal totalPolicyAllowance = BigDecimal.ZERO;
        BigDecimal totalEarnedBase = BigDecimal.ZERO;
        BigDecimal totalPayrollAllowance = BigDecimal.ZERO;
        BigDecimal totalOt = BigDecimal.ZERO;
        BigDecimal totalEmpIns = BigDecimal.ZERO;
        BigDecimal totalErIns = BigDecimal.ZERO;
        BigDecimal totalDeductions = BigDecimal.ZERO;
        BigDecimal totalAdvance = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;

        Map<String, DeptPayrollBucket> deptBuckets = new LinkedHashMap<>();
        List<Map<String, Object>> people = new ArrayList<>(subgraph.size());

        for (UserNodeState node : subgraph.allNodes()) {
            String deptKey = node.getDepartmentName() != null ? node.getDepartmentName() : "Chưa xếp phòng";
            DeptPayrollBucket bucket = deptBuckets.computeIfAbsent(deptKey, k -> new DeptPayrollBucket(node.getDepartmentId(), k));
            bucket.employees++;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", node.getUserId());
            row.put("fullName", node.getFullName());
            if (node.getJobTitle() != null) row.put("jobTitle", node.getJobTitle());
            row.put("departmentName", deptKey);
            if (node.getBranchName() != null) row.put("branchName", node.getBranchName());

            if (node.getDynamicFacet("compensation") instanceof Map<?, ?> comp) {
                if (comp.get("contractSalary") instanceof Map<?, ?> cMap
                        && cMap.get("contractBaseSalaryVnd") instanceof BigDecimal base) {
                    row.put("contractBaseSalaryVnd", base);
                    totalContractBase = totalContractBase.add(base);
                    bucket.contractBase = bucket.contractBase.add(base);
                }
                if (comp.get("allowance") instanceof Map<?, ?> aMap
                        && aMap.get("effectiveMonthlyAllowanceVnd") instanceof BigDecimal allow) {
                    row.put("policyAllowanceVnd", allow);
                    totalPolicyAllowance = totalPolicyAllowance.add(allow);
                    bucket.policyAllowance = bucket.policyAllowance.add(allow);
                }
            }

            PayrollLine line = lineByUserId.get(node.getUserId());
            if (line != null) {
                BigDecimal earnedBase = nz(line.getBaseSalary());
                BigDecimal allow = nz(line.getAllowance());
                BigDecimal ot = nz(line.getOtSalary());
                BigDecimal empIns = nz(line.getEmployeeInsurance());
                BigDecimal erIns = nz(line.getEmployerInsurance());
                BigDecimal ded = nz(line.getDeductions());
                BigDecimal adv = nz(line.getAdvanceAmount());
                BigDecimal net = nz(line.getNetSalary());
                BigDecimal gross = earnedBase.add(allow).add(ot);
                BigDecimal erCost = gross.add(erIns);

                totalEarnedBase = totalEarnedBase.add(earnedBase);
                totalPayrollAllowance = totalPayrollAllowance.add(allow);
                totalOt = totalOt.add(ot);
                totalEmpIns = totalEmpIns.add(empIns);
                totalErIns = totalErIns.add(erIns);
                totalDeductions = totalDeductions.add(ded);
                totalAdvance = totalAdvance.add(adv);
                totalNet = totalNet.add(net);

                bucket.gross = bucket.gross.add(gross);
                bucket.net = bucket.net.add(net);
                bucket.empIns = bucket.empIns.add(empIns);
                bucket.erIns = bucket.erIns.add(erIns);
                bucket.erCost = bucket.erCost.add(erCost);

                row.put("earnedBaseSalaryVnd", earnedBase);
                row.put("payrollAllowanceVnd", allow);
                if (ot.compareTo(BigDecimal.ZERO) > 0) row.put("otSalaryVnd", ot);
                row.put("grossSalaryVnd", gross);
                row.put("employeeInsuranceVnd", empIns);
                row.put("employerInsuranceVnd", erIns);
                row.put("netSalaryVnd", net);
                row.put("employerCostVnd", erCost);
            }
            people.add(row);
        }

        // Tầng 1: Định mức hợp đồng & chính sách cố định (100% công chuẩn)
        Map<String, Object> contractCompensation = new LinkedHashMap<>();
        contractCompensation.put("totalEmployees", subgraph.size());
        contractCompensation.put("totalContractBaseSalaryVnd", totalContractBase);
        contractCompensation.put("totalPolicyAllowanceVnd", totalPolicyAllowance);
        contractCompensation.put("totalContractPlusAllowanceVnd", totalContractBase.add(totalPolicyAllowance));
        contractCompensation.put("meaning", "Tổng định mức lương cơ bản theo hợp đồng và phụ cấp chính sách cố định (tính cho 100% ngày công chuẩn, chưa trừ thiếu công, bảo hiểm hay tạm ứng).");

        // Tầng 2: Bảng lương thực tế kỳ (month, year)
        Map<String, Object> periodPayroll = new LinkedHashMap<>();
        if (revOpt.isPresent() && !lineByUserId.isEmpty()) {
            PayrollRevision rev = revOpt.get();
            boolean officiallyApproved = OFFICIAL_ISSUED_STATES.contains(rev.getState());
            BigDecimal totalGross = totalEarnedBase.add(totalPayrollAllowance).add(totalOt);
            BigDecimal totalEmployerCost = totalGross.add(totalErIns);

            periodPayroll.put("available", true);
            periodPayroll.put("officiallyApproved", officiallyApproved);
            periodPayroll.put("revisionNumber", rev.getRevisionNumber());
            periodPayroll.put("revisionState", rev.getState().name());
            periodPayroll.put("revisionStateLabel", formatRevisionState(rev.getState()));
            periodPayroll.put("employeeCount", lineByUserId.size());
            periodPayroll.put("totalEarnedBaseSalaryVnd", totalEarnedBase);
            periodPayroll.put("totalPayrollAllowanceVnd", totalPayrollAllowance);
            periodPayroll.put("totalOtSalaryVnd", totalOt);
            periodPayroll.put("totalGrossSalaryVnd", totalGross);
            periodPayroll.put("totalEmployeeInsuranceVnd", totalEmpIns);
            periodPayroll.put("totalEmployerInsuranceVnd", totalErIns);
            periodPayroll.put("totalDeductionsVnd", totalDeductions);
            periodPayroll.put("totalAdvanceAmountVnd", totalAdvance);
            periodPayroll.put("totalNetPayableVnd", totalNet);
            periodPayroll.put("totalEmployerCostVnd", totalEmployerCost);
            periodPayroll.put("meaning", "Phân biệt rõ 3 con số của bảng lương kỳ: "
                    + "(1) totalNetPayableVnd là tổng lương thực nhận chuyển khoản cho nhân sự (khớp lệnh chi ngân hàng); "
                    + "(2) totalGrossSalaryVnd là tổng thu nhập gộp theo ngày công thực tế (trước khi trừ BH NLĐ và tạm ứng); "
                    + "(3) totalEmployerCostVnd là tổng chi phí lương thực tế công ty phải chi trả (Gross + bảo hiểm phần doanh nghiệp đóng).");
        } else {
            periodPayroll.put("available", false);
            periodPayroll.put("officiallyApproved", false);
            periodPayroll.put("note", "Chưa có bảng lương kỳ " + month + "/" + year + " được tính/phê duyệt trên hệ thống.");
        }

        // Tầng 3: Lệnh chi ngân hàng (nếu phạm vi toàn công ty và đã xuất lệnh chi từ bản lương)
        Map<String, Object> disbursementInfo = null;
        if ("COMPANY".equalsIgnoreCase(resolved.unitScope())
                && revOpt.isPresent()
                && bankDisbursementOrderRepository != null) {
            Optional<BankDisbursementOrder> orderOpt = bankDisbursementOrderRepository.findByPayrollRevisionId(revOpt.get().getId());
            if (orderOpt.isPresent()) {
                BankDisbursementOrder order = orderOpt.get();
                disbursementInfo = new LinkedHashMap<>();
                disbursementInfo.put("orderCode", order.getOrderCode());
                disbursementInfo.put("bankProvider", order.getBankProvider());
                disbursementInfo.put("status", order.getStatus() != null ? order.getStatus().name() : null);
                disbursementInfo.put("statusLabel", formatDisbursementStatus(order.getStatus()));
                disbursementInfo.put("totalAmountVnd", order.getTotalAmount());
                disbursementInfo.put("totalRecipients", order.getTotalRecipients());
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("scope", resolved.unitScope());
        out.put("period", Map.of("month", month, "year", year));
        out.put("contractCompensation", contractCompensation);
        out.put("periodPayroll", periodPayroll);
        if (disbursementInfo != null) {
            out.put("disbursementOrder", disbursementInfo);
        }
        // Giữ khóa tóm tắt gọn tương thích ngược
        Map<String, Object> unitSummary = new LinkedHashMap<>();
        unitSummary.put("totalEmployees", subgraph.size());
        unitSummary.put("totalContractBaseSalaryVnd", totalContractBase);
        unitSummary.put("totalMonthlyAllowanceVnd", totalPolicyAllowance);
        if (Boolean.TRUE.equals(periodPayroll.get("available"))) {
            unitSummary.put("totalGrossSalaryVnd", periodPayroll.get("totalGrossSalaryVnd"));
            unitSummary.put("totalNetPayableVnd", totalNet);
            unitSummary.put("totalEmployeeInsuranceVnd", totalEmpIns);
            unitSummary.put("totalEmployerInsuranceVnd", totalErIns);
            unitSummary.put("totalEmployerCostVnd", periodPayroll.get("totalEmployerCostVnd"));
        }
        out.put("unitSummary", unitSummary);
        if (deptBuckets.size() > 1) {
            out.put("departmentBreakdown", deptBuckets.values().stream()
                    .map(DeptPayrollBucket::toMap)
                    .toList());
        }
        out.put("employees", people);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    private Optional<PayrollRevision> resolveBestRevisionForPeriod(int month, int year) {
        if (timesheetPeriodRepository == null || payrollRunRepository == null || payrollRevisionRepository == null) {
            return Optional.empty();
        }
        var periodOpt = timesheetPeriodRepository.findByMonthAndYear(month, year);
        if (periodOpt.isEmpty()) {
            return Optional.empty();
        }
        List<PayrollRevision> candidates = payrollRunRepository
                .findByTimesheetPeriodIdOrderByCreatedAtDesc(periodOpt.get().getId())
                .stream()
                .flatMap(run -> payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(run.getId()).stream())
                .filter(rev -> rev != null && rev.getState() != null
                        && rev.getState() != PayrollRevisionState.INVALIDATED
                        && rev.getState() != PayrollRevisionState.DRAFT)
                .toList();
        for (PayrollRevision rev : candidates) {
            if (OFFICIAL_ISSUED_STATES.contains(rev.getState())) {
                return Optional.of(rev);
            }
        }
        for (PayrollRevision rev : candidates) {
            if (IN_REVIEW_STATES.contains(rev.getState())) {
                return Optional.of(rev);
            }
        }
        return Optional.empty();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private static String formatRevisionState(PayrollRevisionState state) {
        if (state == null) return "Chưa xác định";
        return switch (state) {
            case APPROVED -> "Đã phê duyệt";
            case PAID -> "Đã chi trả";
            case HR_CONFIRMED -> "HR đã xác nhận (chờ Giám đốc duyệt)";
            case VERIFIED -> "Đã thẩm tra (chờ HR xác nhận)";
            case CALCULATED -> "Đã tính toán (chờ thẩm tra)";
            case DRAFT -> "Bản nháp";
            case INVALIDATED -> "Đã hủy hiệu lực";
        };
    }

    private Map<String, Object> resolveIndividualDisbursement(Long revisionId, Long userId) {
        if (revisionId == null) return null;
        if (schemaDrivenFacetLoader != null) {
            Map<Long, List<DisbursementLink>> linksByRev = schemaDrivenFacetLoader.queryDisbursementLinks(
                    List.of(revisionId), userId != null ? List.of(userId) : List.of());
            List<DisbursementLink> links = linksByRev.getOrDefault(revisionId, List.of());
            if (!links.isEmpty()) {
                DisbursementLink link = links.get(0);
                Map<String, Object> dm = new LinkedHashMap<>();
                dm.put("orderCode", link.orderCode());
                dm.put("status", link.orderStatus());
                dm.put("statusLabel", formatDisbursementStatusName(link.orderStatus()));
                if (link.itemStatus() != null) {
                    dm.put("itemStatus", link.itemStatus());
                    dm.put("itemStatusLabel", formatDisbursementItemStatus(link.itemStatus()));
                }
                if (link.failureReason() != null && !link.failureReason().isBlank()) {
                    dm.put("failureReason", link.failureReason());
                }
                return dm;
            }
        }
        if (bankDisbursementOrderRepository != null) {
            Optional<BankDisbursementOrder> orderOpt = bankDisbursementOrderRepository.findByPayrollRevisionId(revisionId);
            if (orderOpt.isPresent()) {
                BankDisbursementOrder latest = orderOpt.get();
                Map<String, Object> dm = new LinkedHashMap<>();
                dm.put("orderCode", latest.getOrderCode());
                dm.put("status", latest.getStatus() != null ? latest.getStatus().name() : null);
                dm.put("statusLabel", formatDisbursementStatus(latest.getStatus()));
                return dm;
            }
        }
        return null;
    }

    private static String formatDisbursementStatusName(String statusName) {
        if (statusName == null) return "Chưa xác định";
        try {
            return formatDisbursementStatus(DisbursementOrderStatus.valueOf(statusName));
        } catch (Exception e) {
            return statusName;
        }
    }

    private static String formatDisbursementItemStatus(String itemStatus) {
        if (itemStatus == null) return "Chưa xác định";
        return switch (itemStatus.toUpperCase(Locale.ROOT)) {
            case "RESERVED" -> "Đã giữ tiền (chờ ký & xuất lệnh)";
            case "EXPORTED" -> "Đã xuất lệnh sang ngân hàng";
            case "SUCCESS" -> "Đã chi trả thành công";
            case "FAILED" -> "Chi trả thất bại";
            default -> itemStatus;
        };
    }

    private static String formatDisbursementStatus(DisbursementOrderStatus status) {
        if (status == null) return "Chưa xác định";
        return switch (status) {
            case DRAFT -> "Nháp chờ ký duyệt";
            case SIGNED -> "Đã ký duyệt chờ xuất ngân hàng";
            case EXPORTED_PENDING_RECONCILIATION -> "Đã xuất UNC chờ đối soát";
            case PROCESSING -> "Đang xử lý thanh toán";
            case SUCCESS -> "Đã chi trả thành công";
            case FAILED -> "Đối soát thất bại";
        };
    }

    private static class DeptPayrollBucket {
        final Long departmentId;
        final String departmentName;
        int employees;
        BigDecimal contractBase = BigDecimal.ZERO;
        BigDecimal policyAllowance = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal empIns = BigDecimal.ZERO;
        BigDecimal erIns = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal erCost = BigDecimal.ZERO;

        DeptPayrollBucket(Long departmentId, String departmentName) {
            this.departmentId = departmentId;
            this.departmentName = departmentName;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            if (departmentId != null) m.put("departmentId", departmentId);
            m.put("departmentName", departmentName);
            m.put("totalEmployees", employees);
            m.put("contractBaseSalaryVnd", contractBase);
            m.put("policyAllowanceVnd", policyAllowance);
            if (gross.compareTo(BigDecimal.ZERO) > 0 || net.compareTo(BigDecimal.ZERO) > 0) {
                m.put("grossSalaryVnd", gross);
                m.put("employeeInsuranceVnd", empIns);
                m.put("employerInsuranceVnd", erIns);
                m.put("netPayableVnd", net);
                m.put("employerCostVnd", erCost);
            }
            return m;
        }
    }

    private Optional<ResolvedPayslip> resolvePayslipForPeriod(Long userId, int month, int year) {
        if (userId == null || timesheetPeriodRepository == null || payrollRunRepository == null
                || payrollRevisionRepository == null || payrollLineRepository == null) {
            return Optional.empty();
        }
        var periodOpt = timesheetPeriodRepository.findByMonthAndYear(month, year);
        if (periodOpt.isEmpty()) {
            return Optional.empty();
        }
        List<PayrollRevision> candidateRevisions = payrollRunRepository
                .findByTimesheetPeriodIdOrderByCreatedAtDesc(periodOpt.get().getId())
                .stream()
                .flatMap(run -> payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(run.getId()).stream())
                .filter(rev -> rev != null && rev.getState() != null
                        && rev.getState() != PayrollRevisionState.INVALIDATED
                        && rev.getState() != PayrollRevisionState.DRAFT)
                .toList();

        for (PayrollRevision rev : candidateRevisions) {
            if (OFFICIAL_ISSUED_STATES.contains(rev.getState())) {
                Optional<PayrollLine> lineOpt = payrollLineRepository.findByPayrollRevisionIdAndUserId(rev.getId(), userId);
                if (lineOpt.isPresent()) {
                    return Optional.of(new ResolvedPayslip(rev.getId(), lineOpt.get(), rev.getState(), true));
                }
            }
        }
        for (PayrollRevision rev : candidateRevisions) {
            if (IN_REVIEW_STATES.contains(rev.getState())) {
                Optional<PayrollLine> lineOpt = payrollLineRepository.findByPayrollRevisionIdAndUserId(rev.getId(), userId);
                if (lineOpt.isPresent()) {
                    return Optional.of(new ResolvedPayslip(rev.getId(), lineOpt.get(), rev.getState(), false));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public String domain() {
        return DOMAIN;
    }

    @Override
    public Set<String> requiredInputKeys() {
        return Set.of(
                DomainContextRequest.KEY_USER_ID,
                DomainContextRequest.KEY_MONTH,
                DomainContextRequest.KEY_YEAR
        );
    }

    @Override
    public String requiredPermission() {
        return "payroll:read";
    }

    @Override
    public Set<String> enrichesDomains() {
        return Set.of();
    }

    @Override
    public int causalOrder() {
        return 40;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> contribute(DomainContextRequest request) {
        if (request == null || request.executionContext() == null) {
            return Optional.empty();
        }
        Long targetUserId = request.getLong(DomainContextRequest.KEY_USER_ID);
        Integer month = request.getInt(DomainContextRequest.KEY_MONTH);
        Integer year = request.getInt(DomainContextRequest.KEY_YEAR);
        if (targetUserId == null || month == null || year == null) {
            return Optional.empty();
        }
        User currentUser = request.executionContext().getCurrentUser();
        if (!support.canAccessPrivateUserAny(targetUserId, currentUser, PAYSLIP_PERMS)) {
            return Optional.empty();
        }
        Optional<ResolvedPayslip> resolvedOpt = resolvePayslipForPeriod(targetUserId, month, year);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("period", String.format("%02d/%d", month, year));
        boolean issued = resolvedOpt.isPresent() && resolvedOpt.get().officiallyIssued();
        summary.put("payslipIssued", issued);
        if (issued && resolvedOpt.get().line().getNetSalary() != null) {
            summary.put("netSalaryVnd", resolvedOpt.get().line().getNetSalary());
        }
        return Optional.of(summary);
    }
}
