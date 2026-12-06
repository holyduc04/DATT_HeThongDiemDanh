package com.attendance.module.adjustment.service;

import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;

import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentLeaveCandidateResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentComparisonRevisionResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentSalaryAdvanceCandidateResponse;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

/** Intake only: no payroll revision, payable, receivable or bank status is mutated. */
@Service
@RequiredArgsConstructor
public class PayrollAdjustmentCaseService {
    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;
    private final EmployeeRequestRepository employeeRequestRepository;
    private final SalaryAdvanceRepository advanceRepository;
    private final UserRepository userRepository;
    private final TimesheetRequestGateService requestGate;
    private final AuditLogService auditLogService;

    private record Origin(Long revisionId, Long lineId, String contentHash, BigDecimal netSalary) { }

    private static final RowMapper<PayrollAdjustmentCaseResponse> CASE_MAPPER = (rs, row) ->
            new PayrollAdjustmentCaseResponse(rs.getLong("id"), rs.getLong("payroll_revision_id"),
                    nullableLong(rs, "payroll_line_id"), rs.getLong("user_id"),
                    rs.getString("user_full_name"),
                    PayrollAdjustmentCaseRequest.SourceKind.valueOf(rs.getString("source_kind")),
                    rs.getLong("source_id"),
                    PayrollAdjustmentCaseRequest.CaseKind.valueOf(rs.getString("case_kind")),
                    rs.getString("source_status_at_intake"), rs.getString("original_revision_hash"),
                    rs.getBigDecimal("original_net_salary"), rs.getString("reason"),
                    rs.getString("status"), rs.getLong("created_by"),
                    rs.getTimestamp("created_at").toLocalDateTime());

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    @Transactional
    public PayrollAdjustmentCaseResponse create(PayrollAdjustmentCaseRequest request, User actor) {
        return createChecked(request, actor, false);
    }

