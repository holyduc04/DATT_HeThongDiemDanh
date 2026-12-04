package com.attendance.module.adjustment.service;

import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.leave.model.EmployeeRequestPayload;

import com.attendance.module.adjustment.dto.PayrollAdjustmentRunResponse;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Proof verification engine for post-payment payroll adjustment.
 * Verifies that the difference between the baseline and comparison snapshots
 * is solely caused by the approved source request (leave, overtime, or correction).
 */
@Component
@RequiredArgsConstructor
public class PayrollAdjustmentProofVerifier {

    private final JdbcTemplate jdbc;
    private final TimesheetRequestGateService requestGate;

    public record CaseSource(Long id, Long originalRevisionId, Long originalLineId,
                             BigDecimal originalNet, String originalHash, Long userId,
                             String sourceKind, Long sourceId, String caseKind, String status,
                             LocalDateTime createdAt) { }

    public record Revision(Long id, Long runId, Integer revisionNumber, Integer timesheetRevision,
                           String state, String contentHash, LocalDateTime createdAt,
                           Long periodId, Integer currentTimesheetRevision, String timesheetState) { }

    public record Line(Long id, Long revisionId, Long userId, BigDecimal net,
                       String currency, String fingerprint, String policyFingerprint,
                       String policyInputHash, BigDecimal advanceAmount) { }

    public record Decision(Long id, String decision, LocalDateTime createdAt) { }

    private record Day(LocalDate date, String measures, String references,
                       String shiftHash, String calendarHash, String employmentHash) { }

    private record OtSlice(Long attendanceId, LocalDateTime start, LocalDateTime end,
                           int minutes, LocalDate anchor) { }

    private record AttendanceInput(String fullHash, String baseHash, String contextHash,
                                   String status, LocalDateTime checkIn, LocalDateTime checkOut,
                                   Integer totalMinutes, Integer overtimeMinutes) { }

    public CaseSource source(Long id) {
        if (id == null || id <= 0) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        List<CaseSource> rows = jdbc.query("SELECT * FROM payroll_adjustment_cases WHERE id = ?", (rs, n) ->
                new CaseSource(rs.getLong("id"), rs.getLong("payroll_revision_id"),
                        nullableId(rs, "payroll_line_id"), rs.getBigDecimal("original_net_salary"),
                        rs.getString("original_revision_hash"), rs.getLong("user_id"),
                        rs.getString("source_kind"), rs.getLong("source_id"), rs.getString("case_kind"),
                        rs.getString("status"),
                        rs.getTimestamp("created_at").toLocalDateTime()), id);
        if (rows.isEmpty()) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return rows.get(0);
    }

    public void requireOpenCase(CaseSource source) {
        if (!Set.of("AWAITING_CALCULATION", "IN_PROGRESS").contains(source.status())) {
            invalid("Hồ sơ điều chỉnh đã đóng hoặc bị từ chối; không được tính hay duyệt nghĩa vụ tiền");
        }
    }

    public Revision revision(Long id) {
        List<Revision> rows = jdbc.query("""
                SELECT r.id, r.run_id, r.revision_number, r.timesheet_revision_number, r.state,
                       r.content_hash, r.created_at, p.id AS period_id, p.current_revision, p.status AS timesheet_state
                FROM payroll_revisions r JOIN payroll_runs run ON run.id = r.run_id
                JOIN timesheet_periods p ON p.id = run.timesheet_period_id WHERE r.id = ?
                """, (rs, n) -> new Revision(rs.getLong("id"), rs.getLong("run_id"), rs.getInt("revision_number"),
                (Integer) rs.getObject("timesheet_revision_number"), rs.getString("state"), rs.getString("content_hash"),
                rs.getTimestamp("created_at").toLocalDateTime(), rs.getLong("period_id"),
                rs.getInt("current_revision"), rs.getString("timesheet_state")), id);
        if (rows.isEmpty()) throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        return rows.get(0);
    }

