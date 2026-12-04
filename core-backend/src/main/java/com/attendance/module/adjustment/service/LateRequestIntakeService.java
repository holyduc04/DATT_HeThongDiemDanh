package com.attendance.module.adjustment.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.system.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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
        List<String> payloads = jdbc.queryForList(
                "SELECT payload_json FROM employee_requests WHERE id = ? AND request_type = 'LATE_INTAKE'",
                String.class, intakeId);
        if (payloads.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        Long periodId = EmployeeRequestPayload.parseLateIntake(payloads.get(0)).periodId();
        if (periodId == null) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return periodId;
    }

    private void lockPeriod(Long periodId) {
        jdbc.queryForObject("SELECT id FROM timesheet_periods WHERE id=? FOR UPDATE", Long.class, periodId);
    }

    private boolean unexpired(Intake intake) {
        return intake.expiresAt() != null && intake.expiresAt().isAfter(LocalDateTime.now());
    }

    private Intake load(Long id) {
        return load(id, true);
    }

    private Intake load(Long id, boolean forUpdate) {
        List<Intake> found = jdbc.query("""
                SELECT r.id, r.user_id, u.full_name AS user_full_name,
                       r.start_date, r.end_date, r.attendance_id, r.reason, r.payload_json
                FROM employee_requests r JOIN users u ON u.id = r.user_id
                WHERE r.id = ? AND r.request_type = 'LATE_INTAKE'
                """ + (forUpdate ? " FOR UPDATE" : ""), (rs, n) -> {
            EmployeeRequestPayload.LateIntakePayload lp =
                    EmployeeRequestPayload.parseLateIntake(rs.getString("payload_json"));
            return new Intake(
                    rs.getLong("id"),
                    lp.attemptNo() != null ? lp.attemptNo() : 1,
                    lp.periodId(),
                    rs.getLong("user_id"),
                    rs.getString("user_full_name"),
                    lp.sourceKind(),
                    rs.getDate("start_date").toLocalDate(),
                    rs.getDate("end_date").toLocalDate(),
                    lp.requestKind(),
                    (Long) rs.getObject("attendance_id"),
                    lp.otShiftId(),
                    lp.otStartLocalDateTime(),
                    lp.otEndLocalDateTime(),
                    rs.getString("reason"),
                    lp.intakeStatus(),
                    lp.authorizedBy(),
                    lp.expiresAtLocalDateTime(),
                    lp.openedRevision(),
                    lp.sourceId(),
                    lp.adjustmentCaseId()
            );
        }, id);
        if (found.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return found.get(0);
    }

    private EmployeeRequestPayload.LateIntakePayload loadPayload(Long id) {
        List<String> payloads = jdbc.queryForList(
                "SELECT payload_json FROM employee_requests WHERE id = ? AND request_type = 'LATE_INTAKE'",
                String.class, id);
        if (payloads.size() != 1) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return EmployeeRequestPayload.parseLateIntake(payloads.get(0));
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

        List<Map<String, Object>> candidates = jdbc.queryForList("""
                SELECT id, payload_json FROM employee_requests
                WHERE request_type = 'LATE_INTAKE'
                  AND user_id = ? AND start_date = ? AND end_date = ?
                  AND ((? IS NULL AND attendance_id IS NULL) OR attendance_id = ?)
                ORDER BY id DESC FOR UPDATE
                """, employee.getId(), Date.valueOf(request.startDate()), Date.valueOf(request.endDate()),
                request.attendanceId(), request.attendanceId());

        Long latestId = null;
        int maxAttempt = 0;
        for (Map<String, Object> row : candidates) {
            EmployeeRequestPayload.LateIntakePayload lp =
                    EmployeeRequestPayload.parseLateIntake((String) row.get("payload_json"));
            if (Objects.equals(periodId, lp.periodId())
                    && request.sourceKind().name().equals(lp.sourceKind())
                    && requestKind.equals(lp.requestKind())) {
                int attNo = lp.attemptNo() != null ? lp.attemptNo() : 1;
                if (attNo > maxAttempt) {
                    maxAttempt = attNo;
                    latestId = ((Number) row.get("id")).longValue();
                }
            }
        }

        int attemptNo = 1;
        if (latestId != null) {
            Intake prior = load(latestId);
            attemptNo = prior.attemptNo() + 1;
            if (List.of("REQUESTED", "AUTHORIZED").contains(prior.status()) && !unexpired(prior)) {
                EmployeeRequestPayload.LateIntakePayload expiredPayload = loadPayload(prior.id()).withStatus("EXPIRED");
                jdbc.update("""
                        UPDATE employee_requests
                        SET status = 'CANCELLED', payload_json = ?, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ? AND request_type = 'LATE_INTAKE'
                        """, EmployeeRequestPayload.toJson(expiredPayload), prior.id());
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
                        || !Objects.equals(prior.otShiftId(), request.otShiftId())
                        || !Objects.equals(prior.otStartAt(), request.otStartAt())
                        || !Objects.equals(prior.otEndAt(), request.otEndAt())) {
                    throw invalid("Đã có hồ sơ khác nội dung cho cùng nguồn và ngày; cần xử lý hồ sơ cũ trước");
                }
                return prior;
            }
        }

        LocalDateTime expiresAt = LocalDateTime.now().plusDays(7);
        EmployeeRequestPayload.LateIntakePayload newPayload = new EmployeeRequestPayload.LateIntakePayload(
                attemptNo,
                periodId,
                request.sourceKind().name(),
                requestKind,
                request.otShiftId(),
                EmployeeRequestPayload.formatLocalDateTime(request.otStartAt()),
                EmployeeRequestPayload.formatLocalDateTime(request.otEndAt()),
                "REQUESTED",
                employee.getId(),
                null,
                null,
                EmployeeRequestPayload.formatLocalDateTime(expiresAt),
                null,
                null,
                null,
                null
        );
        String payloadJson = EmployeeRequestPayload.toJson(newPayload);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO employee_requests
                      (user_id, request_type, attendance_id, start_date, end_date, reason,
                       is_post_payroll, payload_json, status, created_at, updated_at)
                    VALUES (?, 'LATE_INTAKE', ?, ?, ?, ?, TRUE, ?, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, employee.getId());
            if (request.attendanceId() != null) {
                ps.setLong(2, request.attendanceId());
            } else {
                ps.setNull(2, Types.BIGINT);
            }
            ps.setDate(3, Date.valueOf(request.startDate()));
            ps.setDate(4, Date.valueOf(request.endDate()));
            ps.setString(5, request.reason().trim());
            ps.setString(6, payloadJson);
            return ps;
        }, keyHolder);

        Number generatedKey = keyHolder.getKey();
        if (generatedKey == null) throw new AppException(ErrorCode.DATABASE_ERROR);
        Long id = generatedKey.longValue();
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
        if (!"REQUESTED".equals(intake.status()) || !unexpired(intake)) {
            throw invalid("Hồ sơ đến muộn đã xử lý hoặc hết hạn");
        }
        requirePaidRegular(intake.periodId(), intake.userId());
        EmployeeRequestPayload.LateIntakePayload updatedPayload =
                loadPayload(id).withAuthorized(authorizer.getId(), LocalDateTime.now());
        jdbc.update("""
                UPDATE employee_requests
                SET status = 'PENDING', payload_json = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND request_type = 'LATE_INTAKE'
                """, EmployeeRequestPayload.toJson(updatedPayload), id);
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
        EmployeeRequestPayload.LateIntakePayload updatedPayload = loadPayload(id).withStatus("REJECTED");
        jdbc.update("""
                UPDATE employee_requests
                SET status = 'REJECTED', payload_json = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND request_type = 'LATE_INTAKE'
                """, EmployeeRequestPayload.toJson(updatedPayload), id);
        audit.record("REJECT_LATE_PAID_PERIOD", "TimesheetLateRequestIntake", id,
                actor, intake.status(), "REJECTED; reason=" + reason.trim());
        return load(id);
    }

    @Transactional(readOnly = true)
    public List<Intake> listVisible(User actor) {
        List<Long> ids = jdbc.queryForList("""
                SELECT id FROM employee_requests
                WHERE request_type = 'LATE_INTAKE'
                  AND (user_id = ? OR status = 'PENDING')
                ORDER BY created_at DESC, id DESC
                """, Long.class, actor.getId());
        return ids.stream().map(id -> {
            Intake intake = load(id, false);
            if (intake.userId().equals(actor.getId())) {
                return intake;
            }
            return List.of("REQUESTED", "AUTHORIZED", "OPENED").contains(intake.status())
                    && scope.canAccessUser(intake.userId(), "timesheet:unlock")
                    ? intake
                    : null;
        }).filter(Objects::nonNull).toList();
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
                || !unexpired(intake)
                || !intake.userId().equals(userId) || !intake.sourceKind().equals(sourceKind)
                || !Objects.equals(intake.requestKind(), requestKind)
                || !intake.startDate().equals(start) || !intake.endDate().equals(end)
                || !Objects.equals(intake.attendanceId(), attendanceId)
                || !Objects.equals(intake.otShiftId(), otShiftId)
                || !Objects.equals(intake.otStartAt(), otStartAt)
                || !Objects.equals(intake.otEndAt(), otEndAt)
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
        EmployeeRequestPayload.LateIntakePayload currentPayload = loadPayload(intake.id());
        if (!"OPENED".equals(currentPayload.intakeStatus()) || currentPayload.sourceId() != null) {
            throw invalid("Hồ sơ đến muộn đã được sử dụng");
        }
        Long caseId = cases.createAuthorizedLateIntake(intake.id(), sourceId, submitter).id();
        EmployeeRequestPayload.LateIntakePayload updatedPayload = currentPayload.withSubmitted(sourceId, caseId);
        int updated = jdbc.update("""
                UPDATE employee_requests
                SET status = 'APPROVED', payload_json = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND request_type = 'LATE_INTAKE' AND status = 'PENDING'
                """, EmployeeRequestPayload.toJson(updatedPayload), intake.id());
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
        Long periodId = paid.get(0);
        List<Map<String, Object>> matching = jdbc.queryForList("""
                SELECT r.payload_json, p.current_revision, p.status AS period_status
                FROM employee_requests r
                JOIN timesheet_periods p ON p.id = ?
                WHERE r.request_type = 'LATE_INTAKE'
                  AND r.user_id = ? AND r.start_date = ? AND r.end_date = ? AND r.status = 'APPROVED'
                """, periodId, userId, Date.valueOf(start), Date.valueOf(end));
        boolean authorized = matching.stream().anyMatch(row -> {
            EmployeeRequestPayload.LateIntakePayload lp =
                    EmployeeRequestPayload.parseLateIntake((String) row.get("payload_json"));
            Integer currRev = row.get("current_revision") == null ? null : ((Number) row.get("current_revision")).intValue();
            return Objects.equals(periodId, lp.periodId())
                    && sourceKind.equals(lp.sourceKind())
                    && Objects.equals(sourceId, lp.sourceId())
                    && "SUBMITTED".equals(lp.intakeStatus())
                    && Objects.equals(lp.openedRevision(), currRev)
                    && "REOPENED".equals(row.get("period_status"));
        });
        if (authorized) return;
        if (!hasCurrentCaseOpening(periodId, sourceKind, sourceId, userId, "LATE_REQUEST")) {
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
                SELECT COUNT(*) FROM timesheet_periods p
                JOIN payroll_adjustment_cases c ON c.id = p.reopen_case_id
                JOIN payroll_revisions original ON original.id = c.payroll_revision_id
                JOIN payroll_runs run ON run.id = original.run_id
                WHERE p.id = ? AND p.status = 'REOPENED'
                  AND run.timesheet_period_id = p.id AND run.run_type = 'REGULAR'
                  AND original.state = 'PAID' AND original.id = p.reopen_paid_revision_id
                  AND c.status = 'AWAITING_CALCULATION' AND c.case_kind = ?
                  AND c.user_id = ? AND c.source_kind = ? AND c.source_id = ?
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
