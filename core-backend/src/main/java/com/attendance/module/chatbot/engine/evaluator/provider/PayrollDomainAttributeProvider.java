package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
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

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.BASE_SALARY,
            AttributeKey.PAYSLIP_SUMMARY,
            AttributeKey.STANDARD_WORKING_DAYS
    );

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
                        "Lương cơ bản",
                        List.of("lương cơ bản", "mức lương", "lương cứng", "lương thỏa thuận", "thu nhập"),
                        "Mức lương cơ bản thỏa thuận ghi trên hợp đồng lao động",
                        List.of(),
                        List.of(AttributeKey.WORKING_DAYS, AttributeKey.STANDARD_WORKING_DAYS),
                        (userId, window) -> resolveBaseSalary(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.PAYSLIP_SUMMARY,
                        domain(),
                        "Tóm tắt phiếu lương",
                        List.of("phiếu lương", "bảng lương", "tổng lương", "thu nhập tháng"),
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
                        "Số ngày công chuẩn quy định trong tháng (22 ngày)",
                        (userId, window) -> 22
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
        if (contractSalaryVersionRepository != null) {
            List<ContractSalaryVersion> versions = contractSalaryVersionRepository.findEffectiveApproved(userId, date);
            if (versions != null && !versions.isEmpty() && versions.get(0).getBaseSalary() != null) {
                return versions.get(0).getBaseSalary();
            }
        }
        if (userRepository != null) {
            User user = userRepository.findById(userId).orElse(null);
            if (user != null && user.getBaseSalary() != null) {
                return BigDecimal.valueOf(user.getBaseSalary());
            }
        }
        return null;
    }

    private String resolvePayslipSummary(Long userId, LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        int month = targetDate.getMonthValue();
        int year = targetDate.getYear();

        Optional<PayrollLine> lineOpt = findLatestPayrollLine(userId, month, year);
        if (lineOpt.isPresent()) {
            PayrollLine line = lineOpt.get();
            return String.format(
                    "Phiếu lương tháng %d/%d:\n"
                            + "- Lương cơ bản: **%,.0f VNĐ**\n"
                            + "- Phụ cấp: **%,.0f VNĐ** | Lương OT: **%,.0f VNĐ**\n"
                            + "- Khấu trừ: **%,.0f VNĐ** | Tạm ứng: **%,.0f VNĐ**\n"
                            + "- **Thực nhận (Net): %,.0f VNĐ**",
                    month, year,
                    line.getBaseSalary(), line.getAllowance(), line.getOtSalary(),
                    line.getDeductions(), line.getAdvanceAmount(), line.getNetSalary()
            );
        }

        BigDecimal base = resolveBaseSalary(userId, targetDate);
        boolean isPastMonth = YearMonth.of(year, month).isBefore(YearMonth.now());
        if (isPastMonth) {
            if (base != null) {
                return String.format(
                        "Kỳ lương tháng %d/%d: Chưa có phiếu lương được chốt/phát hành trên hệ thống (Mức lương cơ bản hợp đồng hiện tại: %,.0f VNĐ).",
                        month, year, base
                );
            }
            return String.format("Kỳ lương tháng %d/%d: Chưa có phiếu lương được chốt/phát hành trên hệ thống.", month, year);
        }
        if (base != null) {
            return String.format("Kỳ lương %d/%d: Lương cơ bản %,.0f VNĐ, công chuẩn 22 ngày (Đang trong chu kỳ tính công)", month, year, base);
        }
        return String.format("Kỳ lương %d/%d: Công chuẩn 22 ngày (Đang trong kỳ tính công, mức lương hợp đồng chưa cập nhật trên hồ sơ)", month, year);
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
}
