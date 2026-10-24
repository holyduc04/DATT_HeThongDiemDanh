package com.attendance.service;

import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.*;
import com.attendance.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.PrivateKey;
import java.time.LocalDateTime;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.springframework.jdbc.core.JdbcTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class DisbursementWorkflowService {

    private final BankDisbursementOrderRepository disbursementOrderRepository;
    private final PaymentObligationRepository paymentObligationRepository;
    private final DisbursementItemRepository disbursementItemRepository;
    private final PayrollRevisionRepository payrollRevisionRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final PayrollRunRepository payrollRunRepository;
    private final DigitalSignatureService digitalSignatureService;
    private final AuditLogService auditLogService;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    @Transactional
    public BankDisbursementOrder createDisbursementOrder(Long tenantId, Long payrollRevisionId, User creator) {
        PayrollRevision revision = payrollRevisionRepository.findById(payrollRevisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        if (revision.getState() != com.attendance.enums.PayrollRevisionState.APPROVED) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Bản tính lương chưa được Ban Giám Đốc phê duyệt (APPROVED), không thể tạo lệnh chi!");
        }

        List<PayrollLine> lines = payrollLineRepository.findByPayrollRevisionId(payrollRevisionId);
        if (lines.isEmpty()) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Bản tính lương không có dòng dữ liệu nào!");
        }

        // Tạo hoặc lấy PaymentObligations cho từng dòng lương
        List<PaymentObligation> obligations = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (PayrollLine line : lines) {
            if (line.getNetSalary().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            PaymentObligation obligation = paymentObligationRepository
                    .findByPayrollLineIdAndPayrollRevisionId(line.getId(), payrollRevisionId)
                    .orElseGet(() -> {
                        PaymentObligation newObl = PaymentObligation.builder()
                                .payrollLineId(line.getId())
                                .payrollRevisionId(payrollRevisionId)
                                .userId(line.getUserId())
                                .amount(line.getNetSalary())
                                .currency(line.getCurrency() != null ? line.getCurrency() : "VND")
                                .status(com.attendance.enums.PaymentObligationStatus.PENDING)
                                .build();
                        return paymentObligationRepository.save(newObl);
                    });

            if (!com.attendance.enums.PaymentObligationStatus.PENDING.matches(obligation.getStatus())) {
                throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                        "Nghĩa vụ thanh toán #" + obligation.getId() + " đã được xử lý hoặc gán vào lệnh chi khác (Chống chi trùng)!");
            }

            obligations.add(obligation);
            totalAmount = totalAmount.add(obligation.getAmount());
        }

        if (obligations.isEmpty()) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Không có nghĩa vụ chi trả nào hợp lệ (thực lĩnh > 0)!");
        }
        if (totalAmount.stripTrailingZeros().scale() > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Tổng lệnh chi có phần lẻ VND; cần xử lý làm tròn trên bản lương trước khi lập lệnh chi");
        }

        String orderCode = "DISB-" + tenantId + "-" + System.currentTimeMillis();

        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .periodId(null)
                .payrollRevisionId(payrollRevisionId)
                .orderCode(orderCode)
                .totalAmount(totalAmount.longValueExact())
                .totalRecipients(obligations.size())
                .createdByUserId(creator != null ? creator.getId() : null)
                .status(com.attendance.enums.DisbursementOrderStatus.DRAFT)
                .build();
        order = disbursementOrderRepository.save(order);

        // Tạo DisbursementItem và chuyển obligation sang RESERVED
        for (PaymentObligation obl : obligations) {
            DisbursementItem item = DisbursementItem.builder()
                    .orderId(order.getId())
                    .obligationId(obl.getId())
                    .amount(obl.getAmount())
                    .currency(obl.getCurrency())
                    .status(com.attendance.enums.DisbursementItemStatus.RESERVED)
                    .build();
            disbursementItemRepository.save(item);

            obl.setStatus(com.attendance.enums.PaymentObligationStatus.RESERVED);
            paymentObligationRepository.save(obl);
        }

        auditLogService.record("CREATE_DISBURSEMENT_ORDER", "BankDisbursementOrder", order.getId(), creator,
                "NONE", "DRAFT with amount " + totalAmount);

        return order;
    }

    @Transactional
    public BankDisbursementOrder signDisbursementOrder(Long tenantId, Long orderId, User signer) {
        BankDisbursementOrder order = disbursementOrderRepository.findForUpdate(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi lương"));

        if (!com.attendance.enums.DisbursementOrderStatus.DRAFT.matches(order.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể ký số phê duyệt lệnh chi đang ở trạng thái DRAFT!");
        }

        // Ràng buộc Segregation of Duties: Người tạo lệnh chi không được tự ký số!
        if (signer != null && order.getCreatedByUserId() != null && signer.getId().equals(order.getCreatedByUserId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Quy tắc SoD: Người lập lệnh chi không được tự ký số phê duyệt lệnh chi!");
        }

        String canonicalPayload = String.format("tenant:%d|order:%s|amount:%d|recipients:%d",
                tenantId, order.getOrderCode(), order.getTotalAmount(), order.getTotalRecipients());

        String payloadHash = digitalSignatureService.sha256Hex(canonicalPayload);
        PrivateKey privateKey = digitalSignatureService.getTenantPrivateKey(tenantId);

        if (privateKey == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chưa có khóa ký số tổ chức hợp lệ; không thể ký lệnh chi");
        }
        String signature = digitalSignatureService.signSha256WithRsa(canonicalPayload, privateKey);
        String publicKeyPem = digitalSignatureService.getTenantPublicKey(tenantId).getPublicKeyPem();
        if (!digitalSignatureService.verifySha256WithRsa(canonicalPayload, signature,
                digitalSignatureService.parsePublicKeyFromPem(publicKeyPem))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Khóa ký số tổ chức không khớp khóa công khai; không thể ký lệnh chi");
        }

        order.setPayloadHash(payloadHash);
        order.setSignature(signature);
        order.setSignedByUserId(signer != null ? signer.getId() : null);
        order.setSignedByName(signer != null ? signer.getFullName() : "Executive Signer");
        order.setSignedAt(LocalDateTime.now());
        order.setStatus(com.attendance.enums.DisbursementOrderStatus.SIGNED);

        order = disbursementOrderRepository.save(order);

        auditLogService.record("SIGN_DISBURSEMENT_ORDER", "BankDisbursementOrder", order.getId(), signer,
                "DRAFT", "SIGNED with signature hash " + payloadHash);

        return order;
    }

    @Transactional
    public BankDisbursementOrder exportUnc(Long tenantId, Long orderId, User exporter) {
        BankDisbursementOrder order = disbursementOrderRepository.findForUpdate(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi lương"));

        if (!com.attendance.enums.DisbursementOrderStatus.SIGNED.matches(order.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể xuất UNC cho lệnh chi đã được ký số niêm phong (SIGNED)!");
        }

        order.setStatus(com.attendance.enums.DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION);
        order = disbursementOrderRepository.save(order);

        List<DisbursementItem> items = disbursementItemRepository.findByOrderId(orderId);
        for (DisbursementItem item : items) {
            item.setStatus(com.attendance.enums.DisbursementItemStatus.EXPORTED);
            disbursementItemRepository.save(item);
        }

        auditLogService.record("EXPORT_UNC", "BankDisbursementOrder", order.getId(), exporter,
                "SIGNED", "EXPORTED_PENDING_RECONCILIATION");

        return order;
    }

    @Transactional
    public BankDisbursementOrder reconcilePayment(Long tenantId, Long orderId, boolean success, String transactionId, User operator) {
        BankDisbursementOrder order = disbursementOrderRepository.findForUpdate(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi lương"));

        if (!com.attendance.enums.DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION.matches(order.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chỉ đối soát lệnh chi đã xuất và đang chờ ngân hàng");
        }
        if (transactionId == null || transactionId.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần mã tham chiếu kết quả từ ngân hàng để đối soát chi trả");
        }

        List<DisbursementItem> items = disbursementItemRepository.findByOrderId(orderId);

        if (success) {
            order.setStatus(com.attendance.enums.DisbursementOrderStatus.SUCCESS);
            order.setBankTransactionId(transactionId.trim());

            for (DisbursementItem item : items) {
                item.setStatus(com.attendance.enums.DisbursementItemStatus.SUCCESS);
                disbursementItemRepository.save(item);

                paymentObligationRepository.findById(item.getObligationId()).ifPresent(obl -> {
                    obl.setStatus(com.attendance.enums.PaymentObligationStatus.PAID);
                    paymentObligationRepository.save(obl);
                });
            }

            if (order.getPayrollRevisionId() != null) {
                payrollRevisionRepository.findById(order.getPayrollRevisionId()).ifPresent(rev -> {
                    rev.setState(com.attendance.enums.PayrollRevisionState.PAID);
                    payrollRevisionRepository.save(rev);
                });
            }
        } else {
            order.setStatus(com.attendance.enums.DisbursementOrderStatus.FAILED);
            order.setErrorDetails("Đối soát ghi nhận giao dịch thất bại");
            order.setBankTransactionId(transactionId.trim());

            for (DisbursementItem item : items) {
                item.setStatus(com.attendance.enums.DisbursementItemStatus.FAILED);
                disbursementItemRepository.save(item);
            }
        }

        order = disbursementOrderRepository.save(order);

        auditLogService.record("RECONCILE_PAYMENT", "BankDisbursementOrder", order.getId(), operator,
                "EXPORTED", order.getStatus().value());

        return order;
    }

    @Transactional
    public BankDisbursementOrder retryFailedOrder(Long orderId, String reason, User creator) {
        if (reason == null || reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần lý do lập lại lệnh chi");
        }
        BankDisbursementOrder order = disbursementOrderRepository.findForUpdate(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi"));
        if (order.getStatus() != com.attendance.enums.DisbursementOrderStatus.FAILED
                || order.getBankTransactionId() == null || order.getBankTransactionId().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chỉ được lập lại lệnh chi có kết quả thất bại và mã tham chiếu ngân hàng");
        }
        PayrollRevision revision = payrollRevisionRepository.findById(order.getPayrollRevisionId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản lương"));
        if (revision.getState() != com.attendance.enums.PayrollRevisionState.APPROVED) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chỉ lập lại lệnh chi cho bản lương đã duyệt và chưa chi trả");
        }
        List<DisbursementItem> items = disbursementItemRepository.findByOrderId(orderId);
        if (items.isEmpty() || items.size() != order.getTotalRecipients()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lệnh chi thiếu dòng nghĩa vụ thanh toán");
        }
        BigDecimal amount = BigDecimal.ZERO;
        List<Map<String, Object>> itemSnapshots = new ArrayList<>();
        for (DisbursementItem item : items) {
            PaymentObligation obligation = paymentObligationRepository.findById(item.getObligationId())
                    .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy nghĩa vụ thanh toán"));
            if (item.getStatus() != com.attendance.enums.DisbursementItemStatus.FAILED
                    || obligation.getStatus() != com.attendance.enums.PaymentObligationStatus.RESERVED
                    || item.getAmount().compareTo(obligation.getAmount()) != 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Dòng chi trả hoặc nghĩa vụ không còn ở trạng thái an toàn để lập lại");
            }
            amount = amount.add(item.getAmount());
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("itemId", item.getId());
            snapshot.put("obligationId", obligation.getId());
            snapshot.put("userId", obligation.getUserId());
            snapshot.put("itemStatus", item.getStatus().name());
            snapshot.put("obligationStatus", obligation.getStatus().name());
            snapshot.put("amount", item.getAmount());
            snapshot.put("currency", item.getCurrency());
            itemSnapshots.add(snapshot);
        }
        if (amount.compareTo(BigDecimal.valueOf(order.getTotalAmount())) != 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tổng lệnh chi không khớp nghĩa vụ gốc");
        }
        String previousCode = order.getOrderCode();
        String previousBankReference = order.getBankTransactionId();
        Integer attemptNumber = jdbc.queryForObject(
                "SELECT COALESCE(MAX(attempt_number), 0) + 1 FROM disbursement_attempt_history WHERE order_id = ?",
                Integer.class, orderId);
        try {
            jdbc.update("""
                    INSERT INTO disbursement_attempt_history
                      (order_id, attempt_number, payroll_revision_id, order_code, status,
                       total_amount, total_recipients, payload_hash, signature,
                       created_by_user_id, signed_by_user_id, signed_by_name, signed_at,
                       bank_transaction_id, error_details, items_snapshot,
                       retry_reason, captured_by_user_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, orderId, attemptNumber, order.getPayrollRevisionId(), previousCode,
                    order.getStatus().name(), order.getTotalAmount(), order.getTotalRecipients(),
                    order.getPayloadHash(), order.getSignature(), order.getCreatedByUserId(),
                    order.getSignedByUserId(), order.getSignedByName(), order.getSignedAt(),
                    previousBankReference, order.getErrorDetails(),
                    objectMapper.writeValueAsString(itemSnapshots), reason.trim(), creator.getId());
        } catch (JsonProcessingException e) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR,
                    "Không thể lưu chứng cứ lần chi trả thất bại");
        }
        for (DisbursementItem item : items) {
            item.setStatus(com.attendance.enums.DisbursementItemStatus.RESERVED);
            disbursementItemRepository.save(item);
        }
        order.setOrderCode("DISB-R-" + order.getId() + "-" + System.currentTimeMillis());
        order.setStatus(com.attendance.enums.DisbursementOrderStatus.DRAFT);
        order.setCreatedByUserId(creator.getId());
        order.setSignedByUserId(null);
        order.setSignedByName(null);
        order.setSignedAt(null);
        order.setPayloadHash(null);
        order.setSignature(null);
        order.setBankTransactionId(null);
        order.setErrorDetails(null);
        order = disbursementOrderRepository.save(order);
        auditLogService.record("RETRY_DISBURSEMENT_ORDER", "BankDisbursementOrder", orderId, creator,
                "FAILED " + previousCode + " / " + previousBankReference,
                "DRAFT " + order.getOrderCode() + "; reason=" + reason.trim());
        return order;
    }
}
