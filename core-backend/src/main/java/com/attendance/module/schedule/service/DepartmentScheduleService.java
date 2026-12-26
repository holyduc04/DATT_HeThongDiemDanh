package com.attendance.module.schedule.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.DepartmentShiftCapacity;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.DepartmentShiftCapacityRepository;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;

import com.attendance.security.ResourceContext;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.system.service.WorkflowNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Schedules and department capacity are checked and written in one database transaction. */
@Service
@RequiredArgsConstructor
public class DepartmentScheduleService {
    private final DepartmentShiftCapacityRepository capacityRepository;
    private final UserShiftScheduleRepository scheduleRepository;
    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final DepartmentRepository departmentRepository;
    private final DataScopeService dataScopeService;
    private final EmploymentProfileRepository employmentProfileRepository;

    @Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private WorkflowNotificationService workflowNotificationService;

    private static final DateTimeFormatter HM_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    public record CapacityView(Long departmentId, Long shiftId, int maxSlots) {}
    public record AssignableDepartment(Long id, String name) {}
    public record AssignableUser(
            Long id,
            String fullName,
            Long departmentId,
            String departmentName,
            String department,
            String employmentStatus
    ) {}

    @Transactional(readOnly = true)
    public List<AssignableUser> assignableUsers() {
        Set<Long> userIds = dataScopeService.visibleUserIds("schedule:assign");
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        Map<Long, EmploymentStatus> statusByUserId = new HashMap<>();
        if (employmentProfileRepository != null) {
            List<EmploymentProfile> profiles = employmentProfileRepository.findByUserIdIn(userIds);
            if (profiles != null) {
                for (EmploymentProfile profile : profiles) {
                    if (profile != null && profile.getUserId() != null && profile.getEmploymentStatus() != null) {
                        statusByUserId.put(profile.getUserId(), profile.getEmploymentStatus());
                    }
                }
            }
        }
        return userRepository.findByIdIn(userIds).stream()
                .filter(u -> u.getDepartmentId() != null)
                .map(u -> {
                    EmploymentStatus status = statusByUserId.get(u.getId());
                    if (status == null && UserRole.INTERN.value().equals(u.getRole())) {
                        status = EmploymentStatus.INTERN;
                    }
                    String statusCode = status != null ? status.name() : EmploymentStatus.ACTIVE.name();
                    String deptName = u.getDepartment();
                    return new AssignableUser(u.getId(), u.getFullName(), u.getDepartmentId(), deptName, deptName, statusCode);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AssignableDepartment> assignableDepartments() {
        return departmentRepository.findAll().stream()
                .filter(d -> hasDepartmentScope(d))
                .map(d -> new AssignableDepartment(d.getId(), d.getDepartmentName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CapacityView> capacities(Long departmentId) {
        requireScope(departmentId);
        return capacityRepository.findByDepartmentId(departmentId).stream()
                .map(c -> new CapacityView(departmentId, c.getShift().getId(), c.getMaxSlots()))
                .toList();
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public CapacityView setCapacity(Long departmentId, Long shiftId, int maxSlots) {
        requireScope(departmentId);
        if (maxSlots < 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Định biên không được âm");
        }
        Department department = departmentRepository.lockById(departmentId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy phòng ban"));
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND));
        if (maxSlots > 0) {
            boolean exceedsExisting = scheduleRepository.countFutureDepartmentAssignmentsByDate(
                            departmentId, shiftId, Date.valueOf(java.time.LocalDate.now()))
                    .stream().anyMatch(row -> ((Number) row[1]).longValue() > maxSlots);
            if (exceedsExisting) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Định biên mới nhỏ hơn số nhân viên đã phân ca từ hôm nay");
            }
        }
        DepartmentShiftCapacity capacity = capacityRepository.lockByDepartmentAndShift(departmentId, shiftId)
                .orElseGet(() -> {
                    DepartmentShiftCapacity created = new DepartmentShiftCapacity();
                    created.setDepartment(department);
                    created.setShift(shift);
                    return created;
                });
        capacity.setMaxSlots(maxSlots);
        capacityRepository.saveAndFlush(capacity);
        return new CapacityView(departmentId, shiftId, maxSlots);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public UserShiftSchedule assign(Long userId, Long shiftId, Date date, String note, User operator) {
        User user = requireUser(userId);
        assertWithinEmploymentPeriod(userId, date);
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_NOT_FOUND));
        assertNoShiftOverlap(user, shift, date, null);
        checkCapacity(user.getDepartmentId(), shiftId, date, List.of(userId), 1);
        UserShiftSchedule schedule = scheduleRepository.findByUserIdAndScheduleDateAndShiftId(userId, date, shiftId)
                .orElseGet(UserShiftSchedule::new);
        schedule.setUser(user);
        schedule.setShift(shift);
        schedule.setScheduleDate(date);
        schedule.setNote(note);
        schedule.setDepartment(user.getDepartmentEntity());
        schedule.setAssignedBy(operator);
        schedule.setUpdatedAt(java.time.LocalDateTime.now());
        UserShiftSchedule saved = scheduleRepository.saveAndFlush(schedule);
        if (workflowNotificationService != null
                && user.getId() != null
                && (operator == null || !Objects.equals(operator.getId(), user.getId()))) {
            try {
                String dateStr = date != null
                        ? date.toLocalDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        : "";
                String shiftLabel = shift.getShiftName() != null ? shift.getShiftName() : shift.getShiftCode();
                String notePart = (note != null && !note.isBlank()) ? " (" + note.trim() + ")" : "";
                workflowNotificationService.notifyUser(
                        user.getId(),
                        "SHIFT_ASSIGNED",
                        "SCHEDULE",
                        "Bạn vừa được phân ca làm việc mới",
                        String.format("Bạn được phân ca %s vào ngày %s%s.", shiftLabel, dateStr, notePart),
                        "/employee/schedule",
                        "UserShiftSchedule",
                        saved.getId(),
                        "INFO"
                );
            } catch (Exception ignored) {
                // Non-fatal
            }
        }
        return saved;
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void assignSwap(User first, Shift firstShift, Shift firstCurrentShift,
                           User second, Shift secondShift, Shift secondCurrentShift,
                           Date date, User operator, Long requestId) {
        if (firstCurrentShift == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chưa xác định ca cần đổi");
        }
        if (second != null && secondShift == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chưa có ca hiện tại để đổi chéo cho đồng nghiệp");
        }
        first = requireUser(first.getId());
        assertWithinEmploymentPeriod(first.getId(), date);
        if (second != null) {
            second = requireUser(second.getId());
            if (secondShift != null) {
                assertWithinEmploymentPeriod(second.getId(), date);
            }
        }
        Map<String, AssignmentTarget> targets = new TreeMap<>();
        addTarget(targets, first, firstShift);
        if (second != null && secondShift != null) addTarget(targets, second, secondShift);
        // Lock every target department in a stable order before changing either schedule.
        for (Long departmentId : targets.values().stream().map(AssignmentTarget::departmentId).distinct().sorted().toList()) {
            departmentRepository.lockById(departmentId)
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy phòng ban"));
        }
        replaceSwapSchedule(first, firstCurrentShift, firstShift, date, operator, "Đổi ca theo đơn được duyệt #" + requestId);
        if (second != null && secondShift != null) {
            replaceSwapSchedule(second, secondCurrentShift, secondShift, date, operator, "Đổi chéo ca theo đơn #" + requestId);
        }
        // Count the actual rows after both replacements. Excluding both users would hide
        // their other split shifts and incorrectly allow a full department to overflow.
        for (AssignmentTarget target : targets.values()) {
            capacityRepository.lockByDepartmentAndShift(target.departmentId(), target.shiftId()).ifPresent(capacity -> {
                if (capacity.getMaxSlots() > 0 && scheduleRepository.countDepartmentAssignedSlots(
                        target.departmentId(), target.shiftId(), date, List.of(-1L)) > capacity.getMaxSlots()) {
                    throw new AppException(ErrorCode.SHIFT_SLOT_FULL, "Ca đã đủ định biên của phòng ban");
                }
            });
        }
    }

    private void replaceSwapSchedule(User user, Shift currentShift, Shift shift, Date date, User operator, String note) {
        if (currentShift == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chưa xác định ca cần đổi của đồng nghiệp");
        }
        UserShiftSchedule schedule = scheduleRepository.findByUserIdAndScheduleDateAndShiftId(user.getId(), date, currentShift.getId())
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Ca gốc đã thay đổi, vui lòng gửi lại đơn"));
        if (!currentShift.getId().equals(shift.getId()) && scheduleRepository.findByUserIdAndScheduleDateAndShiftId(user.getId(), date, shift.getId()).isPresent()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Nhân viên đã được phân ca này trong ngày");
        }
        assertNoShiftOverlap(user, shift, date, currentShift.getId());
        schedule.setUser(user);
        schedule.setShift(shift);
        schedule.setScheduleDate(date);
        schedule.setNote(note);
        schedule.setDepartment(user.getDepartmentEntity());
        schedule.setAssignedBy(operator);
        schedule.setUpdatedAt(java.time.LocalDateTime.now());
        scheduleRepository.saveAndFlush(schedule);
    }

    private record AssignmentTarget(Long departmentId, Long shiftId, int count) {}

    private void addTarget(Map<String, AssignmentTarget> targets, User user, Shift shift) {
        String key = String.format("%020d:%020d", user.getDepartmentId(), shift.getId());
        AssignmentTarget previous = targets.get(key);
        targets.put(key, new AssignmentTarget(user.getDepartmentId(), shift.getId(), previous == null ? 1 : previous.count() + 1));
    }

    private void checkCapacity(Long departmentId, Long shiftId, Date date, List<Long> excluded, int incoming) {
        departmentRepository.lockById(departmentId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy phòng ban"));
        capacityRepository.lockByDepartmentAndShift(departmentId, shiftId).ifPresent(capacity -> {
            int limit = capacity.getMaxSlots();
            if (limit > 0) {
                long assigned = scheduleRepository.countDepartmentAssignedSlots(departmentId, shiftId, date, excluded);
                if (assigned + incoming > limit) {
                    throw new AppException(ErrorCode.SHIFT_SLOT_FULL,
                            "Ca đã đủ định biên của phòng ban (" + limit + " người)");
                }
            }
        });
    }

    private User requireUser(Long userId) {
        if (!dataScopeService.canAccessUser(userId, "schedule:assign")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền phân ca cho nhân viên này");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        requireDepartment(user);
        return user;
    }

    private void assertNoShiftOverlap(User user, Shift newShift, Date date, Long excludedShiftIdOnSameDate) {
        if (user == null || user.getId() == null || newShift == null || date == null
                || newShift.getStartTime() == null || newShift.getEndTime() == null) {
            return;
        }
        LocalDate workDate = date.toLocalDate();
        LocalDateTime newStart = workDate.atTime(newShift.getStartTime());
        boolean newOvernight = !newShift.getEndTime().isAfter(newShift.getStartTime());
        LocalDateTime newEnd = (newOvernight ? workDate.plusDays(1) : workDate).atTime(newShift.getEndTime());

        List<UserShiftSchedule> nearby = scheduleRepository.findByUserIdAndScheduleDateBetween(
                user.getId(), Date.valueOf(workDate.minusDays(1)), Date.valueOf(workDate.plusDays(1)));
        if (nearby != null) {
            for (UserShiftSchedule existing : nearby) {
                if (existing == null || existing.getShift() == null || existing.getScheduleDate() == null) continue;
                LocalDate exDate = existing.getScheduleDate().toLocalDate();
                Shift exShift = existing.getShift();
                if (exShift.getStartTime() == null || exShift.getEndTime() == null) continue;
                if (exDate.equals(workDate)) {
                    if (Objects.equals(exShift.getId(), newShift.getId())) continue;
                    if (excludedShiftIdOnSameDate != null && Objects.equals(exShift.getId(), excludedShiftIdOnSameDate)) continue;
                }
                // Theo luật LIFO: bỏ qua ca cũ đã bị ngoại lệ nghỉ đè (không còn hiệu lực)
                if (effectiveDayRuleService != null) {
                    EffectiveDayRuleService.EffectiveDayRule exRule =
                            effectiveDayRuleService.resolveForSchedule(user, exDate, existing);
                    if (exRule != null && !exRule.isWorkingDay() && !exRule.countsInNominalWorkdays()) {
                        continue;
                    }
                }
                LocalDateTime exStart = exDate.atTime(exShift.getStartTime());
                boolean exOvernight = !exShift.getEndTime().isAfter(exShift.getStartTime());
                LocalDateTime exEnd = (exOvernight ? exDate.plusDays(1) : exDate).atTime(exShift.getEndTime());
                if (newStart.isBefore(exEnd) && exStart.isBefore(newEnd)) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Khung giờ ca " + (newShift.getShiftName() != null ? newShift.getShiftName() : "#" + newShift.getId())
                                    + " (" + newStart.format(HM_FMT) + " - " + newEnd.format(HM_FMT) + ")"
                                    + " bị trùng với ca " + (exShift.getShiftName() != null ? exShift.getShiftName() : "#" + exShift.getId())
                                    + " ngày " + exDate + " (" + exStart.format(HM_FMT) + " - " + exEnd.format(HM_FMT) + ")");
                }
            }
        }

        if (employeeRequestRepository != null) {
            List<EmployeeRequest> approvedOts = employeeRequestRepository
                    .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                            EmployeeRequestType.OVERTIME,
                            user.getId(),
                            List.of(ApprovalStatus.APPROVED),
                            Date.valueOf(workDate.plusDays(1)),
                            Date.valueOf(workDate.minusDays(1)));
            if (approvedOts != null) {
                for (EmployeeRequest ot : approvedOts) {
                    if (ot == null) continue;
                    EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(ot.getPayloadJson());
                    LocalDateTime otStart = payload.otStartLocalDateTime();
                    LocalDateTime otEnd = payload.otEndLocalDateTime();
                    if (otStart == null || otEnd == null || !otEnd.isAfter(otStart)) continue;
                    if (newStart.isBefore(otEnd) && otStart.isBefore(newEnd)) {
                        throw new AppException(ErrorCode.VALIDATION_FAILED,
                                "Khung giờ ca " + (newShift.getShiftName() != null ? newShift.getShiftName() : "#" + newShift.getId())
                                        + " bị trùng với đơn tăng ca (OT) đã duyệt ("
                                        + otStart.format(DT_FMT) + " - " + otEnd.format(DT_FMT) + ")");
                    }
                }
            }
        }
    }

    private void assertWithinEmploymentPeriod(Long userId, Date date) {
        if (employmentProfileRepository == null || date == null) {
            return;
        }
        EmploymentProfile profile = employmentProfileRepository.findByUserId(userId).orElse(null);
        if (profile == null) {
            return;
        }
        LocalDate targetDate = date.toLocalDate();
        if (profile.getStartDate() != null && targetDate.isBefore(profile.getStartDate())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Không thể phân ca trước ngày bắt đầu làm việc (" + profile.getStartDate() + ") của nhân viên");
        }
        if (profile.getEndDate() != null && targetDate.isAfter(profile.getEndDate())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Không thể phân ca sau ngày kết thúc làm việc (" + profile.getEndDate() + ") của nhân viên");
        }
    }

    private void requireDepartment(User user) {
        if (user.getDepartmentId() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Nhân viên chưa thuộc phòng ban nên chưa thể phân ca");
        }
    }

    private void requireScope(Long departmentId) {
        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy phòng ban"));
        if (!hasDepartmentScope(department)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền định biên phòng ban này");
        }
    }

    private boolean hasDepartmentScope(Department department) {
        return dataScopeService.authorize("schedule:assign", com.attendance.security.ResourceContext.builder()
                .resourceKind("DEPARTMENT")
                .resourceId(department.getId())
                .departmentId(department.getId())
                .branchId(department.getBranch() == null ? null : department.getBranch().getId())
                .build());
    }
}
