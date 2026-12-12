package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.enums.PayrollRevisionState;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Component
public class PayrollDomainAttributeProvider implements DomainAttributeProvider {

    private final ContractSalaryVersionRepository contractSalaryVersionRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private TimesheetPeriodRepository timesheetPeriodRepository;
    @Autowired(required = false)
    private PayrollRunRepository payrollRunRepository;
    @Autowired(required = false)
    private PayrollRevisionRepository payrollRevisionRepository;
    @Autowired(required = false)
    private PayrollLineRepository payrollLineRepository;
    @Autowired(required = false)
    private WorkingDayService workingDayService;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.BASE_SALARY,
            AttributeKey.NET_SALARY,
            AttributeKey.PAYSLIP_SUMMARY,
            AttributeKey.STANDARD_WORKING_DAYS
    );

    private static final Set<PayrollRevisionState> OFFICIAL_ISSUED_STATES = Set.of(
            PayrollRevisionState.APPROVED,
            PayrollRevisionState.PAID
    );

    private record ResolvedLine(PayrollLine line, PayrollRevisionState state, boolean officiallyIssued) {}

    @Autowired
    public PayrollDomainAttributeProvider(
            @Autowired(required = false) ContractSalaryVersionRepository contractSalaryVersionRepository,
            @Autowired(required = false) UserRepository userRepository) {
        this.contractSalaryVersionRepository = contractSalaryVersionRepository;
        this.userRepository = userRepository;
    }

    public PayrollDomainAttributeProvider(ContractSalaryVersionRepository contractSalaryVersionRepository) {
        this(contractSalaryVersionRepository, null);
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.PAYROLL;
    }

    @Override
    public List<AttributeDescriptor> getDescriptors() {
        return List.of(
                new AttributeDescriptor(
                        AttributeKey.BASE_SALARY,
                        domain(),
                        "Lương cơ bản hợp đồng",
                        List.of("lương cơ bản", "mức lương cơ bản", "lương cứng", "lương hợp đồng", "lương thỏa thuận"),
                        "Mức lương cơ bản cố định thỏa thuận ghi trên hợp đồng lao động",
                        List.of(),
                        List.of(AttributeKey.WORKING_DAYS, AttributeKey.STANDARD_WORKING_DAYS),
                        (userId, window) -> resolveBaseSalary(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.NET_SALARY,
                        domain(),
                        "Lương thực nhận",
                        List.of("lương thực nhận", "lương thực lĩnh", "thực nhận", "thực lĩnh", "lương net", "tiền lương thực nhận"),
                        "Số tiền lương thực nhận (Net) trên phiếu lương đã chốt của kỳ",
                        List.of(),
                        List.of(AttributeKey.BASE_SALARY, AttributeKey.WORKING_DAYS),
                        (userId, window) -> resolveNetSalary(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.PAYSLIP_SUMMARY,
                        domain(),
                        "Tóm tắt phiếu lương",
                        List.of("phiếu lương", "bảng lương", "thu nhập tháng", "chi tiết lương"),
                        "Tóm tắt tổng quan phiếu lương của nhân viên",
                        List.of(),
                        List.of(AttributeKey.WORKING_DAYS, AttributeKey.STANDARD_WORKING_DAYS),
                        (userId, window) -> resolvePayslipSummary(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.STANDARD_WORKING_DAYS,
                        domain(),
                        "Ngày công chuẩn",
                        List.of("ngày công chuẩn", "công chuẩn", "chuẩn công tháng"),
                        "Số ngày công chuẩn quy định trong tháng",
                        (userId, window) -> resolveStandardWorkingDays(extractDate(window))
                )
        );
    }

    private LocalDate extractDate(TimeWindow window) {
        return (window != null && window.date() != null) ? window.date() : LocalDate.now();
    }

    @Override
    public Set<AttributeKey> supportedAttributes() {
        return SUPPORTED;
    }

    @Override
    public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        return DomainAttributeProvider.super.resolveAttribute(userId, attribute, window);
    }

    private BigDecimal resolveBaseSalary(Long userId, LocalDate date) {
        if (contractSalaryVersionRepository != null && userId != null) {
            LocalDate targetDate = date != null ? date : LocalDate.now();
            YearMonth targetYm = YearMonth.from(targetDate);
            LocalDate asOf = targetYm.equals(YearMonth.now()) ? LocalDate.now() : targetYm.atEndOfMonth();
            List<ContractSalaryVersion> versions = contractSalaryVersionRepository.findEffectiveApproved(userId, asOf);
            if (versions != null && !versions.isEmpty() && versions.get(0).getBaseSalary() != null) {
                return versions.get(0).getBaseSalary();
            }
        }
        return null;
    }

    private BigDecimal resolveNetSalary(Long userId, LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        return resolveLatestPayrollLine(userId, targetDate.getMonthValue(), targetDate.getYear())
                .filter(ResolvedLine::officiallyIssued)
                .map(r -> r.line().getNetSalary())
                .orElse(null);
    }

    private int resolveStandardWorkingDays(LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        if (workingDayService != null) {
            return workingDayService.countWorkingDaysInMonth(targetDate.getMonthValue(), targetDate.getYear());
        }
        return 22;
    }

    private String resolvePayslipSummary(Long userId, LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        int month = targetDate.getMonthValue();
        int year = targetDate.getYear();
        int standardDays = resolveStandardWorkingDays(targetDate);
        BigDecimal contractBase = resolveBaseSalary(userId, targetDate);

        Optional<ResolvedLine> lineOpt = resolveLatestPayrollLine(userId, month, year);
        if (lineOpt.isPresent() && lineOpt.get().officiallyIssued()) {
            PayrollLine line = lineOpt.get().line();
            String contractLine = contractBase != null
                    ? String.format("- Lương cơ bản hợp đồng: **%,.0f VNĐ**\n", contractBase)
                    : "";
            return String.format(
                    "Phiếu lương chính thức tháng %d/%d:\n"
                            + "%s"
                            + "- Lương cơ bản theo công thực tế: **%,.0f VNĐ**\n"
                            + "- Phụ cấp: **%,.0f VNĐ** | Lương OT: **%,.0f VNĐ**\n"
                            + "- Khấu trừ: **%,.0f VNĐ** | Tạm ứng: **%,.0f VNĐ**\n"
                            + "- **Lương thực nhận (Net): %,.0f VNĐ**",
                    month, year,
                    contractLine,
                    line.getBaseSalary(), line.getAllowance(), line.getOtSalary(),
                    line.getDeductions(), line.getAdvanceAmount(), line.getNetSalary()
            );
        }

        if (lineOpt.isPresent()) {
            PayrollLine line = lineOpt.get().line();
            String contractNote = contractBase != null
                    ? String.format(" Mức lương cơ bản hợp đồng: **%,.0f VNĐ**.", contractBase)
                    : "";
            return String.format(
                    "Kỳ lương tháng %d/%d: Bảng lương đang chờ phê duyệt (%s), chưa phát hành phiếu lương chính thức (Lương thực nhận tạm tính: **%,.0f VNĐ**).%s",
                    month, year, lineOpt.get().state().name(), line.getNetSalary(), contractNote
            );
        }

        boolean isPastMonth = YearMonth.of(year, month).isBefore(YearMonth.now());
        if (isPastMonth) {
            if (contractBase != null) {
                return String.format(
                        "Kỳ lương tháng %d/%d: Chưa có phiếu lương được chốt nên chưa có số lương thực nhận (Mức lương cơ bản hợp đồng: %,.0f VNĐ).",
                        month, year, contractBase
                );
            }
            return String.format("Kỳ lương tháng %d/%d: Chưa có phiếu lương được chốt và nhân sự chưa có quyết định lương hợp đồng được duyệt.", month, year);
        }
        if (contractBase != null) {
            return String.format("Kỳ lương %d/%d: Lương cơ bản hợp đồng %,.0f VNĐ, công chuẩn %d ngày (Đang trong chu kỳ tính công, chưa chốt phiếu lương thực nhận)",
                    month, year, contractBase, standardDays);
        }
        return String.format("Kỳ lương %d/%d: Công chuẩn %d ngày (Đang trong kỳ tính công, chưa có quyết định lương hợp đồng được duyệt và chưa chốt phiếu lương thực nhận)",
                month, year, standardDays);
    }

    private Optional<ResolvedLine> resolveLatestPayrollLine(Long userId, int month, int year) {
        if (userId == null || timesheetPeriodRepository == null || payrollRunRepository == null
                || payrollRevisionRepository == null || payrollLineRepository == null) {
            return Optional.empty();
        }
        var periodOpt = timesheetPeriodRepository.findByMonthAndYear(month, year);
        if (periodOpt.isEmpty()) {
            return Optional.empty();
        }
        List<PayrollRevision> revisions = payrollRunRepository
                .findByTimesheetPeriodIdOrderByCreatedAtDesc(periodOpt.get().getId())
                .stream()
                .flatMap(run -> payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(run.getId()).stream())
                .filter(rev -> rev != null && rev.getState() != null
                        && rev.getState() != PayrollRevisionState.INVALIDATED
                        && rev.getState() != PayrollRevisionState.DRAFT)
                .toList();

        for (PayrollRevision rev : revisions) {
            if (OFFICIAL_ISSUED_STATES.contains(rev.getState())) {
                Optional<PayrollLine> lineOpt = payrollLineRepository.findByPayrollRevisionIdAndUserId(rev.getId(), userId);
                if (lineOpt.isPresent()) {
                    return Optional.of(new ResolvedLine(lineOpt.get(), rev.getState(), true));
                }
            }
        }
        for (PayrollRevision rev : revisions) {
            Optional<PayrollLine> lineOpt = payrollLineRepository.findByPayrollRevisionIdAndUserId(rev.getId(), userId);
            if (lineOpt.isPresent()) {
                return Optional.of(new ResolvedLine(lineOpt.get(), rev.getState(), false));
            }
        }
        return Optional.empty();
    }
}
