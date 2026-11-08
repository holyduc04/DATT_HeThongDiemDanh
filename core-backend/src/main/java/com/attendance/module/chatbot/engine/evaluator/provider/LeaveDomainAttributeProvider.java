package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
public class LeaveDomainAttributeProvider implements DomainAttributeProvider {

    private final AnnualLeaveService annualLeaveService;
    private final LeaveRequestRepository leaveRequestRepository;
    private final UserRepository userRepository;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.LEAVE_BALANCE,
            AttributeKey.LEAVE_REQUESTS
    );

    @Autowired
    public LeaveDomainAttributeProvider(
            @Autowired(required = false) AnnualLeaveService annualLeaveService,
            @Autowired(required = false) LeaveRequestRepository leaveRequestRepository,
            @Autowired(required = false) UserRepository userRepository) {
        this.annualLeaveService = annualLeaveService;
        this.leaveRequestRepository = leaveRequestRepository;
        this.userRepository = userRepository;
    }

    public LeaveDomainAttributeProvider(
            AnnualLeaveService annualLeaveService,
            LeaveRequestRepository leaveRequestRepository) {
        this(annualLeaveService, leaveRequestRepository, null);
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.LEAVE;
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
            case LEAVE_BALANCE -> resolveLeaveBalance(userId, refDate);
            case LEAVE_REQUESTS -> resolveLeaveRequests(userId);
            default -> null;
        };
    }

    private Double resolveLeaveBalance(Long userId, LocalDate date) {
        if (annualLeaveService != null) {
            try {
                AnnualLeaveService.Balance balance = annualLeaveService.balance(userId, date.getYear());
                if (balance != null) {
                    return (double) balance.availableDays();
                }
            } catch (Exception e) {
                log.debug("User {} leave balance lookup failed: {}", userId, e.getMessage());
            }
        }
        if (userRepository != null) {
            User user = userRepository.findById(userId).orElse(null);
            if (user != null && user.getLeaveBalance() != null) {
                return user.getLeaveBalance().doubleValue();
            }
        }
        return 0.0;
    }

    private List<LeaveRequest> resolveLeaveRequests(Long userId) {
        if (leaveRequestRepository == null) return Collections.emptyList();
        return leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }
}
