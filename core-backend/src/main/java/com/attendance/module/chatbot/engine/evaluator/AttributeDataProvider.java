package com.attendance.module.chatbot.engine.evaluator;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.evaluator.provider.*;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ComparisonOp;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Điều phối viên trích xuất và đánh giá thuộc tính thực thể (Attribute Data Provider).
 * Áp dụng mô hình SPI / Plugin Pattern (Open-Closed Principle):
 * Tự động tổng hợp dữ liệu từ danh sách các DomainAttributeProvider độc lập mà không bị ràng buộc
 * trực tiếp vào từng Repository cụ thể của từng Domain.
 */
@Slf4j
@Component
public class AttributeDataProvider {

    private final Map<AttributeKey, DomainAttributeProvider> providerMap;

    /**
     * Constructor chính: Spring Boot tự động scan và inject toàn bộ các DomainAttributeProvider được đăng ký.
     */
    @Autowired
    public AttributeDataProvider(List<DomainAttributeProvider> providers) {
        this.providerMap = new EnumMap<>(AttributeKey.class);
        if (providers != null) {
            for (DomainAttributeProvider provider : providers) {
                if (provider != null && provider.supportedAttributes() != null) {
                    for (AttributeKey key : provider.supportedAttributes()) {
                        this.providerMap.put(key, provider);
                    }
                }
            }
        }
    }

    /**
     * Constructor tương thích ngược cho các unit test cũ khởi tạo thủ công các Repository.
     */
    public AttributeDataProvider(
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            AttendanceRepository attendanceRepository,
            AttendanceCorrectionRepository attendanceCorrectionRepository,
            UserShiftScheduleRepository userShiftScheduleRepository,
            ShiftRepository shiftRepository,
            AnnualLeaveService annualLeaveService,
            LeaveRequestRepository leaveRequestRepository,
            ContractSalaryVersionRepository contractSalaryVersionRepository) {
        this(List.of(
                new AuthDomainAttributeProvider(userRepository, departmentRepository, branchRepository),
                new AttendanceDomainAttributeProvider(attendanceRepository),
                new ScheduleDomainAttributeProvider(userShiftScheduleRepository, shiftRepository),
                new LeaveDomainAttributeProvider(annualLeaveService, leaveRequestRepository, userRepository),
                new PayrollDomainAttributeProvider(contractSalaryVersionRepository, userRepository),
                new AdjustmentDomainAttributeProvider(attendanceCorrectionRepository)
        ));
    }

    @Transactional(readOnly = true)
    public Object getAttributeValue(Long userId, AttributeKey attribute, TimeWindow window) {
        if (userId == null || attribute == null) {
            return null;
        }

        DomainAttributeProvider provider = providerMap.get(attribute);
        if (provider != null) {
            return provider.resolveAttribute(userId, attribute, window);
        }

        log.debug("Không tìm thấy DomainAttributeProvider cho thuộc tính {}", attribute);
        return null;
    }

    public boolean evaluatePredicate(Long userId, AttributeKey attribute, ComparisonOp op, Object targetValue, TimeWindow window) {
        Object actualValue = getAttributeValue(userId, attribute, window);
        if (op == null) {
            return false;
        }

        return switch (op) {
            case IS_EMPTY -> isEmpty(actualValue);
            case IS_NOT_EMPTY -> !isEmpty(actualValue);
            case EQ -> compareEquality(actualValue, targetValue);
            case NEQ -> !compareEquality(actualValue, targetValue);
            case GT -> compareRelational(actualValue, targetValue) > 0;
            case GTE -> compareRelational(actualValue, targetValue) >= 0;
            case LT -> compareRelational(actualValue, targetValue) < 0;
            case LTE -> compareRelational(actualValue, targetValue) <= 0;
            case IN -> compareIn(actualValue, targetValue);
        };
    }

    private boolean isEmpty(Object value) {
        if (value == null) return true;
        if (value instanceof String s) return s.trim().isEmpty() || "Chưa chấm công".equalsIgnoreCase(s) || "Chưa check-in".equalsIgnoreCase(s);
        if (value instanceof Collection<?> c) return c.isEmpty();
        if (value instanceof Number n) return n.doubleValue() == 0.0;
        return false;
    }

    private boolean compareEquality(Object actual, Object target) {
        if (actual == null && target == null) return true;
        if (actual == null || target == null) return false;

        if (actual instanceof Number aNum && target instanceof Number tNum) {
            return Double.compare(aNum.doubleValue(), tNum.doubleValue()) == 0;
        }

        if (actual instanceof AttendanceStatus aStatus) {
            String targetStr = target.toString().trim();
            return aStatus.name().equalsIgnoreCase(targetStr) || formatAttendanceStatus(aStatus).equalsIgnoreCase(targetStr);
        }

        return actual.toString().trim().equalsIgnoreCase(target.toString().trim());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private int compareRelational(Object actual, Object target) {
        if (actual == null || target == null) {
            return actual == null ? -1 : 1;
        }

        if (actual instanceof Number aNum && target instanceof Number tNum) {
            return Double.compare(aNum.doubleValue(), tNum.doubleValue());
        }

        if (actual instanceof Comparable aComp && target instanceof Comparable tComp) {
            try {
                if (aComp.getClass().isInstance(tComp)) {
                    return aComp.compareTo(tComp);
                }
            } catch (Exception ignored) {
            }
        }

        try {
            double aVal = Double.parseDouble(actual.toString());
            double tVal = Double.parseDouble(target.toString());
            return Double.compare(aVal, tVal);
        } catch (NumberFormatException e) {
            return actual.toString().compareToIgnoreCase(target.toString());
        }
    }

    private boolean compareIn(Object actual, Object target) {
        if (actual == null || target == null) return false;
        if (target instanceof Collection<?> coll) {
            for (Object item : coll) {
                if (compareEquality(actual, item)) {
                    return true;
                }
            }
            return false;
        }
        return compareEquality(actual, target);
    }

    public String formatAttendanceStatus(AttendanceStatus status) {
        if (status == null) return "Chưa chấm công";
        return switch (status) {
            case ON_TIME -> "Đúng giờ";
            case LATE -> "Đi muộn";
            case EARLY_LEAVE -> "Về sớm";
            case LATE_AND_EARLY_LEAVE -> "Muộn và về sớm";
            case HALF_DAY -> "Nửa ngày";
            case FORGOT_CHECKOUT -> "Quên check-out";
            case ABSENT -> "Vắng mặt";
            case APPROVED_LEAVE -> "Nghỉ có phép";
            case REMOTE -> "Làm từ xa";
            case PENDING_REMOTE -> "Chờ duyệt làm từ xa";
            case OUT_TIME -> "Ngoài ca làm việc";
            case REJECTED -> "Từ chối";
        };
    }
}
