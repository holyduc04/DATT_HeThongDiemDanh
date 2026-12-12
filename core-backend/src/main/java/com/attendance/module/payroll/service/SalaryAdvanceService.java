package com.attendance.module.payroll.service;

import com.attendance.module.payroll.dto.SalaryAdvancePolicyResponse;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.DigitalSignatureService;

import com.attendance.module.payroll.dto.SalaryAdvanceRequestDTO;
import com.attendance.module.payroll.dto.SalaryAdvanceResponseDTO;
import com.attendance.module.payroll.dto.SalaryAdvanceBankResultPayload;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.ApprovalStatus;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PublicKey;
import java.util.Base64;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SalaryAdvanceService {

    private final SalaryAdvanceRepository salaryAdvanceRepository;
    private final UserRepository userRepository;
    private final DataScopeService dataScopeService;
    private final SalaryAdvancePolicyService salaryAdvancePolicyService;
    private final AuditLogService auditLogService;
    private final DigitalSignatureService digitalSignatureService;
    private final ObjectMapper objectMapper;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Value("${BANK_RECONCILIATION_PUBLIC_KEY_PATH:}")
    private String bankResultPublicKeyPath;

    @Value("${BANK_RECONCILIATION_PROVIDER:}")
    private String trustedBankProvider;

    @Transactional
    public SalaryAdvanceResponseDTO createAdvance(User currentUser, SalaryAdvanceRequestDTO request) {
        requireOpenPayrollPeriod(request.getMonth(), request.getYear());
        User targetUser;
        if (request.getUserId() != null && !request.getUserId().equals(currentUser.getId())) {
            if (!dataScopeService.canAccessUser(request.getUserId(), "salary-advance:create_for_employee")) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền tạo tạm ứng cho nhân viên này");
            }
            targetUser = userRepository.findById(request.getUserId())
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        } else {
            targetUser = currentUser;
        }

        salaryAdvancePolicyService.lockPolicy();
        var policy = salaryAdvancePolicyService.resolve(request.getMonth(), request.getYear());
        requireWithinLimit(targetUser.getId(), request.getMonth(), request.getYear(),
                request.getAmount(), null, policy, List.of(ApprovalStatus.PENDING, ApprovalStatus.APPROVED));

        SalaryAdvance advance = SalaryAdvance.builder()
                .user(targetUser)
                .month(request.getMonth())
                .year(request.getYear())
                .amount(request.getAmount())
                .submittedPolicyId(policy.id())
                .status(ApprovalStatus.PENDING)
                .reason(request.getReason())
                .build();

        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        auditLogService.record("SUBMIT_SALARY_ADVANCE", "SalaryAdvance", saved.getId(), currentUser,
                null, "userId=" + targetUser.getId() + "; period=" + request.getYear() + "-" + request.getMonth()
                        + "; amount=" + request.getAmount() + "; policyId=" + policy.id());
        log.info("Tạo yêu cầu tạm ứng lương thành công: ID={}, User={}, Amount={} cho kỳ {}/{}",
                saved.getId(), targetUser.getId(), saved.getAmount(), saved.getMonth(), saved.getYear());
        return SalaryAdvanceResponseDTO.fromEntity(saved, null);
    }

    @Transactional
    public SalaryAdvanceResponseDTO approveAdvance(Long advanceId, User approver) {
        salaryAdvancePolicyService.lockPolicy();
        SalaryAdvance advance = salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu tạm ứng!"));

        requirePendingAndOpenPayroll(advance);
        if (advance.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không được tự duyệt tạm ứng của mình");
        }
        var policy = salaryAdvancePolicyService.resolve(advance.getMonth(), advance.getYear());
        requireWithinLimit(advance.getUser().getId(), advance.getMonth(), advance.getYear(),
                advance.getAmount(), advance.getId(), policy,
                List.of(ApprovalStatus.PENDING, ApprovalStatus.APPROVED));
        advance.setStatus(ApprovalStatus.APPROVED);
        advance.setApprovedPolicyId(policy.id());
        advance.setApprovedBy(approver.getId());
        advance.setApprovedAt(new Timestamp(System.currentTimeMillis()));

        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        auditLogService.record("APPROVE_SALARY_ADVANCE", "SalaryAdvance", saved.getId(), approver,
                "status=PENDING", "status=APPROVED; policyId=" + policy.id());
        log.info("Phê duyệt tạm ứng ID={} bởi User={}", advanceId, approver.getId());
        return SalaryAdvanceResponseDTO.fromEntity(saved, approver.getFullName());
    }

    @Transactional
    public SalaryAdvanceResponseDTO rejectAdvance(Long advanceId, User approver, String reason) {
        salaryAdvancePolicyService.lockPolicy();
        SalaryAdvance advance = salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu tạm ứng!"));

        requirePendingAndOpenPayroll(advance);
        if (advance.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không được tự xử lý tạm ứng của mình");
        }
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lý do từ chối phải có nội dung và tối đa 500 ký tự");
        }
        advance.setStatus(ApprovalStatus.REJECTED);
        advance.setRejectionReason(reason.trim());
        advance.setApprovedBy(approver.getId());
        advance.setApprovedAt(new Timestamp(System.currentTimeMillis()));

        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        auditLogService.record("REJECT_SALARY_ADVANCE", "SalaryAdvance", saved.getId(), approver,
                "status=PENDING", "status=REJECTED; reason=" + reason.trim());
        log.info("Từ chối tạm ứng ID={} bởi User={}", advanceId, approver.getId());
        return SalaryAdvanceResponseDTO.fromEntity(saved, approver.getFullName());
    }

    @Transactional
    public SalaryAdvanceResponseDTO cancelAdvance(Long advanceId, User actor, String reason) {
        salaryAdvancePolicyService.lockPolicy();
        SalaryAdvance advance = salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu tạm ứng!"));
        Long ownerId = advance.getUser().getId();
        boolean isOwner = actor != null && ownerId.equals(actor.getId());
        if (!isOwner && !dataScopeService.canAccessUser(ownerId, "salary-advance:create_for_employee")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ chủ đơn hoặc người lập hồ sơ trong phạm vi mới được thu hồi yêu cầu tạm ứng");
        }
        requirePendingAndOpenPayroll(advance);
        if (!"PENDING".equals(advance.getDisbursementStatus())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không thể thu hồi yêu cầu tạm ứng đã chuyển sang bước chi");
        }
        String cleanReason = (reason == null || reason.isBlank()) ? null : reason.trim();
        if (cleanReason != null && cleanReason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lý do thu hồi tối đa 500 ký tự");
        }
        advance.setStatus(ApprovalStatus.CANCELLED);
        if (cleanReason != null) {
            advance.setRejectionReason("Người gửi thu hồi: " + cleanReason);
        }
        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        auditLogService.record("CANCEL_SALARY_ADVANCE", "SalaryAdvance", saved.getId(), actor,
                "status=PENDING", "status=CANCELLED" + (cleanReason != null ? "; reason=" + cleanReason : ""));
        log.info("Thu hồi yêu cầu tạm ứng ID={} bởi User={}", advanceId, actor != null ? actor.getId() : null);
        return SalaryAdvanceResponseDTO.fromEntity(saved, null);
    }

    @Transactional
    public SalaryAdvanceResponseDTO recordDisbursement(Long advanceId, User operator,
            String reference, String evidence) {
        salaryAdvancePolicyService.lockPolicy();
        SalaryAdvance advance = salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu tạm ứng"));
        requireOpenPayrollPeriod(advance.getMonth(), advance.getYear());
        if (advance.getStatus() != ApprovalStatus.APPROVED) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ ghi nhận chi cho tạm ứng đã duyệt");
        }
        if (!"PENDING".equals(advance.getDisbursementStatus())
                && !"FAILED".equals(advance.getDisbursementStatus())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khoản tạm ứng không thể lập yêu cầu chi mới");
        }
        if (reference == null || reference.isBlank() || reference.trim().length() > 120
                || evidence == null || evidence.isBlank() || evidence.trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần mã yêu cầu chi và chứng từ lập lệnh hợp lệ");
        }
        Integer duplicateReference = jdbc.queryForObject("""
                SELECT COUNT(*) FROM salary_advances
                WHERE disbursement_reference = ? AND id <> ?
                """, Integer.class, reference.trim(), advanceId);
        if (duplicateReference != null && duplicateReference > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã yêu cầu chi đã được sử dụng");
        }
        if ("FAILED".equals(advance.getDisbursementStatus())
                && reference.trim().equals(advance.getDisbursementReference())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Lần gửi lại phải dùng mã yêu cầu chi mới để phân biệt kết quả ngân hàng");
        }
        User recipient = userRepository.findById(advance.getUser().getId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        String accountNumber = recipient.getBankAccountNumber();
        if (accountNumber == null || !accountNumber.matches("[0-9]{6,30}")
                || recipient.getBankAccountName() == null || recipient.getBankAccountName().isBlank()
                || recipient.getBankName() == null || recipient.getBankName().isBlank()
                || recipient.getBankBin() == null || recipient.getBankBin().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Thiếu tài khoản nhận, tên chủ tài khoản hoặc ngân hàng của nhân viên");
        }
        advance.setDisbursementStatus("PROCESSING");
        advance.setDisbursementReference(reference.trim());
        advance.setDisbursementEvidence(evidence.trim());
        advance.setDisbursementRequestedAt(new Timestamp(System.currentTimeMillis()));
        advance.setRecipientAccountHash(digitalSignatureService.sha256Hex(accountNumber));
        advance.setRecipientAccountName(recipient.getBankAccountName().trim());
        advance.setRecipientBankName(recipient.getBankName().trim());
        advance.setRecipientBankBin(recipient.getBankBin().trim());
        advance.setDisbursementFailureReason(null);
        advance.setBankProvider(null);
        advance.setBankEventId(null);
        advance.setBankVerifiedAt(null);
        advance.setBankTransactionId(null);
        advance.setBankEvidenceReference(null);
        advance.setBankResultOccurredAt(null);
        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        auditLogService.record("SUBMIT_SALARY_ADVANCE_DISBURSEMENT", "SalaryAdvance", saved.getId(), operator,
                null, "disbursementStatus=PROCESSING; reference=" + reference.trim());
        return SalaryAdvanceResponseDTO.fromEntity(saved, null);
    }

    @Transactional
    public SalaryAdvanceResponseDTO applySignedBankResult(Long advanceId,
            SignedBankDisbursementResultRequest request, User operator) {
        if (request == null || request.payload() == null || request.payload().isBlank()
                || request.payload().length() > 10000 || request.signature() == null
                || request.signature().isBlank() || request.signature().length() > 2000
                || bankResultPublicKeyPath == null || bankResultPublicKeyPath.isBlank()
                || trustedBankProvider == null || trustedBankProvider.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Thiếu phản hồi ký số hoặc cấu hình khóa xác minh ngân hàng");
        }
        PublicKey bankKey;
        try {
            bankKey = digitalSignatureService.parsePublicKeyFromPem(
                    Files.readString(Path.of(bankResultPublicKeyPath)));
        } catch (IOException | IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Không đọc được khóa công khai ngân hàng đã cấu hình");
        }
        if (!digitalSignatureService.verifySha256WithRsa(request.payload(), request.signature(), bankKey)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chữ ký phản hồi ngân hàng không hợp lệ");
        }
        SalaryAdvanceBankResultPayload result;
        try {
            result = objectMapper.readValue(request.payload(), SalaryAdvanceBankResultPayload.class);
        } catch (JsonProcessingException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Nội dung phản hồi ngân hàng không hợp lệ");
        }
        if (result.eventId() == null || result.eventId().isBlank() || result.eventId().length() > 100
                || !trustedBankProvider.equals(result.bankProvider())
                || result.advanceId() == null || result.userId() == null
                || result.amount() == null || result.amount() <= 0
                || !"VND".equals(result.currency())
                || result.reference() == null || result.reference().isBlank()
                || result.reference().length() > 120 || result.occurredAt() == null
                || result.recipientAccountHash() == null
                || !result.recipientAccountHash().matches("[0-9a-fA-F]{64}")
                || result.recipientAccountName() == null || result.recipientAccountName().isBlank()
                || result.recipientBankName() == null || result.recipientBankName().isBlank()
                || result.recipientBankBin() == null || result.recipientBankBin().isBlank()
                || !("SUCCESS".equals(result.status()) || "FAILED".equals(result.status())
                    || "PENDING".equals(result.status()))
                || "SUCCESS".equals(result.status()) && (result.bankTransactionId() == null
                    || result.bankTransactionId().isBlank() || result.bankTransactionId().length() > 120
                    || result.evidenceReference() == null || result.evidenceReference().isBlank()
                    || result.evidenceReference().length() > 500)
                || "FAILED".equals(result.status()) && (result.failureReason() == null
                    || result.failureReason().isBlank() || result.failureReason().length() > 500)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phản hồi ngân hàng thiếu dữ liệu đối soát bắt buộc");
        }
        salaryAdvancePolicyService.lockPolicy();
        SalaryAdvance advance = salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tạm ứng"));
        if (advance.getStatus() != ApprovalStatus.APPROVED
                || !("PROCESSING".equals(advance.getDisbursementStatus())
                    || "FAILED".equals(advance.getDisbursementStatus()))
                || !Objects.equals(result.advanceId(), advanceId)
                || !Objects.equals(result.userId(), advance.getUser().getId())
                || !Objects.equals(result.amount(), advance.getAmount())
                || !Objects.equals(result.reference(), advance.getDisbursementReference())
                || !Objects.equals(result.recipientAccountHash(), advance.getRecipientAccountHash())
                || !Objects.equals(result.recipientAccountName(), advance.getRecipientAccountName())
                || !Objects.equals(result.recipientBankName(), advance.getRecipientBankName())
                || !Objects.equals(result.recipientBankBin(), advance.getRecipientBankBin())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Phản hồi ngân hàng không khớp đơn, số tiền, mã yêu cầu chi hoặc tài khoản nhận");
        }
        Timestamp occurredAt = Timestamp.from(result.occurredAt().toInstant());
        if (advance.getDisbursementRequestedAt() == null
                || occurredAt.before(advance.getDisbursementRequestedAt())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kết quả ngân hàng có thời điểm trước khi lập yêu cầu chi");
        }
        if (advance.getBankResultOccurredAt() != null
                && !occurredAt.after(advance.getBankResultOccurredAt())) {
            boolean terminalAtPendingTime = occurredAt.equals(advance.getBankResultOccurredAt())
                    && "PROCESSING".equals(advance.getDisbursementStatus())
                    && ("SUCCESS".equals(result.status()) || "FAILED".equals(result.status()))
                    && advance.getBankEventId() != null
                    && Boolean.TRUE.equals(jdbc.queryForObject("""
                            SELECT COUNT(*) > 0 FROM salary_advance_bank_result_evidence
                            WHERE bank_provider = ? AND event_id = ? AND advance_id = ? AND status = 'PENDING'
                            """, Boolean.class, result.bankProvider(), advance.getBankEventId(), advanceId));
            if (!terminalAtPendingTime) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Phản hồi ngân hàng cũ hoặc cùng thời điểm kết quả đã xử lý");
            }
        }
        if ("FAILED".equals(advance.getDisbursementStatus()) && "PENDING".equals(result.status())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Trạng thái chờ không thể thay thế kết quả thất bại đã nhận");
        }
        // A signed bank result is an external fact and must still be recorded
        // after payroll is locked. Any monetary difference is handled by the
        // post-payroll adjustment workflow; the paid revision is immutable.
        Integer seen = jdbc.queryForObject("""
                SELECT COUNT(*) FROM salary_advance_bank_result_evidence
                WHERE bank_provider = ? AND event_id = ?
                """, Integer.class, result.bankProvider(), result.eventId());
        if (seen != null && seen > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phản hồi ngân hàng đã được xử lý");
        }
        String previousStatus = advance.getDisbursementStatus();
        if ("SUCCESS".equals(result.status())) {
            advance.setDisbursementStatus("DISBURSED");
            advance.setBankEvidenceReference(result.evidenceReference().trim());
            advance.setBankTransactionId(result.bankTransactionId().trim());
            advance.setDisbursedBy(operator.getId());
            advance.setDisbursedAt(new Timestamp(System.currentTimeMillis()));
            advance.setDisbursementFailureReason(null);
        } else if ("FAILED".equals(result.status())) {
            advance.setDisbursementStatus("FAILED");
            advance.setDisbursementFailureReason(result.failureReason().trim());
        } else {
            advance.setDisbursementStatus("PROCESSING");
        }
        advance.setBankProvider(result.bankProvider());
        advance.setBankEventId(result.eventId());
        advance.setBankVerifiedAt(new Timestamp(System.currentTimeMillis()));
        advance.setBankResultOccurredAt(occurredAt);
        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        jdbc.update("""
                INSERT INTO salary_advance_bank_result_evidence
                  (event_id, advance_id, bank_provider, status, payload_sha256, signed_payload,
                   signature, signing_key_sha256, received_by_user_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, result.eventId(), advanceId, result.bankProvider(), result.status(),
                digitalSignatureService.sha256Hex(request.payload()), request.payload(), request.signature(),
                digitalSignatureService.sha256Hex(Base64.getEncoder().encodeToString(bankKey.getEncoded())),
                operator.getId());
        auditLogService.record("RECONCILE_SALARY_ADVANCE_BANK_RESULT", "SalaryAdvance", advanceId, operator,
                "disbursementStatus=" + previousStatus,
                "disbursementStatus=" + saved.getDisbursementStatus() + "; bankEventId=" + result.eventId());
        return SalaryAdvanceResponseDTO.fromEntity(saved, null);
    }

    private void requireWithinLimit(Long userId, Integer month, Integer year, Long amount, Long excludeId,
            com.attendance.module.payroll.dto.SalaryAdvancePolicyResponse policy, List<ApprovalStatus> statuses) {
        if (amount == null || amount <= 0 || amount > policy.maxPerRequest()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Số tiền tạm ứng vượt hạn mức một đơn theo chính sách có hiệu lực");
        }
        Long reserved = salaryAdvanceRepository.sumForLimit(userId, month, year, statuses, excludeId);
        long alreadyReserved = reserved == null ? 0L : reserved;
        if (alreadyReserved >= policy.maxPerMonth() || amount > policy.maxPerMonth() - alreadyReserved) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Tổng tạm ứng đang chờ và đã duyệt vượt hạn mức tháng theo chính sách có hiệu lực");
        }
    }

    @Transactional(readOnly = true)
    public List<SalaryAdvanceResponseDTO> getAdvancesByMonthAndYear(Long tenantId, Integer month, Integer year,
            java.util.Collection<Long> visibleUserIds) {
        if (visibleUserIds.isEmpty()) return Collections.emptyList();
        List<SalaryAdvance> list = salaryAdvanceRepository.findByMonthAndYearAndUserIdIn(month, year, visibleUserIds);
        return mapToDTOList(list);
    }

    private void requirePendingAndOpenPayroll(SalaryAdvance advance) {
        if (advance.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ xử lý tạm ứng đang chờ duyệt");
        }
        requireOpenPayrollPeriod(advance.getMonth(), advance.getYear());
    }

    private void requireOpenPayrollPeriod(Integer month, Integer year) {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
        Integer finalized = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_revisions r
                JOIN payroll_runs run ON run.id = r.run_id
                JOIN timesheet_periods p ON p.id = run.timesheet_period_id
                WHERE p.`month` = ? AND p.`year` = ? AND r.state IN ('APPROVED', 'PAID')
                """, Integer.class, month, year);
        if (finalized != null && finalized > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ lương đã được duyệt; không thể đổi trạng thái tạm ứng của kỳ này");
        }
    }

    @Transactional(readOnly = true)
    public List<SalaryAdvanceResponseDTO> getMyAdvances(Long tenantId, Long userId) {
        List<SalaryAdvance> list = salaryAdvanceRepository.findByUserIdOrderByCreatedAtDesc(userId);
        return mapToDTOList(list);
    }

    @Transactional(readOnly = true)
    public Long getUserId(Long advanceId) {
        return salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tạm ứng"))
                .getUser().getId();
    }

    private List<SalaryAdvanceResponseDTO> mapToDTOList(List<SalaryAdvance> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        Set<Long> approverIds = list.stream()
                .map(SalaryAdvance::getApprovedBy)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, String> approverNameMap = new HashMap<>();
        if (!approverIds.isEmpty()) {
            userRepository.findAllById(approverIds).forEach(u -> approverNameMap.put(u.getId(), u.getFullName()));
        }

        return list.stream()
                .map(a -> SalaryAdvanceResponseDTO.fromEntity(a, a.getApprovedBy() != null ? approverNameMap.get(a.getApprovedBy()) : null))
                .collect(Collectors.toList());
    }
}
