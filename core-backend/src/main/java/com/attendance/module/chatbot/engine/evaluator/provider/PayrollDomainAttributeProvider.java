package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
public class PayrollDomainAttributeProvider implements DomainAttributeProvider {

    private final ContractSalaryVersionRepository contractSalaryVersionRepository;
    private final UserRepository userRepository;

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
        BigDecimal base = resolveBaseSalary(userId, date);
        int month = (date != null) ? date.getMonthValue() : LocalDate.now().getMonthValue();
        int year = (date != null) ? date.getYear() : LocalDate.now().getYear();
        if (base != null) {
            return String.format("Kỳ lương %d/%d: Lương cơ bản %,.0f VND, công chuẩn 22 ngày (Đang trong chu kỳ tính công)", month, year, base);
        }
        return String.format("Kỳ lương %d/%d: Công chuẩn 22 ngày (Đang trong kỳ tính công, mức lương hợp đồng chưa cập nhật trên hồ sơ)", month, year);
    }
}
