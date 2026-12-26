package com.attendance.module.payroll.reconciliation;

import com.attendance.enums.DisbursementItemStatus;
import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.payroll.dto.BankDisbursementResultPayload;
import com.attendance.module.payroll.dto.BankReconciliationJobDTO;
import com.attendance.module.payroll.dto.SignedBankDisbursementBatchRequest;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.BankReconciliationJob;
import com.attendance.module.payroll.model.BankReconciliationJobItem;
import com.attendance.module.payroll.model.DisbursementItem;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.BankReconciliationJobItemRepository;
import com.attendance.module.payroll.repository.BankReconciliationJobRepository;
import com.attendance.module.payroll.repository.DisbursementItemRepository;
import com.attendance.module.payroll.service.DisbursementWorkflowService;
import com.attendance.module.system.service.WorkflowNotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class BankReconciliationJobService {

    public static final String JOB_WAITING_BANK = "WAITING_BANK";
    public static final String JOB_QUEUED = "QUEUED";
    public static final String JOB_PROCESSING = "PROCESSING";
    public static final String JOB_COMPLETED = "COMPLETED";
    public static final String JOB_COMPLETED_WITH_ERRORS = "COMPLETED_WITH_ERRORS";
    public static final String JOB_FAILED = "FAILED";

    public static final String ITEM_QUEUED = "QUEUED";
    public static final String ITEM_SUCCEEDED = "SUCCEEDED";
    public static final String ITEM_SKIPPED_DUPLICATE = "SKIPPED_DUPLICATE";
    public static final String ITEM_FAILED_VALIDATION = "FAILED_VALIDATION";
    public static final String ITEM_FAILED_DLQ = "FAILED_DLQ";

    private final BankReconciliationJobRepository jobRepository;
    private final BankReconciliationJobItemRepository jobItemRepository;
    private final BankDisbursementOrderRepository orderRepository;
    private final DisbursementItemRepository disbursementItemRepository;
    private final UserRepository userRepository;
    private final DisbursementWorkflowService disbursementWorkflowService;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    private RabbitTemplate rabbitTemplate;

    @Autowired(required = false)
    private WorkflowNotificationService workflowNotificationService;

    @Value("${attendance.bank-reconciliation.async-enabled:false}")
    private boolean asyncEnabled = false;

    @Value("${attendance.bank-reconciliation.expected-delay-seconds:60}")
    private long expectedDelaySeconds = 60L;

    @Value("${attendance.bank-reconciliation.queue.request:bank.reconciliation.q}")
    private String reconciliationQueueName = "bank.reconciliation.q";

    @Value("${attendance.bank-reconciliation.queue.transfer-request:bank.transfer.request.q}")
    private String transferRequestQueueName = "bank.transfer.request.q";

    @Transactional
    public BankReconciliationJobDTO dispatchOrderToBank(Long tenantId, Long orderId, User operator) {
        if (!asyncEnabled || rabbitTemplate == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Hàng đợi RabbitMQ kết nối ngân hàng chưa được bật");
        }
        Long effectiveTenantId = tenantId == null ? 1L : tenantId;
        BankDisbursementOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi"));
        boolean exportedDuringDispatch = false;
        if (order.getStatus() == DisbursementOrderStatus.SIGNED) {
            order = disbursementWorkflowService.exportUnc(effectiveTenantId, orderId, operator);
            exportedDuringDispatch = true;
        }
        if (order.getStatus() != DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION
                && order.getStatus() != DisbursementOrderStatus.PROCESSING) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ gửi ngân hàng lệnh chi đã ký hoặc đang chờ đối soát");
        }
        boolean hasActive = jobRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .anyMatch(j -> JOB_WAITING_BANK.equals(j.getStatus())
                        || JOB_QUEUED.equals(j.getStatus())
                        || JOB_PROCESSING.equals(j.getStatus()));
        if (hasActive) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Lệnh chi này đang có tiến trình gửi hoặc đối soát ngân hàng chưa hoàn tất");
        }

        List<DisbursementItem> exportedItems = disbursementItemRepository.findByOrderId(orderId).stream()
                .filter(item -> Boolean.TRUE.equals(item.getActiveAttempt())
                        && item.getStatus() == DisbursementItemStatus.EXPORTED)
                .toList();
        if (exportedItems.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Lệnh chi không có khoản nào đang chờ ngân hàng xử lý");
        }

        LocalDateTime now = LocalDateTime.now();
        BankReconciliationJob savedJob = jobRepository.save(BankReconciliationJob.builder()
                .orderId(orderId)
                .fileName("Chuyển khoản lô tự động (" + order.getBankProvider() + ")")
                .status(JOB_WAITING_BANK)
                .totalItems(exportedItems.size())
                .processedItems(0)
                .succeededItems(0)
                .skippedDuplicateItems(0)
                .failedItems(0)
                .submittedByUserId(operator != null ? operator.getId() : null)
                .startedAt(now)
                .expectedSettlementAt(now.plusSeconds(Math.max(0L, expectedDelaySeconds)))
                .build());

        List<Map<String, Object>> transferItems = exportedItems.stream().map(item -> Map.<String, Object>of(
                "itemId", item.getId(),
                "amount", item.getAmount(),
                "currency", item.getCurrency() != null ? item.getCurrency() : "VND",
                "recipientAccountHash", item.getRecipientAccountHash()
        )).toList();
        Map<String, Object> transferBatch = Map.of(
                "jobId", savedJob.getId(),
                "tenantId", effectiveTenantId,
                "orderId", order.getId(),
                "orderCode", order.getOrderCode(),
                "orderPayloadHash", order.getPayloadHash(),
                "bankProvider", order.getBankProvider(),
                "items", transferItems
        );

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publishToQueue(savedJob.getId(), transferRequestQueueName, transferBatch);
                }
            });
        } else {
            publishToQueue(savedJob.getId(), transferRequestQueueName, transferBatch);
        }

        if (!exportedDuringDispatch && workflowNotificationService != null) {
            try {
                workflowNotificationService.notifyByPermission(
                        "payroll:reconcile_paid",
                        java.util.Set.of(),
                        "DISBURSEMENT_DISPATCHED",
                        "DISBURSEMENT",
                        "Lệnh chi " + order.getOrderCode() + " đã gửi ngân hàng xử lý",
                        String.format("Lệnh chi %s gồm %d khoản đã được đẩy sang ngân hàng (%s) và đang chờ đối soát kết quả.",
                                order.getOrderCode(), exportedItems.size(), order.getBankProvider()),
                        "/manager/disbursements",
                        "BankDisbursementOrder",
                        order.getId(),
                        "MEDIUM"
                );
            } catch (Exception ignored) {
                // Non-fatal
            }
        }

        return BankReconciliationJobDTO.fromEntity(savedJob, List.of());
    }

    public void ingestBankResultBatch(
            Long jobId,
            Long tenantId,
            Long orderId,
            List<SignedBankDisbursementResultRequest> signedItems) {
        ingestBankResultBatch(jobId, tenantId, orderId, null, signedItems);
    }

    public void ingestBankResultBatch(
            Long jobId,
            Long tenantId,
            Long orderId,
            String bankBatchTransactionId,
            List<SignedBankDisbursementResultRequest> signedItems) {
        if (jobId == null || signedItems == null || signedItems.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Kết quả lô từ ngân hàng không hợp lệ");
        }
        TransactionTemplate txNew = new TransactionTemplate(transactionManager);
        txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        Boolean readyToProcess = txNew.execute(status -> {
            BankReconciliationJob job = jobRepository.findById(jobId).orElse(null);
            if (job == null) {
                return Boolean.FALSE;
            }
            if (JOB_COMPLETED.equals(job.getStatus()) || JOB_COMPLETED_WITH_ERRORS.equals(job.getStatus())) {
                return Boolean.FALSE;
            }
            if (JOB_WAITING_BANK.equals(job.getStatus())
                    && jobItemRepository.findByJobIdOrderByItemIndexAsc(jobId).isEmpty()) {
                job.setStatus(JOB_QUEUED);
                job.setTotalItems(signedItems.size());
                jobRepository.save(job);
                for (int index = 0; index < signedItems.size(); index++) {
                    SignedBankDisbursementResultRequest itemReq = signedItems.get(index);
                    MetadataHint hint = extractMetadataHint(itemReq.payload());
                    jobItemRepository.save(BankReconciliationJobItem.builder()
                            .jobId(jobId)
                            .itemIndex(index)
                            .orderId(orderId)
                            .disbursementItemId(hint.itemId())
                            .eventId(truncate(hint.eventId(), 120))
                            .signedPayload(itemReq.payload())
                            .signature(itemReq.signature())
                            .status(ITEM_QUEUED)
                            .build());
                }
            }
            return Boolean.TRUE;
        });
        if (Boolean.TRUE.equals(readyToProcess)) {
            processJob(jobId, tenantId);
            if (bankBatchTransactionId != null && !bankBatchTransactionId.isBlank()) {
                String normalizedBatchRef = truncate(bankBatchTransactionId.trim(), 100);
                txNew.executeWithoutResult(status -> {
                    BankReconciliationJob processedJob = jobRepository.findById(jobId).orElse(null);
                    if (processedJob != null && nonNull(processedJob.getSucceededItems()) > 0) {
                        orderRepository.findById(orderId).ifPresent(order -> {
                            order.setBankTransactionId(normalizedBatchRef);
                            orderRepository.save(order);
                        });
                    }
                });
            }
        }
    }

    @Transactional
    public BankReconciliationJobDTO submitBatch(
            Long tenantId,
            Long orderId,
            SignedBankDisbursementBatchRequest request,
            User operator) {
        if (request == null || request.items() == null || request.items().isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tệp đối soát phải chứa ít nhất một khoản chi");
        }
        BankDisbursementOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi"));
        if (order.getStatus() != DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION
                && order.getStatus() != DisbursementOrderStatus.PROCESSING) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ tiếp nhận đối soát cho lệnh đã xuất và đang chờ kết quả ngân hàng");
        }

        String normalizedFileName = request.fileName() == null || request.fileName().isBlank()
                ? null : truncate(request.fileName().trim(), 255);
        BankReconciliationJob job = jobRepository.save(BankReconciliationJob.builder()
                .orderId(orderId)
                .fileName(normalizedFileName)
                .status(JOB_QUEUED)
                .totalItems(request.items().size())
                .processedItems(0)
                .succeededItems(0)
                .skippedDuplicateItems(0)
                .failedItems(0)
                .submittedByUserId(operator != null ? operator.getId() : null)
                .build());

        List<BankReconciliationJobItem> savedItems = new ArrayList<>(request.items().size());
        for (int index = 0; index < request.items().size(); index++) {
            SignedBankDisbursementResultRequest itemReq = request.items().get(index);
            MetadataHint hint = extractMetadataHint(itemReq.payload());
            savedItems.add(jobItemRepository.save(BankReconciliationJobItem.builder()
                    .jobId(job.getId())
                    .itemIndex(index)
                    .orderId(orderId)
                    .disbursementItemId(hint.itemId())
                    .eventId(truncate(hint.eventId(), 120))
                    .signedPayload(itemReq.payload())
                    .signature(itemReq.signature())
                    .status(ITEM_QUEUED)
                    .build()));
        }

        Long jobId = job.getId();
        Long effectiveTenantId = tenantId == null ? 1L : tenantId;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchOrRun(jobId, effectiveTenantId);
                }
            });
        } else {
            dispatchOrRun(jobId, effectiveTenantId);
        }

        return BankReconciliationJobDTO.fromEntity(job, savedItems);
    }

    @Transactional(readOnly = true)
    public List<BankReconciliationJobDTO> listJobsForOrder(Long orderId) {
        return jobRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .map(job -> BankReconciliationJobDTO.fromEntity(
                        job, jobItemRepository.findByJobIdOrderByItemIndexAsc(job.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public BankReconciliationJobDTO getJob(Long jobId) {
        BankReconciliationJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy tiến trình đối soát"));
        return BankReconciliationJobDTO.fromEntity(job, jobItemRepository.findByJobIdOrderByItemIndexAsc(jobId));
    }

    public void processJob(Long jobId, Long tenantId) {
        TransactionTemplate txNew = new TransactionTemplate(transactionManager);
        txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        JobExecutionContext ctx = txNew.execute(status -> claimJobForProcessing(jobId));
        if (ctx == null) {
            return;
        }
        Long effectiveTenantId = tenantId == null ? 1L : tenantId;
        for (Long jobItemId : ctx.itemIds()) {
            txNew.executeWithoutResult(status -> processSingleItem(jobId, jobItemId, effectiveTenantId, ctx.operatorId()));
        }
        txNew.executeWithoutResult(status -> finalizeJob(jobId));
    }

    public void markJobFailedFromDlq(Long jobId, String reason) {
        if (jobId == null) {
            return;
        }
        TransactionTemplate txNew = new TransactionTemplate(transactionManager);
        txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        txNew.executeWithoutResult(status -> {
            BankReconciliationJob job = jobRepository.findById(jobId).orElse(null);
            if (job == null) {
                return;
            }
            LocalDateTime now = LocalDateTime.now();
            List<BankReconciliationJobItem> items = jobItemRepository.findByJobIdOrderByItemIndexAsc(jobId);
            int remainingFailed = 0;
            for (BankReconciliationJobItem item : items) {
                if (ITEM_QUEUED.equals(item.getStatus())) {
                    item.setStatus(ITEM_FAILED_DLQ);
                    item.setErrorMessage(truncate(reason, 1000));
                    item.setProcessedAt(now);
                    jobItemRepository.save(item);
                    remainingFailed++;
                }
            }
            job.setProcessedItems((job.getProcessedItems() == null ? 0 : job.getProcessedItems()) + remainingFailed);
            job.setFailedItems((job.getFailedItems() == null ? 0 : job.getFailedItems()) + remainingFailed);
            job.setStatus(JOB_FAILED);
            job.setErrorMessage(truncate(reason, 1000));
            job.setCompletedAt(now);
            jobRepository.save(job);
        });
    }

    private void dispatchOrRun(Long jobId, Long tenantId) {
        if (asyncEnabled && rabbitTemplate != null) {
            publishToQueue(jobId, reconciliationQueueName, Map.of("jobId", jobId, "tenantId", tenantId));
            return;
        }
        processJob(jobId, tenantId);
    }

    private void publishToQueue(Long jobId, String queueName, Object payload) {
        try {
            byte[] body = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
            Message message = MessageBuilder.withBody(body)
                    .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                    .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                    .build();
            rabbitTemplate.send("", queueName, message);
        } catch (Exception ex) {
            log.error("Không thể đẩy job đối soát #{} lên RabbitMQ queue {}: {}",
                    jobId, queueName, ex.getMessage(), ex);
            markPublishFailed(jobId, "Không thể đưa tiến trình vào hàng đợi RabbitMQ: " + ex.getMessage());
        }
    }

    private void markPublishFailed(Long jobId, String reason) {
        TransactionTemplate txNew = new TransactionTemplate(transactionManager);
        txNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        txNew.executeWithoutResult(status -> jobRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(JOB_FAILED);
            job.setErrorMessage(truncate(reason, 1000));
            job.setCompletedAt(LocalDateTime.now());
            jobRepository.save(job);
        }));
    }

    private JobExecutionContext claimJobForProcessing(Long jobId) {
        BankReconciliationJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return null;
        }
        if (!JOB_QUEUED.equals(job.getStatus()) && !JOB_PROCESSING.equals(job.getStatus())) {
            return null;
        }
        job.setStatus(JOB_PROCESSING);
        if (job.getStartedAt() == null) {
            job.setStartedAt(LocalDateTime.now());
        }
        jobRepository.save(job);
        List<Long> itemIds = jobItemRepository.findByJobIdOrderByItemIndexAsc(jobId).stream()
                .filter(item -> ITEM_QUEUED.equals(item.getStatus()))
                .map(BankReconciliationJobItem::getId)
                .toList();
        return new JobExecutionContext(job.getSubmittedByUserId(), itemIds);
    }

    private void processSingleItem(Long jobId, Long jobItemId, Long tenantId, Long operatorId) {
        BankReconciliationJobItem item = jobItemRepository.findById(jobItemId).orElse(null);
        BankReconciliationJob job = jobRepository.findById(jobId).orElse(null);
        if (item == null || job == null || !ITEM_QUEUED.equals(item.getStatus())) {
            return;
        }
        User operator = operatorId == null ? null : userRepository.findById(operatorId).orElse(null);
        if (operator == null) {
            operator = User.builder().id(0L).fullName("Hệ thống đối soát").build();
        }
        LocalDateTime now = LocalDateTime.now();
        try {
            disbursementWorkflowService.applySignedBankResult(
                    tenantId,
                    item.getOrderId(),
                    new SignedBankDisbursementResultRequest(item.getSignedPayload(), item.getSignature()),
                    operator);
            item.setStatus(ITEM_SUCCEEDED);
            item.setErrorMessage(null);
            job.setSucceededItems(nonNull(job.getSucceededItems()) + 1);
        } catch (AppException ex) {
            if (isDuplicateReconciliationError(ex)) {
                item.setStatus(ITEM_SKIPPED_DUPLICATE);
                item.setErrorMessage(truncate(ex.getMessage(), 1000));
                job.setSkippedDuplicateItems(nonNull(job.getSkippedDuplicateItems()) + 1);
            } else {
                item.setStatus(ITEM_FAILED_VALIDATION);
                item.setErrorMessage(truncate(ex.getMessage(), 1000));
                job.setFailedItems(nonNull(job.getFailedItems()) + 1);
            }
        }
        item.setProcessedAt(now);
        job.setProcessedItems(nonNull(job.getProcessedItems()) + 1);
        jobItemRepository.save(item);
        jobRepository.save(job);
    }

    private void finalizeJob(Long jobId) {
        BankReconciliationJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return;
        }
        int succeeded = nonNull(job.getSucceededItems());
        int skipped = nonNull(job.getSkippedDuplicateItems());
        int failed = nonNull(job.getFailedItems());
        if (failed > 0 && succeeded == 0 && skipped == 0) {
            job.setStatus(JOB_FAILED);
            job.setErrorMessage("Tất cả khoản chi trong tệp đối soát đều không hợp lệ");
        } else if (failed > 0) {
            job.setStatus(JOB_COMPLETED_WITH_ERRORS);
            job.setErrorMessage("Có " + failed + " khoản chi lỗi xác minh hoặc sai lệch dữ liệu");
        } else {
            job.setStatus(JOB_COMPLETED);
            job.setErrorMessage(null);
        }
        job.setCompletedAt(LocalDateTime.now());
        jobRepository.save(job);
    }

    private boolean isDuplicateReconciliationError(AppException ex) {
        if (ex.getErrorCode() != ErrorCode.VAL_INVALID_INPUT || ex.getMessage() == null) {
            return false;
        }
        String msg = ex.getMessage();
        return msg.contains("đã được xử lý") || msg.contains("đã được đối soát");
    }

    private MetadataHint extractMetadataHint(String payload) {
        if (payload == null || payload.isBlank()) {
            return new MetadataHint(null, null);
        }
        try {
            BankDisbursementResultPayload parsed = objectMapper.readValue(payload, BankDisbursementResultPayload.class);
            return new MetadataHint(parsed.itemId(), parsed.eventId());
        } catch (Exception ignored) {
            return new MetadataHint(null, null);
        }
    }

    private int nonNull(Integer value) {
        return value == null ? 0 : value;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) return null;
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record MetadataHint(Long itemId, String eventId) {}

    private record JobExecutionContext(Long operatorId, List<Long> itemIds) {}
}
