package com.attendance.module.system.service;

import com.attendance.enums.*;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.chatbot.engine.kg.GraphSecurityGate;
import com.attendance.module.chatbot.engine.kg.KnowledgeGraphEngine;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.SubgraphAnchor;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import com.attendance.module.chatbot.engine.kg.loader.AttendanceFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.LeaveFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.ScheduleFacetLoader;
import com.attendance.module.chatbot.repository.ChatbotHandoffRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.PayrollRun;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.dto.DashboardOverviewDTO;
import com.attendance.module.system.dto.DashboardOverviewDTO.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Single Source of Truth tổng hợp dữ liệu điều hành và vận hành cho cả Web Dashboard lẫn Chatbot (miền OVERVIEW).
 * Mọi chỉ số đều được lọc theo MDO-RBAC ({@link DataScopeService} & {@link RbacService}) của người đang gọi.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardOverviewService {

    private static final DateTimeFormatter SHORT_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM");
    private static final Set<String> PAYROLL_VIEW_PERMS = Set.of(
            "payroll:read_all", "payroll:calculate", "payroll:verify",
            "payroll:hr_confirm", "payroll:approve", "disbursement:create", "disbursement:sign_approve"
    );

    private final DataScopeService dataScopeService;
    private final RbacService rbacService;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final AttendanceRepository attendanceRepository;
    private final UserShiftScheduleRepository scheduleRepository;
    private final EmployeeRequestRepository requestRepository;
    private final TimesheetPeriodRepository timesheetPeriodRepository;
    private final TimesheetDeptConfirmationRepository deptConfirmationRepository;

    @Autowired(required = false)
    private PayrollPeriodRepository payrollPeriodRepository;

    @Autowired(required = false)
    private PayrollRunRepository payrollRunRepository;

    @Autowired(required = false)
    private PayrollRevisionRepository payrollRevisionRepository;

    @Autowired(required = false)
    private BankDisbursementOrderRepository disbursementOrderRepository;

    @Autowired(required = false)
    private SalaryAdvanceRepository salaryAdvanceRepository;

    @Autowired(required = false)
    private ChatbotHandoffRepository chatbotHandoffRepository;

    @Autowired(required = false)
    private KnowledgeGraphEngine knowledgeGraphEngine;

    @Autowired(required = false)
    private GraphSecurityGate graphSecurityGate;

    private GraphSecurityGate securityGate() {
        return graphSecurityGate != null ? graphSecurityGate : new GraphSecurityGate(dataScopeService, rbacService);
    }

    private KnowledgeGraphEngine graphEngine() {
        if (knowledgeGraphEngine != null) {
            return knowledgeGraphEngine;
        }
        return new KnowledgeGraphEngine(null, List.of(
                new ScheduleFacetLoader(scheduleRepository),
                new LeaveFacetLoader(requestRepository),
                new AttendanceFacetLoader(attendanceRepository)
        ));
    }

    public boolean canAccessOverview(User currentUser) {
        return securityGate().canAccessOverview(currentUser);
    }

    @Transactional(readOnly = true)
    public DashboardOverviewDTO getOverview(User currentUser, LocalDate requestedDate, String departmentFilter) {
        LocalDate targetDate = requestedDate != null ? requestedDate : LocalDate.now();
        Set<String> perms = securityGate().resolvePermissions(currentUser);
        String cleanDeptFilter = (departmentFilter == null || departmentFilter.isBlank() || "ALL".equalsIgnoreCase(departmentFilter.trim()))
                ? null
                : departmentFilter.trim();

        // 1. Tập nhân sự hợp lệ trong phạm vi quản lý (từ GraphSecurityGate)
        Set<Long> rawVisibleIds = securityGate().resolveVisibleUserIdsForOverview();
        List<User> allVisibleUsers = rawVisibleIds.isEmpty()
                ? List.of()
                : userRepository.findByIdIn(rawVisibleIds).stream()
                .filter(u -> u != null && u.getId() != null && u.getStatus() != AccountStatus.INACTIVE)
                .toList();

        List<String> availableDepartments = allVisibleUsers.stream()
                .map(User::getDepartment)
                .filter(d -> d != null && !d.isBlank())
                .distinct()
                .sorted()
                .toList();

        List<User> scopedUsers = cleanDeptFilter == null
                ? allVisibleUsers
                : allVisibleUsers.stream()
                .filter(u -> cleanDeptFilter.equalsIgnoreCase(u.getDepartment()))
                .toList();

        // 2. Vật thể hóa MaterializedSubgraph trên KnowledgeGraphEngine cho 7 ngày [trendStart..targetDate]
        // (1 pipeline duy nhất cho cả Dashboard lẫn Chatbot: ORG + SCHEDULE + LEAVE + ATTENDANCE)
        LocalDate trendStart = targetDate.minusDays(6);
        SubgraphAnchor anchor = new SubgraphAnchor(
                cleanDeptFilter != null ? "DEPARTMENT" : "COMPANY",
                null, null, cleanDeptFilter, null, null,
                trendStart.toString(), targetDate.toString());
        MaterializedSubgraph subgraph = graphEngine().materialize(
                currentUser, anchor, scopedUsers, trendStart, targetDate, targetDate,
                Set.of(AttendanceFacetLoader.FACET));

        // 3. Chiếu KPI + Cảnh báo + Danh sách nhóm đối tượng hôm nay từ chính MaterializedSubgraph
        int scheduledCount = 0;
        int checkedInCount = 0;
        int onTimeCount = 0;
        int lateCount = 0;
        int approvedLeaveCount = 0;
        int remotePendingCount = 0;
        int notCheckedOutCount = 0;
        List<AttendanceAlertItem> alerts = new ArrayList<>();
        List<PersonStatusItem> lateEmployees = new ArrayList<>();
        List<PersonStatusItem> approvedLeaveEmployees = new ArrayList<>();
        List<PersonStatusItem> notCheckedInEmployees = new ArrayList<>();
        List<PersonStatusItem> onTimeEmployees = new ArrayList<>();

        for (UserNodeState node : subgraph.allNodes()) {
            if (node.getScheduledDates().contains(targetDate)) {
                scheduledCount++;
            }
            PersonStatusItem item = toPersonStatusItem(node);
            String st = node.getFocusDayStatus();
            if (UserNodeState.STATUS_PENDING_REMOTE.equals(st)) {
                remotePendingCount++;
                alerts.add(toAlert(node, "PENDING_REMOTE"));
            } else if (UserNodeState.STATUS_APPROVED_LEAVE.equals(st)) {
                approvedLeaveCount++;
                approvedLeaveEmployees.add(item);
            } else if (node.isPresentOnFocusDay()) {
                checkedInCount++;
                if (node.isLateOrEarlyOnFocusDay()) {
                    lateCount++;
                    lateEmployees.add(item);
                    alerts.add(toAlert(node, "LATE"));
                } else {
                    onTimeCount++;
                    onTimeEmployees.add(item);
                }
                if (node.isFocusDayNotCheckedOut()) {
                    notCheckedOutCount++;
                    if (!node.isLateOrEarlyOnFocusDay()) {
                        alerts.add(toAlert(node, "NOT_CHECKED_OUT"));
                    }
                }
            } else if (UserNodeState.STATUS_NOT_CHECKED_IN.equals(st) || UserNodeState.STATUS_ABSENT.equals(st)) {
                notCheckedInEmployees.add(item);
            }
        }

        int totalEmployees = subgraph.size();
        int effectiveBase = scheduledCount > 0 ? scheduledCount : totalEmployees;
        int absentOrPendingCount = Math.max(0, effectiveBase - checkedInCount - approvedLeaveCount);
        double attendanceRate = effectiveBase > 0 ? round1((checkedInCount * 100.0) / effectiveBase) : 0.0;
        double onTimeRate = checkedInCount > 0 ? round1((onTimeCount * 100.0) / checkedInCount) : 0.0;

        KpiSummary kpis = KpiSummary.builder()
                .totalEmployees(totalEmployees)
                .scheduledCount(scheduledCount)
                .checkedInCount(checkedInCount)
                .onTimeCount(onTimeCount)
                .lateCount(lateCount)
                .approvedLeaveCount(approvedLeaveCount)
                .remotePendingCount(remotePendingCount)
                .notCheckedOutCount(notCheckedOutCount)
                .absentOrPendingCount(absentOrPendingCount)
                .attendanceRate(attendanceRate)
                .onTimeRate(onTimeRate)
                .build();

        AttendanceGroups attendanceGroups = AttendanceGroups.builder()
                .lateEmployees(lateEmployees)
                .approvedLeaveEmployees(approvedLeaveEmployees)
                .notCheckedInEmployees(notCheckedInEmployees)
                .onTimeEmployees(onTimeEmployees)
                .build();

        // 4. Chiếu xu hướng 7 ngày từ cùng MaterializedSubgraph
        List<DailyTrendPoint> trend7Days = new ArrayList<>(7);
        for (LocalDate d = trendStart; !d.isAfter(targetDate); d = d.plusDays(1)) {
            int dSched = 0;
            int dChecked = 0;
            int dLate = 0;
            int dLeave = 0;
            for (UserNodeState node : subgraph.allNodes()) {
                if (node.getScheduledDates().contains(d)) dSched++;
                List<Attendance> dayAtts = node.getAttendancesByDate().getOrDefault(d, List.of());
                boolean present = false;
                boolean late = false;
                boolean leaveRow = false;
                for (Attendance a : dayAtts) {
                    if (a.getStatus() == AttendanceStatus.APPROVED_LEAVE) {
                        leaveRow = true;
                    } else if (AttendanceFacetLoader.isPresentAttendance(a)) {
                        present = true;
                        if (AttendanceFacetLoader.isLateOrEarly(a.getStatus())) {
                            late = true;
                        }
                    }
                }
                if (present) {
                    dChecked++;
                    if (late) dLate++;
                } else if (leaveRow || node.getApprovedLeaveByDate().containsKey(d)) {
                    dLeave++;
                }
            }
            int dOnTime = Math.max(0, dChecked - dLate);
            int dAbsent = dSched > 0 ? Math.max(0, dSched - dChecked - dLeave) : 0;
            trend7Days.add(DailyTrendPoint.builder()
                    .date(d.toString())
                    .label(shortDayOfWeek(d.getDayOfWeek()) + " " + d.format(SHORT_DATE_FMT))
                    .scheduled(dSched)
                    .onTime(dOnTime)
                    .late(dLate)
                    .approvedLeave(dLeave)
                    .absent(dAbsent)
                    .build());
        }

        // 5. Kỳ công & phân bổ phòng ban từ cùng MaterializedSubgraph
        int month = targetDate.getMonthValue();
        int year = targetDate.getYear();
        Optional<TimesheetPeriod> periodOpt = timesheetPeriodRepository.findByMonthAndYear(month, year);
        Map<Long, String> deptConfirmStatus = new HashMap<>();
        if (periodOpt.isPresent()) {
            TimesheetPeriod tp = periodOpt.get();
            List<TimesheetDeptConfirmation> confs = deptConfirmationRepository
                    .findByPeriodIdAndRevisionNumber(tp.getId(), tp.getCurrentRevision());
            for (TimesheetDeptConfirmation c : confs) {
                if (c.getDepartmentId() != null && c.getStatus() != null) {
                    deptConfirmStatus.put(c.getDepartmentId(), c.getStatus().name());
                }
            }
        }

        Map<String, List<UserNodeState>> nodesByDeptName = new LinkedHashMap<>();
        for (UserNodeState node : subgraph.allNodes()) {
            String dName = (node.getDepartmentName() != null && !node.getDepartmentName().isBlank())
                    ? node.getDepartmentName() : "Chưa xếp phòng";
            nodesByDeptName.computeIfAbsent(dName, k -> new ArrayList<>()).add(node);
        }

        List<DepartmentAttendanceRow> departmentBreakdown = new ArrayList<>();
        int confirmedDeptsCount = 0;
        for (Map.Entry<String, List<UserNodeState>> entry : nodesByDeptName.entrySet()) {
            String dName = entry.getKey();
            List<UserNodeState> members = entry.getValue();
            Long deptId = members.stream().map(UserNodeState::getDepartmentId).filter(Objects::nonNull).findFirst().orElse(null);

            int dSched = 0;
            int dChecked = 0;
            int dLate = 0;
            int dLeave = 0;
            for (UserNodeState m : members) {
                if (m.getScheduledDates().contains(targetDate)) dSched++;
                if (m.isPresentOnFocusDay()) {
                    dChecked++;
                    if (m.isLateOrEarlyOnFocusDay()) dLate++;
                } else if (UserNodeState.STATUS_APPROVED_LEAVE.equals(m.getFocusDayStatus())) {
                    dLeave++;
                }
            }
            int dOnTime = Math.max(0, dChecked - dLate);
            int dBase = dSched > 0 ? dSched : members.size();
            int dAbsent = Math.max(0, dBase - dChecked - dLeave);
            double dRate = dBase > 0 ? round1((dChecked * 100.0) / dBase) : 0.0;
            String confStatus = deptId != null ? deptConfirmStatus.getOrDefault(deptId, "PENDING") : "PENDING";
            if ("CONFIRMED".equals(confStatus)) {
                confirmedDeptsCount++;
            }

            departmentBreakdown.add(DepartmentAttendanceRow.builder()
                    .departmentId(deptId)
                    .departmentName(dName)
                    .totalEmployees(members.size())
                    .scheduled(dSched)
                    .checkedIn(dChecked)
                    .onTime(dOnTime)
                    .late(dLate)
                    .approvedLeave(dLeave)
                    .absent(dAbsent)
                    .attendanceRate(dRate)
                    .timesheetConfirmationStatus(confStatus)
                    .build());
        }
        departmentBreakdown.sort(Comparator.comparingInt(DepartmentAttendanceRow::getTotalEmployees).reversed());

        final int confirmedDeptsFinal = confirmedDeptsCount;
        TimesheetPeriodSummary timesheetSummary = periodOpt.map(tp -> TimesheetPeriodSummary.builder()
                        .month(tp.getMonth())
                        .year(tp.getYear())
                        .status(tp.getStatus() != null ? tp.getStatus().name() : "OPEN")
                        .startDate(tp.getStartDate() != null ? tp.getStartDate().toString() : null)
                        .endDate(tp.getEndDate() != null ? tp.getEndDate().toString() : null)
                        .confirmedDepartments(confirmedDeptsFinal)
                        .totalDepartments(departmentBreakdown.size())
                        .build())
                .orElseGet(() -> TimesheetPeriodSummary.builder()
                        .month(month)
                        .year(year)
                        .status("NOT_CREATED")
                        .confirmedDepartments(0)
                        .totalDepartments(departmentBreakdown.size())
                        .build());

        // 6. Trạng thái kỳ lương (chỉ trả nếu user có quyền lương/lệnh chi)
        PayrollPeriodSummary payrollSummary = buildPayrollSummaryIfAuthorized(perms, month, year, periodOpt.orElse(null));

        // 7. Hàng đợi đầu việc cần xử lý theo đúng quyền của currentUser
        List<ActionQueueItem> actionQueue = buildActionQueue(
                currentUser, perms, rawVisibleIds, month, year, periodOpt.orElse(null),
                departmentBreakdown, payrollSummary);
        int totalPendingActions = actionQueue.stream().mapToInt(ActionQueueItem::getCount).sum();

        // Sắp xếp cảnh báo ưu tiên: PENDING_REMOTE -> LATE -> NOT_CHECKED_OUT, giới hạn 10 mục
        alerts.sort(Comparator.comparingInt(a -> switch (a.getType()) {
            case "PENDING_REMOTE" -> 0;
            case "LATE" -> 1;
            default -> 2;
        }));
        if (alerts.size() > 10) {
            alerts = new ArrayList<>(alerts.subList(0, 10));
        }

        return DashboardOverviewDTO.builder()
                .date(targetDate.toString())
                .scopeLabel(resolveScopeLabel(currentUser, perms))
                .selectedDepartment(cleanDeptFilter != null ? cleanDeptFilter : "ALL")
                .availableDepartments(availableDepartments)
                .kpis(kpis)
                .trend7Days(trend7Days)
                .departmentBreakdown(departmentBreakdown)
                .actionQueue(actionQueue)
                .totalPendingActions(totalPendingActions)
                .timesheetPeriod(timesheetSummary)
                .payrollPeriod(payrollSummary)
                .alerts(alerts)
                .attendanceGroups(attendanceGroups)
                .build();
    }

    private PayrollPeriodSummary buildPayrollSummaryIfAuthorized(
            Set<String> perms, int month, int year, TimesheetPeriod timesheetPeriod) {
        boolean canSeePayroll = perms.stream().anyMatch(PAYROLL_VIEW_PERMS::contains);
        if (!canSeePayroll || payrollPeriodRepository == null) {
            return null;
        }
        Optional<PayrollPeriod> ppOpt = payrollPeriodRepository.findByMonthAndYear(month, year);
        String latestRevState = null;
        if (timesheetPeriod != null && payrollRunRepository != null && payrollRevisionRepository != null) {
            List<PayrollRun> runs = payrollRunRepository.findByTimesheetPeriodIdOrderByCreatedAtDesc(timesheetPeriod.getId());
            if (!runs.isEmpty()) {
                List<PayrollRevision> revs = payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(runs.get(0).getId());
                if (!revs.isEmpty() && revs.get(0).getState() != null) {
                    latestRevState = revs.get(0).getState().name();
                }
            }
        }
        int pendingDisbursements = 0;
        if (disbursementOrderRepository != null) {
            pendingDisbursements = (int) disbursementOrderRepository.findAll().stream()
                    .filter(o -> o != null && o.getStatus() == DisbursementOrderStatus.DRAFT)
                    .count();
        }
        if (ppOpt.isEmpty() && latestRevState == null && pendingDisbursements == 0) {
            return PayrollPeriodSummary.builder()
                    .month(month)
                    .year(year)
                    .periodStatus("NOT_CREATED")
                    .totalEmployees(0)
                    .totalFund(0L)
                    .pendingDisbursementOrders(0)
                    .build();
        }
        PayrollPeriod pp = ppOpt.orElse(null);
        return PayrollPeriodSummary.builder()
                .month(month)
                .year(year)
                .periodStatus(pp != null && pp.getStatus() != null ? pp.getStatus().name() : "DRAFT")
                .latestRevisionState(latestRevState)
                .totalEmployees(pp != null && pp.getTotalEmployees() != null ? pp.getTotalEmployees() : 0)
                .totalFund(pp != null && pp.getTotalFund() != null ? pp.getTotalFund() : 0L)
                .pendingDisbursementOrders(pendingDisbursements)
                .build();
    }

    private List<ActionQueueItem> buildActionQueue(
            User currentUser,
            Set<String> perms,
            Set<Long> visibleUserIds,
            int month,
            int year,
            TimesheetPeriod timesheetPeriod,
            List<DepartmentAttendanceRow> deptBreakdown,
            PayrollPeriodSummary payrollSummary) {
        List<ActionQueueItem> items = new ArrayList<>();
        Long meId = currentUser != null ? currentUser.getId() : null;

        // 1. Đơn nghỉ phép & OT chờ duyệt
        if (perms.contains("leave:approve") || perms.contains("leave:approve_ot")) {
            Set<Long> approvableUsers = new LinkedHashSet<>();
            if (perms.contains("leave:approve")) approvableUsers.addAll(dataScopeService.visibleUserIds("leave:approve"));
            if (perms.contains("leave:approve_ot")) approvableUsers.addAll(dataScopeService.visibleUserIds("leave:approve_ot"));
            if (meId != null) approvableUsers.remove(meId);
            if (!approvableUsers.isEmpty()) {
                int leaveCount = 0;
                if (perms.contains("leave:approve")) {
                    leaveCount += requestRepository.findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
                            EmployeeRequestType.LEAVE, ApprovalStatus.PENDING, approvableUsers).size();
                }
                if (perms.contains("leave:approve_ot")) {
                    leaveCount += requestRepository.findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
                            EmployeeRequestType.OVERTIME, ApprovalStatus.PENDING, approvableUsers).size();
                }
                if (leaveCount > 0) {
                    items.add(ActionQueueItem.builder()
                            .key("pending_leaves")
                            .label("Đơn nghỉ phép & OT chờ duyệt")
                            .count(leaveCount)
                            .route("/manager/leaves")
                            .severity("warning")
                            .build());
                }
            }
        }

        // 2. Giải trình chấm công chờ duyệt
        if (perms.contains("correction:approve")) {
            Set<Long> corrUsers = new LinkedHashSet<>(dataScopeService.visibleUserIds("correction:approve"));
            if (meId != null) corrUsers.remove(meId);
            if (!corrUsers.isEmpty()) {
                int corrCount = requestRepository.findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
                        EmployeeRequestType.ATTENDANCE_CORRECTION, ApprovalStatus.PENDING, corrUsers).size();
                if (corrCount > 0) {
                    items.add(ActionQueueItem.builder()
                            .key("pending_corrections")
                            .label("Đơn giải trình chấm công chờ duyệt")
                            .count(corrCount)
                            .route("/manager/leaves")
                            .severity("warning")
                            .build());
                }
            }
        }

        // 3. Đổi ca chờ duyệt
        if (perms.contains("shift:swap_approve")) {
            Set<Long> swapUsers = new LinkedHashSet<>(dataScopeService.visibleUserIds("shift:swap_approve"));
            if (meId != null) swapUsers.remove(meId);
            if (!swapUsers.isEmpty()) {
                int swapCount = requestRepository.findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
                        EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING, swapUsers).size();
                if (swapCount > 0) {
                    items.add(ActionQueueItem.builder()
                            .key("pending_shift_swaps")
                            .label("Đề nghị đổi ca chờ duyệt")
                            .count(swapCount)
                            .route("/manager/leaves")
                            .severity("info")
                            .build());
                }
            }
        }

        // 4. Chấm công từ xa chờ duyệt
        if (perms.contains("attendance:approve_remote")) {
            Set<Long> remoteUsers = new LinkedHashSet<>(dataScopeService.visibleUserIds("attendance:approve_remote"));
            if (meId != null) remoteUsers.remove(meId);
            if (!remoteUsers.isEmpty()) {
                int remoteCount = (int) attendanceRepository.findByStatusOrderByDateDesc(AttendanceStatus.PENDING_REMOTE).stream()
                        .filter(a -> a.getUser() != null && remoteUsers.contains(a.getUser().getId()))
                        .count();
                if (remoteCount > 0) {
                    items.add(ActionQueueItem.builder()
                            .key("pending_remote_checkins")
                            .label("Yêu cầu chấm công từ xa chờ duyệt")
                            .count(remoteCount)
                            .route("/manager/attendance")
                            .severity("danger")
                            .build());
                }
            }
        }

        // 5. Đơn muộn sau kỳ công chờ HR tiếp nhận
        if (perms.contains("timesheet:unlock")) {
            int lateIntakes = requestRepository.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                    EmployeeRequestType.LATE_INTAKE, ApprovalStatus.PENDING).size();
            if (lateIntakes > 0) {
                items.add(ActionQueueItem.builder()
                        .key("pending_late_intakes")
                        .label("Đơn bổ sung sau kỳ công chờ tiếp nhận")
                        .count(lateIntakes)
                        .route("/manager/late-requests")
                        .severity("warning")
                        .build());
            }
        }

        // 6. Tạm ứng lương chờ duyệt
        if (perms.contains("salary-advance:approve") && salaryAdvanceRepository != null) {
            Set<Long> advUsers = new LinkedHashSet<>(dataScopeService.visibleUserIds("salary-advance:approve"));
            if (meId != null) advUsers.remove(meId);
            List<SalaryAdvance> advances = advUsers.isEmpty()
                    ? List.of()
                    : salaryAdvanceRepository.findByMonthAndYearAndUserIdIn(month, year, advUsers);
            int pendingAdv = (int) advances.stream()
                    .filter(sa -> sa != null && sa.getStatus() == ApprovalStatus.PENDING)
                    .count();
            if (pendingAdv > 0) {
                items.add(ActionQueueItem.builder()
                        .key("pending_salary_advances")
                        .label("Đề nghị tạm ứng lương chờ duyệt")
                        .count(pendingAdv)
                        .route("/manager/advances")
                        .severity("warning")
                        .build());
            }
        }

        // 7. Bảng công kỳ chờ xác nhận phòng / khóa công ty
        if (timesheetPeriod != null && timesheetPeriod.getStatus() == TimesheetPeriodStatus.OPEN) {
            int unconfirmedDepts = (int) deptBreakdown.stream()
                    .filter(d -> !"CONFIRMED".equals(d.getTimesheetConfirmationStatus()))
                    .count();
            if (unconfirmedDepts > 0 && (perms.contains("timesheet:confirm_dept") || perms.contains("timesheet:lock_company"))) {
                items.add(ActionQueueItem.builder()
                        .key("unconfirmed_timesheets")
                        .label("Phòng ban chưa xác nhận bảng công kỳ " + month + "/" + year)
                        .count(unconfirmedDepts)
                        .route("/manager/timesheets")
                        .severity("info")
                        .build());
            }
        }

        // 8. Bảng lương chờ xử lý đúng vòng của người dùng
        if (payrollSummary != null && payrollSummary.getLatestRevisionState() != null) {
            String rev = payrollSummary.getLatestRevisionState();
            if ("CALCULATED".equals(rev) && perms.contains("payroll:verify")) {
                items.add(ActionQueueItem.builder()
                        .key("payroll_pending_verify")
                        .label("Bảng lương kỳ " + month + "/" + year + " chờ thẩm tra")
                        .count(1)
                        .route("/manager/payroll")
                        .severity("warning")
                        .build());
            } else if ("VERIFIED".equals(rev) && perms.contains("payroll:hr_confirm")) {
                items.add(ActionQueueItem.builder()
                        .key("payroll_pending_hr_confirm")
                        .label("Bảng lương kỳ " + month + "/" + year + " chờ HR xác nhận")
                        .count(1)
                        .route("/manager/payroll")
                        .severity("warning")
                        .build());
            } else if ("HR_CONFIRMED".equals(rev) && perms.contains("payroll:approve")) {
                items.add(ActionQueueItem.builder()
                        .key("payroll_pending_approve")
                        .label("Bảng lương kỳ " + month + "/" + year + " chờ Giám đốc phê duyệt")
                        .count(1)
                        .route("/manager/payroll")
                        .severity("danger")
                        .build());
            }
        }

        // 9. Lệnh chi lương chờ ký duyệt chữ ký số
        if (payrollSummary != null && payrollSummary.getPendingDisbursementOrders() > 0 && perms.contains("disbursement:sign_approve")) {
            items.add(ActionQueueItem.builder()
                    .key("disbursements_pending_sign")
                    .label("Lệnh chi lương chờ ký duyệt điện tử")
                    .count(payrollSummary.getPendingDisbursementOrders())
                    .route("/manager/disbursements")
                    .severity("danger")
                    .build());
        }

        // 10. Phiếu hỗ trợ nhân sự từ Trợ lý AI được giao cho currentUser
        if (meId != null && chatbotHandoffRepository != null) {
            long pendingHandoffs = chatbotHandoffRepository.countByAssigneeIdAndStatus(meId, "PENDING");
            if (pendingHandoffs > 0) {
                items.add(ActionQueueItem.builder()
                        .key("chatbot_handoffs")
                        .label("Yêu cầu hỗ trợ nhân sự từ Trợ lý AI")
                        .count((int) pendingHandoffs)
                        .route("/manager/users")
                        .severity("info")
                        .build());
            }
        }

        return items;
    }

    private String resolveScopeLabel(User user, Set<String> perms) {
        if (perms.contains("report:executive")) {
            return "Toàn công ty";
        }
        if (user != null) {
            if ("ROLE_DIRECTOR".equalsIgnoreCase(user.getRole()) && user.getBranch() != null && user.getBranch().getBranchName() != null) {
                return user.getBranch().getBranchName();
            }
            if (user.getDepartment() != null && !user.getDepartment().isBlank()) {
                return user.getDepartment();
            }
            if (user.getBranch() != null && user.getBranch().getBranchName() != null) {
                return user.getBranch().getBranchName();
            }
        }
        return "Phạm vi quản lý";
    }

    private static PersonStatusItem toPersonStatusItem(UserNodeState node) {
        return PersonStatusItem.builder()
                .userId(node.getUserId())
                .fullName(node.getFullName())
                .jobTitle(node.getJobTitle())
                .departmentName(node.getDepartmentName())
                .branchName(node.getBranchName())
                .managerName(node.getManagerName())
                .status(node.getFocusDayStatusLabel())
                .checkIn(node.getFocusDayCheckIn())
                .checkOut(node.getFocusDayCheckOut())
                .leaveReason(node.getFocusDayLeaveReason())
                .detail(node.getFocusDayDetail())
                .build();
    }

    private static AttendanceAlertItem toAlert(UserNodeState node, String type) {
        return AttendanceAlertItem.builder()
                .attendanceId(node.getFocusDayAttendanceId())
                .userId(node.getUserId())
                .fullName(node.getFullName() != null ? node.getFullName() : "Nhân sự")
                .department(node.getDepartmentName() != null ? node.getDepartmentName() : "Chưa xếp phòng")
                .type(type)
                .checkInTime(node.getFocusDayCheckIn() != null ? node.getFocusDayCheckIn() : "--:--")
                .status(node.getFocusDayStatus())
                .detail(node.getFocusDayDetail())
                .build();
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String shortDayOfWeek(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "T2";
            case TUESDAY -> "T3";
            case WEDNESDAY -> "T4";
            case THURSDAY -> "T5";
            case FRIDAY -> "T6";
            case SATURDAY -> "T7";
            case SUNDAY -> "CN";
        };
    }
}
