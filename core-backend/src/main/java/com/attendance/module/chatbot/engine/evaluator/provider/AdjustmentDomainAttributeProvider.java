package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.attendance.model.AttendanceCorrection;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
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

    private final AttendanceCorrectionRepository attendanceCorrectionRepository;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.ADJUSTMENT_REQUESTS
    );

    @Autowired
    public AdjustmentDomainAttributeProvider(@Autowired(required = false) AttendanceCorrectionRepository attendanceCorrectionRepository) {
        this.attendanceCorrectionRepository = attendanceCorrectionRepository;
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.ADJUSTMENT;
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

        return switch (attribute) {
            case ADJUSTMENT_REQUESTS -> resolveAdjustmentRequests(userId);
            default -> null;
        };
    }

    private List<AttendanceCorrection> resolveAdjustmentRequests(Long userId) {
        if (attendanceCorrectionRepository == null) return Collections.emptyList();
        return attendanceCorrectionRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }
}
