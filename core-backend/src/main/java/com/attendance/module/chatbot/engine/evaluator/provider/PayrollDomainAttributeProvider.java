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
    public Set<AttributeKey> supportedAttributes() {
        return SUPPORTED;
    }

    @Override
    public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        if (userId == null) {
            return null;
        }

        LocalDate refDate = (window != null && window.date() != null) ? window.date() : LocalDate.now();

        return switch (attribute) {
            case BASE_SALARY -> resolveBaseSalary(userId, refDate);
            case PAYSLIP_SUMMARY -> resolvePayslipSummary(userId, refDate);
            case STANDARD_WORKING_DAYS -> 22;
            default -> null;
        };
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
        if (base != null) {
            return String.format("Lương cơ bản: %,.0f VND", base);
        }
        return "Chưa có thông tin phiếu lương";
    }
}
