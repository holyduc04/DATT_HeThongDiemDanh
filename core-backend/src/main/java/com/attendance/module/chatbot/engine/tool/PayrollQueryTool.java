package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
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
 * Tool tra cứu lương cơ bản và phiếu lương theo đúng kỳ {@code (month, year)} với RBAC cứng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayrollQueryTool implements ChatbotTool, DomainContextContributor {

    public static final String TOOL_NAME = "query_payroll";
    public static final String DOMAIN = "PAYROLL";

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private ContractSalaryVersionRepository contractSalaryVersionRepository;

    @Autowired(required = false)
    private TimesheetPeriodRepository timesheetPeriodRepository;

    @Autowired(required = false)
    private PayrollRunRepository payrollRunRepository;

    @Autowired(required = false)
    private PayrollRevisionRepository payrollRevisionRepository;

    @Autowired(required = false)
    private PayrollLineRepository payrollLineRepository;

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

    @Autowired(required = false)
    private com.attendance.module.leave.service.WorkingDayService workingDayService;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi lương / phiếu lương của chính người đang chat."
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
                "Tra cứu mức lương cơ bản hợp đồng và phiếu lương chi tiết của 1 nhân sự theo kỳ (month, year). Có kiểm quyền RBAC cứng.",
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
        boolean self = support.asBoolean(args.get("self"));
        Long userId = support.parsePositiveLong(args.get("userId"));
        String userName = support.asString(args.get("userName"));
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
        Integer monthArg = support.parsePositiveInt(args.get("month"));
        Integer yearArg = support.parsePositiveInt(args.get("year"));
        int month = (monthArg != null && monthArg >= 1 && monthArg <= 12) ? monthArg : today.getMonthValue();
        int year = (yearArg != null && yearArg >= 2000 && yearArg <= 2100) ? yearArg : today.getYear();

        Optional<User> targetOpt = support.resolveTargetUser(userId, self, userName, currentUser);
        if (targetOpt.isEmpty()) {
            return support.toJson(Map.of("status", "EMPTY", "message", "Không tìm thấy nhân sự phù hợp."));
        }
        User target = targetOpt.get();

        log.info("[TOOL:query_payroll] targetUserId={} period={}/{}", target.getId(), month, year);

        if (!support.canAccessPrivateUser(target.getId(), currentUser, "payroll:read")) {
            String deniedMsg = "Bạn không có quyền xem dữ liệu lương của nhân sự được yêu cầu.";
            context.markPermissionDenied(deniedMsg);
            return support.toJson(Map.of("status", "PERMISSION_DENIED", "message", deniedMsg));
        }

        LocalDate refDate = LocalDate.of(year, month, 1);
        BigDecimal contractBase = resolveBaseSalary(target, refDate);
        Optional<PayrollLine> lineOpt = findLatestPayrollLine(target.getId(), month, year);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("user", support.buildUserBrief(target));
        out.put("period", Map.of("month", month, "year", year));
        int standardWorkingDays = workingDayService != null
                ? workingDayService.countWorkingDaysInMonth(month, year)
                : 22;
        out.put("standardWorkingDays", standardWorkingDays);
        if (workingDayService != null) {
            var holidaysInMonth = workingDayService.findActiveHolidaysInMonth(month, year);
            if (!holidaysInMonth.isEmpty()) {
                out.put("publicHolidaysInMonth", holidaysInMonth.stream()
                        .map(h -> Map.of(
                                "name", h.getHolidayName(),
                                "startDate", h.getStartDate().toString(),
                                "endDate", h.getEndDate().toString(),
                                "paidHoliday", true
                        ))
                        .toList());
            }
        }
        if (contractBase != null) {
            out.put("contractBaseSalaryVnd", contractBase);
        }

        if (lineOpt.isPresent()) {
            PayrollLine line = lineOpt.get();
            Map<String, Object> payslip = new LinkedHashMap<>();
            payslip.put("issued", true);
            payslip.put("baseSalaryVnd", line.getBaseSalary());
            payslip.put("allowanceVnd", line.getAllowance());
            payslip.put("otSalaryVnd", line.getOtSalary());
            payslip.put("deductionsVnd", line.getDeductions());
            payslip.put("advanceAmountVnd", line.getAdvanceAmount());
            payslip.put("netSalaryVnd", line.getNetSalary());
            out.put("payslip", payslip);
        } else {
            YearMonth ym = YearMonth.of(year, month);
            boolean isPastMonth = ym.isBefore(YearMonth.from(today));
            out.put("payslip", Map.of(
                    "issued", false,
                    "note", isPastMonth
                            ? "Chưa có phiếu lương được chốt/phát hành trên hệ thống cho kỳ " + month + "/" + year + "."
                            : "Đang trong chu kỳ tính công tháng " + month + "/" + year + ", chưa chốt phiếu lương."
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

        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    private BigDecimal resolveBaseSalary(User user, LocalDate date) {
        if (contractSalaryVersionRepository != null) {
            List<ContractSalaryVersion> versions = contractSalaryVersionRepository.findEffectiveApproved(user.getId(), date);
            if (versions != null && !versions.isEmpty() && versions.get(0).getBaseSalary() != null) {
                return versions.get(0).getBaseSalary();
            }
        }
        return user.getBaseSalary() != null ? BigDecimal.valueOf(user.getBaseSalary()) : null;
    }

    private Optional<PayrollLine> findLatestPayrollLine(Long userId, int month, int year) {
        if (userId == null || timesheetPeriodRepository == null || payrollRunRepository == null
                || payrollRevisionRepository == null || payrollLineRepository == null) {
            return Optional.empty();
        }
        return timesheetPeriodRepository.findByMonthAndYear(month, year)
                .flatMap(period -> payrollRunRepository.findByTimesheetPeriodIdOrderByCreatedAtDesc(period.getId()).stream()
                        .flatMap(run -> payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(run.getId()).stream())
                        .map(rev -> payrollLineRepository.findByPayrollRevisionIdAndUserId(rev.getId(), userId))
                        .filter(Optional::isPresent)
                        .map(Optional::get)
                        .findFirst());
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
        if (!support.canAccessPrivateUser(targetUserId, currentUser, "payroll:read")) {
            return Optional.empty();
        }
        Optional<PayrollLine> lineOpt = findLatestPayrollLine(targetUserId, month, year);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("period", String.format("%02d/%d", month, year));
        summary.put("payslipIssued", lineOpt.isPresent());
        lineOpt.ifPresent(line -> {
            if (line.getNetSalary() != null) {
                summary.put("netSalaryVnd", line.getNetSalary());
            }
        });
        return Optional.of(summary);
    }
}