    public Line line(Long revisionId, Long userId) {
        List<Line> rows = jdbc.query("SELECT * FROM payroll_lines WHERE payroll_revision_id = ? AND user_id = ?",
                (rs, n) -> {
                    String fingerprint = String.join("|", Long.toString(rs.getLong("id")),
                            rs.getBigDecimal("base_salary").toPlainString(), rs.getBigDecimal("allowance").toPlainString(),
                            rs.getBigDecimal("ot_salary").toPlainString(), rs.getBigDecimal("deductions").toPlainString(),
                            rs.getBigDecimal("advance_amount").toPlainString(), rs.getBigDecimal("net_salary").toPlainString(),
                            rs.getBigDecimal("insurance_basis").toPlainString(),
                            rs.getBigDecimal("employee_insurance").toPlainString(),
                            rs.getBigDecimal("employer_insurance").toPlainString(),
                            Objects.toString(rs.getObject("salary_version_id"), ""),
                            Objects.toString(rs.getObject("allowance_rule_id"), ""),
                            Objects.toString(rs.getObject("branch_wage_rule_id"), ""),
                            Objects.toString(rs.getObject("insurance_enrollment_id"), ""),
                            Objects.toString(rs.getObject("insurance_declaration_id"), ""),
                            Objects.toString(rs.getObject("assignment_version_id"), ""),
                            Objects.toString(rs.getObject("insurance_rule_id"), ""),
                            rs.getString("currency"));
                    String policies = String.join("|", Objects.toString(rs.getObject("salary_version_id"), ""),
                            Objects.toString(rs.getObject("allowance_rule_id"), ""),
                            Objects.toString(rs.getObject("branch_wage_rule_id"), ""),
                            Objects.toString(rs.getObject("insurance_enrollment_id"), ""),
                            Objects.toString(rs.getObject("insurance_declaration_id"), ""),
                            Objects.toString(rs.getObject("assignment_version_id"), ""),
                            Objects.toString(rs.getObject("insurance_rule_id"), ""));
                    return new Line(rs.getLong("id"), rs.getLong("payroll_revision_id"), rs.getLong("user_id"),
                            rs.getBigDecimal("net_salary"), rs.getString("currency"), fingerprint, policies,
                            rs.getString("policy_input_sha256"), rs.getBigDecimal("advance_amount"));
                }, revisionId, userId);
        if (rows.size() != 1) invalid("Thiếu dòng lương gốc hoặc so sánh của nhân viên");
        return rows.get(0);
    }

    public Decision latestDecision(CaseSource source) {
        if ("SALARY_ADVANCE".equals(source.sourceKind())) {
            List<Decision> evidence = jdbc.query("""
                    SELECT e.id, e.status, e.received_at
                    FROM salary_advance_bank_result_evidence e
                    JOIN salary_advances a ON a.id=e.advance_id
                    WHERE e.advance_id=? AND e.status='SUCCESS'
                      AND e.event_id=a.bank_event_id AND e.bank_provider=a.bank_provider
                      AND a.disbursement_status='DISBURSED'
                    ORDER BY e.received_at DESC, e.id DESC LIMIT 1
                    """, (rs, n) -> new Decision(rs.getLong("id"), rs.getString("status"),
                    rs.getTimestamp("received_at").toLocalDateTime()), source.sourceId());
            if (evidence.size() != 1) invalid("Thiếu sự kiện ngân hàng thành công đã xác minh của tạm ứng");
            return evidence.get(0);
        }
        String type = "LEAVE".equals(source.sourceKind()) ? "LEAVE" : "ATTENDANCE_CORRECTION";
        List<String> statuses = "LEAVE".equals(source.sourceKind())
                ? jdbc.queryForList(
                        "SELECT status FROM employee_requests WHERE id = ? AND request_type IN ('LEAVE', 'OVERTIME')",
                        String.class, source.sourceId())
                : jdbc.queryForList(
                        "SELECT status FROM employee_requests WHERE id = ? AND request_type = 'ATTENDANCE_CORRECTION'",
                        String.class, source.sourceId());
        List<Decision> rows = jdbc.query("""
                SELECT id, decision, created_at FROM approval_decisions
                WHERE request_type = ? AND request_id = ? ORDER BY created_at DESC, id DESC LIMIT 1
                """, (rs, n) -> new Decision(rs.getLong("id"), rs.getString("decision"),
                rs.getTimestamp("created_at").toLocalDateTime()), type, source.sourceId());
        if (rows.isEmpty() || statuses.isEmpty() || !statuses.get(0).equals(rows.get(0).decision()))
            invalid("Thiếu quyết định nguồn hoặc trạng thái đơn không khớp lịch sử phê duyệt");
        return rows.get(0);
    }

    public void lockEvidence(CaseSource source) {
        Revision original = revision(source.originalRevisionId());
        List<int[]> periods = jdbc.query("SELECT `month`, `year` FROM timesheet_periods WHERE id = ?",
                (rs, n) -> new int[] {rs.getInt(1), rs.getInt(2)}, original.periodId());
        if (periods.size() != 1) invalid("Thiếu kỳ bảng công gốc");
        requestGate.lockMonth(periods.get(0)[0], periods.get(0)[1]);
        jdbc.queryForObject("SELECT id FROM timesheet_periods WHERE id = ? FOR UPDATE", Long.class, original.periodId());
        if ("SALARY_ADVANCE".equals(source.sourceKind())) {
            jdbc.queryForObject("SELECT id FROM salary_advances WHERE id=? FOR UPDATE", Long.class, source.sourceId());
            Decision evidence = latestDecision(source);
            jdbc.queryForObject("SELECT id FROM salary_advance_bank_result_evidence WHERE id=? FOR UPDATE",
                    Long.class, evidence.id());
            return;
        }
        if ("LEAVE".equals(source.sourceKind())) {
            jdbc.queryForObject(
                    "SELECT id FROM employee_requests WHERE id = ? AND request_type IN ('LEAVE', 'OVERTIME') FOR UPDATE",
                    Long.class, source.sourceId());
        } else if ("ATTENDANCE_CORRECTION".equals(source.sourceKind())) {
            jdbc.queryForObject(
                    "SELECT id FROM employee_requests WHERE id = ? AND request_type = 'ATTENDANCE_CORRECTION' FOR UPDATE",
                    Long.class, source.sourceId());
        } else {
            invalid("Nguồn điều chỉnh chưa có chứng cứ sự kiện");
        }
    }

