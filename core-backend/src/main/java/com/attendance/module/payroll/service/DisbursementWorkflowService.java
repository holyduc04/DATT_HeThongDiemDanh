package com.attendance.module.payroll.service;

import com.attendance.enums.DisbursementItemStatus;
import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.PaymentObligationStatus;
import com.attendance.enums.PayrollRevisionState;

import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.DisbursementItem;
import com.attendance.module.payroll.model.PaymentObligation;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.PayrollRun;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.DisbursementItemRepository;
import com.attendance.module.payroll.repository.PaymentObligationRepository;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.DigitalSignatureService;
import com.attendance.module.system.service.WorkflowNotificationService;

import com.attendance.exception.AppException;
import com.attendance.module.payroll.dto.BankDisbursementResultPayload;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.attendance.enums.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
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
    private final UserRepository userRepository;
    private final DisbursementItemRepository disbursementItemRepository;
    private final PayrollRevisionRepository payrollRevisionRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final PayrollRunRepository payrollRunRepository;
    private final DigitalSignatureService digitalSignatureService;
    private final AuditLogService auditLogService;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkflowNotificationService workflowNotificationService;

    @Value("${BANK_RECONCILIATION_PUBLIC_KEY_PATH:}")
    private String bankResultPublicKeyPath;

    @Value("${BANK_RECONCILIATION_PROVIDER:}")
    private String trustedBankProvider;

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
            User recipient = userRepository.findById(obl.getUserId())
                    .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy người nhận lương"));
            String accountNumber = recipient.getBankAccountNumber();
            if (recipient.getFullName() == null || recipient.getFullName().isBlank()
                    || accountNumber == null || !accountNumber.matches("[0-9]{6,30}")
                    || recipient.getBankAccountName() == null || recipient.getBankAccountName().isBlank()
                    || recipient.getBankName() == null || recipient.getBankName().isBlank()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Người nhận lương chưa có thông tin tài khoản ngân hàng hợp lệ");
            }
            DisbursementItem item = DisbursementItem.builder()
                    .orderId(order.getId())
                    .obligationId(obl.getId())
                    .recipientUserId(recipient.getId())
                    .recipientName(recipient.getFullName())
                    .recipientAccountName(recipient.getBankAccountName().trim())
                    .recipientBankName(recipient.getBankName().trim())
                    .recipientAccountLast4(accountNumber.substring(accountNumber.length() - 4))
                    .recipientAccountHash(digitalSignatureService.sha256Hex(accountNumber))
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

        notifyPermissionSafe(
                "disbursement:sign_approve",
                creator != null && creator.getId() != null ? Set.of(creator.getId()) : Set.of(),
                "DISBURSEMENT_CREATED",
                "DISBURSEMENT",
                "Lệnh chi " + order.getOrderCode() + " chờ ký duyệt",
                String.format("Đã tạo lệnh chi %s gồm %d người thụ hưởng (tổng %,d đ). Chờ Ban Giám đốc ký số phê duyệt.",
                        order.getOrderCode(), order.getTotalRecipients(), order.getTotalAmount()),
                "/manager/disbursements",
                order.getId(),
                "HIGH"
        );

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

        String canonicalPayload = canonicalPayload(tenantId, order);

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

        notifyPermissionSafe(
                "payroll:export_unc",
                Set.of(),
                "DISBURSEMENT_SIGNED",
                "DISBURSEMENT",
                "Lệnh chi " + order.getOrderCode() + " đã ký duyệt",
                String.format("Ban Giám đốc đã ký số phê duyệt lệnh chi %s. Sẵn sàng xuất UNC / gửi ngân hàng xử lý.",
                        order.getOrderCode()),
                "/manager/disbursements",
                order.getId(),
                "HIGH"
        );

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

        verifySignedOrder(tenantId, order);

        order.setStatus(com.attendance.enums.DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION);
        order = disbursementOrderRepository.save(order);

        List<DisbursementItem> items = disbursementItemRepository.findByOrderId(orderId);
        for (DisbursementItem item : items) {
            item.setStatus(com.attendance.enums.DisbursementItemStatus.EXPORTED);
            disbursementItemRepository.save(item);
        }

        auditLogService.record("EXPORT_UNC", "BankDisbursementOrder", order.getId(), exporter,
                "SIGNED", "EXPORTED_PENDING_RECONCILIATION");

        notifyPermissionSafe(
                "payroll:reconcile_paid",
                Set.of(),
                "DISBURSEMENT_EXPORTED",
                "DISBURSEMENT",
                "Lệnh chi " + order.getOrderCode() + " đã xuất UNC chờ đối soát",
                String.format("Lệnh chi %s đã xuất ủy nhiệm chi và đang chờ đối soát kết quả ngân hàng.",
                        order.getOrderCode()),
                "/manager/disbursements",
                order.getId(),
                "MEDIUM"
        );

        return order;
    }

    /** A staff member may submit a bank result, but cannot author the signed result. */
    @Transactional
    public BankDisbursementOrder applySignedBankResult(Long tenantId, Long orderId,
            SignedBankDisbursementResultRequest request, User operator) {
        if (request == null || request.payload() == null || request.payload().isBlank()
                || request.payload().length() > 10000 || request.signature() == null
                || request.signature().isBlank() || request.signature().length() > 2000
                || bankResultPublicKeyPath == null || bankResultPublicKeyPath.isBlank()
                || trustedBankProvider == null || trustedBankProvider.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Thiếu phản hồi ký số hoặc cấu hình khóa xác minh của ngân hàng");
        }
        PublicKey bankKey;
        try {
            bankKey = digitalSignatureService.parsePublicKeyFromPem(
                    Files.readString(Path.of(bankResultPublicKeyPath)));
        } catch (IOException | IllegalArgumentException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Không đọc được khóa công khai ngân hàng đã cấu hình");
        }
        if (!digitalSignatureService.verifySha256WithRsa(
                request.payload(), request.signature(), bankKey)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chữ ký phản hồi ngân hàng không hợp lệ");
        }
        BankDisbursementResultPayload result;
        try {
            result = objectMapper.readValue(request.payload(), BankDisbursementResultPayload.class);
        } catch (JsonProcessingException e) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Nội dung phản hồi ngân hàng không hợp lệ");
        }
        if (result.eventId() == null || result.eventId().isBlank() || result.eventId().length() > 100
                || result.bankProvider() == null || !result.bankProvider().equals(trustedBankProvider)
                || result.orderCode() == null || result.orderPayloadHash() == null
                || result.itemId() == null || result.amount() == null || result.amount().signum() <= 0
                || result.currency() == null || result.recipientAccountHash() == null
                || result.occurredAt() == null || result.status() == null
                || !(result.status().equals("SUCCESS") || result.status().equals("FAILED"))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phản hồi ngân hàng thiếu dữ liệu đối soát bắt buộc");
        }
        BankDisbursementOrder order = disbursementOrderRepository.findForUpdate(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi"));
        if (!Objects.equals(order.getOrderCode(), result.orderCode())
                || !Objects.equals(order.getPayloadHash(), result.orderPayloadHash())
                || !Objects.equals(order.getBankProvider(), result.bankProvider())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phản hồi không khớp lệnh đã ký");
        }
        DisbursementItem item = activeItems(orderId).stream()
                .filter(candidate -> candidate.getId().equals(result.itemId()))
                .findFirst().orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND,
                        "Không tìm thấy khoản chi thuộc lệnh"));
        if (item.getAmount().compareTo(result.amount()) != 0
                || !Objects.equals(item.getCurrency(), result.currency())
                || !Objects.equals(item.getRecipientAccountHash(), result.recipientAccountHash())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phản hồi không khớp số tiền hoặc tài khoản nhận");
        }
        Integer seen = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bank_disbursement_result_evidence WHERE bank_provider = ? AND event_id = ?",
                Integer.class, result.bankProvider(), result.eventId());
        if (seen != null && seen > 0) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Phản hồi ngân hàng đã được xử lý");
        }
        BankDisbursementOrder updated = reconcileVerifiedItem(tenantId, orderId, result.itemId(),
                result.status().equals("SUCCESS"), result.bankTransactionId(),
                result.evidenceReference(), result.failureReason(), operator);
        jdbc.update("""
                INSERT INTO bank_disbursement_result_evidence
                  (event_id, order_id, item_id, bank_provider, payload_sha256, signed_payload,
                   signature, signing_key_sha256, received_by_user_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, result.eventId(), orderId, result.itemId(), result.bankProvider(),
                digitalSignatureService.sha256Hex(request.payload()), request.payload(),
                request.signature(), digitalSignatureService.sha256Hex(
                        Base64.getEncoder().encodeToString(bankKey.getEncoded())), operator.getId());
        return updated;
    }

    private BankDisbursementOrder reconcileVerifiedItem(Long tenantId, Long orderId, Long itemId, boolean success,
            String transactionId, String evidenceReference, String failureReason, User operator) {
        BankDisbursementOrder order = disbursementOrderRepository.findForUpdate(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi lương"));
        if (order.getStatus() != com.attendance.enums.DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION
                && order.getStatus() != com.attendance.enums.DisbursementOrderStatus.PROCESSING) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ đối soát dòng của lệnh đã xuất và đang chờ kết quả ngân hàng");
        }
        verifySignedOrder(tenantId, order);

        if (transactionId == null || transactionId.isBlank() || transactionId.length() > 100
                || evidenceReference == null || evidenceReference.isBlank() || evidenceReference.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần mã giao dịch và tham chiếu chứng từ ngân hàng cho từng người nhận");
        }
        if (!success && (failureReason == null || failureReason.isBlank() || failureReason.length() > 500)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần lý do ngân hàng từ chối khoản chuyển");
        }

        List<DisbursementItem> items = activeItems(orderId);
        if (items.isEmpty() || items.size() != order.getTotalRecipients()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lệnh chi thiếu dòng người nhận");
        }
        DisbursementItem item = items.stream().filter(candidate -> candidate.getId().equals(itemId))
                .findFirst().orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND,
                        "Không tìm thấy dòng chi trả trong lệnh"));
        if (item.getStatus() != com.attendance.enums.DisbursementItemStatus.EXPORTED) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Dòng chi trả đã được đối soát hoặc chưa xuất");
        }

        PaymentObligation obligation = paymentObligationRepository.findById(item.getObligationId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy nghĩa vụ chi trả"));
        if (obligation.getStatus() != com.attendance.enums.PaymentObligationStatus.RESERVED
                || item.getAmount().compareTo(obligation.getAmount()) != 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Dòng chi trả không khớp nghĩa vụ được giữ chỗ");
        }

        item.setStatus(success ? com.attendance.enums.DisbursementItemStatus.SUCCESS
                : com.attendance.enums.DisbursementItemStatus.FAILED);
        item.setBankTransactionId(transactionId.trim());
        item.setEvidenceReference(evidenceReference.trim());
        item.setFailureReason(success ? null : failureReason.trim());
        item.setReconciledByUserId(operator.getId());
        item.setReconciledAt(LocalDateTime.now());
        disbursementItemRepository.save(item);
        if (success) {
            obligation.setStatus(com.attendance.enums.PaymentObligationStatus.PAID);
            paymentObligationRepository.save(obligation);
        }

        boolean allSuccess = items.stream().allMatch(current ->
                current.getStatus() == com.attendance.enums.DisbursementItemStatus.SUCCESS);
        boolean allFinal = items.stream().allMatch(current ->
                current.getStatus() == com.attendance.enums.DisbursementItemStatus.SUCCESS
                        || current.getStatus() == com.attendance.enums.DisbursementItemStatus.FAILED);
        if (allSuccess) {
            boolean allObligationsPaid = disbursementItemRepository.findByOrderId(orderId).stream()
                    .allMatch(entry -> paymentObligationRepository.findById(entry.getObligationId())
                            .map(obl -> obl.getStatus() == com.attendance.enums.PaymentObligationStatus.PAID)
                            .orElse(false));
            if (!allObligationsPaid) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Còn nghĩa vụ thanh toán chưa được ngân hàng xác nhận thành công");
            }
            order.setStatus(com.attendance.enums.DisbursementOrderStatus.SUCCESS);
            if (order.getBankTransactionId() == null || order.getBankTransactionId().isBlank()) {
                order.setBankTransactionId(transactionId.trim());
            }
            order.setErrorDetails(null);
            PayrollRevision revision = payrollRevisionRepository.findById(order.getPayrollRevisionId())
                    .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản lương"));
            revision.setState(com.attendance.enums.PayrollRevisionState.PAID);
            payrollRevisionRepository.save(revision);
        } else if (allFinal) {
            order.setStatus(com.attendance.enums.DisbursementOrderStatus.FAILED);
            order.setErrorDetails("Có khoản chuyển thất bại; cần xử lý riêng các khoản chưa trả");
        } else {
            order.setStatus(com.attendance.enums.DisbursementOrderStatus.PROCESSING);
        }
        order = disbursementOrderRepository.save(order);
        auditLogService.record("RECONCILE_DISBURSEMENT_ITEM", "DisbursementItem", item.getId(), operator,
                "EXPORTED", item.getStatus().value() + "; bankRef=" + item.getBankTransactionId()
                        + "; evidence=" + item.getEvidenceReference());

        if (workflowNotificationService != null) {
            try {
                if (allSuccess) {
                    List<Long> recipientIds = items.stream()
                            .map(DisbursementItem::getRecipientUserId)
                            .filter(Objects::nonNull)
                            .distinct()
                            .toList();
                    workflowNotificationService.notifyUsers(
                            recipientIds,
                            "PAYROLL_PAID",
                            "PAYROLL",
                            "Lương của bạn đã được chi trả",
                            String.format("Lệnh chi lương %s đã được ngân hàng xác nhận chuyển khoản thành công. Bạn có thể xem chi tiết tại mục Lương & Phiếu lương.",
                                    order.getOrderCode()),
                            "/employee/compensation",
                            "BankDisbursementOrder",
                            order.getId(),
                            "SUCCESS"
                    );
                } else if (allFinal) {
                    notifyPermissionSafe(
                            "payroll:reconcile_paid",
                            Set.of(),
                            "DISBURSEMENT_FAILED",
                            "DISBURSEMENT",
                            "Lệnh chi " + order.getOrderCode() + " có khoản chuyển thất bại",
                            String.format("Lệnh chi %s đối soát hoàn tất nhưng có khoản chuyển bị ngân hàng từ chối. Cần kiểm tra và xử lý lại.",
                                    order.getOrderCode()),
                            "/manager/disbursements",
                            order.getId(),
                            "WARNING"
                    );
                }
            } catch (Exception ignored) {
                // Non-fatal: notification failure must not roll back reconciliation
            }
        }
        return order;
    }

    private void notifyPermissionSafe(
            String permissionCode,
            Set<Long> excludedUserIds,
            String eventType,
            String module,
            String title,
            String message,
            String actionUrl,
            Long orderId,
            String severity
    ) {
        if (workflowNotificationService == null) {
            return;
        }
        try {
            workflowNotificationService.notifyByPermission(
                    permissionCode, excludedUserIds, eventType, module,
                    title, message, actionUrl, "BankDisbursementOrder", orderId, severity);
        } catch (Exception ignored) {
            // Non-fatal: notification failure must not roll back disbursement transaction
        }
    }

    private String canonicalPayload(Long tenantId, BankDisbursementOrder order) {
        List<DisbursementItem> items = activeItems(order.getId());
        if (items.isEmpty() || items.size() != order.getTotalRecipients()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lệnh chi thiếu dòng người nhận");
        }
        items.sort(Comparator.comparing(DisbursementItem::getId));
        BigDecimal sum = BigDecimal.ZERO;
        StringBuilder payload = new StringBuilder();
        appendCanonical(payload, String.valueOf(tenantId));
        appendCanonical(payload, order.getOrderCode());
        appendCanonical(payload, String.valueOf(order.getTotalAmount()));
        appendCanonical(payload, String.valueOf(order.getTotalRecipients()));
        for (DisbursementItem item : items) {
            if (item.getRecipientUserId() == null || item.getRecipientName() == null
                    || item.getRecipientAccountName() == null || item.getRecipientBankName() == null
                    || item.getRecipientAccountHash() == null || item.getRecipientAccountHash().length() != 64
                    || item.getRecipientAccountLast4() == null || item.getRecipientAccountLast4().length() != 4) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Lệnh chi cũ thiếu bản chụp người nhận; cần đối chiếu ngân hàng và xử lý có kiểm soát trước khi tiếp tục");
            }
            sum = sum.add(item.getAmount());
            appendCanonical(payload, String.valueOf(item.getId()));
            appendCanonical(payload, String.valueOf(item.getObligationId()));
            appendCanonical(payload, String.valueOf(item.getRecipientUserId()));
            appendCanonical(payload, item.getRecipientName());
            appendCanonical(payload, item.getRecipientAccountName());
            appendCanonical(payload, item.getRecipientBankName());
            appendCanonical(payload, item.getRecipientAccountLast4());
            appendCanonical(payload, item.getRecipientAccountHash());
            appendCanonical(payload, item.getAmount().toPlainString());
            appendCanonical(payload, item.getCurrency());
        }
        if (sum.compareTo(BigDecimal.valueOf(order.getTotalAmount())) != 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tổng dòng chi trả không khớp tổng lệnh");
        }
        return payload.toString();
    }

    private List<DisbursementItem> activeItems(Long orderId) {
        return disbursementItemRepository.findByOrderId(orderId).stream()
                .filter(item -> Boolean.TRUE.equals(item.getActiveAttempt()))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    }

    private void verifySignedOrder(Long tenantId, BankDisbursementOrder order) {
        String payload = canonicalPayload(tenantId, order);
        if (order.getPayloadHash() == null || order.getSignature() == null
                || !digitalSignatureService.sha256Hex(payload).equals(order.getPayloadHash())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Nội dung lệnh chi không khớp bản đã ký");
        }
        String publicKeyPem = digitalSignatureService.getTenantPublicKey(tenantId).getPublicKeyPem();
        if (!digitalSignatureService.verifySha256WithRsa(payload, order.getSignature(),
                digitalSignatureService.parsePublicKeyFromPem(publicKeyPem))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chữ ký lệnh chi không hợp lệ");
        }
    }

    private void appendCanonical(StringBuilder payload, String value) {
        payload.append(value.length()).append(':').append(value);
    }

    @Transactional
    public BankDisbursementOrder retryFailedOrder(Long tenantId, Long orderId, String reason, User creator) {
        if (reason == null || reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần lý do lập lại lệnh chi");
        }
        BankDisbursementOrder order = disbursementOrderRepository.findForUpdate(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi"));
        if (order.getStatus() != com.attendance.enums.DisbursementOrderStatus.FAILED) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chỉ được lập lại lệnh chi đã đối soát thất bại");
        }
        PayrollRevision revision = payrollRevisionRepository.findById(order.getPayrollRevisionId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản lương"));
        if (revision.getState() != com.attendance.enums.PayrollRevisionState.APPROVED) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chỉ lập lại lệnh chi cho bản lương đã duyệt và chưa chi trả");
        }
        List<DisbursementItem> items = disbursementItemRepository.findByOrderId(orderId);
        List<DisbursementItem> active = items.stream()
                .filter(item -> Boolean.TRUE.equals(item.getActiveAttempt())).toList();
        if (active.isEmpty() || active.size() != order.getTotalRecipients()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lệnh chi thiếu dòng nghĩa vụ thanh toán");
        }
        verifySignedOrder(tenantId, order);
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal failedAmount = BigDecimal.ZERO;
        int failedCount = 0;
        List<Map<String, Object>> itemSnapshots = new ArrayList<>();
        for (DisbursementItem item : items) {
            PaymentObligation obligation = paymentObligationRepository.findById(item.getObligationId())
                    .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy nghĩa vụ thanh toán"));
            boolean paid = item.getStatus() == com.attendance.enums.DisbursementItemStatus.SUCCESS
                    && obligation.getStatus() == com.attendance.enums.PaymentObligationStatus.PAID;
            boolean failed = Boolean.TRUE.equals(item.getActiveAttempt())
                    && item.getStatus() == com.attendance.enums.DisbursementItemStatus.FAILED
                    && obligation.getStatus() == com.attendance.enums.PaymentObligationStatus.RESERVED;
            if ((!paid && !failed) || item.getAmount().compareTo(obligation.getAmount()) != 0
                    || item.getBankTransactionId() == null || item.getBankTransactionId().isBlank()
                    || item.getEvidenceReference() == null || item.getEvidenceReference().isBlank()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Dòng chi trả hoặc nghĩa vụ không còn ở trạng thái an toàn để lập lại");
            }
            if (Boolean.TRUE.equals(item.getActiveAttempt())) amount = amount.add(item.getAmount());
            if (failed) {
                failedAmount = failedAmount.add(item.getAmount());
                failedCount++;
            }
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("itemId", item.getId());
            snapshot.put("obligationId", obligation.getId());
            snapshot.put("userId", obligation.getUserId());
            snapshot.put("recipientName", item.getRecipientName());
            snapshot.put("recipientAccountName", item.getRecipientAccountName());
            snapshot.put("recipientBankName", item.getRecipientBankName());
            snapshot.put("recipientAccountLast4", item.getRecipientAccountLast4());
            snapshot.put("recipientAccountHash", item.getRecipientAccountHash());
            snapshot.put("itemStatus", item.getStatus().name());
            snapshot.put("activeAttempt", item.getActiveAttempt());
            snapshot.put("obligationStatus", obligation.getStatus().name());
            snapshot.put("amount", item.getAmount());
            snapshot.put("currency", item.getCurrency());
            snapshot.put("bankTransactionId", item.getBankTransactionId());
            snapshot.put("evidenceReference", item.getEvidenceReference());
            snapshot.put("failureReason", item.getFailureReason());
            snapshot.put("reconciledByUserId", item.getReconciledByUserId());
            snapshot.put("reconciledAt", item.getReconciledAt());
            itemSnapshots.add(snapshot);
        }
        if (failedCount == 0 || amount.compareTo(BigDecimal.valueOf(order.getTotalAmount())) != 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tổng lệnh chi không khớp nghĩa vụ gốc");
        }
        String previousCode = order.getOrderCode();
        String previousBankReference = active.get(0).getBankTransactionId();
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
            if (item.getStatus() == com.attendance.enums.DisbursementItemStatus.SUCCESS) {
                item.setActiveAttempt(false);
                disbursementItemRepository.save(item);
                continue;
            }
            item.setStatus(com.attendance.enums.DisbursementItemStatus.RESERVED);
            item.setBankTransactionId(null);
            item.setEvidenceReference(null);
            item.setFailureReason(null);
            item.setReconciledByUserId(null);
            item.setReconciledAt(null);
            disbursementItemRepository.save(item);
        }
        order.setOrderCode("DISB-R-" + order.getId() + "-" + System.currentTimeMillis());
        order.setTotalAmount(failedAmount.longValueExact());
        order.setTotalRecipients(failedCount);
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
