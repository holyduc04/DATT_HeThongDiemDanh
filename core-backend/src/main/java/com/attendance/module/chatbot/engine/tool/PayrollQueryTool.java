package com.attendance.module.chatbot.engine.tool;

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
import com.attendance.module.chatbot.engine.kg.loader.CompensationFacetLoader;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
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

    private record ResolvedPayslip(PayrollLine line, PayrollRevisionState state, boolean officiallyIssued) {}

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
    private DomainContextCoordinator domainContextCoordinator;

    @Autowired(required = false)
    private KnowledgeGraphEngine knowledgeGraphEngine;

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
                payslip.put("earnedBaseSalaryByWorkdaysVnd", line.getBaseSalary());
                payslip.put("baseSalaryVnd", line.getBaseSalary());
                payslip.put("allowanceVnd", line.getAllowance());
                payslip.put("otSalaryVnd", line.getOtSalary());
                payslip.put("employeeInsuranceVnd", line.getEmployeeInsurance());
                payslip.put("deductionsVnd", line.getDeductions());
                payslip.put("advanceAmountVnd", line.getAdvanceAmount());
                payslip.put("netSalaryVnd", line.getNetSalary());
                payslip.put("meaning", "netSalaryVnd là lương thực nhận (thực lĩnh) sau khi tính theo ngày công thực tế, cộng phụ cấp/OT và trừ bảo hiểm, khấu trừ, tạm ứng.");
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

        BigDecimal totalBase = BigDecimal.ZERO;
        BigDecimal totalAllowance = BigDecimal.ZERO;
        List<Map<String, Object>> people = new ArrayList<>();
        for (UserNodeState node : subgraph.allNodes()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", node.getUserId());
            row.put("fullName", node.getFullName());
            if (node.getJobTitle() != null) row.put("jobTitle", node.getJobTitle());
            if (node.getDepartmentName() != null) row.put("departmentName", node.getDepartmentName());
            if (node.getBranchName() != null) row.put("branchName", node.getBranchName());
            if (node.getDynamicFacet("compensation") instanceof Map<?, ?> comp) {
                if (comp.get("contractSalary") instanceof Map<?, ?> cMap && cMap.get("contractBaseSalaryVnd") instanceof BigDecimal base) {
                    row.put("contractBaseSalaryVnd", base);
                    totalBase = totalBase.add(base);
                }
                if (comp.get("allowance") instanceof Map<?, ?> aMap && aMap.get("effectiveMonthlyAllowanceVnd") instanceof BigDecimal allow) {
                    row.put("effectiveMonthlyAllowanceVnd", allow);
                    totalAllowance = totalAllowance.add(allow);
                }
            }
            people.add(row);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("scope", resolved.unitScope());
        out.put("period", Map.of("month", month, "year", year));
        out.put("unitSummary", Map.of(
                "totalEmployees", subgraph.size(),
                "totalContractBaseSalaryVnd", totalBase,
                "totalMonthlyAllowanceVnd", totalAllowance
        ));
        out.put("employees", people);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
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
                    return Optional.of(new ResolvedPayslip(lineOpt.get(), rev.getState(), true));
                }
            }
        }
        for (PayrollRevision rev : candidateRevisions) {
            if (IN_REVIEW_STATES.contains(rev.getState())) {
                Optional<PayrollLine> lineOpt = payrollLineRepository.findByPayrollRevisionIdAndUserId(rev.getId(), userId);
                if (lineOpt.isPresent()) {
                    return Optional.of(new ResolvedPayslip(lineOpt.get(), rev.getState(), false));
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
