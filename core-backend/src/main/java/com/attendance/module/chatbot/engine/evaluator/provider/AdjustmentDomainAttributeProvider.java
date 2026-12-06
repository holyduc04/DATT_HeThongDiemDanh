package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.dto.AttendanceCorrectionResponseDTO;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
public class AdjustmentDomainAttributeProvider implements DomainAttributeProvider {

    private final EmployeeRequestRepository employeeRequestRepository;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.ADJUSTMENT_REQUESTS
    );

    @Autowired
    public AdjustmentDomainAttributeProvider(@Autowired(required = false) EmployeeRequestRepository employeeRequestRepository) {
        this.employeeRequestRepository = employeeRequestRepository;
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.ADJUSTMENT;
    }

    @Override
    public List<AttributeDescriptor> getDescriptors() {
        return List.of(
                new AttributeDescriptor(
                        AttributeKey.ADJUSTMENT_REQUESTS,
                        domain(),
                        "Đơn giải trình chấm công",
                        List.of("giải trình", "bổ sung công", "đơn chỉnh sửa", "khiếu nại công", "yêu cầu điều chỉnh"),
                        "Danh sách các đơn khiếu nại, bổ sung công hoặc giải trình chấm công của nhân viên",
                        (userId, window) -> resolveAdjustmentRequests(userId)
                )
        );
    }

    @Override
    public Set<AttributeKey> supportedAttributes() {
        return SUPPORTED;
    }

    @Override
    public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        return DomainAttributeProvider.super.resolveAttribute(userId, attribute, window);
    }

    private List<AttendanceCorrectionResponseDTO> resolveAdjustmentRequests(Long userId) {
        if (employeeRequestRepository == null) return Collections.emptyList();
        return employeeRequestRepository
                .findByRequestTypeAndUserIdOrderByCreatedAtDesc(EmployeeRequestType.ATTENDANCE_CORRECTION, userId)
                .stream()
                .map(AttendanceCorrectionResponseDTO::fromEntity)
                .toList();
    }
}