    /** Called only inside the source submission transaction after an authorized paid-period opening. */
    @Transactional(propagation = Propagation.MANDATORY)
    public PayrollAdjustmentCaseResponse createAuthorizedLateIntake(Long preIntakeId, Long sourceId,
                                                                     User submitter) {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Long.class);
        List<String> intakePayloads = jdbc.queryForList(
                "SELECT payload_json FROM employee_requests WHERE id = ? AND request_type = 'LATE_INTAKE'",
                String.class, preIntakeId);
        if (intakePayloads.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        Long targetPeriodId = EmployeeRequestPayload.parseLateIntake(intakePayloads.get(0)).periodId();
        if (targetPeriodId == null) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        List<Object[]> periodRows = jdbc.query(
                "SELECT id, `month`, `year` FROM timesheet_periods WHERE id = ?",
                (rs, n) -> new Object[] {rs.getLong(1), rs.getInt(2), rs.getInt(3)}, targetPeriodId);
        if (periodRows.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        Object[] period = periodRows.get(0);
        requestGate.lockMonth((Integer) period[1], (Integer) period[2]);
        jdbc.queryForObject("SELECT id FROM timesheet_periods WHERE id=? FOR UPDATE", Long.class, period[0]);
        List<Object[]> rows = jdbc.query("""
                SELECT r.user_id, r.reason, r.payload_json, p.`month`, p.`year`, p.current_revision, p.status AS period_status
                FROM employee_requests r
                JOIN timesheet_periods p ON p.id = ?
                WHERE r.id = ? AND r.request_type = 'LATE_INTAKE' FOR UPDATE
                """, (rs, n) -> new Object[] {
                rs.getLong("user_id"), rs.getString("reason"), rs.getString("payload_json"),
                rs.getInt("month"), rs.getInt("year"),
                rs.getObject("current_revision") == null ? null : rs.getInt("current_revision"),
                rs.getString("period_status")
        }, period[0], preIntakeId);
        if (rows.size() != 1) throw new AppException(ErrorCode.VALIDATION_FAILED,
                "Hồ sơ nộp muộn chưa được ủy quyền hoặc kỳ điều chỉnh đã đóng");
        Object[] row = rows.get(0);
        Long intakeUserId = (Long) row[0];
        String reason = (String) row[1];
        EmployeeRequestPayload.LateIntakePayload lp =
                EmployeeRequestPayload.parseLateIntake((String) row[2]);
        Integer month = (Integer) row[3];
        Integer year = (Integer) row[4];
        Integer currentRevision = (Integer) row[5];
        String periodStatus = (String) row[6];
        if (!java.util.Objects.equals(lp.periodId(), period[0])
                || !"OPENED".equals(lp.intakeStatus())
                || !java.util.Objects.equals(lp.submittedBy(), submitter.getId())
                || !java.util.Objects.equals(intakeUserId, submitter.getId())
                || lp.authorizedBy() == null
                || java.util.Objects.equals(lp.authorizedBy(), intakeUserId)
                || !lp.isUnexpired(java.time.LocalDateTime.now())
                || !java.util.Objects.equals(lp.openedRevision(), currentRevision)
                || !"REOPENED".equals(periodStatus)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Hồ sơ nộp muộn chưa được ủy quyền hoặc kỳ điều chỉnh đã đóng");
        }
        User authorizer = userRepository.findById(lp.authorizedBy())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        PayrollAdjustmentCaseRequest request = new PayrollAdjustmentCaseRequest(intakeUserId,
                month, year,
                PayrollAdjustmentCaseRequest.SourceKind.valueOf(lp.sourceKind()), sourceId,
                PayrollAdjustmentCaseRequest.CaseKind.LATE_REQUEST, reason);
        return createChecked(request, authorizer, true);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void closeRejectedLateSource(PayrollAdjustmentCaseRequest.SourceKind kind,
                                        Long sourceId, User actor) {
        if (kind != PayrollAdjustmentCaseRequest.SourceKind.LEAVE
                && kind != PayrollAdjustmentCaseRequest.SourceKind.ATTENDANCE_CORRECTION) {
            throw new AppException(ErrorCode.VALIDATION_FAILED);
        }
        List<String> statuses = kind == PayrollAdjustmentCaseRequest.SourceKind.LEAVE
                ? jdbc.queryForList(
                        "SELECT status FROM employee_requests WHERE id=? AND request_type IN ('LEAVE','OVERTIME') FOR UPDATE",
                        String.class, sourceId)
                : jdbc.queryForList(
                        "SELECT status FROM employee_requests WHERE id=? AND request_type='ATTENDANCE_CORRECTION' FOR UPDATE",
                        String.class, sourceId);
        if (statuses.size() != 1 || !Set.of("REJECTED", "CANCELLED").contains(statuses.get(0))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Nguồn chưa bị từ chối hoặc hủy");
        }
        List<Long> ids = jdbc.queryForList("""
                SELECT id FROM payroll_adjustment_cases
                WHERE source_kind=? AND source_id=? AND case_kind='LATE_REQUEST'
                  AND status='AWAITING_CALCULATION' FOR UPDATE
                """, Long.class, kind.name(), sourceId);
        for (Long id : ids) {
            Long runs = jdbc.queryForObject("SELECT COUNT(*) FROM payroll_adjustment_runs WHERE case_id=?",
                    Long.class, id);
            if (runs != null && runs > 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Hồ sơ đã có đợt điều chỉnh, không thể đóng như đơn chưa tính");
            }
            jdbc.update("UPDATE payroll_adjustment_cases SET status='REJECTED' WHERE id=?", id);
            auditLogService.record("CLOSE_REJECTED_LATE_REQUEST", "PayrollAdjustmentCase", id,
                    actor, "AWAITING_CALCULATION", "REJECTED; source=" + kind + ":" + sourceId);
        }
    }

    private PayrollAdjustmentCaseResponse createChecked(PayrollAdjustmentCaseRequest request, User actor,
                                                         boolean authorizedLateIntake) {
        if (request == null || request.userId() == null || request.userId() <= 0
                || request.sourceId() == null || request.sourceId() <= 0
                || request.sourceKind() == null || request.caseKind() == null
                || request.month() == null || request.year() == null
                || request.month() < 1 || request.month() > 12
                || request.year() < 2000 || request.year() > 9999
                || request.reason() == null || request.reason().isBlank()
                || request.reason().trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nguồn, kỳ, nhân viên và căn cứ điều chỉnh hợp lệ");
        }
        if (!authorizedLateIntake && !dataScopeService.canAccessUser(request.userId(), "payroll:adjustment_create")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền lập hồ sơ điều chỉnh cho nhân viên này");
        }
        // Serialize intake against payroll approval and advance reconciliation.
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Long.class);
        YearMonth period = YearMonth.of(request.year(), request.month());
        // Hold the source row through the intake snapshot so its status cannot change
        // between validation and INSERT. Table names are constants from the enum.
        List<Long> sourceRows = switch (request.sourceKind()) {
            case LEAVE -> jdbc.queryForList(
                    "SELECT id FROM employee_requests WHERE id = ? AND request_type IN ('LEAVE','OVERTIME') FOR UPDATE",
                    Long.class, request.sourceId());
            case ATTENDANCE_CORRECTION -> jdbc.queryForList(
                    "SELECT id FROM employee_requests WHERE id = ? AND request_type = 'ATTENDANCE_CORRECTION' FOR UPDATE",
                    Long.class, request.sourceId());
            case SALARY_ADVANCE -> jdbc.queryForList(
                    "SELECT id FROM salary_advances WHERE id = ? FOR UPDATE", Long.class, request.sourceId());
        };
        if (sourceRows.isEmpty()) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        String sourceStatus = validateSource(request, period);
        List<Origin> origins = jdbc.query("""
                SELECT r.id AS revision_id, r.content_hash, l.id AS line_id, l.net_salary
                FROM payroll_revisions r
                JOIN payroll_runs run ON run.id = r.run_id
                JOIN timesheet_periods p ON p.id = run.timesheet_period_id
                LEFT JOIN payroll_lines l ON l.payroll_revision_id = r.id AND l.user_id = ?
                WHERE p.`month` = ? AND p.`year` = ? AND run.run_type = 'REGULAR'
                  AND (r.state = 'PAID' OR (r.state = 'APPROVED' AND ? = 0
                      AND NOT EXISTS (
                          SELECT 1 FROM payroll_revisions paid
                          JOIN payroll_runs paid_run ON paid_run.id = paid.run_id
                          WHERE paid_run.timesheet_period_id = p.id
                            AND paid_run.run_type = 'REGULAR' AND paid.state = 'PAID'
                      )))
                """, (rs, row) -> new Origin(rs.getLong("revision_id"), nullableLong(rs, "line_id"),
                        rs.getString("content_hash"), rs.getBigDecimal("net_salary")),
                request.userId(), request.month(), request.year(), authorizedLateIntake ? 1 : 0);
        if (origins.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ chưa có đúng một bản lương đã duyệt/đã chi; cần xử lý công và tính lương theo quy trình kỳ mở");
        }
        Origin origin = origins.get(0);
        List<Long> existing = jdbc.queryForList("""
                SELECT id FROM payroll_adjustment_cases
                WHERE payroll_revision_id = ? AND user_id = ? AND source_kind = ?
                  AND source_id = ? AND case_kind = ?
                """, Long.class, origin.revisionId(), request.userId(), request.sourceKind().name(),
                request.sourceId(), request.caseKind().name());
        if (!existing.isEmpty()) return findRaw(existing.get(0));
        jdbc.update("""
                INSERT INTO payroll_adjustment_cases
                  (payroll_revision_id, payroll_line_id, user_id, source_kind, source_id,
                   case_kind, source_status_at_intake, original_revision_hash,
                   original_net_salary, reason, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, origin.revisionId(), origin.lineId(), request.userId(),
                request.sourceKind().name(), request.sourceId(), request.caseKind().name(),
                sourceStatus, origin.contentHash(), origin.netSalary(), request.reason().trim(), actor.getId());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (id == null) throw new AppException(ErrorCode.DATABASE_ERROR);
        auditLogService.record("INTAKE_PAYROLL_ADJUSTMENT", "PayrollAdjustmentCase", id, actor,
                null, "revisionId=" + origin.revisionId() + "; source=" + request.sourceKind()
                        + ":" + request.sourceId() + "; status=AWAITING_CALCULATION");
        return findRaw(id);
    }

    @Transactional(readOnly = true)
    public PayrollAdjustmentCaseResponse get(Long id) {
        PayrollAdjustmentCaseResponse result = findRaw(id);
        if (!canRead(result.userId())) throw new AppException(ErrorCode.AUTH_FORBIDDEN);
        return result;
    }

    @Transactional(readOnly = true)
    public List<PayrollAdjustmentCaseResponse> list() {
        Set<Long> visible = dataScopeService.visibleUserIds("payroll:adjustment_create");
        visible.addAll(dataScopeService.visibleUserIds("payroll:hr_confirm"));
        visible.addAll(dataScopeService.visibleUserIds("payroll:approve"));
        visible.addAll(dataScopeService.visibleUserIds("disbursement:create"));
        visible.addAll(dataScopeService.visibleUserIds("disbursement:sign_approve"));
        visible.addAll(dataScopeService.visibleUserIds("payroll:export_unc"));
        visible.addAll(dataScopeService.visibleUserIds("payroll:reconcile_paid"));
        if (visible.isEmpty()) return List.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(visible.size(), "?"));
        return jdbc.query("SELECT c.*,u.full_name AS user_full_name FROM payroll_adjustment_cases c "
                        + "JOIN users u ON u.id=c.user_id WHERE c.user_id IN (" + placeholders
                        + ") ORDER BY c.created_at DESC,c.id DESC", CASE_MAPPER, visible.toArray());
    }

    @Transactional(readOnly = true)
    public List<PayrollAdjustmentSalaryAdvanceCandidateResponse> salaryAdvanceCandidates(
            Long userId, Integer month, Integer year) {
        if (userId == null || month == null || year == null || month < 1 || month > 12) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần chọn nhân viên và kỳ hợp lệ");
        }
        if (!dataScopeService.canAccessUser(userId, "payroll:adjustment_create")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Không có quyền lập điều chỉnh cho nhân viên này");
        }
        return jdbc.query("""
                SELECT a.id,a.user_id,u.full_name,a.`month`,a.`year`,a.amount,
                       a.bank_event_id,a.bank_verified_at
                FROM salary_advances a JOIN users u ON u.id=a.user_id
                WHERE a.user_id=? AND a.`month`=? AND a.`year`=?
                  AND a.status='APPROVED' AND a.disbursement_status='DISBURSED'
                  AND a.bank_event_id IS NOT NULL AND a.bank_verified_at IS NOT NULL
                  AND EXISTS (
                    SELECT 1 FROM salary_advance_bank_result_evidence e
                    WHERE e.advance_id=a.id AND e.event_id=a.bank_event_id
                      AND e.bank_provider=a.bank_provider AND e.status='SUCCESS'
                  )
                ORDER BY a.bank_verified_at DESC,a.id DESC
                """, (rs, n) -> new PayrollAdjustmentSalaryAdvanceCandidateResponse(
                rs.getLong("id"), rs.getLong("user_id"), rs.getString("full_name"),
                rs.getInt("month"), rs.getInt("year"), rs.getLong("amount"),
                rs.getString("bank_event_id"), rs.getTimestamp("bank_verified_at").toLocalDateTime()),
                userId, month, year);
    }

    @Transactional(readOnly = true)
    public List<PayrollAdjustmentLeaveCandidateResponse> leaveCandidates(Long userId, Integer month, Integer year) {
        if (userId == null || userId <= 0 || month == null || month < 1 || month > 12
                || year == null || year < 2000 || year > 9999) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần chọn nhân viên và kỳ hợp lệ");
        }
        if (!dataScopeService.canAccessUser(userId, "payroll:adjustment_create")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Không có quyền xem đơn nguồn của nhân viên này");
        }
        YearMonth period = YearMonth.of(year, month);
        return jdbc.query("""
                SELECT r.id,r.user_id,u.full_name,r.request_type,r.start_date,r.end_date,r.reason,r.status
                FROM employee_requests r JOIN users u ON u.id=r.user_id
                WHERE r.user_id=? AND r.request_type IN ('LEAVE','OVERTIME') AND r.status='APPROVED'
                  AND r.start_date<=? AND r.end_date>=?
                ORDER BY r.start_date DESC,r.id DESC
                """, (rs, ignored) -> new PayrollAdjustmentLeaveCandidateResponse(
                rs.getLong("id"), rs.getLong("user_id"), rs.getString("full_name"),
                rs.getString("request_type"), rs.getDate("start_date").toLocalDate(),
                rs.getDate("end_date").toLocalDate(), rs.getString("reason"), rs.getString("status")),
                userId, java.sql.Date.valueOf(period.atEndOfMonth()), java.sql.Date.valueOf(period.atDay(1)));
    }

    @Transactional(readOnly = true)
    public List<PayrollAdjustmentComparisonRevisionResponse> comparisonRevisions(Long caseId) {
        PayrollAdjustmentCaseResponse adjustmentCase = findRaw(caseId);
        if (!dataScopeService.canAccessUser(adjustmentCase.userId(), "payroll:adjustment_create")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Không có quyền xem bản lương so sánh của nhân viên này");
        }
        return jdbc.query("""
                SELECT candidate.id,candidate.revision_number,candidate.timesheet_revision_number,
                       candidate.state,candidate.created_at
                FROM payroll_adjustment_cases c
                JOIN payroll_revisions original ON original.id=c.payroll_revision_id
                JOIN payroll_revisions candidate ON candidate.run_id=original.run_id
                JOIN payroll_runs run ON run.id=candidate.run_id
                JOIN timesheet_periods p ON p.id=run.timesheet_period_id
                WHERE c.id=? AND candidate.state='CALCULATED'
                  AND candidate.revision_number>original.revision_number
                  AND candidate.timesheet_revision_number IS NOT NULL
                  AND original.timesheet_revision_number IS NOT NULL
                  AND candidate.timesheet_revision_number>original.timesheet_revision_number
                  AND candidate.timesheet_revision_number=p.current_revision
                  AND p.status='LOCKED' AND candidate.created_at>c.created_at
                  AND EXISTS (SELECT 1 FROM payroll_lines line
                              WHERE line.payroll_revision_id=candidate.id AND line.user_id=c.user_id)
                ORDER BY candidate.revision_number DESC,candidate.id DESC
                """, (rs, ignored) -> new PayrollAdjustmentComparisonRevisionResponse(
                rs.getLong("id"), rs.getInt("revision_number"),
                rs.getInt("timesheet_revision_number"), rs.getString("state"),
                rs.getTimestamp("created_at").toLocalDateTime()), caseId);
    }

    private PayrollAdjustmentCaseResponse findRaw(Long id) {
        if (id == null || id <= 0) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        List<PayrollAdjustmentCaseResponse> rows = jdbc.query(
                "SELECT c.*,u.full_name AS user_full_name FROM payroll_adjustment_cases c "
                        + "JOIN users u ON u.id=c.user_id WHERE c.id=?", CASE_MAPPER, id);
        if (rows.isEmpty()) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return rows.get(0);
    }

    private boolean canRead(Long userId) {
        for (String permission : List.of("payroll:adjustment_create", "payroll:hr_confirm", "payroll:approve",
                "disbursement:create", "disbursement:sign_approve", "payroll:export_unc",
                "payroll:reconcile_paid")) {
            if (dataScopeService.canAccessUser(userId, permission)) return true;
        }
        return false;
    }

    private String validateSource(PayrollAdjustmentCaseRequest request, YearMonth period) {
        switch (request.sourceKind()) {
            case LEAVE -> {
                EmployeeRequest source = employeeRequestRepository.findByIdAndRequestTypeIn(
                                request.sourceId(), List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME))
                        .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy đơn nghỉ/tăng ca"));
                if (!source.getUser().getId().equals(request.userId())
                        || source.getStartDate().toLocalDate().isAfter(period.atEndOfMonth())
                        || source.getEndDate().toLocalDate().isBefore(period.atDay(1))) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Đơn không thuộc nhân viên hoặc kỳ điều chỉnh");
                }
                if (request.caseKind() == PayrollAdjustmentCaseRequest.CaseKind.LATE_REQUEST
                        && source.getStatus() == ApprovalStatus.PENDING
                        || request.caseKind() == PayrollAdjustmentCaseRequest.CaseKind.CANCEL_APPROVED
                        && source.getStatus() == ApprovalStatus.APPROVED) {
                    return source.getStatus().value();
                }
            }
            case ATTENDANCE_CORRECTION -> {
                EmployeeRequest source = employeeRequestRepository
                        .findByIdAndRequestType(request.sourceId(), EmployeeRequestType.ATTENDANCE_CORRECTION)
                        .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy đơn giải trình"));
                if (source.getUser() != null && source.getUser().getId().equals(request.userId())
                        && source.getStartDate() != null
                        && YearMonth.from(source.getStartDate().toLocalDate()).equals(period)
                        && request.caseKind() == PayrollAdjustmentCaseRequest.CaseKind.LATE_REQUEST
                        && source.getStatus() == ApprovalStatus.PENDING) {
                    return source.getStatus().value();
                }
            }
            case SALARY_ADVANCE -> {
                SalaryAdvance source = advanceRepository.findById(request.sourceId())
                        .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy đơn tạm ứng"));
                if (source.getUser().getId().equals(request.userId())
                        && source.getMonth().equals(request.month()) && source.getYear().equals(request.year())
                        && request.caseKind() == PayrollAdjustmentCaseRequest.CaseKind.LATE_BANK_RESULT
                        && source.getStatus() == ApprovalStatus.APPROVED
                        && "DISBURSED".equals(source.getDisbursementStatus())
                        && source.getBankEventId() != null && source.getBankVerifiedAt() != null) {
                    return source.getDisbursementStatus();
                }
            }
        }
        throw new AppException(ErrorCode.VALIDATION_FAILED,
                "Nguồn hoặc trạng thái đơn không phù hợp với loại hồ sơ điều chỉnh");
    }
}
