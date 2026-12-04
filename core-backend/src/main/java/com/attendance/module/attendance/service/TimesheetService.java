package com.attendance.module.attendance.service;

import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.model.TimesheetRevision;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.attendance.repository.TimesheetRevisionRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.TimesheetDeptConfirmationStatus;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.enums.TimesheetRevisionStatus;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;

import com.attendance.module.adjustment.dto.OpenPaidTimesheetAdjustmentRequest;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TimesheetService {

    private final TimesheetPeriodRepository periodRepository;
    private final TimesheetRevisionRepository revisionRepository;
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

    List<Department> requiredDepartments(TimesheetPeriod period) {
        var start = java.time.LocalDate.of(period.getYear(), period.getMonth(), 1);
        var end = start.withDayOfMonth(start.lengthOfMonth());
        Set<Long> historical = new HashSet<>(jdbc.queryForList("""
                SELECT department_id FROM timesheet_daily_lines WHERE period_id = ? AND department_id IS NOT NULL
                UNION SELECT u.department_id FROM users u JOIN attendances a ON a.user_id = u.id
                  WHERE a.date BETWEEN ? AND ? AND u.department_id IS NOT NULL
                UNION SELECT u.department_id FROM users u JOIN user_shift_schedules s ON s.user_id = u.id
                  WHERE s.schedule_date BETWEEN ? AND ? AND u.department_id IS NOT NULL
                """, Long.class, period.getId(), start, end, start, end));
        return departmentRepository.findAll().stream().filter(d ->
                d.getStatus() == com.attendance.enums.AccountStatus.ACTIVE || historical.contains(d.getId())).toList();
    }

    @Transactional
    public TimesheetPeriod getOrCreatePeriod(Long tenantId, Integer month, Integer year) {
        return periodRepository.findByMonthAndYear(month, year)
                .orElseGet(() -> {
                    TimesheetPeriod period = TimesheetPeriod.builder()
                            .month(month)
                            .year(year)
                            .status(com.attendance.enums.TimesheetPeriodStatus.OPEN)
                            .currentRevision(1)
                            .build();
                    period = periodRepository.save(period);

                    TimesheetRevision revision = TimesheetRevision.builder()
                            .periodId(period.getId())
                            .revisionNumber(1)
                            .status(com.attendance.enums.TimesheetRevisionStatus.DRAFT)
                            .build();
                    revisionRepository.save(revision);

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

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TimesheetDeptConfirmation confirmDepartment(Long tenantId, Long periodId, Long departmentId, User operator, String note) {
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
        requireNoPendingRequests(period, departmentId);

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
        conf.setNote(note);

        TimesheetDeptConfirmation saved = confirmationRepository.save(conf);

        auditLogService.record("CONFIRM_TIMESHEET_DEPT", "TimesheetDeptConfirmation", saved.getId(), operator,
                "PENDING", "CONFIRMED on dept " + departmentId);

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
        TimesheetPeriod period = periodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        requestGate.lockMonth(period.getMonth(), period.getYear());
        entityManager.refresh(period);

        if (com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ bảng công này đã được khóa trước đó!");
        }
        requireNoPendingRequests(period, null);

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

        if (!unconfirmedDepts.isEmpty()) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Không thể khóa bảng công! Còn " + unconfirmedDepts.size() + " phòng ban chưa xác nhận hoặc bị từ chối: " +
                            String.join(", ", unconfirmedDepts));
        }

        period.setStatus(com.attendance.enums.TimesheetPeriodStatus.LOCKED);
        period.setLockedAt(LocalDateTime.now());
        period.setLockedBy(operator != null ? operator.getId() : null);
        periodRepository.save(period);

        TimesheetRevision revision = revisionRepository
                .findByPeriodIdAndRevisionNumber(periodId, period.getCurrentRevision())
                .orElseGet(() -> TimesheetRevision.builder()
                        .periodId(periodId)
                        .revisionNumber(period.getCurrentRevision())
                        .build());

        revision.setStatus(com.attendance.enums.TimesheetRevisionStatus.LOCKED);
        revision.setLockedAt(LocalDateTime.now());
        revision.setLockedBy(operator != null ? operator.getId() : null);
        revision.setContentHash(generateRevisionHash(tenantId, periodId, period.getCurrentRevision()));
        revisionRepository.save(revision);

        // Sinh bản chụp dữ liệu công tổng hợp (TimesheetLines)
        snapshotTimesheetLines(tenantId, periodId, period.getCurrentRevision(), period.getMonth(), period.getYear());

        auditLogService.record("LOCK_TIMESHEET_COMPANY", "TimesheetPeriod", period.getId(), operator,
                "OPEN", "LOCKED with revision " + period.getCurrentRevision());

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
        period.setLockedAt(null);
        period.setLockedBy(null);
        periodRepository.save(period);

        // Tạo revision mới ở trạng thái DRAFT
        TimesheetRevision newRevision = TimesheetRevision.builder()
                .periodId(periodId)
                .revisionNumber(nextRevision)
                .status(com.attendance.enums.TimesheetRevisionStatus.DRAFT)
                .build();
        revisionRepository.save(newRevision);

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
            String table = "LEAVE".equals(source) ? "leave_requests" : "attendance_corrections";
            List<String> sourceRows = jdbc.queryForList("SELECT status FROM " + table + " WHERE id = ? FOR UPDATE",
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
                    SELECT period_id, user_id, source_kind, status, opened_revision,
                           authorized_by, authorized_at,
                           (expires_at > NOW(6)) AS not_expired
                    FROM timesheet_late_request_intakes WHERE id = ? FOR UPDATE
                    """, request.preIntakeId());
            if (intakes.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
            Map<String, Object> intake = intakes.get(0);
            userId = ((Number) intake.get("user_id")).longValue();
            if (((Number) intake.get("period_id")).longValue() != periodId
                    || !"AUTHORIZED".equals(intake.get("status"))
                    || intake.get("opened_revision") != null
                    || intake.get("authorized_at") == null
                    || intake.get("authorized_by") == null
                    || ((Number) intake.get("authorized_by")).longValue() == userId
                    || !(intake.get("not_expired") instanceof Number expiry && expiry.intValue() == 1)
                    || !("LEAVE".equals(intake.get("source_kind"))
                    || "ATTENDANCE_CORRECTION".equals(intake.get("source_kind")))) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Tiếp nhận đơn muộn chưa được ủy quyền cho kỳ công này");
            }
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
        period.setLockedAt(null);
        period.setLockedBy(null);
        periodRepository.save(period);
        revisionRepository.save(TimesheetRevision.builder()
                .periodId(periodId).revisionNumber(nextRevision)
                .status(com.attendance.enums.TimesheetRevisionStatus.DRAFT).build());
        for (Department department : requiredDepartments(period)) {
            confirmationRepository.save(TimesheetDeptConfirmation.builder()
                    .periodId(periodId).revisionNumber(nextRevision).departmentId(department.getId())
                    .status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING).build());
        }
        // Flush the composite revision key before recording the FK-backed provenance.
        entityManager.flush();
        jdbc.update("""
                INSERT INTO timesheet_adjustment_openings
                (period_id, revision_number, previous_revision_number, original_paid_revision_id,
                 case_id, pre_intake_id, reason, opened_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, periodId, nextRevision, previousRevision, paidRevisionId,
                request.caseId(), request.preIntakeId(), request.reason().trim(), operator.getId());
        if (request.preIntakeId() != null) {
            int changed = jdbc.update("""
                    UPDATE timesheet_late_request_intakes
                    SET status = 'OPENED', opened_revision = ?, opened_at = NOW(6),
                        expires_at = DATE_ADD(NOW(6), INTERVAL 2 DAY)
                    WHERE id = ? AND status = 'AUTHORIZED' AND opened_revision IS NULL
                      AND expires_at > NOW(6)
                    """, nextRevision, request.preIntakeId());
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

    private void snapshotTimesheetLines(Long tenantId, Long periodId, Integer revisionNumber, Integer month, Integer year) {
        dailyTimesheetSnapshotService.snapshot(periodId, revisionNumber, month, year);
    }

    /** A department confirms only its own work; company lock checks every employee. */
    private void requireNoPendingRequests(TimesheetPeriod period, Long departmentId) {
        java.time.LocalDate first = java.time.LocalDate.of(period.getYear(), period.getMonth(), 1);
        java.sql.Date start = java.sql.Date.valueOf(first);
        java.sql.Date end = java.sql.Date.valueOf(first.withDayOfMonth(first.lengthOfMonth()));
        long leaves = countPending("""
                SELECT COUNT(*) FROM leave_requests r JOIN users u ON u.id = r.user_id
                WHERE r.status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2')
                  AND r.start_date <= ? AND r.end_date >= ?
                  AND (? IS NULL OR u.department_id = ?)
                """, end, start, departmentId, departmentId);
        long swaps = countPending("""
                SELECT COUNT(*) FROM shift_change_requests r JOIN users u ON u.id = r.user_id
                LEFT JOIN users peer ON peer.id = r.target_user_id
                WHERE r.status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2')
                  AND r.target_date BETWEEN ? AND ?
                  AND (? IS NULL OR u.department_id = ? OR peer.department_id = ?)
                """, start, end, departmentId, departmentId, departmentId);
        long corrections = countPending("""
                SELECT COUNT(*) FROM attendance_corrections r
                LEFT JOIN attendances a ON a.id = r.attendance_id JOIN users u ON u.id = r.user_id
                WHERE r.status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2')
                  AND COALESCE(r.target_date, a.date) BETWEEN ? AND ?
                  AND (? IS NULL OR u.department_id = ?)
                """, start, end, departmentId, departmentId);
        long remote = countPending("""
                SELECT COUNT(*) FROM attendances a JOIN users u ON u.id = a.user_id
                WHERE a.status IN ('PENDING_REMOTE', 'CHỜ DUYỆT TỪ XA') AND a.date BETWEEN ? AND ?
                  AND (? IS NULL OR u.department_id = ?)
                """, start, end, departmentId, departmentId);
        long lateIntakes = countPending("""
                SELECT COUNT(*) FROM timesheet_late_request_intakes i
                JOIN users u ON u.id = i.user_id
                WHERE i.period_id = ? AND i.status = 'OPENED'
                  AND (? IS NULL OR u.department_id = ?)
                """, period.getId(), departmentId, departmentId);
        if (leaves + swaps + corrections + remote + lateIntakes > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    String.format("Còn đơn chờ xử lý trong kỳ: nghỉ/OT %d, đổi ca %d, giải trình %d, điểm danh từ xa %d, tiếp nhận muộn %d",
                            leaves, swaps, corrections, remote, lateIntakes));
        }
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
