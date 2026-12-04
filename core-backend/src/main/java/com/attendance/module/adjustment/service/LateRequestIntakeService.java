package com.attendance.module.adjustment.service;

import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;

import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/** Authorization envelope for a request submitted after a regular payroll was paid. */
@Service
@RequiredArgsConstructor
public class LateRequestIntakeService {
    private final JdbcTemplate jdbc;
    private final DataScopeService scope;
    private final AuditLogService audit;
    private final TimesheetRequestGateService requestGate;
    private final PayrollAdjustmentCaseService cases;

    public record CreateRequest(PayrollAdjustmentCaseRequest.SourceKind sourceKind,
                                String requestKind, LocalDate startDate, LocalDate endDate,
                                Long attendanceId, Long otShiftId, LocalDateTime otStartAt,
                                LocalDateTime otEndAt, String reason) { }
    public record Intake(Long id, Integer attemptNo, Long periodId, Long userId, String userFullName,
                         String sourceKind, LocalDate startDate,
                         LocalDate endDate, String requestKind, Long attendanceId, Long otShiftId,
                         LocalDateTime otStartAt, LocalDateTime otEndAt, String reason, String status,
                         Long authorizedBy, LocalDateTime expiresAt, Integer openedRevision,
                         Long sourceId, Long adjustmentCaseId) { }

    private AppException invalid(String message) {
        return new AppException(ErrorCode.VALIDATION_FAILED, message);
    }

