package com.attendance.module.adjustment.service;

import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.DataScopeService;

import com.attendance.module.adjustment.dto.PayrollAdjustmentRunResponse;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.adjustment.service.PayrollAdjustmentProofVerifier.CaseSource;
import com.attendance.module.adjustment.service.PayrollAdjustmentProofVerifier.Decision;
import com.attendance.module.adjustment.service.PayrollAdjustmentProofVerifier.Line;
import com.attendance.module.adjustment.service.PayrollAdjustmentProofVerifier.Revision;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Service managing post-payment payroll adjustment runs.
 * Coordinates calculation, HR confirmation, Director approval, and rejection.
 * Proof verification logic is delegated to PayrollAdjustmentProofVerifier.
 */
@Service
@RequiredArgsConstructor
public class PayrollAdjustmentRunService {

    private final JdbcTemplate jdbc;
    private final DataScopeService scope;
    private final AuditLogService audit;
    private final PayrollAdjustmentProofVerifier verifier;

    private static final RowMapper<PayrollAdjustmentRunResponse> RUN_MAPPER = (rs, n) ->
            new PayrollAdjustmentRunResponse(rs.getLong("id"), rs.getLong("case_id"), rs.getInt("attempt_no"),
                    rs.getLong("original_revision_id"), rs.getLong("baseline_revision_id"),
                    rs.getLong("comparison_revision_id"), rs.getLong("user_id"),
                    rs.getString("user_full_name"),
                    rs.getInt("source_timesheet_revision"), nullableId(rs, "source_decision_id"),
                    nullableId(rs, "source_bank_evidence_id"),
                    rs.getBigDecimal("original_net_salary"), rs.getBigDecimal("baseline_net_salary"),
                    rs.getBigDecimal("comparison_net_salary"), rs.getBigDecimal("delta_amount"),
                    rs.getString("currency"), rs.getString("content_hash"), rs.getString("state"),
                    rs.getLong("maker_id"), nullableId(rs, "hr_confirmer_id"), nullableId(rs, "approver_id"),
                    nullableId(rs, "rejected_by"), rs.getString("rejection_reason"),
                    rs.getTimestamp("created_at").toLocalDateTime(),
                    time(rs, "hr_confirmed_at"), time(rs, "approved_at"));