    public void verifyProof(PayrollAdjustmentRunResponse run, List<PayrollAdjustmentRunResponse> priorRuns) {
        CaseSource source = source(run.caseId());
        requireOpenCase(source);
        lockEvidence(source);
        Revision original = revision(run.originalRevisionId());
        Revision baselineRevision = revision(run.baselineRevisionId());
        Revision comparison = revision(run.comparisonRevisionId());
        Decision decision = latestDecision(source);
        Line oldLine = line(original.id(), run.userId());
        Line newLine = line(comparison.id(), run.userId());
        BigDecimal settledBefore = priorRuns.stream().filter(prior -> "SETTLED".equals(prior.state()))
                .map(PayrollAdjustmentRunResponse::deltaAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Long expectedBaseline = priorRuns.stream().filter(prior -> "SETTLED".equals(prior.state()))
                .map(PayrollAdjustmentRunResponse::comparisonRevisionId).reduce((first, second) -> second)
                .orElse(original.id());
        Long recordedEvidence = "SALARY_ADVANCE".equals(source.sourceKind())
                ? run.sourceBankEvidenceId() : run.sourceDecisionId();
        if (!Objects.equals(recordedEvidence, decision.id())
                || !Objects.equals(run.baselineRevisionId(), expectedBaseline)
                || run.baselineNetSalary().compareTo(oldLine.net().add(settledBefore)) != 0
                || run.deltaAmount().compareTo(newLine.net().subtract(run.baselineNetSalary())) != 0
                || !"PAID".equals(original.state()) || !"CALCULATED".equals(comparison.state())
                || !"LOCKED".equals(comparison.timesheetState())
                || !Objects.equals(run.sourceTimesheetRevision(), comparison.currentTimesheetRevision())
                || !Objects.equals(run.sourceTimesheetRevision(), comparison.timesheetRevision())
                || !Objects.equals(comparison.revisionNumber(), jdbc.queryForObject(
                        "SELECT MAX(revision_number) FROM payroll_revisions WHERE run_id = ?",
                        Integer.class, original.runId()))
                || !Objects.equals(run.contentHash(), proof(source, original, baselineRevision, comparison, oldLine, newLine,
                        decision, run.baselineNetSalary(), run.deltaAmount()))) {
            invalid("Nguồn hoặc bản lương đã thay đổi; cần từ chối và tính lại từ bản mới");
        }
        verifySingleSourceDiff(source, baselineRevision, comparison, oldLine, newLine);
    }

    public String proof(CaseSource source, Revision original, Revision baselineRevision,
                        Revision comparison, Line oldLine,
                        Line newLine, Decision decision, BigDecimal baseline, BigDecimal delta) {
        String canonical = String.join("|", source.id().toString(), source.sourceKind(), source.sourceId().toString(),
                source.caseKind(), original.id().toString(), Objects.toString(original.contentHash(), ""),
                baselineRevision.id().toString(), comparison.id().toString(),
                Objects.toString(comparison.contentHash(), ""),
                comparison.timesheetRevision().toString(), decision.id().toString(), decision.decision(),
                oldLine.fingerprint(), newLine.fingerprint(), baseline.toPlainString(), delta.toPlainString());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public void verifySingleSourceDiff(CaseSource source, Revision baseline, Revision comparison,
                                       Line originalLine, Line comparisonLine) {
        Line baselineLine = line(baseline.id(), source.userId());
        if ("SALARY_ADVANCE".equals(source.sourceKind())) {
            verifySalaryAdvanceDiff(source, baseline, comparison, baselineLine, comparisonLine);
            return;
        }
        if (!baseline.periodId().equals(comparison.periodId())
                || baseline.timesheetRevision() == null || comparison.timesheetRevision() == null
                || !baselineLine.policyFingerprint().equals(comparisonLine.policyFingerprint())) {
            invalid("Không chứng minh được chính sách và bảng công cùng kỳ giữa hai bản lương");
        }
        if (baselineLine.policyInputHash() == null || comparisonLine.policyInputHash() == null
                || !baselineLine.policyInputHash().equals(comparisonLine.policyInputHash())
                || baselineLine.advanceAmount().compareTo(comparisonLine.advanceAmount()) != 0) {
            invalid("Chính sách lương, bảo hiểm, tăng ca hoặc tạm ứng đã đổi ngoài đơn nguồn");
        }
        LocalDate from;
        LocalDate to;
        String marker = null;
        if ("LEAVE".equals(source.sourceKind())) {
            List<Object[]> rows = jdbc.query(
                    "SELECT start_date, end_date, request_type FROM employee_requests WHERE id = ? AND request_type IN ('LEAVE', 'OVERTIME')",
                    (rs, n) -> new Object[] {rs.getDate(1).toLocalDate(), rs.getDate(2).toLocalDate(), rs.getString(3)},
                    source.sourceId());
            if (rows.size() != 1) invalid("Thiếu khoảng ngày của đơn nguồn");
            from = (LocalDate) rows.get(0)[0];
            to = (LocalDate) rows.get(0)[1];
            String requestType = (String) rows.get(0)[2];
            marker = ("OVERTIME".equals(requestType) ? "overtime:" : "leave:") + source.sourceId();
        } else if ("ATTENDANCE_CORRECTION".equals(source.sourceKind())) {
            java.sql.Date target = jdbc.queryForObject(
                    "SELECT start_date FROM employee_requests WHERE id = ? AND request_type = 'ATTENDANCE_CORRECTION'",
                    java.sql.Date.class, source.sourceId());
            if (target == null) invalid("Thiếu ngày của đơn giải trình");
            List<Boolean> applied = jdbc.query("""
                    SELECT r.payload_json, a.check_in_time, a.check_out_time
                    FROM employee_requests r JOIN attendances a ON a.id = r.attendance_id
                    WHERE r.id = ? AND r.request_type = 'ATTENDANCE_CORRECTION'
                    """, (rs, n) -> {
                        EmployeeRequestPayload.AttendanceCorrectionPayload cp =
                                EmployeeRequestPayload.parseCorrection(rs.getString("payload_json"));
                        Timestamp reqIn = cp.requestedCheckInTimestamp();
                        Timestamp reqOut = cp.requestedCheckOutTimestamp();
                        return (reqIn == null || reqIn.equals(rs.getTimestamp("check_in_time")))
                                && (reqOut == null || reqOut.equals(rs.getTimestamp("check_out_time")));
                    }, source.sourceId());
            if (applied.size() != 1 || !applied.get(0))
                invalid("Giờ công thực tế không còn khớp quyết định giải trình");
            from = target.toLocalDate();
            to = from;
            marker = "correction:" + source.sourceId();
        } else {
            invalid("Nguồn chưa đủ chứng cứ so sánh công");
            return;
        }

        List<LocalDate> periodDates = jdbc.query(
                "SELECT `year`, `month` FROM timesheet_periods WHERE id = ?",
                (rs, n) -> LocalDate.of(rs.getInt("year"), rs.getInt("month"), 1), comparison.periodId());
        if (periodDates.size() != 1) invalid("Thiếu kỳ bảng công");
        LocalDate periodStart = periodDates.get(0);
        LocalDate periodEnd = periodStart.withDayOfMonth(periodStart.lengthOfMonth());
        List<Long> decisions = jdbc.queryForList("""
                SELECT d.id FROM approval_decisions d
                JOIN employee_requests r ON r.id = d.request_id
                WHERE d.decision IN ('APPROVED', 'CANCELLED')
                  AND d.created_at > ? AND d.created_at <= ?
                  AND r.user_id = ?
                  AND ((d.request_type = 'LEAVE' AND r.request_type IN ('LEAVE', 'OVERTIME') AND r.start_date <= ? AND r.end_date >= ?)
                    OR (d.request_type = 'ATTENDANCE_CORRECTION' AND r.request_type = 'ATTENDANCE_CORRECTION' AND r.start_date BETWEEN ? AND ?))
                """, Long.class, baseline.createdAt(), comparison.createdAt(), source.userId(),
                java.sql.Date.valueOf(periodEnd), java.sql.Date.valueOf(periodStart),
                java.sql.Date.valueOf(periodStart), java.sql.Date.valueOf(periodEnd));
        Decision chosen = latestDecision(source);
        if (decisions.size() != 1 || !decisions.get(0).equals(chosen.id())) {
            invalid("Có nhiều quyết định đơn giữa hai bản công; cần hồ sơ điều chỉnh gắn đầy đủ nguồn");
        }
        Long allowedOvertimeId = "LEAVE".equals(source.sourceKind()) && marker.startsWith("overtime:")
                ? source.sourceId() : null;
        if (!overtimeSegments(baseline, source.userId(), allowedOvertimeId)
                .equals(overtimeSegments(comparison, source.userId(), allowedOvertimeId))) {
            invalid("Phân đoạn tăng ca khác cũng thay đổi giữa hai bản công");
        }
        Set<Long> allowedAttendanceIds = allowedAttendanceIds(source, baseline, comparison, allowedOvertimeId);
        Map<Long, AttendanceInput> oldAttendance = attendanceInputs(baseline, source.userId());
        Map<Long, AttendanceInput> newAttendance = attendanceInputs(comparison, source.userId());
        Set<Long> allAttendanceIds = new HashSet<>(oldAttendance.keySet());
        allAttendanceIds.addAll(newAttendance.keySet());
        for (Long attendanceId : allAttendanceIds) {
            if (!Objects.equals(oldAttendance.get(attendanceId), newAttendance.get(attendanceId))
                    && !allowedAttendanceIds.contains(attendanceId)) {
                invalid("Bản chấm công ngoài đơn nguồn đã thay đổi giữa hai snapshot");
            }
            if (allowedOvertimeId != null && allowedAttendanceIds.contains(attendanceId)
                    && (oldAttendance.get(attendanceId) == null || newAttendance.get(attendanceId) == null
                    || !oldAttendance.get(attendanceId).baseHash()
                            .equals(newAttendance.get(attendanceId).baseHash()))) {
                invalid("Tăng ca chỉ được thay số phút OT của bản chấm công nguồn");
            }
            if (allowedAttendanceIds.contains(attendanceId)) {
                AttendanceInput oldInput = oldAttendance.get(attendanceId);
                AttendanceInput newInput = newAttendance.get(attendanceId);
                if ("ATTENDANCE_CORRECTION".equals(source.sourceKind())) {
                    verifyCorrectionInput(source.sourceId(), oldInput, newInput);
                } else if (allowedOvertimeId != null && oldInput != null && newInput != null
                        && !oldInput.contextHash().equals(newInput.contextHash())) {
                    invalid("Nguồn chấm công tăng ca có đầu vào khác ngoài số phút OT");
                } else if (allowedOvertimeId == null && oldInput != null && newInput != null
                        && (!oldInput.contextHash().equals(newInput.contextHash())
                        || !Objects.equals(oldInput.checkIn(), newInput.checkIn())
                        || !Objects.equals(oldInput.checkOut(), newInput.checkOut())
                        || !Objects.equals(oldInput.totalMinutes(), newInput.totalMinutes())
                        || !Objects.equals(oldInput.overtimeMinutes(), newInput.overtimeMinutes()))) {
                    invalid("Nguồn chấm công nghỉ phép có thay đổi ngoài hiệu ứng duyệt hoặc hủy đơn");
                }
                if (allowedOvertimeId == null && "LEAVE".equals(source.sourceKind())) {
                    boolean cancellation = "CANCEL_APPROVED".equals(source.caseKind());
                    if (cancellation ? oldInput == null || newInput == null
                            || !"APPROVED_LEAVE".equals(oldInput.status())
                            || !"ABSENT".equals(newInput.status())
                            : newInput == null || !"APPROVED_LEAVE".equals(newInput.status())
                            || oldInput != null && !"ABSENT".equals(oldInput.status())) {
                        invalid("Trạng thái chấm công không khớp hiệu ứng duyệt hoặc hủy nghỉ phép");
                    }
                    if (newInput != null && oldInput == null
                            && (newInput.checkIn() != null || newInput.checkOut() != null
                            || newInput.totalMinutes() != null
                            || newInput.overtimeMinutes() != null && newInput.overtimeMinutes() != 0)) {
                        invalid("Bản chấm công tự tạo cho nghỉ phép có giờ công ngoài đơn");
                    }
                }
            }
        }
        Map<LocalDate, Day> before = days(baseline.periodId(), baseline.timesheetRevision(), source.userId());
        Map<LocalDate, Day> after = days(comparison.periodId(), comparison.timesheetRevision(), source.userId());
        Map<LocalDate, Set<String>> leaveEffectAttendances = "LEAVE".equals(source.sourceKind())
                && marker.startsWith("leave:") ? leaveEffectAttendances(source.sourceId()) : Map.of();
        if (before.isEmpty() || !before.keySet().equals(after.keySet()))
            invalid("Hai bản công không có cùng tập ngày của nhân viên");
        int changed = 0;
        boolean markerChanged = false;
        for (LocalDate date : before.keySet()) {
            Day oldDay = before.get(date);
            Day newDay = after.get(date);
            if (oldDay.shiftHash() == null || newDay.shiftHash() == null
                    || !oldDay.shiftHash().equals(newDay.shiftHash())) {
                invalid("Không có chứng cứ bất biến về giờ ca giữa hai bản công");
            }
            if (oldDay.calendarHash() == null || newDay.calendarHash() == null
                    || !oldDay.calendarHash().equals(newDay.calendarHash())) {
                invalid("Lịch làm việc hoặc ngày lễ đã đổi giữa hai bản công");
            }
            if (oldDay.employmentHash() == null || newDay.employmentHash() == null
                    || !oldDay.employmentHash().equals(newDay.employmentHash())) {
                invalid("Hồ sơ việc làm đã đổi giữa hai bản công");
            }
            if (oldDay.equals(newDay)) continue;
            changed++;
            if (date.isBefore(from) || date.isAfter(to)) invalid("Bảng công đổi ngoài ngày của đơn nguồn");
            Set<String> oldRefs = refs(oldDay.references());
            Set<String> newRefs = refs(newDay.references());
            Set<String> difference = new HashSet<>(oldRefs);
            difference.removeAll(newRefs);
            Set<String> added = new HashSet<>(newRefs);
            added.removeAll(oldRefs);
            difference.addAll(added);
            if (!difference.remove(marker)) invalid("Thiếu nguồn đơn trong ngày công đã đổi");
            if (!leaveEffectAttendances.getOrDefault(date, Set.of()).containsAll(difference))
                invalid("Nguồn bảng công thay đổi ngoài đơn nguồn");
            markerChanged = true;
        }
        if (changed == 0 || !markerChanged) {
            invalid("Không thấy tác động đơn nguồn trong hai bản công");
        }
    }

    private void verifySalaryAdvanceDiff(CaseSource source, Revision baseline, Revision comparison,
                                         Line baselineLine, Line comparisonLine) {
        List<Long> amounts = jdbc.queryForList("""
                SELECT amount FROM salary_advances
                WHERE id=? AND user_id=? AND status='APPROVED' AND disbursement_status='DISBURSED'
                  AND bank_event_id IS NOT NULL AND bank_verified_at IS NOT NULL
                """, Long.class, source.sourceId(), source.userId());
        if (amounts.size() != 1) invalid("Tạm ứng chưa có kết quả ngân hàng thành công đã xác minh");
        BigDecimal amount = BigDecimal.valueOf(amounts.get(0));
        if (!baseline.periodId().equals(comparison.periodId())
                || baseline.timesheetRevision() == null || comparison.timesheetRevision() == null
                || !baselineLine.policyFingerprint().equals(comparisonLine.policyFingerprint())
                || comparisonLine.advanceAmount().subtract(baselineLine.advanceAmount()).compareTo(amount) != 0
                || comparisonLine.net().subtract(baselineLine.net()).compareTo(amount.negate()) != 0) {
            invalid("Chênh lệch bảng lương không khớp khoản tạm ứng ngân hàng đến muộn");
        }
        if (!payrollInvariant(baseline.id(), source.userId())
                .equals(payrollInvariant(comparison.id(), source.userId()))
                || !days(baseline.periodId(), baseline.timesheetRevision(), source.userId())
                .equals(days(comparison.periodId(), comparison.timesheetRevision(), source.userId()))
                || !attendanceInputs(baseline, source.userId()).equals(attendanceInputs(comparison, source.userId()))
                || !overtimeSegments(baseline, source.userId(), null)
                .equals(overtimeSegments(comparison, source.userId(), null))) {
            invalid("Bảng công hoặc thành phần lương khác đã thay đổi ngoài khoản tạm ứng nguồn");
        }
    }

    private String payrollInvariant(Long revisionId, Long userId) {
        List<String> rows = jdbc.query("""
                SELECT base_salary, allowance, ot_salary, deductions, insurance_basis,
                       employee_insurance, employer_insurance, salary_version_id,
                       allowance_rule_id, branch_wage_rule_id, insurance_enrollment_id,
                       insurance_declaration_id, assignment_version_id, insurance_rule_id, currency
                FROM payroll_lines WHERE payroll_revision_id=? AND user_id=?
                """, (rs, n) -> String.join("|",
                rs.getBigDecimal("base_salary").toPlainString(), rs.getBigDecimal("allowance").toPlainString(),
                rs.getBigDecimal("ot_salary").toPlainString(), rs.getBigDecimal("deductions").toPlainString(),
                rs.getBigDecimal("insurance_basis").toPlainString(),
                rs.getBigDecimal("employee_insurance").toPlainString(),
                rs.getBigDecimal("employer_insurance").toPlainString(),
                Objects.toString(rs.getObject("salary_version_id"), ""),
                Objects.toString(rs.getObject("allowance_rule_id"), ""),
                Objects.toString(rs.getObject("branch_wage_rule_id"), ""),
                Objects.toString(rs.getObject("insurance_enrollment_id"), ""),
                Objects.toString(rs.getObject("insurance_declaration_id"), ""),
                Objects.toString(rs.getObject("assignment_version_id"), ""),
                Objects.toString(rs.getObject("insurance_rule_id"), ""), rs.getString("currency")),
                revisionId, userId);
        if (rows.size() != 1) invalid("Thiếu dòng lương để đối chiếu tạm ứng");
        return rows.get(0);
    }

    private Map<LocalDate, Day> days(Long periodId, Integer revision, Long userId) {
        List<Day> rows = jdbc.query("""
                SELECT * FROM timesheet_daily_lines
                WHERE period_id = ? AND revision_number = ? AND user_id = ? ORDER BY work_date
                """, (rs, n) -> new Day(rs.getDate("work_date").toLocalDate(),
                String.join("|", Objects.toString(rs.getObject("department_id"), ""),
                        rs.getBigDecimal("standard_hours").toPlainString(),
                        rs.getBigDecimal("actual_hours").toPlainString(),
                        rs.getBigDecimal("paid_hours").toPlainString(),
                        rs.getBigDecimal("unpaid_hours").toPlainString(),
                        rs.getBigDecimal("overtime_hours").toPlainString(),
                        Objects.toString(rs.getObject("unpaid_leave_workday"), ""),
                        Integer.toString(rs.getInt("late_minutes")), Integer.toString(rs.getInt("early_minutes")),
                        rs.getString("source_status"), Objects.toString(rs.getString("overtime_day_type"), ""),
                        Objects.toString(rs.getObject("overtime_policy_id"), "")),
                Objects.toString(rs.getString("source_reference"), ""),
                rs.getString("shift_snapshot_sha256"),
                rs.getString("calendar_snapshot_sha256"),
                rs.getString("employment_snapshot_sha256")), periodId, revision, userId);
        Map<LocalDate, Day> result = new HashMap<>();
        for (Day row : rows) result.put(row.date(), row);
        return result;
    }

    private List<String> overtimeSegments(Revision revision, Long userId, Long allowedSourceId) {
        return jdbc.query("""
                SELECT leave_request_id, attendance_id, work_date, source_anchor_date,
                       segment_start_at, segment_end_at, overtime_minutes, day_type, time_band, policy_id
                FROM timesheet_overtime_segments
                WHERE period_id = ? AND revision_number = ? AND user_id = ?
                  AND (? IS NULL OR leave_request_id <> ?)
                ORDER BY leave_request_id, attendance_id, segment_start_at
                """, (rs, n) -> String.join("|", Long.toString(rs.getLong("leave_request_id")),
                Long.toString(rs.getLong("attendance_id")), rs.getString("work_date"),
                rs.getString("source_anchor_date"), rs.getString("segment_start_at"),
                rs.getString("segment_end_at"), Integer.toString(rs.getInt("overtime_minutes")),
                rs.getString("day_type"), rs.getString("time_band"),
                Long.toString(rs.getLong("policy_id"))), revision.periodId(), revision.timesheetRevision(),
                userId, allowedSourceId, allowedSourceId);
    }

    private Map<LocalDate, Set<String>> leaveEffectAttendances(Long leaveId) {
        Map<LocalDate, Set<String>> result = new HashMap<>();
        List<Long> attIds = leaveEffectAttendanceIds(leaveId);
        if (attIds.isEmpty()) {
            return result;
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(attIds.size(), "?"));
        jdbc.query("SELECT id, work_date FROM attendances WHERE id IN (" + placeholders + ")",
                (RowCallbackHandler) rs -> {
                    LocalDate date = rs.getDate("work_date").toLocalDate();
                    result.computeIfAbsent(date, ignored -> new HashSet<>())
                            .add("attendance:" + rs.getLong("id"));
                }, attIds.toArray());
        return result;
    }

    private List<Long> leaveEffectAttendanceIds(Long leaveId) {
        List<String> payloads = jdbc.queryForList(
                "SELECT payload_json FROM employee_requests WHERE id = ? AND request_type = 'LEAVE'",
                String.class, leaveId);
        if (payloads.isEmpty()) {
            return List.of();
        }
        return EmployeeRequestPayload.parseLeave(payloads.get(0)).safeAttendanceEffects().stream()
                .map(EmployeeRequestPayload.AttendanceEffectItem::attendanceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private Map<Long, AttendanceInput> attendanceInputs(Revision revision, Long userId) {
        Map<Long, AttendanceInput> result = new HashMap<>();
        jdbc.query("""
                SELECT attendance_id, input_sha256, base_input_sha256, context_sha256,
                       attendance_status, check_in_at, check_out_at, total_minutes, overtime_minutes
                FROM timesheet_attendance_inputs
                WHERE period_id = ? AND revision_number = ? AND user_id = ?
                """, (RowCallbackHandler) rs -> {
                    result.put(rs.getLong("attendance_id"),
                            new AttendanceInput(rs.getString("input_sha256"), rs.getString("base_input_sha256"),
                                    rs.getString("context_sha256"), rs.getString("attendance_status"),
                                    time(rs, "check_in_at"), time(rs, "check_out_at"),
                                    (Integer) rs.getObject("total_minutes"),
                                    (Integer) rs.getObject("overtime_minutes")));
                },
                revision.periodId(), revision.timesheetRevision(), userId);
        return result;
    }

    private void verifyCorrectionInput(Long correctionId, AttendanceInput before, AttendanceInput after) {
        if (before == null || after == null || !before.contextHash().equals(after.contextHash())
                || after.status() == null
                || !Set.of("ON_TIME", "LATE", "EARLY_LEAVE", "LATE_AND_EARLY_LEAVE", "HALF_DAY",
                        "REMOTE", "OUT_TIME").contains(after.status())) {
            invalid("Giải trình chỉ được sửa giờ vào hoặc ra của bản chấm công nguồn");
        }
        List<LocalDateTime[]> requested = jdbc.query("""
                SELECT payload_json
                FROM employee_requests WHERE id = ? AND request_type = 'ATTENDANCE_CORRECTION'
                """, (rs, n) -> {
                    EmployeeRequestPayload.AttendanceCorrectionPayload cp =
                            EmployeeRequestPayload.parseCorrection(rs.getString("payload_json"));
                    return new LocalDateTime[] {
                            cp.requestedCheckInLocalDateTime(), cp.requestedCheckOutLocalDateTime()};
                }, correctionId);
        if (requested.size() != 1) invalid("Thiếu giờ đề nghị của đơn giải trình");
        LocalDateTime requestedIn = requested.get(0)[0];
        LocalDateTime requestedOut = requested.get(0)[1];
        if ((requestedIn == null && !Objects.equals(before.checkIn(), after.checkIn()))
                || (requestedOut == null && !Objects.equals(before.checkOut(), after.checkOut()))
                || (requestedIn != null && !requestedIn.equals(after.checkIn()))
                || (requestedOut != null && !requestedOut.equals(after.checkOut()))) {
            invalid("Giờ công thay đổi không khớp nội dung giải trình được duyệt");
        }
    }

    private Set<Long> allowedAttendanceIds(CaseSource source, Revision baseline, Revision comparison,
                                           Long allowedOvertimeId) {
        if ("ATTENDANCE_CORRECTION".equals(source.sourceKind())) {
            Long id = jdbc.queryForObject(
                    "SELECT attendance_id FROM employee_requests WHERE id = ? AND request_type = 'ATTENDANCE_CORRECTION'",
                    Long.class, source.sourceId());
            return id == null ? Set.of() : Set.of(id);
        }
        if (allowedOvertimeId != null) {
            List<OtSlice> beforeSlices = sourceOvertimeSlices(baseline, source.userId(), allowedOvertimeId);
            List<OtSlice> afterSlices = sourceOvertimeSlices(comparison, source.userId(), allowedOvertimeId);
            boolean cancellation = "CANCEL_APPROVED".equals(source.caseKind());
            if (cancellation ? beforeSlices.isEmpty() || !afterSlices.isEmpty()
                    : !beforeSlices.isEmpty() || afterSlices.isEmpty()) {
                invalid("Phân đoạn tăng ca nguồn không khớp trạng thái duyệt hoặc hủy đơn");
            }
            List<OtSlice> slices = cancellation ? beforeSlices : afterSlices;
            List<LocalDateTime[]> windows = jdbc.query("""
                    SELECT payload_json FROM employee_requests
                    WHERE id = ? AND request_type = 'OVERTIME'
                    """, (rs, n) -> {
                    EmployeeRequestPayload.LeavePayload lp =
                            EmployeeRequestPayload.parseLeave(rs.getString("payload_json"));
                    return new LocalDateTime[] {lp.otStartLocalDateTime(), lp.otEndLocalDateTime()};
                }, allowedOvertimeId);
            if (windows.size() != 1 || windows.get(0)[0] == null || windows.get(0)[1] == null) {
                invalid("Không có khoảng tăng ca đã xác minh");
            }
            LocalDateTime start = windows.get(0)[0];
            LocalDateTime end = windows.get(0)[1];
            LocalDateTime previousEnd = null;
            for (OtSlice slice : slices) {
                if (slice.start().isBefore(start) || slice.end().isAfter(end)
                        || !slice.end().isAfter(slice.start())
                        || previousEnd != null && slice.start().isBefore(previousEnd)
                        || Duration.between(slice.start(), slice.end()).toMinutes() != slice.minutes()
                        || !slice.anchor().equals(start.toLocalDate())) {
                    invalid("Phân đoạn tăng ca không khớp khoảng giờ của đơn nguồn");
                }
                previousEnd = slice.end();
            }
            return slices.stream().map(OtSlice::attendanceId).collect(Collectors.toSet());
        }
        List<Long> ids = leaveEffectAttendanceIds(source.sourceId());
        if (ids.isEmpty()) invalid("Đơn nghỉ thiếu dấu vết tác động chấm công");
        return new HashSet<>(ids);
    }

    private List<OtSlice> sourceOvertimeSlices(Revision revision, Long userId, Long leaveRequestId) {
        return jdbc.query("""
                SELECT attendance_id, segment_start_at, segment_end_at,
                       overtime_minutes, source_anchor_date
                FROM timesheet_overtime_segments
                WHERE period_id = ? AND revision_number = ? AND user_id = ? AND leave_request_id = ?
                ORDER BY segment_start_at
                """, (rs, n) -> new OtSlice(rs.getLong("attendance_id"),
                rs.getTimestamp("segment_start_at").toLocalDateTime(),
                rs.getTimestamp("segment_end_at").toLocalDateTime(),
                rs.getInt("overtime_minutes"), rs.getDate("source_anchor_date").toLocalDate()),
                revision.periodId(), revision.timesheetRevision(), userId, leaveRequestId);
    }

    private Set<String> refs(String text) {
        if (text == null || text.isBlank()) return Set.of();
        return new HashSet<>(Arrays.asList(text.split(",")));
    }

    private static Long nullableId(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static LocalDateTime time(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }

    private static void invalid(String message) { throw new AppException(ErrorCode.VALIDATION_FAILED, message); }
}
