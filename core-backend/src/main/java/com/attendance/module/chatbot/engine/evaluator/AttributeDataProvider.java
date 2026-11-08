package com.attendance.module.chatbot.engine.evaluator;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceCorrection;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ComparisonOp;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

@Slf4j
@Component
public class AttributeDataProvider {

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private final AttendanceRepository attendanceRepository;
    private final AttendanceCorrectionRepository attendanceCorrectionRepository;
    private final UserShiftScheduleRepository userShiftScheduleRepository;
    private final ShiftRepository shiftRepository;
    private final AnnualLeaveService annualLeaveService;
    private final LeaveRequestRepository leaveRequestRepository;
    private final ContractSalaryVersionRepository contractSalaryVersionRepository;

    @Autowired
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
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
        this.attendanceRepository = attendanceRepository;
        this.attendanceCorrectionRepository = attendanceCorrectionRepository;
        this.userShiftScheduleRepository = userShiftScheduleRepository;
        this.shiftRepository = shiftRepository;
        this.annualLeaveService = annualLeaveService;
        this.leaveRequestRepository = leaveRequestRepository;
        this.contractSalaryVersionRepository = contractSalaryVersionRepository;
    }

    @Transactional(readOnly = true)
    public Object getAttributeValue(Long userId, AttributeKey attribute, TimeWindow window) {
        if (userId == null || attribute == null) {
            return null;
        }

        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return null;
        }

        LocalDate refDate = (window != null && window.date() != null) ? window.date() : LocalDate.now();

        return switch (attribute) {
            case USER_FULL_NAME -> user.getFullName();
            case USER_EMAIL -> user.getEmail();
            case JOB_TITLE -> user.getJobTitle();
            case DEPARTMENT_NAME -> resolveDepartmentName(user);
            case BRANCH_NAME -> resolveBranchName(user);
            case LINE_MANAGER -> resolveLineManager(user);
            case BRANCH_MANAGER -> resolveBranchManager(user);
            case COMPANY_CEO -> resolveCompanyCeo();
            case SHIFT_STANDARD_HOURS -> 8.0;
            case STANDARD_WORKING_DAYS -> 22;
            case ASSIGNED_SHIFT -> resolveAssignedShift(userId, refDate);
            case CHECKIN_STATUS, TODAY_CHECKIN_STATUS -> resolveTodayStatus(userId, refDate);
            case CHECKIN_TIME -> resolveCheckInTime(userId, refDate);
            case CHECKOUT_TIME -> resolveCheckOutTime(userId, refDate);
            case WORKING_DAYS, MONTHLY_WORKING_DAYS -> resolveMonthlyWorkingDays(userId, refDate);
            case LATE_COUNT, MONTHLY_LATE_COUNT -> resolveMonthlyLateCount(userId, refDate);
            case LEAVE_BALANCE -> resolveLeaveBalance(user, refDate);
            case LEAVE_REQUESTS -> resolveLeaveRequests(userId);
            case BASE_SALARY -> resolveBaseSalary(userId, refDate);
            case PAYSLIP_SUMMARY -> resolvePayslipSummary(userId, refDate);
            case ADJUSTMENT_REQUESTS -> resolveAdjustmentRequests(userId);
            case COMPANY_POLICY -> null;
        };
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

    private String resolveDepartmentName(User user) {
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getDepartmentName() != null) {
            return user.getDepartmentEntity().getDepartmentName();
        }
        return user.getDepartment() != null ? user.getDepartment() : "Chưa phân bổ";
    }

    private String resolveBranchName(User user) {
        if (user.getBranch() != null) {
            return user.getBranch().getBranchName();
        }
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getBranch() != null) {
            return user.getDepartmentEntity().getBranch().getBranchName();
        }
        return "Chưa phân bổ chi nhánh";
    }

    private String resolveLineManager(User user) {
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getManager() != null
                && !Objects.equals(user.getDepartmentEntity().getManager().getId(), user.getId())) {
            return user.getDepartmentEntity().getManager().getFullName();
        }
        return "Chưa cập nhật";
    }

    private String resolveBranchManager(User user) {
        var branch = user.getBranch() != null ? user.getBranch()
                : user.getDepartmentEntity() != null ? user.getDepartmentEntity().getBranch() : null;
        return branch != null && branch.getManager() != null
                ? publicContact(branch.getManager()) : null;
    }

    private String resolveCompanyCeo() {
        List<User> ceos = userRepository.findByJobTitleEntity_TitleCodeIgnoreCase("CEO");
        if (ceos == null || ceos.isEmpty()) return null;
        return ceos.stream().map(this::publicContact).filter(Objects::nonNull)
                .reduce((a, b) -> a + "; " + b).orElse(null);
    }

    private String publicContact(User user) {
        if (user == null || user.getFullName() == null || user.getFullName().isBlank()) return null;
        String email = user.getEmail() != null && !user.getEmail().isBlank()
                ? ", email công vụ: " + user.getEmail() : "";
        String title = user.getJobTitle() != null && !user.getJobTitle().isBlank()
                ? ", chức danh: " + user.getJobTitle() : "";
        return user.getFullName() + email + title;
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

    private AttendanceStatus resolveTodayStatus(Long userId, LocalDate date) {
        if (attendanceRepository == null) return null;
        List<Attendance> list = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(userId, Date.valueOf(date));
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(0).getStatus();
    }

    private LocalTime resolveCheckInTime(Long userId, LocalDate date) {
        if (attendanceRepository == null) return null;
        List<Attendance> list = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(userId, Date.valueOf(date));
        if (list == null || list.isEmpty()) return null;
        Attendance first = list.get(0);
        return first.getCheckInTime() != null ? first.getCheckInTime().toLocalDateTime().toLocalTime() : null;
    }

    private LocalTime resolveCheckOutTime(Long userId, LocalDate date) {
        if (attendanceRepository == null) return null;
        List<Attendance> list = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(userId, Date.valueOf(date));
        if (list == null || list.isEmpty()) return null;
        Attendance first = list.get(0);
        return first.getCheckOutTime() != null ? first.getCheckOutTime().toLocalDateTime().toLocalTime() : null;
    }

    private int resolveMonthlyWorkingDays(Long userId, LocalDate date) {
        if (attendanceRepository == null) return 0;
        LocalDate startOfMonth = date.withDayOfMonth(1);
        List<Attendance> list = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(startOfMonth), Date.valueOf(date), List.of(userId)
        );
        if (list == null || list.isEmpty()) return 0;

        return (int) list.stream()
                .filter(a -> a.getCheckInTime() != null
                        || a.getStatus() == AttendanceStatus.ON_TIME
                        || a.getStatus() == AttendanceStatus.LATE
                        || a.getStatus() == AttendanceStatus.REMOTE)
                .map(Attendance::getDate)
                .distinct()
                .count();
    }

    private int resolveMonthlyLateCount(Long userId, LocalDate date) {
        if (attendanceRepository == null) return 0;
        LocalDate startOfMonth = date.withDayOfMonth(1);
        List<Attendance> list = attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(startOfMonth), Date.valueOf(date), List.of(userId)
        );
        if (list == null || list.isEmpty()) return 0;

        return (int) list.stream()
                .filter(a -> a.getStatus() == AttendanceStatus.LATE)
                .count();
    }

    private Double resolveLeaveBalance(User user, LocalDate date) {
        if (annualLeaveService != null) {
            try {
                AnnualLeaveService.Balance balance = annualLeaveService.balance(user.getId(), date.getYear());
                if (balance != null) {
                    return (double) balance.availableDays();
                }
            } catch (Exception e) {
                log.debug("User {} leave balance lookup failed: {}", user.getId(), e.getMessage());
            }
        }
        return user.getLeaveBalance() != null ? user.getLeaveBalance().doubleValue() : 0.0;
    }

    private List<LeaveRequest> resolveLeaveRequests(Long userId) {
        if (leaveRequestRepository == null) return Collections.emptyList();
        return leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(userId);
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

    private List<AttendanceCorrection> resolveAdjustmentRequests(Long userId) {
        if (attendanceCorrectionRepository == null) return Collections.emptyList();
        return attendanceCorrectionRepository.findByUserIdOrderByCreatedAtDesc(userId);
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
