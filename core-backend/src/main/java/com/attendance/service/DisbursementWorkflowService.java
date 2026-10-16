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
import java.security.KeyPair;
import java.security.PrivateKey;
import java.time.LocalDateTime;
import java.util.*;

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

    @Transactional
    public BankDisbursementOrder createDisbursementOrder(Long tenantId, Long payrollRevisionId, User creator) {
        PayrollRevision revision = payrollRevisionRepository.findByTenantIdAndId(tenantId, payrollRevisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        if (revision.getState() != com.attendance.enums.PayrollRevisionState.APPROVED) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Bản tính lương chưa được Ban Giám Đốc phê duyệt (APPROVED), không thể tạo lệnh chi!");
        }

        List<PayrollLine> lines = payrollLineRepository.findByTenantIdAndPayrollRevisionId(tenantId, payrollRevisionId);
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
                    .findByTenantIdAndPayrollLineIdAndPayrollRevisionId(tenantId, line.getId(), payrollRevisionId)
                    .orElseGet(() -> {
                        PaymentObligation newObl = PaymentObligation.builder()
                                .tenantId(tenantId)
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

        PayrollRun run = payrollRunRepository.findByTenantIdAndId(tenantId, revision.getRunId()).orElse(null);
        Long periodId = run != null ? run.getTimesheetPeriodId() : revision.getId();

        String orderCode = "DISB-" + tenantId + "-" + System.currentTimeMillis();

        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .tenantId(tenantId)
                .periodId(periodId)
                .payrollRevisionId(payrollRevisionId)
                .orderCode(orderCode)
                .totalAmount(totalAmount.longValue())
                .totalRecipients(obligations.size())
                .createdByUserId(creator != null ? creator.getId() : null)
                .status(com.attendance.enums.DisbursementOrderStatus.DRAFT)
                .build();
        order = disbursementOrderRepository.save(order);

        // Tạo DisbursementItem và chuyển obligation sang RESERVED
        for (PaymentObligation obl : obligations) {
            DisbursementItem item = DisbursementItem.builder()
                    .tenantId(tenantId)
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
        BankDisbursementOrder order = disbursementOrderRepository.findById(orderId)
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

        String signature;
        if (privateKey != null) {
            signature = digitalSignatureService.signSha256WithRsa(canonicalPayload, privateKey);
        } else {
            // Fallback an toàn: sinh cặp khóa tạm để ký
            KeyPair kp = digitalSignatureService.generateRsaKeyPair();
            signature = digitalSignatureService.signSha256WithRsa(canonicalPayload, kp.getPrivate());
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
        BankDisbursementOrder order = disbursementOrderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi lương"));

        if (!com.attendance.enums.DisbursementOrderStatus.SIGNED.matches(order.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể xuất UNC cho lệnh chi đã được ký số niêm phong (SIGNED)!");
        }

        order.setStatus(com.attendance.enums.DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION);
        order = disbursementOrderRepository.save(order);

        List<DisbursementItem> items = disbursementItemRepository.findByTenantIdAndOrderId(tenantId, orderId);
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
        BankDisbursementOrder order = disbursementOrderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi lương"));

        List<DisbursementItem> items = disbursementItemRepository.findByTenantIdAndOrderId(tenantId, orderId);

        if (success) {
            order.setStatus(com.attendance.enums.DisbursementOrderStatus.SUCCESS);
            order.setBankTransactionId(transactionId != null ? transactionId : "FT" + System.currentTimeMillis());

            for (DisbursementItem item : items) {
                item.setStatus(com.attendance.enums.DisbursementItemStatus.SUCCESS);
                disbursementItemRepository.save(item);

                paymentObligationRepository.findById(item.getObligationId()).ifPresent(obl -> {
                    obl.setStatus(com.attendance.enums.PaymentObligationStatus.PAID);
                    paymentObligationRepository.save(obl);
                });
            }

            if (order.getPayrollRevisionId() != null) {
                payrollRevisionRepository.findByTenantIdAndId(tenantId, order.getPayrollRevisionId()).ifPresent(rev -> {
                    rev.setState(com.attendance.enums.PayrollRevisionState.PAID);
                    payrollRevisionRepository.save(rev);
                });
            }
        } else {
            order.setStatus(com.attendance.enums.DisbursementOrderStatus.FAILED);
            order.setErrorDetails("Đối soát ghi nhận giao dịch thất bại");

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
}
