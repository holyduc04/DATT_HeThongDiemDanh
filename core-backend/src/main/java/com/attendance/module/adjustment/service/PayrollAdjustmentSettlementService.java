package com.attendance.module.adjustment.service;

import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.DigitalSignatureService;

import com.attendance.module.payroll.dto.BankDisbursementResultPayload;
import com.attendance.module.adjustment.dto.PayrollAdjustmentSettlementResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentRecoveryEvidenceRequest;
import com.attendance.module.adjustment.dto.PayrollAdjustmentRecoveryEvidenceResponse;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Settles adjustment deltas without changing the paid regular payroll revision. */
@Service
@RequiredArgsConstructor
public class PayrollAdjustmentSettlementService {
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final DigitalSignatureService signatures;
    private final AuditLogService audit;
    private final PayrollAdjustmentRunService adjustmentRuns;
    private final ObjectMapper json;
    private final DataScopeService scope;

    @Value("${BANK_RECONCILIATION_PUBLIC_KEY_PATH:}")
    private String bankKeyPath;
    @Value("${BANK_RECONCILIATION_PROVIDER:}")
    private String trustedProvider;

    private record Run(Long id, Long caseId, Long userId, BigDecimal delta, String currency, String state,
                       String contentHash, Long makerId, Long hrConfirmerId, Long approverId) { }
    private record Obligation(Long id, Long runId, String direction, BigDecimal amount,
                              String currency, String state, Instant createdAt) { }
    private record RecoveryEvidence(Long id, Long obligationId, BigDecimal amount, String currency,
                                    Instant occurredAt, String status, Long reportedBy) { }
    private record Order(Long id, Long obligationId, int attempt, String code, String provider,
                         String status, String name, String accountName, String bankName,
                         String last4, String accountHash, BigDecimal amount, String currency,
                         String payloadHash, String signature, Long createdBy) { }

    private Run run(long id) {
        List<Run> rows = jdbc.query("""
                SELECT id,case_id,user_id,delta_amount,currency,state,content_hash,maker_id,hr_confirmer_id,approver_id
                FROM payroll_adjustment_runs WHERE id = ?
                """, (rs, row) -> new Run(rs.getLong("id"), rs.getLong("case_id"), rs.getLong("user_id"),
                rs.getBigDecimal("delta_amount"), rs.getString("currency"), rs.getString("state"),
                rs.getString("content_hash"), rs.getLong("maker_id"),
                rs.getObject("hr_confirmer_id", Long.class), rs.getObject("approver_id", Long.class)), id);
        if (rows.isEmpty()) throw new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ điều chỉnh");
        return rows.get(0);
    }

