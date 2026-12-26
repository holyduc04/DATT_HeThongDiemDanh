package com.attendance.module.attendance.service;

import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.WorkflowNotificationService;

import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.TimesheetDeptConfirmationStatus;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;

import com.attendance.module.adjustment.dto.OpenPaidTimesheetAdjustmentRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.workday.application.PeriodWindowService;
import com.attendance.module.workday.domain.model.ClosingBlocker;
import com.attendance.module.workday.domain.model.ClosingGateResult;
import com.attendance.module.workday.domain.model.PeriodWindow;
import com.attendance.module.workday.domain.policy.PeriodClosingGate;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TimesheetService {

    private final TimesheetPeriodRepository periodRepository;
    private final TimesheetDeptConfirmationRepository confirmationRepository;
    private final DailyTimesheetSnapshotService dailyTimesheetSnapshotService;
    private final DepartmentRepository departmentRepository;
    private final PayrollPeriodRepository payrollPeriodRepository;
    private final BankDisbursementOrderRepository disbursementOrderRepository;
    private final AuditLogService auditLogService;
    private final DataScopeService dataScopeService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final TimesheetRequestGateService requestGate;
    private final jakarta.persistence.EntityManager entityManager;

    @Autowired(required = false)
    private PeriodWindowService periodWindowService;

    @Autowired(required = false)
    private TimesheetDraftService timesheetDraftService;

    @Autowired(required = false)
    private WorkflowNotificationService workflowNotificationService;

    private final PeriodClosingGate periodClosingGate = new PeriodClosingGate();

    List<Department> requiredDepartments(TimesheetPeriod period) {
        PeriodWindow window = resolveOperationalWindow(period, null);
        var start = window.startDate();
        var end = window.endDate() != null ? window.endDate() : start.withDayOfMonth(start.lengthOfMonth());
        Set<Long> historical = new HashSet<>(jdbc.queryForList("""
                SELECT department_id FROM timesheet_daily_lines WHERE period_id = ? AND department_id IS NOT NULL
                UNION SELECT u.department_id FROM users u JOIN attendances a ON a.user_id = u.id
                  WHERE a.work_date BETWEEN ? AND ? AND u.department_id IS NOT NULL
                UNION SELECT u.department_id FROM users u JOIN user_shift_schedules s ON s.user_id = u.id
                  WHERE s.schedule_date BETWEEN ? AND ? AND u.department_id IS NOT NULL
                """, Long.class, period.getId(), start, end, start, end));
        return departmentRepository.findAll().stream().filter(d ->
                d.getStatus() == com.attendance.enums.AccountStatus.ACTIVE || historical.contains(d.getId())).toList();
    }

    @Transactional
    public TimesheetPeriod getOrCreatePeriod(Long tenantId, Integer month, Integer year) {
        requestGate.lockMonth(month, year);
        return periodRepository.findByMonthAndYear(month, year)
                .orElseGet(() -> {
                    LocalDate initialStart = periodWindowService != null
                            ? periodWindowService.resolveInitialStartDate(month, year)
                            : LocalDate.of(year, month, 1);
                    TimesheetPeriod period = TimesheetPeriod.builder()
                            .month(month)
                            .year(year)
                            .startDate(initialStart)
                            .status(com.attendance.enums.TimesheetPeriodStatus.OPEN)
                            .currentRevision(1)
                            .build();
                    period = periodRepository.save(period);

                    // Khởi tạo trạng thái xác nhận cho tất cả phòng ban
                    List<Department> departments = requiredDepartments(period);
                    for (Department dept : departments) {
                        TimesheetDeptConfirmation conf = TimesheetDeptConfirmation.builder()
                                .periodId(period.getId())
                                .revisionNumber(1)
                                .departmentId(dept.getId())
                                .status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING)
                                .build();
                        confirmationRepository.save(conf);
                    }

                    return period;
                });
    }

    /** Backfills missing monthly periods from the earliest attendance-related data through the current month. */
    @Transactional
    public void ensurePeriodsThroughCurrentMonth() {
        java.time.YearMonth current = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        java.sql.Date earliestDataDate = jdbc.queryForObject("""
                SELECT MIN(activity_date) FROM (
                    SELECT MIN(work_date) AS activity_date FROM attendances
                    UNION ALL SELECT MIN(schedule_date) AS activity_date FROM user_shift_schedules
                    UNION ALL SELECT MIN(start_date) AS activity_date FROM employee_requests
                ) activity_dates
                """, java.sql.Date.class);
        java.time.YearMonth firstMonth = earliestDataDate == null
                ? current
                : java.time.YearMonth.from(earliestDataDate.toLocalDate());
        for (java.time.YearMonth month = firstMonth; !month.isAfter(current); month = month.plusMonths(1)) {
            getOrCreatePeriod(1L, month.getMonthValue(), month.getYear());
        }
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetDeptConfirmation confirmDepartment(Long tenantId, Long periodId, Long departmentId, User operator, String note) {
        return confirmDepartment(tenantId, periodId, departmentId, operator, note, null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetDeptConfirmation confirmDepartment(Long tenantId, Long periodId, Long departmentId, User operator,
                                                       String note, LocalDate cutoffDate) {
        if (!dataScopeService.canAccessDepartment(departmentId, "timesheet:confirm_dept")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xác nhận bảng công của phòng ban này");
        }
        TimesheetPeriod period = periodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        requestGate.lockMonth(period.getMonth(), period.getYear());
        entityManager.refresh(period);

        if (com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ bảng công đã bị khóa, không thể xác nhận thêm");
        }
        PeriodWindow window = resolveOperationalWindow(period, cutoffDate);
        enforceClosingGate(period, departmentId, window);

        Department department = departmentRepository.findById(departmentId).orElse(null);
        boolean isDirectManager = department != null
                && department.getManager() != null
                && operator != null
                && Objects.equals(department.getManager().getId(), operator.getId());
        String finalNote;
        if (!isDirectManager) {
            if (note == null || note.isBlank()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Xác nhận thay bảng công phòng ban bắt buộc phải nêu rõ lý do (ví dụ: phòng khuyết trưởng phòng, trưởng phòng vắng mặt...)");
            }
            String trimmed = note.trim();
            finalNote = trimmed.startsWith("[Xác nhận thay]") ? trimmed : "[Xác nhận thay] " + trimmed;
            if (finalNote.length() > 500) {
                finalNote = finalNote.substring(0, 500);
            }
        } else {
            finalNote = (note != null && !note.isBlank()) ? note.trim() : null;
        }

        TimesheetDeptConfirmation conf = confirmationRepository
                .findByPeriodIdAndRevisionNumberAndDepartmentId(periodId, period.getCurrentRevision(), departmentId)
                .orElseGet(() -> TimesheetDeptConfirmation.builder()
                        .periodId(periodId)
                        .revisionNumber(period.getCurrentRevision())
                        .departmentId(departmentId)
                        .build());

        conf.setStatus(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED);
        conf.setConfirmedBy(operator != null ? operator.getId() : null);
        conf.setConfirmedAt(LocalDateTime.now());
        conf.setNote(finalNote);

        TimesheetDeptConfirmation saved = confirmationRepository.save(conf);

        String auditDetail = isDirectManager
                ? "CONFIRMED on dept " + departmentId
                : "PROXY CONFIRMED on dept " + departmentId + ": " + finalNote;
        auditLogService.record("CONFIRM_TIMESHEET_DEPT", "TimesheetDeptConfirmation", saved.getId(), operator,
                "PENDING", auditDetail);

        return saved;
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetDeptConfirmation rejectDepartment(Long tenantId, Long periodId, Long departmentId, User operator, String note) {
        if (note == null || note.isBlank() || note.trim().length() > 500) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Cần nhập lý do trả bảng công tối đa 500 ký tự");
        }
        note = note.trim();
        if (!dataScopeService.canAccessDepartment(departmentId, "timesheet:reject_dept")
                && !dataScopeService.canAccessDepartment(departmentId, "timesheet:confirm_dept")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền trả bảng công của phòng ban này");
        }
        TimesheetPeriod period = periodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        requestGate.lockMonth(period.getMonth(), period.getYear());
        entityManager.refresh(period);

        if (com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ bảng công đã bị khóa");
        }

        TimesheetDeptConfirmation conf = confirmationRepository
                .findByPeriodIdAndRevisionNumberAndDepartmentId(periodId, period.getCurrentRevision(), departmentId)
                .orElseGet(() -> TimesheetDeptConfirmation.builder()
                        .periodId(periodId)
                        .revisionNumber(period.getCurrentRevision())
                        .departmentId(departmentId)
                        .build());

        conf.setStatus(com.attendance.enums.TimesheetDeptConfirmationStatus.REJECTED);
        conf.setConfirmedBy(operator != null ? operator.getId() : null);
        conf.setConfirmedAt(LocalDateTime.now());
        conf.setNote(note);

        TimesheetDeptConfirmation saved = confirmationRepository.save(conf);

        auditLogService.record("REJECT_TIMESHEET_DEPT", "TimesheetDeptConfirmation", saved.getId(), operator,
                "PENDING", "REJECTED on dept " + departmentId + ": " + note);

        return saved;
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetPeriod lockCompany(Long tenantId, Long periodId, User operator) {
        return lockCompany(tenantId, periodId, operator, false, null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetPeriod lockCompany(Long tenantId, Long periodId, User operator,
                                       boolean acknowledgeUnconfirmedDepartments) {
        return lockCompany(tenantId, periodId, operator, acknowledgeUnconfirmedDepartments, null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetPeriod lockCompany(Long tenantId, Long periodId, User operator,
                                       boolean acknowledgeUnconfirmedDepartments,
                                       LocalDate cutoffDate) {
        TimesheetPeriod period = periodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        requestGate.lockMonth(period.getMonth(), period.getYear());
        entityManager.refresh(period);

        if (com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ bảng công này đã được khóa trước đó!");
        }
        PeriodWindow lockWindow = periodWindowService != null
                ? periodWindowService.resolveLockWindow(period, cutoffDate)
                : new PeriodWindow(
                        period.getStartDate() != null ? period.getStartDate() : LocalDate.of(period.getYear(), period.getMonth(), 1),
                        cutoffDate != null ? cutoffDate : LocalDate.of(period.getYear(), period.getMonth(), 1).withDayOfMonth(LocalDate.of(period.getYear(), period.getMonth(), 1).lengthOfMonth()),
                        false);
        enforceClosingGate(period, null, lockWindow);

        List<Department> departments = requiredDepartments(period);
        List<TimesheetDeptConfirmation> confirmations = confirmationRepository
                .findByPeriodIdAndRevisionNumber(periodId, period.getCurrentRevision());

        Map<Long, com.attendance.enums.TimesheetDeptConfirmationStatus> statusMap = new HashMap<>();
        for (TimesheetDeptConfirmation c : confirmations) {
            statusMap.put(c.getDepartmentId(), c.getStatus());
        }

        List<String> unconfirmedDepts = new ArrayList<>();
        for (Department dept : departments) {
            com.attendance.enums.TimesheetDeptConfirmationStatus status = statusMap.get(dept.getId());
            if (!com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED.matches(status)) {
                unconfirmedDepts.add(dept.getDepartmentName() != null ? dept.getDepartmentName() : "Dept#" + dept.getId());
            }
        }

        if (!unconfirmedDepts.isEmpty() && !acknowledgeUnconfirmedDepartments) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Không thể khóa bảng công! Còn " + unconfirmedDepts.size() + " phòng ban chưa xác nhận hoặc bị từ chối: " +
                            String.join(", ", unconfirmedDepts));
        }

        period.setStartDate(lockWindow.startDate());
        period.setEndDate(lockWindow.endDate());
        period.setStatus(com.attendance.enums.TimesheetPeriodStatus.LOCKED);
        period.setLockedAt(LocalDateTime.now());
        period.setLockedBy(operator != null ? operator.getId() : null);
        period.setContentHash(generateRevisionHash(tenantId, periodId, period.getCurrentRevision()));
        period.setReopenReason(null);
        period.setReopenCaseId(null);
        period.setReopenPreIntakeId(null);
        period.setReopenPaidRevisionId(null);
        period.setReopenOpenedBy(null);
        periodRepository.save(period);

        // Sinh bản chụp dữ liệu công tổng hợp (TimesheetLines) đúng theo khoảng ngày chốt [startDate, endDate]
        snapshotTimesheetLines(tenantId, periodId, period.getCurrentRevision(), lockWindow.startDate(), lockWindow.endDate());

        auditLogService.record("LOCK_TIMESHEET_COMPANY", "TimesheetPeriod", period.getId(), operator,
                "OPEN", "LOCKED revision " + period.getCurrentRevision()
                        + " [" + lockWindow.startDate() + " -> " + lockWindow.endDate() + "]"
                        + (acknowledgeUnconfirmedDepartments && !unconfirmedDepts.isEmpty()
                        ? "; operator acknowledged unconfirmed departments: " + String.join(", ", unconfirmedDepts)
                        : ""));

        if (workflowNotificationService != null) {
            try {
                workflowNotificationService.notifyByPermission(
                        "payroll:calculate",
                        Set.of(),
                        "TIMESHEET_LOCKED",
                        "TIMESHEET",
                        String.format("Kỳ công Tháng %02d/%d đã khóa", period.getMonth(), period.getYear()),
                        String.format("Bảng công Tháng %02d/%d (Lần %d) đã được khóa. Đã sẵn sàng để lập bảng tính lương.",
                                period.getMonth(), period.getYear(), period.getCurrentRevision()),
                        "/manager/payroll",
                        "TimesheetPeriod",
                        period.getId(),
                        "HIGH"
                );
            } catch (Exception ignored) {
                // Non-fatal: notification failure must not roll back timesheet lock
            }
        }

        return period;
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetPeriod unlock(Long tenantId, Long periodId, User operator) {
        TimesheetPeriod period = periodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        requestGate.lockMonth(period.getMonth(), period.getYear());
        entityManager.refresh(period);

        if (!com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chỉ có thể mở lại kỳ bảng công đang bị khóa!");
        }

        if (countPaidRegularRevisions(periodId) > 0) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Kỳ đã chi lương chỉ được mở bằng hồ sơ điều chỉnh được ủy quyền");
        }

        // Kiểm tra xem kỳ này đã được chi trả tiền lương chưa
        Optional<PayrollPeriod> payrollPeriodOpt = payrollPeriodRepository.findByMonthAndYear(period.getMonth(), period.getYear());
        if (payrollPeriodOpt.isPresent()) {
            Optional<BankDisbursementOrder> orderOpt = disbursementOrderRepository.findByPeriodId(payrollPeriodOpt.get().getId());
            if (orderOpt.isPresent()) {
                com.attendance.enums.DisbursementOrderStatus disbStatus = orderOpt.get().getStatus();
                if (com.attendance.enums.DisbursementOrderStatus.SUCCESS.matches(disbStatus) || com.attendance.enums.DisbursementOrderStatus.PROCESSING.matches(disbStatus)) {
                    throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                            "Không thể mở lại bảng công! Lệnh chi lương cho kỳ này đã hoặc đang được giải ngân.");
                }
            }
        }

        int nextRevision = period.getCurrentRevision() + 1;
        period.setCurrentRevision(nextRevision);
        period.setStatus(com.attendance.enums.TimesheetPeriodStatus.REOPENED);
        period.setContentHash(null);
        period.setLockedAt(null);
        period.setLockedBy(null);
        period.setReopenReason(null);
        period.setReopenCaseId(null);
        period.setReopenPreIntakeId(null);
        period.setReopenPaidRevisionId(null);
        period.setReopenOpenedBy(null);
        periodRepository.save(period);

        // Khởi tạo các bản ghi confirmation PENDING cho revision mới
        List<Department> departments = requiredDepartments(period);
        for (Department dept : departments) {
            TimesheetDeptConfirmation conf = TimesheetDeptConfirmation.builder()
                    .periodId(periodId)
                    .revisionNumber(nextRevision)
                    .departmentId(dept.getId())
                    .status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING)
                    .build();
            confirmationRepository.save(conf);
        }

        auditLogService.record("UNLOCK_TIMESHEET_COMPANY", "TimesheetPeriod", period.getId(), operator,
                "LOCKED", "REOPENED new revision " + nextRevision);

        return period;
    }

    /** Opens a new timesheet revision while preserving the paid payroll and bank order. */
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetPeriod openPaidAdjustment(Long tenantId, Long periodId, User operator,
                                              OpenPaidTimesheetAdjustmentRequest request) {
        if (operator == null || request == null || request.reason() == null
                || request.reason().isBlank() || request.reason().trim().length() > 500
                || (request.caseId() == null) == (request.preIntakeId() == null)
                || request.caseId() != null && request.caseId() <= 0
                || request.preIntakeId() != null && request.preIntakeId() <= 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần đúng một hồ sơ điều chỉnh hoặc tiếp nhận đơn muộn và lý do hợp lệ");
        }
        // Shared order with adjustment calculation: global policy, month gate, period, source.
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Long.class);
        TimesheetPeriod period = periodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        requestGate.lockMonth(period.getMonth(), period.getYear());
        List<Long> locked = jdbc.queryForList("SELECT id FROM timesheet_periods WHERE id = ? FOR UPDATE",
                Long.class, periodId);
        if (locked.isEmpty()) throw new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công");
        entityManager.refresh(period);
        if (!com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chỉ mở điều chỉnh khi kỳ công đang khóa");
        }
        List<Long> paid = jdbc.queryForList("""
                SELECT r.id FROM payroll_revisions r JOIN payroll_runs run ON run.id = r.run_id
                WHERE run.timesheet_period_id = ? AND run.run_type = 'REGULAR' AND r.state = 'PAID'
                FOR UPDATE
                """, Long.class, periodId);
        if (paid.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ phải có đúng một bản lương thường đã chi để mở điều chỉnh");
        }
        Long paidRevisionId = paid.get(0);
        Long userId;
        EmployeeRequestPayload.LateIntakePayload pendingPreIntake = null;
        if (request.caseId() != null) {
            List<Map<String, Object>> cases = jdbc.queryForList("""
                    SELECT c.user_id, c.payroll_revision_id, c.source_kind, c.source_id,
                           c.case_kind, c.source_status_at_intake, c.status
                    FROM payroll_adjustment_cases c WHERE c.id = ? FOR UPDATE
                    """, request.caseId());
            if (cases.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
            Map<String, Object> adjustmentCase = cases.get(0);
            userId = ((Number) adjustmentCase.get("user_id")).longValue();
            String source = String.valueOf(adjustmentCase.get("source_kind"));
            String kind = String.valueOf(adjustmentCase.get("case_kind"));
            String intakeStatus = String.valueOf(adjustmentCase.get("source_status_at_intake"));
            if (((Number) adjustmentCase.get("payroll_revision_id")).longValue() != paidRevisionId
                    || !"AWAITING_CALCULATION".equals(adjustmentCase.get("status"))
                    || !("LEAVE".equals(source) || "ATTENDANCE_CORRECTION".equals(source))
                    || !("LATE_REQUEST".equals(kind) && "PENDING".equals(intakeStatus)
                    || "LEAVE".equals(source) && "CANCEL_APPROVED".equals(kind)
                    && "APPROVED".equals(intakeStatus))) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Hồ sơ điều chỉnh không thuộc bản lương đã chi hoặc không hợp lệ để mở công");
            }
            List<String> sourceRows = "LEAVE".equals(source)
                    ? jdbc.queryForList(
                            "SELECT status FROM employee_requests WHERE id = ? AND request_type IN ('LEAVE', 'OVERTIME') FOR UPDATE",
                            String.class, adjustmentCase.get("source_id"))
                    : jdbc.queryForList(
                            "SELECT status FROM employee_requests WHERE id = ? AND request_type = 'ATTENDANCE_CORRECTION' FOR UPDATE",
                            String.class, adjustmentCase.get("source_id"));
            if (sourceRows.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
            String currentStatus = sourceRows.get(0);
            if ("REJECTED".equals(currentStatus)
                    || "LATE_REQUEST".equals(kind)
                    && !("PENDING".equals(currentStatus) || "APPROVED".equals(currentStatus))
                    || "CANCEL_APPROVED".equals(kind) && !"APPROVED".equals(currentStatus)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Trạng thái đơn hiện tại không còn phù hợp để mở công điều chỉnh");
            }
        } else {
            // V65 creates this typed authorization before a late request has a source ID.
            List<Map<String, Object>> intakes = jdbc.queryForList("""
                    SELECT user_id, payload_json
                    FROM employee_requests WHERE id = ? AND request_type = 'LATE_INTAKE' FOR UPDATE
                    """, request.preIntakeId());
            if (intakes.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
            Map<String, Object> intake = intakes.get(0);
            userId = ((Number) intake.get("user_id")).longValue();
            EmployeeRequestPayload.LateIntakePayload lp =
                    EmployeeRequestPayload.parseLateIntake((String) intake.get("payload_json"));
            if (!Objects.equals(lp.periodId(), periodId)
                    || !"AUTHORIZED".equals(lp.intakeStatus())
                    || lp.openedRevision() != null
                    || lp.authorizedAtLocalDateTime() == null
                    || lp.authorizedBy() == null
                    || lp.authorizedBy().equals(userId)
                    || !lp.isUnexpired(LocalDateTime.now())
                    || !("LEAVE".equals(lp.sourceKind())
                    || "ATTENDANCE_CORRECTION".equals(lp.sourceKind()))) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Tiếp nhận đơn muộn chưa được ủy quyền cho kỳ công này");
            }
            pendingPreIntake = lp;
        }
        if (operator.getId().equals(userId)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Không tự mở điều chỉnh công của chính mình");
        }
        if (!dataScopeService.canAccessUser(userId, "timesheet:unlock")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Không có phạm vi mở điều chỉnh công của nhân viên này");
        }
        Long activeRuns = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_adjustment_runs ar
                JOIN payroll_revisions original ON original.id = ar.original_revision_id
                JOIN payroll_runs run ON run.id = original.run_id
                WHERE run.timesheet_period_id = ? AND ar.state NOT IN ('SETTLED', 'REJECTED')
                """, Long.class, periodId);
        if (activeRuns != null && activeRuns > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Còn đợt điều chỉnh lương đang xử lý trong kỳ này");
        }
        Long paidOrdersWithEvidence = jdbc.queryForObject("""
                SELECT COUNT(*) FROM bank_disbursement_orders o
                WHERE o.payroll_revision_id = ? AND o.status = 'SUCCESS'
                  AND o.payload_hash IS NOT NULL AND CHAR_LENGTH(o.payload_hash) = 64
                  AND o.signature IS NOT NULL AND CHAR_LENGTH(o.signature) > 0
                  AND EXISTS (SELECT 1 FROM payment_obligations po WHERE po.payroll_revision_id = ?)
                  AND NOT EXISTS (
                    SELECT 1 FROM payment_obligations po
                    WHERE po.payroll_revision_id = ? AND (po.status <> 'PAID'
                      OR NOT EXISTS (
                        SELECT 1 FROM disbursement_items i
                        WHERE i.order_id = o.id AND i.obligation_id = po.id
                          AND i.status = 'SUCCESS'
                          AND EXISTS (
                            SELECT 1 FROM bank_disbursement_result_evidence e
                            WHERE e.order_id = o.id AND e.item_id = i.id
                              AND e.signed_payload IS NOT NULL AND CHAR_LENGTH(e.signed_payload) > 0
                              AND e.signature IS NOT NULL AND CHAR_LENGTH(e.signature) > 0
                              AND CASE WHEN JSON_VALID(e.signed_payload)
                                  THEN JSON_UNQUOTE(JSON_EXTRACT(e.signed_payload, '$.status'))
                                  ELSE NULL END = 'SUCCESS'
                          )
                      ))
                  )
                  AND NOT EXISTS (
                    SELECT 1 FROM disbursement_items i
                    LEFT JOIN payment_obligations po ON po.id = i.obligation_id
                    WHERE i.order_id = o.id AND (po.id IS NULL
                      OR po.payroll_revision_id <> ?
                      OR (i.active_attempt = TRUE AND i.status <> 'SUCCESS'))
                  )
                """, Long.class, paidRevisionId, paidRevisionId, paidRevisionId, paidRevisionId);
        if (paidOrdersWithEvidence == null || paidOrdersWithEvidence != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Bản lương đã chi thiếu lệnh SUCCESS hoặc chứng cứ ngân hàng ký số của từng khoản");
        }
        Long processingOrders = jdbc.queryForObject("""
                SELECT COUNT(*) FROM bank_disbursement_orders o
                JOIN payroll_revisions r ON r.id = o.payroll_revision_id
                JOIN payroll_runs run ON run.id = r.run_id
                WHERE run.timesheet_period_id = ? AND o.status = 'PROCESSING'
                """, Long.class, periodId);
        if (processingOrders != null && processingOrders > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Còn lệnh chi lương đang chờ ngân hàng xử lý trong kỳ");
        }
        int previousRevision = period.getCurrentRevision();
        int nextRevision = previousRevision + 1;
        period.setCurrentRevision(nextRevision);
        period.setStatus(com.attendance.enums.TimesheetPeriodStatus.REOPENED);
        period.setContentHash(null);
        period.setLockedAt(null);
        period.setLockedBy(null);
        period.setReopenReason(request.reason().trim());
        period.setReopenCaseId(request.caseId());
        period.setReopenPreIntakeId(request.preIntakeId());
        period.setReopenPaidRevisionId(paidRevisionId);
        period.setReopenOpenedBy(operator.getId());
        periodRepository.save(period);
        for (Department department : requiredDepartments(period)) {
            confirmationRepository.save(TimesheetDeptConfirmation.builder()
                    .periodId(periodId).revisionNumber(nextRevision).departmentId(department.getId())
                    .status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING).build());
        }
        entityManager.flush();
        if (request.preIntakeId() != null && pendingPreIntake != null) {
            LocalDateTime now = LocalDateTime.now();
            EmployeeRequestPayload.LateIntakePayload openedPayload =
                    pendingPreIntake.withOpened(nextRevision, now, now.plusDays(2));
            int changed = jdbc.update("""
                    UPDATE employee_requests
                    SET status = 'PENDING', payload_json = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE id = ? AND request_type = 'LATE_INTAKE' AND status = 'PENDING'
                    """, EmployeeRequestPayload.toJson(openedPayload), request.preIntakeId());
            if (changed != 1) throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Tiếp nhận đơn muộn đã được dùng để mở kỳ khác");
        }
        auditLogService.record("OPEN_PAID_TIMESHEET_ADJUSTMENT", "TimesheetPeriod", periodId,
                operator, "LOCKED revision " + previousRevision,
                "REOPENED revision " + nextRevision + "; case=" + request.caseId()
                        + "; preIntake=" + request.preIntakeId());
        return period;
    }

    private long countPaidRegularRevisions(Long periodId) {
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_revisions r JOIN payroll_runs run ON run.id = r.run_id
                WHERE run.timesheet_period_id = ? AND run.run_type = 'REGULAR' AND r.state = 'PAID'
                """, Long.class, periodId);
        return count == null ? 0 : count;
    }

    private void snapshotTimesheetLines(Long tenantId, Long periodId, Integer revisionNumber,
                                        LocalDate startDate, LocalDate endDate) {
        dailyTimesheetSnapshotService.snapshot(periodId, revisionNumber, startDate, endDate);
    }

    private PeriodWindow resolveOperationalWindow(TimesheetPeriod period, LocalDate requestedCutoffDate) {
        if (periodWindowService != null) {
            return periodWindowService.resolveDraftWindow(period, requestedCutoffDate);
        }
        LocalDate start = period.getStartDate() != null
                ? period.getStartDate()
                : LocalDate.of(period.getYear(), period.getMonth(), 1);
        LocalDate end = requestedCutoffDate != null ? requestedCutoffDate
                : (period.getEndDate() != null ? period.getEndDate() : start.withDayOfMonth(start.lengthOfMonth()));
        return new PeriodWindow(start, end, period.getEndDate() == null);
    }

    /**
     * Cổng kiểm tra thống nhất (Hexagon PeriodClosingGate) dùng chung cho cả Xác nhận phòng ban và Khóa bảng công:
     * kiểm tra cả đơn chờ xử lý lẫn các ca chưa hoàn tất trong đúng khoảng [startDate, endDate].
     */
    private void enforceClosingGate(TimesheetPeriod period, Long departmentId, PeriodWindow window) {
        LocalDate first = window.startDate();
        LocalDate last = window.endDate() != null ? window.endDate() : first.withDayOfMonth(first.lengthOfMonth());
        java.sql.Date start = java.sql.Date.valueOf(first);
        java.sql.Date end = java.sql.Date.valueOf(last);
        long leaves = countPending("""
                SELECT COUNT(*) FROM employee_requests r JOIN users u ON u.id = r.user_id
                WHERE r.request_type IN ('LEAVE', 'OVERTIME')
                  AND r.status IN ('PENDING', 'PENDING_PEER', 'PENDING_TIER_1', 'PENDING_TIER_2')
                  AND r.start_date <= ? AND r.end_date >= ?
                  AND (? IS NULL OR u.department_id = ?)
                """, end, start, departmentId, departmentId);
        long swaps = countPendingShiftChanges(start, end, departmentId);
        long corrections = countPending("""
                SELECT COUNT(*) FROM employee_requests r
                LEFT JOIN attendances a ON a.id = r.attendance_id JOIN users u ON u.id = r.user_id
                WHERE r.request_type = 'ATTENDANCE_CORRECTION'
                  AND r.status IN ('PENDING', 'PENDING_PEER', 'PENDING_TIER_1', 'PENDING_TIER_2')
                  AND COALESCE(r.start_date, a.work_date) BETWEEN ? AND ?
                  AND (? IS NULL OR u.department_id = ?)
                """, start, end, departmentId, departmentId);
        long remote = countPending("""
                SELECT COUNT(*) FROM attendances a JOIN users u ON u.id = a.user_id
                WHERE a.status IN ('PENDING_REMOTE', 'PENDING_REMOTE_CHECKOUT', 'CHỜ DUYỆT TỪ XA', 'CHỜ DUYỆT RA CA TỪ XA') AND a.work_date BETWEEN ? AND ?
                  AND (? IS NULL OR u.department_id = ?)
                """, start, end, departmentId, departmentId);
        long lateIntakes = countPendingLateIntakes(period.getId(), departmentId);

        List<ClosingBlocker> shiftBlockers = new ArrayList<>();
        if (timesheetDraftService != null && window.hasDays()) {
            if (departmentId != null) {
                shiftBlockers.addAll(timesheetDraftService.findClosingBlockers(period, departmentId, last));
            } else {
                List<Long> deptIds = requiredDepartments(period).stream()
                        .map(Department::getId)
                        .filter(Objects::nonNull)
                        .toList();
                shiftBlockers.addAll(timesheetDraftService.findClosingBlockersForDepartments(period, deptIds, last));
            }
        }

        ClosingGateResult gateResult = periodClosingGate.evaluate(
                shiftBlockers, leaves, swaps, corrections, remote, lateIntakes);
        if (!gateResult.allowed()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, gateResult.buildErrorMessage());
        }
    }

    private long countPendingShiftChanges(java.sql.Date start, java.sql.Date end, Long departmentId) {
        List<Object[]> rows = jdbc.query("""
                SELECT u.department_id, r.payload_json
                FROM employee_requests r
                JOIN users u ON u.id = r.user_id
                WHERE r.request_type = 'SHIFT_CHANGE'
                  AND r.status IN ('PENDING', 'PENDING_PEER', 'PENDING_TIER_1', 'PENDING_TIER_2')
                  AND r.start_date <= ? AND r.end_date >= ?
                """, (rs, n) -> new Object[] {
                        rs.getObject("department_id") == null ? null : ((Number) rs.getObject("department_id")).longValue(),
                        rs.getString("payload_json")
                }, end, start);
        if (departmentId == null) {
            return rows.size();
        }
        long count = 0;
        for (Object[] row : rows) {
            Long userDeptId = (Long) row[0];
            if (departmentId.equals(userDeptId)) {
                count++;
                continue;
            }
            Long targetUserId = com.attendance.module.leave.model.EmployeeRequestPayload
                    .parseShiftChange((String) row[1]).targetUserId();
            if (targetUserId != null) {
                List<Long> peerDepts = jdbc.queryForList(
                        "SELECT department_id FROM users WHERE id = ?", Long.class, targetUserId);
                if (!peerDepts.isEmpty() && departmentId.equals(peerDepts.get(0))) {
                    count++;
                }
            }
        }
        return count;
    }

    private long countPendingLateIntakes(Long periodId, Long departmentId) {
        List<Object[]> rows = jdbc.query("""
                SELECT u.department_id, r.payload_json
                FROM employee_requests r
                JOIN users u ON u.id = r.user_id
                WHERE r.request_type = 'LATE_INTAKE' AND r.status = 'PENDING'
                """, (rs, n) -> new Object[] {
                        rs.getObject("department_id") == null ? null : ((Number) rs.getObject("department_id")).longValue(),
                        rs.getString("payload_json")
                });
        long count = 0;
        for (Object[] row : rows) {
            Long userDeptId = (Long) row[0];
            if (departmentId != null && !departmentId.equals(userDeptId)) {
                continue;
            }
            EmployeeRequestPayload.LateIntakePayload lp =
                    EmployeeRequestPayload.parseLateIntake((String) row[1]);
            if (Objects.equals(periodId, lp.periodId()) && "OPENED".equals(lp.intakeStatus())) {
                count++;
            }
        }
        return count;
    }

    private long countPending(String sql, Object... args) {
        Long count = jdbc.queryForObject(sql, Long.class, args);
        return count == null ? 0 : count;
    }

    private String generateRevisionHash(Long tenantId, Long periodId, Integer revisionNumber) {
        try {
            String raw = tenantId + ":" + periodId + ":" + revisionNumber + ":" + System.currentTimeMillis();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }
}
