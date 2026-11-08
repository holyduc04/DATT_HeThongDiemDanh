package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
public class ScheduleDomainAttributeProvider implements DomainAttributeProvider {

    private final UserShiftScheduleRepository userShiftScheduleRepository;
    private final ShiftRepository shiftRepository;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.ASSIGNED_SHIFT,
            AttributeKey.SHIFT_STANDARD_HOURS
    );

    @Autowired
    public ScheduleDomainAttributeProvider(
            @Autowired(required = false) UserShiftScheduleRepository userShiftScheduleRepository,
            @Autowired(required = false) ShiftRepository shiftRepository) {
        this.userShiftScheduleRepository = userShiftScheduleRepository;
        this.shiftRepository = shiftRepository;
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.SCHEDULE;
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
            case ASSIGNED_SHIFT -> resolveAssignedShift(userId, refDate);
            case SHIFT_STANDARD_HOURS -> 8.0;
            default -> null;
        };
    }

    private String resolveAssignedShift(Long userId, LocalDate date) {
        if (userShiftScheduleRepository == null) return null;
        List<UserShiftSchedule> schedules = userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(
                userId, Date.valueOf(date)
        );
        if (schedules == null || schedules.isEmpty()) {
            return "Không có ca";
        }
        StringBuilder sb = new StringBuilder();
        for (UserShiftSchedule s : schedules) {
            if (s.getShift() != null) {
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(s.getShift().getShiftName());
            }
        }
        return sb.isEmpty() ? "Không có ca" : sb.toString();
    }
}
