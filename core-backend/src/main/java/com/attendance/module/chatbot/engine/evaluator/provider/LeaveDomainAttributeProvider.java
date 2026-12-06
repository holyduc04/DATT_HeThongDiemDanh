package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.leave.dto.LeaveRequestDTO;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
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
    private final EmployeeRequestRepository employeeRequestRepository;
    private final UserRepository userRepository;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.LEAVE_BALANCE,
            AttributeKey.LEAVE_REQUESTS
    );

    @Autowired
    public LeaveDomainAttributeProvider(
            @Autowired(required = false) AnnualLeaveService annualLeaveService,
            @Autowired(required = false) EmployeeRequestRepository employeeRequestRepository,
            @Autowired(required = false) UserRepository userRepository) {
        this.annualLeaveService = annualLeaveService;
        this.employeeRequestRepository = employeeRequestRepository;
        this.userRepository = userRepository;
    }

    public LeaveDomainAttributeProvider(
            AnnualLeaveService annualLeaveService,
            EmployeeRequestRepository employeeRequestRepository) {
        this(annualLeaveService, employeeRequestRepository, null);
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.LEAVE;
    }

    @Override
    public List<AttributeDescriptor> getDescriptors() {
        return List.of(
                new AttributeDescriptor(
                        AttributeKey.LEAVE_BALANCE,
                        domain(),
                        "Số ngày phép còn lại",
                        List.of("phép năm", "ngày phép", "phép còn lại", "nghỉ phép", "ngày nghỉ"),
                        "Số ngày phép năm khả dụng còn lại của nhân viên",
                        List.of(),
                        List.of(AttributeKey.LEAVE_REQUESTS),
                        (userId, window) -> resolveLeaveBalance(userId, extractDate(window))
                ),
                new AttributeDescriptor(
                        AttributeKey.LEAVE_REQUESTS,
                        domain(),
                        "Đơn nghỉ phép",
                        List.of("đơn xin nghỉ", "đơn phép", "yêu cầu nghỉ phép"),
                        "Danh sách các đơn xin nghỉ phép của nhân viên",
                        (userId, window) -> resolveLeaveRequests(userId)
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
        return 0.0;
    }

    private List<LeaveRequestDTO> resolveLeaveRequests(Long userId) {
        if (employeeRequestRepository == null) return Collections.emptyList();
        return employeeRequestRepository
                .findByRequestTypeInAndUserIdOrderByCreatedAtDesc(
                        List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME), userId)
                .stream()
                .map(LeaveRequestDTO::fromEntity)
                .toList();
    }
}