    private void lockGlobal() {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Long.class);
    }

    private Long periodIdForIntake(Long intakeId) {
        List<Long> ids = jdbc.queryForList("SELECT period_id FROM timesheet_late_request_intakes WHERE id=?",
                Long.class, intakeId);
        if (ids.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return ids.get(0);
    }

    private void lockPeriod(Long periodId) {
        jdbc.queryForObject("SELECT id FROM timesheet_periods WHERE id=? FOR UPDATE", Long.class, periodId);
    }

    private boolean unexpired(Long id) {
        Integer value = jdbc.queryForObject(
                "SELECT CASE WHEN expires_at > NOW(6) THEN 1 ELSE 0 END FROM timesheet_late_request_intakes WHERE id=?",
                Integer.class, id);
        return value != null && value == 1;
    }

    private Intake load(Long id) {
        return load(id, true);
    }

    private Intake load(Long id, boolean forUpdate) {
        List<Intake> found = jdbc.query("""
                SELECT i.id, i.attempt_no, i.period_id, i.user_id, u.full_name AS user_full_name,
                       i.source_kind, i.start_date, i.end_date, i.request_kind,
                       i.attendance_id, i.ot_shift_id, i.ot_start_at, i.ot_end_at,
                       i.reason, i.status, i.authorized_by, i.expires_at, i.opened_revision, i.source_id,
                       i.adjustment_case_id
                FROM timesheet_late_request_intakes i JOIN users u ON u.id=i.user_id WHERE i.id = ?
                """ + (forUpdate ? " FOR UPDATE" : ""), (rs, n) -> new Intake(rs.getLong("id"), rs.getInt("attempt_no"),
                rs.getLong("period_id"), rs.getLong("user_id"),
                rs.getString("user_full_name"),
                rs.getString("source_kind"), rs.getDate("start_date").toLocalDate(),
                rs.getDate("end_date").toLocalDate(), rs.getString("request_kind"),
                (Long) rs.getObject("attendance_id"), (Long) rs.getObject("ot_shift_id"),
                rs.getTimestamp("ot_start_at") == null ? null : rs.getTimestamp("ot_start_at").toLocalDateTime(),
                rs.getTimestamp("ot_end_at") == null ? null : rs.getTimestamp("ot_end_at").toLocalDateTime(),
                rs.getString("reason"), rs.getString("status"), (Long) rs.getObject("authorized_by"),
                rs.getTimestamp("expires_at").toLocalDateTime(),
                (Integer) rs.getObject("opened_revision"), (Long) rs.getObject("source_id"),
                (Long) rs.getObject("adjustment_case_id")), id);
        if (found.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return found.get(0);
    }

    @Transactional
    public Intake request(CreateRequest request, User employee) {
        if (request == null || request.sourceKind() == null
                || request.sourceKind() == PayrollAdjustmentCaseRequest.SourceKind.SALARY_ADVANCE
                || request.startDate() == null || request.endDate() == null
                || request.endDate().isBefore(request.startDate())
                || !YearMonth.from(request.startDate()).equals(YearMonth.from(request.endDate()))
                || request.reason() == null || request.reason().isBlank()
                || request.reason().trim().length() > 500) {
            throw invalid("Cần loại đơn, ngày và lý do hợp lệ trong một kỳ lương");
        }
        boolean correction = request.sourceKind() == PayrollAdjustmentCaseRequest.SourceKind.ATTENDANCE_CORRECTION;
        String requestKind = correction ? "CORRECTION" : request.requestKind() == null ? "LEAVE" : request.requestKind();
        if (!correction && !List.of("LEAVE", "OVERTIME").contains(requestKind)) {
            throw invalid("Loại đơn nghỉ/làm thêm không hợp lệ");
        }
        boolean overtime = "OVERTIME".equals(requestKind);
        if (overtime != (request.otShiftId() != null && request.otStartAt() != null && request.otEndAt() != null)
                || !overtime && (request.otShiftId() != null || request.otStartAt() != null
                    || request.otEndAt() != null)
                || overtime && (!request.otEndAt().isAfter(request.otStartAt())
                    || request.otStartAt().toLocalDate().isBefore(request.startDate())
                    || request.otStartAt().toLocalDate().isAfter(request.startDate().plusDays(1))
                    || !request.endDate().equals(request.otEndAt().toLocalDate()))) {
            throw invalid("Khoảng giờ và ca làm thêm không khớp ngày tiếp nhận");
        }
        boolean canSubmit = correction
                ? scope.canAccessUser(employee.getId(), "correction:submit")
                : scope.canAccessUser(employee.getId(), "leave:submit")
                    || scope.canAccessUser(employee.getId(), "leave:submit_own");
        if (!canSubmit) throw new AppException(ErrorCode.AUTH_FORBIDDEN);
        if (correction != (request.attendanceId() != null)
                || correction && !request.startDate().equals(request.endDate())) {
            throw invalid("Giải trình cần bản chấm công và đúng một ngày; đơn nghỉ không cần bản chấm công");
        }
        lockGlobal();
        YearMonth month = YearMonth.from(request.startDate());
        requestGate.lockMonth(month.getMonthValue(), month.getYear());
        List<Long> periods = jdbc.queryForList("""
                SELECT id FROM timesheet_periods WHERE `month` = ? AND `year` = ? FOR UPDATE
                """, Long.class, month.getMonthValue(), month.getYear());
        if (periods.size() != 1) throw invalid("Không tìm thấy kỳ công đã chi");
        Long periodId = periods.get(0);
        requirePaidRegular(periodId, employee.getId());
        if (correction) {
            Long owned = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM attendances
                    WHERE id = ? AND user_id = ? AND work_date = ?
                    """, Long.class, request.attendanceId(), employee.getId(), Date.valueOf(request.startDate()));
            if (owned == null || owned != 1) throw invalid("Bản chấm công không thuộc người nộp hoặc ngày yêu cầu");
        }
        List<Long> existing = jdbc.queryForList("""
                SELECT id FROM timesheet_late_request_intakes
                WHERE period_id = ? AND user_id = ? AND source_kind = ? AND request_kind = ?
                  AND start_date = ? AND end_date = ? AND attendance_key = ?
                ORDER BY attempt_no DESC LIMIT 1 FOR UPDATE
                """, Long.class, periodId, employee.getId(), request.sourceKind().name(), requestKind,
                Date.valueOf(request.startDate()), Date.valueOf(request.endDate()),
                request.attendanceId() == null ? 0L : request.attendanceId());
        int attemptNo = 1;
        if (!existing.isEmpty()) {
            Intake prior = load(existing.get(0));
            attemptNo = prior.attemptNo() + 1;
            if (List.of("REQUESTED", "AUTHORIZED").contains(prior.status())
                    && !unexpired(prior.id())) {
                jdbc.update("UPDATE timesheet_late_request_intakes SET status='EXPIRED' WHERE id=?", prior.id());
                audit.record("EXPIRE_LATE_PAID_PERIOD", "TimesheetLateRequestIntake", prior.id(),
                        employee, prior.status(), "EXPIRED");
            } else if ("SUBMITTED".equals(prior.status()) && prior.adjustmentCaseId() != null) {
                List<String> caseStates = jdbc.queryForList(
                        "SELECT status FROM payroll_adjustment_cases WHERE id=?", String.class,
                        prior.adjustmentCaseId());
                if (caseStates.size() != 1 || !"REJECTED".equals(caseStates.get(0))) {
                    throw invalid("Hồ sơ đã nộp và đang được xử lý; không thể tạo lần mới");
                }
            } else if (!List.of("REJECTED", "EXPIRED").contains(prior.status())) {
                if (!prior.reason().equals(request.reason().trim())
                        || !java.util.Objects.equals(prior.otShiftId(), request.otShiftId())
                        || !java.util.Objects.equals(prior.otStartAt(), request.otStartAt())
                        || !java.util.Objects.equals(prior.otEndAt(), request.otEndAt())) {
                    throw invalid("Đã có hồ sơ khác nội dung cho cùng nguồn và ngày; cần xử lý hồ sơ cũ trước");
                }
                return prior;
            }
        }
        jdbc.update("""
                INSERT INTO timesheet_late_request_intakes
                  (attempt_no,period_id,user_id,source_kind,request_kind,start_date,end_date,attendance_id,
                   ot_shift_id,ot_start_at,ot_end_at,reason,
                   status,submitted_by,expires_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,'REQUESTED',?,DATE_ADD(NOW(6),INTERVAL 7 DAY))
                """, attemptNo, periodId, employee.getId(), request.sourceKind().name(), requestKind,
                Date.valueOf(request.startDate()), Date.valueOf(request.endDate()),
                request.attendanceId(), request.otShiftId(), request.otStartAt(), request.otEndAt(),
                request.reason().trim(), employee.getId());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        audit.record("REQUEST_LATE_PAID_PERIOD", "TimesheetLateRequestIntake", id,
                employee, null, "period=" + periodId + "; source=" + request.sourceKind());
        return load(id);
    }

    @Transactional
    public Intake authorize(Long id, User authorizer) {
        lockGlobal();
        Long periodId = periodIdForIntake(id);
        YearMonth month = periodMonth(periodId);
        requestGate.lockMonth(month.getMonthValue(), month.getYear());
        lockPeriod(periodId);
        Intake intake = load(id);
        if (!scope.canAccessUser(intake.userId(), "timesheet:unlock")
                || authorizer.getId().equals(intake.userId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN);
        }
        if (!"REQUESTED".equals(intake.status()) || !unexpired(id)) {
            throw invalid("Hồ sơ đến muộn đã xử lý hoặc hết hạn");
        }
        requirePaidRegular(intake.periodId(), intake.userId());
        jdbc.update("""
                UPDATE timesheet_late_request_intakes
                SET status='AUTHORIZED', authorized_by=?, authorized_at=NOW(6)
                WHERE id=? AND status='REQUESTED'
                """, authorizer.getId(), id);
        audit.record("AUTHORIZE_LATE_PAID_PERIOD", "TimesheetLateRequestIntake", id,
                authorizer, "REQUESTED", "AUTHORIZED");
        return load(id);
    }

    @Transactional
    public Intake reject(Long id, String reason, User actor) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw invalid("Cần lý do từ chối hoặc đóng hồ sơ đến muộn");
        }
        lockGlobal();
        Long periodId = periodIdForIntake(id);
        YearMonth month = periodMonth(periodId);
        requestGate.lockMonth(month.getMonthValue(), month.getYear());
        lockPeriod(periodId);
        Intake intake = load(id);
        if (!scope.canAccessUser(intake.userId(), "timesheet:unlock")
                || actor.getId().equals(intake.userId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN);
        }
        if (!List.of("REQUESTED", "AUTHORIZED", "OPENED").contains(intake.status())) {
            throw invalid("Hồ sơ đã kết thúc, không thể từ chối lần nữa");
        }
        jdbc.update("UPDATE timesheet_late_request_intakes SET status='REJECTED' WHERE id=?", id);
        audit.record("REJECT_LATE_PAID_PERIOD", "TimesheetLateRequestIntake", id,
                actor, intake.status(), "REJECTED; reason=" + reason.trim());
        return load(id);
    }

    @Transactional(readOnly = true)
    public List<Intake> listVisible(User actor) {
        List<Long> ids = jdbc.queryForList("""
                SELECT id FROM timesheet_late_request_intakes
                WHERE user_id=? OR status IN ('REQUESTED','AUTHORIZED','OPENED')
                ORDER BY created_at DESC, id DESC
                """, Long.class, actor.getId());
        return ids.stream().map(id -> {
            Intake intake = load(id, false);
            return intake.userId().equals(actor.getId())
                    || scope.canAccessUser(intake.userId(), "timesheet:unlock") ? intake : null;
        }).filter(java.util.Objects::nonNull).toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Intake assertSubmit(Long intakeId, Long userId, String sourceKind, String requestKind,
                               LocalDate start, LocalDate end, Long attendanceId,
                               Long otShiftId, LocalDateTime otStartAt, LocalDateTime otEndAt,
                               String reason) {
        lockGlobal();
        Long periodId = periodIdForIntake(intakeId);
        YearMonth month = periodMonth(periodId);
        requestGate.lockMonth(month.getMonthValue(), month.getYear());
        lockPeriod(periodId);
        Intake intake = load(intakeId);
        if (!"OPENED".equals(intake.status()) || intake.authorizedBy() == null
                || intake.authorizedBy().equals(userId)
                || !unexpired(intakeId)
                || !intake.userId().equals(userId) || !intake.sourceKind().equals(sourceKind)
                || !java.util.Objects.equals(intake.requestKind(), requestKind)
                || !intake.startDate().equals(start) || !intake.endDate().equals(end)
                || !java.util.Objects.equals(intake.attendanceId(), attendanceId)
                || !java.util.Objects.equals(intake.otShiftId(), otShiftId)
                || !java.util.Objects.equals(intake.otStartAt(), otStartAt)
                || !java.util.Objects.equals(intake.otEndAt(), otEndAt)
                || !intake.reason().equals(reason.trim())) {
            throw invalid("Đơn không khớp hồ sơ đến muộn đã được mở hoặc hồ sơ đã hết hạn");
        }
        List<Integer> revisions = jdbc.queryForList("""
                SELECT current_revision FROM timesheet_periods
                WHERE id = ? AND status = 'REOPENED'
                """, Integer.class, intake.periodId());
        if (revisions.size() != 1 || !revisions.get(0).equals(intake.openedRevision())) {
            throw invalid("Kỳ công điều chỉnh không còn mở cho hồ sơ này");
        }
        return intake;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void consume(Intake intake, Long sourceId, User submitter) {
        Long caseId = cases.createAuthorizedLateIntake(intake.id(), sourceId, submitter).id();
        int updated = jdbc.update("""
                UPDATE timesheet_late_request_intakes
                SET status='SUBMITTED', source_id=?, adjustment_case_id=?
                WHERE id=? AND status='OPENED' AND source_id IS NULL
                """, sourceId, caseId, intake.id());
        if (updated != 1) throw invalid("Hồ sơ đến muộn đã được sử dụng");
        audit.record("SUBMIT_LATE_PAID_PERIOD", "TimesheetLateRequestIntake", intake.id(),
                submitter, "OPENED", "SUBMITTED; source=" + sourceId + "; case=" + caseId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void closeRejectedSource(PayrollAdjustmentCaseRequest.SourceKind kind,
                                    Long sourceId, User actor) {
        cases.closeRejectedLateSource(kind, sourceId, actor);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void assertSourceAction(String sourceKind, Long sourceId, Long userId,
                                   LocalDate start, LocalDate end) {
        lockGlobal();
        YearMonth month = YearMonth.from(start);
        requestGate.lockMonth(month.getMonthValue(), month.getYear());
        List<Long> paid = jdbc.queryForList("""
                SELECT p.id FROM timesheet_periods p
                JOIN payroll_runs run ON run.timesheet_period_id=p.id AND run.run_type='REGULAR'
                JOIN payroll_revisions r ON r.run_id=run.id AND r.state='PAID'
                WHERE p.`month`=? AND p.`year`=?
                """, Long.class, month.getMonthValue(), month.getYear());
        if (paid.isEmpty()) {
            // Ordinary open-period checks, including department confirmation, still apply.
            Long departmentId = jdbc.queryForObject("SELECT department_id FROM users WHERE id=?", Long.class, userId);
            requestGate.assertOpenForRequest(start, end, departmentId);
            return;
        }
        if (!YearMonth.from(end).equals(month) || paid.size() != 1) throw invalid("Kỳ điều chỉnh không hợp lệ");
        Long authorized = jdbc.queryForObject("""
                SELECT COUNT(*) FROM timesheet_late_request_intakes i
                JOIN timesheet_periods p ON p.id=i.period_id
                WHERE i.period_id=? AND i.user_id=? AND i.source_kind=? AND i.source_id=?
                  AND i.start_date=? AND i.end_date=? AND i.status='SUBMITTED'
                  AND i.opened_revision=p.current_revision AND p.status='REOPENED'
                """, Long.class, paid.get(0), userId, sourceKind, sourceId,
                Date.valueOf(start), Date.valueOf(end));
        if (authorized != null && authorized == 1) return;
        if (!hasCurrentCaseOpening(paid.get(0), sourceKind, sourceId, userId, "LATE_REQUEST")) {
            throw invalid("Đơn không thuộc hồ sơ điều chỉnh kỳ đã chi");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void assertCancellationAction(Long sourceId, Long userId, LocalDate start, LocalDate end) {
        lockGlobal();
        YearMonth month = YearMonth.from(start);
        requestGate.lockMonth(month.getMonthValue(), month.getYear());
        List<Long> paid = jdbc.queryForList("""
                SELECT p.id FROM timesheet_periods p
                JOIN payroll_runs run ON run.timesheet_period_id=p.id AND run.run_type='REGULAR'
                JOIN payroll_revisions r ON r.run_id=run.id AND r.state='PAID'
                WHERE p.`month`=? AND p.`year`=?
                """, Long.class, month.getMonthValue(), month.getYear());
        if (paid.isEmpty()) {
            Long departmentId = jdbc.queryForObject("SELECT department_id FROM users WHERE id=?", Long.class, userId);
            requestGate.assertOpenForRequest(start, end, departmentId);
            return;
        }
        if (!YearMonth.from(end).equals(month) || paid.size() != 1
                || !hasCurrentCaseOpening(paid.get(0), "LEAVE", sourceId, userId, "CANCEL_APPROVED")) {
            throw invalid("Đơn hủy không thuộc hồ sơ điều chỉnh kỳ đã chi");
        }
    }

    private boolean hasCurrentCaseOpening(Long periodId, String sourceKind, Long sourceId,
                                          Long userId, String caseKind) {
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM timesheet_adjustment_openings o
                JOIN timesheet_periods p ON p.id=o.period_id AND p.current_revision=o.revision_number
                JOIN payroll_adjustment_cases c ON c.id=o.case_id
                JOIN payroll_revisions original ON original.id=c.payroll_revision_id
                JOIN payroll_runs run ON run.id=original.run_id
                WHERE o.period_id=? AND p.status='REOPENED'
                  AND run.timesheet_period_id=p.id AND run.run_type='REGULAR'
                  AND original.state='PAID' AND original.id=o.original_paid_revision_id
                  AND c.status='AWAITING_CALCULATION' AND c.case_kind=?
                  AND c.user_id=? AND c.source_kind=? AND c.source_id=?
                """, Long.class, periodId, caseKind, userId, sourceKind, sourceId);
        return count != null && count == 1;
    }

    private YearMonth periodMonth(Long periodId) {
        List<YearMonth> months = jdbc.query("SELECT `year`,`month` FROM timesheet_periods WHERE id=?",
                (rs, n) -> YearMonth.of(rs.getInt(1), rs.getInt(2)), periodId);
        if (months.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return months.get(0);
    }

    private void requirePaidRegular(Long periodId, Long userId) {
        Long paid = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_revisions r
                JOIN payroll_runs run ON run.id=r.run_id
                JOIN payroll_lines l ON l.payroll_revision_id=r.id AND l.user_id=?
                WHERE run.timesheet_period_id=? AND run.run_type='REGULAR' AND r.state='PAID'
                """, Long.class, userId, periodId);
        if (paid == null || paid != 1) throw invalid("Nhân viên chưa có đúng một bảng lương thường đã chi trong kỳ");
    }
}