    private static Long nullableId(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static LocalDateTime time(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }

    @Transactional
    public PayrollAdjustmentRunResponse calculate(Long caseId, Long comparisonId, User actor) {
        if (comparisonId == null || comparisonId <= 0) invalid("Cần chọn bản lương so sánh hợp lệ");
        mutex();
        CaseSource source = verifier.source(caseId);
        verifier.requireOpenCase(source);
        authorize(source.userId(), "payroll:adjustment_create");
        verifier.lockEvidence(source);
        if (source.userId().equals(actor.getId())) forbidden("Không được tự lập điều chỉnh lương cho bản thân");
        Revision original = verifier.revision(source.originalRevisionId());
        Revision comparison = verifier.revision(comparisonId);
        if (!"PAID".equals(original.state()) || !"CALCULATED".equals(comparison.state())
                || !original.runId().equals(comparison.runId())
                || comparison.revisionNumber() <= original.revisionNumber()
                || original.timesheetRevision() == null || comparison.timesheetRevision() == null
                || comparison.timesheetRevision() <= original.timesheetRevision()
                || !Objects.equals(comparison.timesheetRevision(), comparison.currentTimesheetRevision())
                || !"LOCKED".equals(comparison.timesheetState())
                || !comparison.createdAt().isAfter(source.createdAt())) {
            invalid("Cần bản lương mới tính từ bảng công đã khóa sau khi tiếp nhận hồ sơ; bản gốc phải đã chi");
        }
        Integer latestRevision = jdbc.queryForObject(
                "SELECT MAX(revision_number) FROM payroll_revisions WHERE run_id = ?", Integer.class, original.runId());
        if (!comparison.revisionNumber().equals(latestRevision)) invalid("Bản lương so sánh đã cũ; cần tính lại từ bảng công mới nhất");
        Decision decision = verifier.latestDecision(source);
        String required = "SALARY_ADVANCE".equals(source.sourceKind()) ? "SUCCESS"
                : "CANCEL_APPROVED".equals(source.caseKind()) ? "CANCELLED" : "APPROVED";
        boolean decisionTimingInvalid = "SALARY_ADVANCE".equals(source.sourceKind())
                ? decision.createdAt().isAfter(source.createdAt())
                : decision.createdAt().isBefore(source.createdAt().truncatedTo(ChronoUnit.SECONDS));
        if (!required.equals(decision.decision()) || decisionTimingInvalid
                || !comparison.createdAt().isAfter(decision.createdAt())) {
            invalid("Nguồn đơn chưa được xử lý hoặc bản lương so sánh được tính trước quyết định đơn");
        }
        Line oldLine = verifier.line(original.id(), source.userId());
        Line newLine = verifier.line(comparison.id(), source.userId());
        if (!Objects.equals(source.originalLineId(), oldLine.id())
                || source.originalNet() == null || source.originalNet().compareTo(oldLine.net()) != 0
                || !Objects.equals(source.originalHash(), original.contentHash())) {
            invalid("Dòng lương gốc không còn khớp hồ sơ tiếp nhận");
        }
        if (!"VND".equals(oldLine.currency()) || !oldLine.currency().equals(newLine.currency())) {
            invalid("Đơn vị tiền tệ của hai bản lương không khớp VND");
        }
        List<PayrollAdjustmentRunResponse> previous = runsForOriginal(source.originalRevisionId(), source.userId());
        if (previous.stream().anyMatch(run -> run.caseId().equals(caseId) && "SETTLED".equals(run.state()))) {
            invalid("Hồ sơ này đã tất toán; sự kiện mới phải lập hồ sơ nguồn riêng");
        }
        if (previous.stream().anyMatch(run -> !Set.of("SETTLED", "REJECTED", "NO_CHANGE").contains(run.state()))) {
            invalid("Còn kỳ điều chỉnh trước chưa tất toán; cần chi hoặc thu hồi xong trước khi lập kỳ tiếp theo");
        }
        for (PayrollAdjustmentRunResponse run : previous) {
            Revision priorComparison = verifier.revision(run.comparisonRevisionId());
            if (comparison.timesheetRevision() <= priorComparison.timesheetRevision()
                    || comparison.revisionNumber() <= priorComparison.revisionNumber()) {
                invalid("Bản so sánh phải mới hơn tất cả các lần điều chỉnh trước");
            }
        }
        BigDecimal settled = previous.stream().filter(run -> "SETTLED".equals(run.state()))
                .map(PayrollAdjustmentRunResponse::deltaAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Long baselineRevisionId = previous.stream().filter(run -> "SETTLED".equals(run.state()))
                .map(PayrollAdjustmentRunResponse::comparisonRevisionId).reduce((first, second) -> second)
                .orElse(original.id());
        Revision baselineRevision = verifier.revision(baselineRevisionId);
        verifier.verifySingleSourceDiff(source, baselineRevision, comparison, oldLine, newLine);
        BigDecimal baseline = oldLine.net().add(settled);
        BigDecimal delta = newLine.net().subtract(baseline);
        int attempt = previous.stream().filter(run -> run.caseId().equals(caseId))
                .mapToInt(PayrollAdjustmentRunResponse::attemptNo).max().orElse(0) + 1;
        String hash = verifier.proof(source, original, baselineRevision, comparison, oldLine, newLine, decision, baseline, delta);
        jdbc.update("""
                INSERT INTO payroll_adjustment_runs
                  (case_id, attempt_no, original_revision_id, baseline_revision_id,
                   comparison_revision_id, user_id,
                   original_line_id, comparison_line_id, source_timesheet_revision,
                   source_decision_id, source_bank_evidence_id,
                   source_status_at_calculation, original_net_salary, baseline_net_salary,
                   comparison_net_salary, delta_amount, currency, content_hash, maker_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'VND', ?, ?)
                """, caseId, attempt, original.id(), baselineRevisionId, comparison.id(), source.userId(), oldLine.id(),
                newLine.id(), comparison.timesheetRevision(),
                "SALARY_ADVANCE".equals(source.sourceKind()) ? null : decision.id(),
                "SALARY_ADVANCE".equals(source.sourceKind()) ? decision.id() : null, decision.decision(),
                oldLine.net(), baseline, newLine.net(), delta, hash, actor.getId());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (delta.signum() == 0) {
            jdbc.update("UPDATE payroll_adjustment_runs SET state='NO_CHANGE' WHERE id=?", id);
            jdbc.update("UPDATE payroll_adjustment_cases SET status='NO_CHANGE' WHERE id=? AND status='AWAITING_CALCULATION'", caseId);
            audit.record("CLOSE_ZERO_PAYROLL_ADJUSTMENT", "PayrollAdjustmentCase", caseId, actor,
                    "AWAITING_CALCULATION", "NO_CHANGE; comparison=" + comparisonId);
        } else {
            jdbc.update("UPDATE payroll_adjustment_cases SET status='IN_PROGRESS' WHERE id=? AND status='AWAITING_CALCULATION'", caseId);
            audit.record("CALCULATE_PAYROLL_ADJUSTMENT", "PayrollAdjustmentRun", id, actor, null,
                    "case=" + caseId + "; comparison=" + comparisonId + "; delta=" + delta);
        }
        return raw(id);
    }

    @Transactional
    public PayrollAdjustmentRunResponse confirm(Long id, User actor) {
        mutex();
        PayrollAdjustmentRunResponse run = raw(id);
        authorize(run.userId(), "payroll:hr_confirm");
        if (!"CALCULATED".equals(run.state())) invalid("Chỉ được xác nhận bản điều chỉnh đã tính");
        if (actor.getId().equals(run.makerId()) || actor.getId().equals(run.userId()))
            forbidden("Người xác nhận nhân sự phải khác người lập và người hưởng");
        verifyProof(run);
        jdbc.update("UPDATE payroll_adjustment_runs SET state = 'HR_CONFIRMED', hr_confirmer_id = ?, hr_confirmed_at = NOW(6) WHERE id = ? AND state = 'CALCULATED'",
                actor.getId(), id);
        audit.record("HR_CONFIRM_PAYROLL_ADJUSTMENT", "PayrollAdjustmentRun", id, actor, "CALCULATED", "HR_CONFIRMED");
        return raw(id);
    }

    @Transactional
    public PayrollAdjustmentRunResponse approve(Long id, User actor) {
        mutex();
        PayrollAdjustmentRunResponse run = raw(id);
        authorize(run.userId(), "payroll:approve");
        if (!"HR_CONFIRMED".equals(run.state())) invalid("Cần nhân sự xác nhận bản điều chỉnh trước khi giám đốc duyệt");
        if (actor.getId().equals(run.makerId()) || actor.getId().equals(run.hrConfirmerId())
                || actor.getId().equals(run.userId())) forbidden("Người duyệt phải khác người lập, HR và người hưởng");
        verifyProof(run);
        jdbc.update("UPDATE payroll_adjustment_runs SET state = 'APPROVED', approver_id = ?, approved_at = NOW(6) WHERE id = ? AND state = 'HR_CONFIRMED'",
                actor.getId(), id);
        audit.record("APPROVE_PAYROLL_ADJUSTMENT", "PayrollAdjustmentRun", id, actor, "HR_CONFIRMED", "APPROVED");
        return raw(id);
    }

    /** Called by V63 inside its global-lock transaction immediately before obligation creation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void assertApprovedCurrentForSettlement(Long id) {
        mutex();
        PayrollAdjustmentRunResponse run = raw(id);
        if (!"APPROVED".equals(run.state())) invalid("Kỳ điều chỉnh chưa được giám đốc duyệt");
        verifyProof(run);
    }

    @Transactional
    public PayrollAdjustmentRunResponse reject(Long id, String reason, User actor, boolean director) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) invalid("Cần lý do từ chối tối đa 500 ký tự");
        mutex();
        PayrollAdjustmentRunResponse run = raw(id);
        authorize(run.userId(), director ? "payroll:approve" : "payroll:hr_confirm");
        if (!(director ? "HR_CONFIRMED" : "CALCULATED").equals(run.state())) invalid("Trạng thái bản điều chỉnh không cho phép từ chối");
        if (actor.getId().equals(run.makerId()) || actor.getId().equals(run.userId())
                || director && actor.getId().equals(run.hrConfirmerId())) forbidden("Không được tự từ chối bản điều chỉnh của mình");
        jdbc.update("UPDATE payroll_adjustment_runs SET state = 'REJECTED', rejected_by = ?, rejection_reason = ? WHERE id = ?",
                actor.getId(), reason.trim(), id);
        jdbc.update("UPDATE payroll_adjustment_cases SET status='AWAITING_CALCULATION' WHERE id=? AND status='IN_PROGRESS'",
                run.caseId());
        audit.record("REJECT_PAYROLL_ADJUSTMENT", "PayrollAdjustmentRun", id, actor, run.state(), reason.trim());
        return raw(id);
    }

    @Transactional(readOnly = true)
    public PayrollAdjustmentRunResponse get(Long id) {
        PayrollAdjustmentRunResponse run = raw(id);
        if (!canRead(run.userId())) forbidden("Không có quyền xem kỳ điều chỉnh này");
        return run;
    }

    @Transactional(readOnly = true)
    public List<PayrollAdjustmentRunResponse> list(Long caseId) {
        CaseSource source = verifier.source(caseId);
        if (!canRead(source.userId())) forbidden("Không có quyền xem hồ sơ này");
        return jdbc.query("SELECT r.*,u.full_name AS user_full_name FROM payroll_adjustment_runs r "
                + "JOIN users u ON u.id=r.user_id WHERE r.case_id=? ORDER BY r.attempt_no", RUN_MAPPER, caseId);
    }

    private void verifyProof(PayrollAdjustmentRunResponse run) {
        List<PayrollAdjustmentRunResponse> priorRuns = runsForOriginal(run.originalRevisionId(), run.userId()).stream()
                .filter(prior -> prior.id() < run.id()).toList();
        verifier.verifyProof(run, priorRuns);
    }

    private List<PayrollAdjustmentRunResponse> runsForOriginal(Long revisionId, Long userId) {
        return jdbc.query("""
                SELECT r.*,u.full_name AS user_full_name FROM payroll_adjustment_runs r
                JOIN users u ON u.id=r.user_id
                WHERE r.original_revision_id = ? AND r.user_id = ? ORDER BY r.id
                """, RUN_MAPPER, revisionId, userId);
    }

    private PayrollAdjustmentRunResponse raw(Long id) {
        if (id == null || id <= 0) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        List<PayrollAdjustmentRunResponse> rows = jdbc.query(
                "SELECT r.*,u.full_name AS user_full_name FROM payroll_adjustment_runs r "
                        + "JOIN users u ON u.id=r.user_id WHERE r.id=?", RUN_MAPPER, id);
        if (rows.isEmpty()) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return rows.get(0);
    }

    private void mutex() {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Long.class);
    }

    private void authorize(Long userId, String permission) {
        if (!scope.canAccessUser(userId, permission)) forbidden("Không có quyền trên nhân viên này");
    }

    private boolean canRead(Long userId) {
        return List.of("payroll:adjustment_create", "payroll:hr_confirm", "payroll:approve",
                        "disbursement:create", "disbursement:sign_approve", "payroll:export_unc",
                        "payroll:reconcile_paid")
                .stream().anyMatch(permission -> scope.canAccessUser(userId, permission));
    }

    private static void invalid(String message) { throw new AppException(ErrorCode.VALIDATION_FAILED, message); }
    private static void forbidden(String message) { throw new AppException(ErrorCode.AUTH_FORBIDDEN, message); }
}