    private Obligation obligation(long runId) {
        List<Obligation> rows = jdbc.query("""
                SELECT id,run_id,direction,amount,currency,state,created_at
                FROM payroll_adjustment_obligations WHERE run_id = ?
                """, (rs, row) -> new Obligation(rs.getLong("id"), rs.getLong("run_id"),
                rs.getString("direction"), rs.getBigDecimal("amount"), rs.getString("currency"),
                rs.getString("state"), rs.getTimestamp("created_at").toInstant()), runId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Order latestOrder(long obligationId) {
        List<Order> rows = jdbc.query("""
                SELECT * FROM payroll_adjustment_bank_orders WHERE obligation_id = ?
                ORDER BY attempt_number DESC LIMIT 1
                """, this::mapOrder, obligationId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Order order(long orderId) {
        List<Order> rows = jdbc.query("SELECT * FROM payroll_adjustment_bank_orders WHERE id = ?",
                this::mapOrder, orderId);
        if (rows.isEmpty()) throw new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi điều chỉnh");
        return rows.get(0);
    }

    private Order mapOrder(ResultSet rs, int ignored) throws SQLException {
        long creator = rs.getLong("created_by");
        return new Order(rs.getLong("id"), rs.getLong("obligation_id"),
                rs.getInt("attempt_number"), rs.getString("order_code"),
                rs.getString("bank_provider"), rs.getString("status"),
                rs.getString("recipient_name"), rs.getString("recipient_account_name"),
                rs.getString("recipient_bank_name"), rs.getString("recipient_account_last4"),
                rs.getString("recipient_account_hash"), rs.getBigDecimal("amount"),
                rs.getString("currency"), rs.getString("payload_hash"),
                rs.getString("signature"), creator);
    }

    private void lockPolicy() {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
    }

    private Run scopedRun(long id, String permission) {
        Run run = run(id);
        if (!scope.canAccessUser(run.userId(), permission)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xử lý điều chỉnh cho nhân viên này");
        }
        return run;
    }

    private PayrollAdjustmentSettlementResponse response(Run run, Obligation obligation, Order order) {
        if (obligation == null) {
            return new PayrollAdjustmentSettlementResponse(run.id(), null, null, null,
                    run.currency(), null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null);
        }
        String transaction = null, evidence = null, failure = null;
        if (order != null) {
            List<String[]> details = jdbc.query("""
                    SELECT bank_transaction_id,evidence_reference,failure_reason
                    FROM payroll_adjustment_bank_orders WHERE id = ?
                    """, (rs, ignored) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3)}, order.id());
            if (!details.isEmpty()) {
                transaction = details.get(0)[0];
                evidence = details.get(0)[1];
                failure = details.get(0)[2];
            }
        }
        String recoveryReference = null, recoveryStatus = null;
        if ("RECOVER".equals(obligation.direction())) {
            List<String[]> reports = jdbc.query("""
                    SELECT reference_code,status FROM payroll_adjustment_recovery_evidence
                    WHERE obligation_id=? ORDER BY id DESC LIMIT 1
                    """, (rs, ignored) -> new String[]{rs.getString(1), rs.getString(2)}, obligation.id());
            if (!reports.isEmpty()) {
                recoveryReference = reports.get(0)[0];
                recoveryStatus = reports.get(0)[1];
            }
        }
        return new PayrollAdjustmentSettlementResponse(run.id(), obligation.id(), obligation.direction(),
                obligation.amount(), obligation.currency(), obligation.state(),
                order == null ? null : order.id(), order == null ? null : order.attempt(),
                order == null ? null : order.code(), order == null ? null : order.status(),
                order == null ? null : order.payloadHash(), order == null ? null : order.signature(),
                order == null ? null : order.name(), order == null ? null : order.accountName(),
                order == null ? null : order.bankName(), order == null ? null : "••••" + order.last4(),
                transaction, evidence, failure, recoveryReference, recoveryStatus);
    }

    @Transactional(readOnly = true)
    public PayrollAdjustmentSettlementResponse get(long runId, String permission) {
        Run run = scopedRun(runId, permission);
        Obligation obligation = obligation(runId);
        return response(run, obligation, obligation == null ? null : latestOrder(obligation.id()));
    }

    @Transactional(readOnly = true)
    public List<PayrollAdjustmentRecoveryEvidenceResponse> recoveryEvidence(long runId, String permission) {
        scopedRun(runId, permission);
        Obligation obligation = obligation(runId);
        if (obligation == null || !"RECOVER".equals(obligation.direction())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ điều chỉnh không có công nợ thu hồi");
        }
        return jdbc.query("""
                SELECT id,evidence_kind,reference_code,document_sha256,recovered_amount,currency,
                       occurred_at,note,status,reported_by,reported_at,verified_by,verified_at,verification_note
                FROM payroll_adjustment_recovery_evidence WHERE obligation_id=? ORDER BY id
                """, (rs, ignored) -> new PayrollAdjustmentRecoveryEvidenceResponse(
                rs.getLong("id"), rs.getString("evidence_kind"), rs.getString("reference_code"),
                rs.getString("document_sha256"), rs.getBigDecimal("recovered_amount"), rs.getString("currency"),
                rs.getTimestamp("occurred_at") == null ? null : rs.getTimestamp("occurred_at").toLocalDateTime(),
                rs.getString("note"), rs.getString("status"), rs.getLong("reported_by"),
                rs.getTimestamp("reported_at").toLocalDateTime(),
                rs.getObject("verified_by", Long.class),
                rs.getTimestamp("verified_at") == null ? null : rs.getTimestamp("verified_at").toLocalDateTime(),
                rs.getString("verification_note")), obligation.id());
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse create(long runId, User actor) {
        lockPolicy();
        Run run = scopedRun(runId, "disbursement:create");
        if (!"APPROVED".equals(run.state()) || run.delta().signum() == 0) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chỉ lập nghĩa vụ cho điều chỉnh có chênh lệch đã duyệt");
        }
        if (actor.getId().equals(run.userId()) || actor.getId().equals(run.makerId())
                || actor.getId().equals(run.hrConfirmerId()) || actor.getId().equals(run.approverId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Kế toán lập nghĩa vụ phải khác người hưởng, người lập, HR và người duyệt");
        }
        Obligation obligation = obligation(runId);
        if (obligation != null) return response(run, obligation, latestOrder(obligation.id()));
        // The director's approval proves the snapshot at approval time. Recheck
        // under the same global/month/period/source locks before a debt is born.
        adjustmentRuns.assertApprovedCurrentForSettlement(runId);
        String direction = run.delta().signum() > 0 ? "PAY" : "RECOVER";
        BigDecimal amount = run.delta().abs();
        jdbc.update("""
                INSERT INTO payroll_adjustment_obligations
                  (run_id,direction,amount,currency,state,created_by) VALUES (?,?,?,?, 'PENDING',?)
                """, runId, direction, amount, run.currency(), actor.getId());
        obligation = obligation(runId);
        audit.record("CREATE_ADJUSTMENT_OBLIGATION", "PayrollAdjustmentObligation", obligation.id(), actor,
                "NONE", direction + " " + amount + " " + run.currency());
        if ("PAY".equals(direction)) createOrder(run, obligation, actor, 1);
        return response(run, obligation, latestOrder(obligation.id()));
    }

    private void createOrder(Run run, Obligation obligation, User actor, int attempt) {
        if (!"VND".equals(run.currency()) || obligation.amount().stripTrailingZeros().scale() > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lệnh chi VND phải có số tiền nguyên đồng");
        }
        User recipient = users.findById(run.userId()).orElseThrow(() ->
                new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy người nhận"));
        String account = recipient.getBankAccountNumber();
        if (recipient.getFullName() == null || recipient.getFullName().isBlank()
                || account == null || !account.matches("[0-9]{6,30}")
                || recipient.getBankAccountName() == null || recipient.getBankAccountName().isBlank()
                || recipient.getBankName() == null || recipient.getBankName().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu thông tin tài khoản ngân hàng của người nhận");
        }
        if (trustedProvider == null || trustedProvider.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chưa cấu hình ngân hàng đối soát");
        }
        String code = "ADJ-" + run.id() + "-" + attempt + "-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payroll_adjustment_bank_orders
                  (obligation_id,attempt_number,order_code,bank_provider,status,recipient_name,
                   recipient_account_name,recipient_bank_name,recipient_account_last4,
                   recipient_account_hash,amount,currency,created_by)
                VALUES (?,?,?,?, 'DRAFT',?,?,?,?,?,?,?,?)
                """, obligation.id(), attempt, code, trustedProvider,
                recipient.getFullName().trim(), recipient.getBankAccountName().trim(),
                recipient.getBankName().trim(), account.substring(account.length() - 4),
                signatures.sha256Hex(account), obligation.amount(), obligation.currency(), actor.getId());
        Order order = latestOrder(obligation.id());
        audit.record("CREATE_ADJUSTMENT_BANK_ORDER", "PayrollAdjustmentBankOrder", order.id(), actor,
                "NONE", "DRAFT attempt=" + attempt + "; obligation=" + obligation.id());
    }

    private String canonical(long tenantId, Run run, Obligation obligation, Order order) {
        if (!"PAY".equals(obligation.direction()) || obligation.amount().compareTo(order.amount()) != 0
                || !Objects.equals(obligation.currency(), order.currency())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lệnh chi không khớp nghĩa vụ điều chỉnh");
        }
        StringBuilder text = new StringBuilder();
        for (String part : List.of("ADJUSTMENT_PAY_V1", String.valueOf(tenantId),
                String.valueOf(run.id()), run.contentHash(), String.valueOf(obligation.id()),
                String.valueOf(order.id()), order.code(), order.provider(),
                String.valueOf(order.attempt()), String.valueOf(run.userId()), order.name(),
                order.accountName(), order.bankName(), order.last4(), order.accountHash(),
                order.amount().toPlainString(), order.currency())) {
            text.append(part.length()).append(':').append(part);
        }
        return text.toString();
    }

    private void verifyOrder(long tenantId, Run run, Obligation obligation, Order order) {
        String payload = canonical(tenantId, run, obligation, order);
        if (order.payloadHash() == null || order.signature() == null
                || !order.payloadHash().equals(signatures.sha256Hex(payload))
                || !signatures.verifySha256WithRsa(payload, order.signature(),
                signatures.parsePublicKeyFromPem(signatures.getTenantPublicKey(tenantId).getPublicKeyPem()))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lệnh chi điều chỉnh không khớp chữ ký đã duyệt");
        }
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse sign(long runId, long tenantId, User actor) {
        lockPolicy();
        Run run = scopedRun(runId, "disbursement:sign_approve");
        Obligation obligation = obligation(runId);
        if (obligation == null || !"PAY".equals(obligation.direction()) || !"APPROVED".equals(run.state())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Không có nghĩa vụ chi điều chỉnh được duyệt");
        }
        Order order = latestOrder(obligation.id());
        if (order == null || !"DRAFT".equals(order.status()) || actor.getId().equals(order.createdBy())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Lệnh phải ở nháp và người lập không được tự ký");
        }
        adjustmentRuns.assertApprovedCurrentForSettlement(runId);
        PrivateKey key = signatures.getTenantPrivateKey(tenantId);
        if (key == null) throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu khóa ký lệnh chi");
        String payload = canonical(tenantId, run, obligation, order);
        String signature = signatures.signSha256WithRsa(payload, key);
        String hash = signatures.sha256Hex(payload);
        jdbc.update("""
                UPDATE payroll_adjustment_bank_orders SET status='SIGNED',payload_hash=?,signature=?,
                signed_by=?,signed_at=CURRENT_TIMESTAMP(6) WHERE id=? AND status='DRAFT'
                """, hash, signature, actor.getId(), order.id());
        order = order(order.id());
        verifyOrder(tenantId, run, obligation, order);
        audit.record("SIGN_ADJUSTMENT_BANK_ORDER", "PayrollAdjustmentBankOrder", order.id(), actor,
                "DRAFT", "SIGNED hash=" + hash);
        return response(run, obligation, order);
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse export(long runId, long tenantId, User actor) {
        lockPolicy();
        Run run = scopedRun(runId, "payroll:export_unc");
        Obligation obligation = obligation(runId);
        Order order = obligation == null ? null : latestOrder(obligation.id());
        if (order == null || !"SIGNED".equals(order.status()) || !"APPROVED".equals(run.state())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Lệnh điều chỉnh chưa được ký hoặc kỳ chưa duyệt");
        }
        adjustmentRuns.assertApprovedCurrentForSettlement(runId);
        verifyOrder(tenantId, run, obligation, order);
        jdbc.update("""
                UPDATE payroll_adjustment_bank_orders SET status='EXPORTED',exported_by=?,
                exported_at=CURRENT_TIMESTAMP(6) WHERE id=? AND status='SIGNED'
                """, actor.getId(), order.id());
        audit.record("EXPORT_ADJUSTMENT_UNC", "PayrollAdjustmentBankOrder", order.id(), actor,
                "SIGNED", "EXPORTED; pending bank reconciliation");
        return response(run, obligation, order(order.id()));
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse applyBankResult(long runId, long tenantId,
            SignedBankDisbursementResultRequest request, User actor) {
        if (request == null || request.payload() == null || request.payload().isBlank()
                || request.payload().length() > 10000 || request.signature() == null
                || request.signature().isBlank() || request.signature().length() > 2000
                || bankKeyPath == null || bankKeyPath.isBlank() || trustedProvider == null
                || trustedProvider.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu phản hồi ký số hoặc cấu hình ngân hàng");
        }
        PublicKey bankKey;
        try {
            bankKey = signatures.parsePublicKeyFromPem(Files.readString(Path.of(bankKeyPath)));
        } catch (IOException | IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không đọc được khóa ngân hàng");
        }
        if (!signatures.verifySha256WithRsa(request.payload(), request.signature(), bankKey)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chữ ký phản hồi ngân hàng không hợp lệ");
        }
        BankDisbursementResultPayload event;
        try {
            event = json.readValue(request.payload(), BankDisbursementResultPayload.class);
        } catch (JsonProcessingException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Nội dung phản hồi ngân hàng không hợp lệ");
        }
        if (event.eventId() == null || event.eventId().isBlank() || event.eventId().length() > 100
                || !trustedProvider.equals(event.bankProvider()) || event.itemId() == null
                || event.amount() == null || event.amount().signum() <= 0
                || event.occurredAt() == null || event.bankTransactionId() == null
                || event.bankTransactionId().isBlank() || event.bankTransactionId().length() > 100
                || event.evidenceReference() == null || event.evidenceReference().isBlank()
                || event.evidenceReference().length() > 500
                || !("SUCCESS".equals(event.status()) || "FAILED".equals(event.status()))
                || ("FAILED".equals(event.status()) && (event.failureReason() == null
                || event.failureReason().isBlank() || event.failureReason().length() > 500))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phản hồi thiếu chứng cứ đối soát bắt buộc");
        }
        lockPolicy();
        Run run = scopedRun(runId, "payroll:reconcile_paid");
        Obligation obligation = obligation(runId);
        Order order = obligation == null ? null : latestOrder(obligation.id());
        if (order == null || !"EXPORTED".equals(order.status()) || !"APPROVED".equals(run.state())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Lệnh điều chỉnh không chờ kết quả ngân hàng");
        }
        verifyOrder(tenantId, run, obligation, order);
        if (!Objects.equals(event.orderCode(), order.code())
                || !Objects.equals(event.orderPayloadHash(), order.payloadHash())
                || !Objects.equals(event.bankProvider(), order.provider())
                || !Objects.equals(event.itemId(), order.id())
                || event.amount().compareTo(order.amount()) != 0
                || !Objects.equals(event.currency(), order.currency())
                || !Objects.equals(event.recipientAccountHash(), order.accountHash())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phản hồi không khớp lệnh, số tiền hoặc người nhận");
        }
        List<Instant> exports = jdbc.query("""
                SELECT exported_at FROM payroll_adjustment_bank_orders WHERE id=?
                """, (rs, ignored) -> rs.getTimestamp(1).toInstant(), order.id());
        if (exports.isEmpty() || event.occurredAt().toInstant().isBefore(exports.get(0))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Kết quả ngân hàng xảy ra trước lúc xuất lệnh");
        }
        Integer seen = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_adjustment_bank_evidence
                WHERE bank_provider=? AND event_id=?
                """, Integer.class, event.bankProvider(), event.eventId());
        if (seen != null && seen > 0) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Sự kiện ngân hàng đã được đối soát");
        }
        jdbc.update("""
                INSERT INTO payroll_adjustment_bank_evidence
                  (order_id,event_id,bank_provider,bank_transaction_id,event_status,occurred_at,
                   payload_sha256,signed_payload,signature,signing_key_sha256,received_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """, order.id(), event.eventId(), event.bankProvider(), event.bankTransactionId(),
                event.status(), java.sql.Timestamp.from(event.occurredAt().toInstant()),
                signatures.sha256Hex(request.payload()), request.payload(), request.signature(),
                signatures.sha256Hex(Base64.getEncoder().encodeToString(bankKey.getEncoded())), actor.getId());
        jdbc.update("""
                UPDATE payroll_adjustment_bank_orders SET status=?,bank_transaction_id=?,
                evidence_reference=?,failure_reason=?,reconciled_by=?,reconciled_at=CURRENT_TIMESTAMP(6)
                WHERE id=? AND status='EXPORTED'
                """, event.status(), event.bankTransactionId(), event.evidenceReference(),
                "FAILED".equals(event.status()) ? event.failureReason() : null, actor.getId(), order.id());
        if ("SUCCESS".equals(event.status())) {
            jdbc.update("""
                    UPDATE payroll_adjustment_obligations SET state='SETTLED',settled_at=CURRENT_TIMESTAMP(6)
                    WHERE id=? AND state='PENDING'
                    """, obligation.id());
            int changed = jdbc.update("""
                    UPDATE payroll_adjustment_runs SET state='SETTLED' WHERE id=? AND state='APPROVED'
                    """, run.id());
            if (changed != 1) throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ điều chỉnh đã thay đổi trạng thái");
            jdbc.update("UPDATE payroll_adjustment_cases SET status='SETTLED' WHERE id=? AND status='IN_PROGRESS'",
                    run.caseId());
        }
        audit.record("RECONCILE_ADJUSTMENT_BANK_RESULT", "PayrollAdjustmentBankOrder", order.id(), actor,
                "EXPORTED", event.status() + "; event=" + event.eventId());
        return response(run(runId), obligation(runId), order(order.id()));
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse retry(long runId, String reason, User actor) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần lý do lập lại lệnh chi");
        }
        lockPolicy();
        Run run = scopedRun(runId, "disbursement:create");
        Obligation obligation = obligation(runId);
        Order previous = obligation == null ? null : latestOrder(obligation.id());
        if (previous == null || !"PAY".equals(obligation.direction())
                || !"FAILED".equals(previous.status()) || !"APPROVED".equals(run.state())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chỉ lập lại lệnh đã có kết quả thất bại từ ngân hàng");
        }
        Integer proof = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_adjustment_bank_evidence
                WHERE order_id=? AND event_status='FAILED'
                """, Integer.class, previous.id());
        if (proof == null || proof != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu chứng cứ ngân hàng từ chối lệnh trước");
        }
        adjustmentRuns.assertApprovedCurrentForSettlement(runId);
        createOrder(run, obligation, actor, previous.attempt() + 1);
        Order next = latestOrder(obligation.id());
        audit.record("RETRY_ADJUSTMENT_BANK_ORDER", "PayrollAdjustmentBankOrder", next.id(), actor,
                "FAILED order=" + previous.id(), "DRAFT; reason=" + reason.trim());
        return response(run, obligation, next);
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse reportRecoveryEvidence(long runId,
            PayrollAdjustmentRecoveryEvidenceRequest request, User actor) {
        if (request == null || request.kind() == null || request.referenceCode() == null
                || request.referenceCode().isBlank() || request.referenceCode().trim().length() > 150
                || request.documentSha256() == null
                || !request.documentSha256().matches("[0-9a-fA-F]{64}")
                || request.recoveredAmount() == null || request.recoveredAmount().signum() <= 0
                || request.currency() == null || request.currency().isBlank()
                || request.occurredAt() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chứng từ thu hồi thiếu mã, số tiền, thời điểm hoặc dấu vân tay tài liệu");
        }
        lockPolicy();
        Run run = scopedRun(runId, "payroll:reconcile_paid");
        Obligation obligation = obligation(runId);
        if (obligation == null || !"RECOVER".equals(obligation.direction())
                || !"PENDING".equals(obligation.state()) || !"APPROVED".equals(run.state())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Không có công nợ điều chỉnh đang chờ đối soát");
        }
        if (actor.getId().equals(run.userId()) || actor.getId().equals(run.makerId())
                || actor.getId().equals(run.hrConfirmerId()) || actor.getId().equals(run.approverId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Kế toán ghi chứng từ phải khác người hưởng, người lập, HR và người duyệt");
        }
        Instant occurredAt = request.occurredAt().toInstant();
        if (request.recoveredAmount().compareTo(obligation.amount()) != 0
                || !request.currency().trim().equalsIgnoreCase(obligation.currency())
                || occurredAt.isBefore(obligation.createdAt()) || occurredAt.isAfter(Instant.now())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chứng từ không khớp số tiền, tiền tệ hoặc thời gian của công nợ");
        }
        Integer pendingEvidence = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_adjustment_recovery_evidence
                WHERE obligation_id=? AND status='UNVERIFIED'
                """, Integer.class, obligation.id());
        if (pendingEvidence != null && pendingEvidence > 0) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Công nợ đang có chứng từ chờ xác minh; cần quyết định chứng từ đó trước");
        }
        jdbc.update("""
                INSERT INTO payroll_adjustment_recovery_evidence
                  (obligation_id,evidence_kind,reference_code,document_sha256,recovered_amount,
                   currency,occurred_at,note,status,reported_by)
                VALUES (?,?,?,?,?,?,?,?,'UNVERIFIED',?)
                """, obligation.id(), request.kind().name(), request.referenceCode().trim(),
                request.documentSha256().toLowerCase(java.util.Locale.ROOT),
                request.recoveredAmount(), obligation.currency(), java.sql.Timestamp.from(occurredAt),
                request.note() == null ? null : request.note().trim(), actor.getId());
        audit.record("REPORT_ADJUSTMENT_RECOVERY_EVIDENCE", "PayrollAdjustmentObligation",
                obligation.id(), actor, "PENDING", "UNVERIFIED document=" + request.referenceCode().trim());
        return response(run, obligation, null);
    }

    private RecoveryEvidence recoveryEvidenceForUpdate(long evidenceId) {
        List<RecoveryEvidence> rows = jdbc.query("""
                SELECT id,obligation_id,recovered_amount,currency,occurred_at,status,reported_by
                FROM payroll_adjustment_recovery_evidence WHERE id=? FOR UPDATE
                """, (rs, ignored) -> new RecoveryEvidence(rs.getLong("id"), rs.getLong("obligation_id"),
                rs.getBigDecimal("recovered_amount"), rs.getString("currency"),
                rs.getTimestamp("occurred_at") == null ? null : rs.getTimestamp("occurred_at").toInstant(),
                rs.getString("status"), rs.getLong("reported_by")), evidenceId);
        if (rows.isEmpty()) {
            throw new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy chứng từ thu hồi");
        }
        return rows.get(0);
    }

    private void validateRecoveryDecision(String note) {
        if (note == null || note.isBlank() || note.trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần ghi kết quả đối soát tối đa 500 ký tự");
        }
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse verifyRecoveryEvidence(long runId, long evidenceId,
            String note, User actor) {
        validateRecoveryDecision(note);
        lockPolicy();
        Run run = scopedRun(runId, "payroll:reconcile_paid");
        Obligation obligation = obligation(runId);
        RecoveryEvidence evidence = recoveryEvidenceForUpdate(evidenceId);
        if (obligation == null || !"RECOVER".equals(obligation.direction())
                || !"PENDING".equals(obligation.state()) || !"APPROVED".equals(run.state())
                || !Objects.equals(evidence.obligationId(), obligation.id())
                || !"UNVERIFIED".equals(evidence.status())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chứng từ không thuộc công nợ đang chờ xác minh");
        }
        if (actor.getId().equals(evidence.reportedBy())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người ghi nhận chứng từ không được tự xác minh");
        }
        if (actor.getId().equals(run.userId()) || actor.getId().equals(run.makerId())
                || actor.getId().equals(run.hrConfirmerId()) || actor.getId().equals(run.approverId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Kế toán xác minh phải khác người hưởng, người lập, HR và người duyệt");
        }
        if (evidence.amount() == null || evidence.amount().compareTo(obligation.amount()) != 0
                || !Objects.equals(evidence.currency(), obligation.currency())
                || evidence.occurredAt() == null || evidence.occurredAt().isBefore(obligation.createdAt())
                || evidence.occurredAt().isAfter(Instant.now())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chứng từ không khớp nghĩa vụ thu hồi đã duyệt");
        }
        adjustmentRuns.assertApprovedCurrentForSettlement(runId);
        int evidenceChanged = jdbc.update("""
                UPDATE payroll_adjustment_recovery_evidence
                SET status='VERIFIED',verified_by=?,verified_at=CURRENT_TIMESTAMP(6),verification_note=?
                WHERE id=? AND status='UNVERIFIED'
                """, actor.getId(), note.trim(), evidenceId);
        int obligationChanged = jdbc.update("""
                UPDATE payroll_adjustment_obligations SET state='SETTLED',settled_at=CURRENT_TIMESTAMP(6)
                WHERE id=? AND state='PENDING'
                """, obligation.id());
        int runChanged = jdbc.update("""
                UPDATE payroll_adjustment_runs SET state='SETTLED' WHERE id=? AND state='APPROVED'
                """, run.id());
        if (evidenceChanged != 1 || obligationChanged != 1 || runChanged != 1) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Công nợ điều chỉnh đã thay đổi trạng thái");
        }
        jdbc.update("UPDATE payroll_adjustment_cases SET status='SETTLED' WHERE id=? AND status='IN_PROGRESS'",
                run.caseId());
        audit.record("VERIFY_ADJUSTMENT_RECOVERY_EVIDENCE", "PayrollAdjustmentRecoveryEvidence",
                evidenceId, actor, "UNVERIFIED", "VERIFIED; obligation=" + obligation.id());
        return response(run(runId), obligation(runId), null);
    }

    @Transactional
    public PayrollAdjustmentSettlementResponse rejectRecoveryEvidence(long runId, long evidenceId,
            String note, User actor) {
        validateRecoveryDecision(note);
        lockPolicy();
        Run run = scopedRun(runId, "payroll:reconcile_paid");
        Obligation obligation = obligation(runId);
        RecoveryEvidence evidence = recoveryEvidenceForUpdate(evidenceId);
        if (obligation == null || !"RECOVER".equals(obligation.direction())
                || !"PENDING".equals(obligation.state()) || !"APPROVED".equals(run.state())
                || !Objects.equals(evidence.obligationId(), obligation.id())
                || !"UNVERIFIED".equals(evidence.status())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chứng từ không thuộc công nợ đang chờ xác minh");
        }
        if (actor.getId().equals(evidence.reportedBy())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người ghi nhận chứng từ không được tự từ chối");
        }
        if (actor.getId().equals(run.userId()) || actor.getId().equals(run.makerId())
                || actor.getId().equals(run.hrConfirmerId()) || actor.getId().equals(run.approverId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Kế toán quyết định phải khác người hưởng, người lập, HR và người duyệt");
        }
        int changed = jdbc.update("""
                UPDATE payroll_adjustment_recovery_evidence
                SET status='REJECTED',verified_by=?,verified_at=CURRENT_TIMESTAMP(6),verification_note=?
                WHERE id=? AND status='UNVERIFIED'
                """, actor.getId(), note.trim(), evidenceId);
        if (changed != 1) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chứng từ đã thay đổi trạng thái");
        }
        audit.record("REJECT_ADJUSTMENT_RECOVERY_EVIDENCE", "PayrollAdjustmentRecoveryEvidence",
                evidenceId, actor, "UNVERIFIED", "REJECTED; obligation=" + obligation.id());
        return response(run, obligation, null);
    }
}
