package com.attendance.module.payroll.reconciliation;

import com.attendance.enums.DisbursementItemStatus;
import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BankReconciliationJobServiceTest {

    @Mock private BankReconciliationJobRepository jobRepository;
    @Mock private BankReconciliationJobItemRepository jobItemRepository;
    @Mock private BankDisbursementOrderRepository orderRepository;
    @Mock private DisbursementItemRepository disbursementItemRepository;
    @Mock private UserRepository userRepository;
    @Mock private DisbursementWorkflowService disbursementWorkflowService;
    @Mock private RabbitTemplate rabbitTemplate;

    private BankReconciliationJobService service;

    @BeforeEach
    void setUp() {
        PlatformTransactionManager txManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {}

            @Override
            protected void doCommit(DefaultTransactionStatus status) {}

            @Override
            protected void doRollback(DefaultTransactionStatus status) {}
        };
        service = new BankReconciliationJobService(
                jobRepository,
                jobItemRepository,
                orderRepository,
                disbursementItemRepository,
                userRepository,
                disbursementWorkflowService,
                new ObjectMapper().findAndRegisterModules(),
                txManager);
        ReflectionTestUtils.setField(service, "rabbitTemplate", rabbitTemplate);
        ReflectionTestUtils.setField(service, "asyncEnabled", true);
        ReflectionTestUtils.setField(service, "expectedDelaySeconds", 60L);
        ReflectionTestUtils.setField(service, "reconciliationQueueName", "bank.reconciliation.q");
        ReflectionTestUtils.setField(service, "transferRequestQueueName", "bank.transfer.request.q");
    }

    @Test
    void submitBatchSavesJobItemsAndPublishesToRabbitMqWhenAsyncEnabled() {
        User operator = User.builder().id(1305L).fullName("Phạm Minh Dương").build();
        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(4L)
                .orderCode("DISB-1-1797020119734")
                .status(DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION)
                .build();
        when(orderRepository.findById(4L)).thenReturn(Optional.of(order));
        when(jobRepository.save(any(BankReconciliationJob.class))).thenAnswer(inv -> {
            BankReconciliationJob saved = inv.getArgument(0);
            if (saved.getId() == null) saved.setId(99L);
            return saved;
        });
        AtomicLong itemSeq = new AtomicLong(500L);
        when(jobItemRepository.save(any(BankReconciliationJobItem.class))).thenAnswer(inv -> {
            BankReconciliationJobItem saved = inv.getArgument(0);
            if (saved.getId() == null) saved.setId(itemSeq.incrementAndGet());
            return saved;
        });

        SignedBankDisbursementBatchRequest request = new SignedBankDisbursementBatchRequest(
                "batch-test.json",
                List.of(
                        new SignedBankDisbursementResultRequest("{\"eventId\":\"EVT-1\",\"itemId\":10}", "SIG-1"),
                        new SignedBankDisbursementResultRequest("{\"eventId\":\"EVT-2\",\"itemId\":11}", "SIG-2")));

        BankReconciliationJobDTO dto = service.submitBatch(1L, 4L, request, operator);

        assertThat(dto.id()).isEqualTo(99L);
        assertThat(dto.status()).isEqualTo(BankReconciliationJobService.JOB_QUEUED);
        assertThat(dto.totalItems()).isEqualTo(2);
        assertThat(dto.items()).hasSize(2);
        assertThat(dto.items().get(0).disbursementItemId()).isEqualTo(10L);
        assertThat(dto.items().get(0).eventId()).isEqualTo("EVT-1");
        assertThat(dto.items().get(1).disbursementItemId()).isEqualTo(11L);

        verify(rabbitTemplate).send(eq(""), eq("bank.reconciliation.q"), any(Message.class));
    }

    @Test
    void processJobRecordsSuccessDuplicateAndValidationFailureIndependently() {
        User operator = User.builder().id(1305L).fullName("Phạm Minh Dương").build();
        BankReconciliationJob job = BankReconciliationJob.builder()
                .id(77L)
                .orderId(4L)
                .status(BankReconciliationJobService.JOB_QUEUED)
                .totalItems(3)
                .processedItems(0)
                .succeededItems(0)
                .skippedDuplicateItems(0)
                .failedItems(0)
                .submittedByUserId(1305L)
                .build();
        BankReconciliationJobItem item0 = BankReconciliationJobItem.builder()
                .id(1L).jobId(77L).itemIndex(0).orderId(4L).disbursementItemId(10L).eventId("E1")
                .signedPayload("P1").signature("S1").status(BankReconciliationJobService.ITEM_QUEUED).build();
        BankReconciliationJobItem item1 = BankReconciliationJobItem.builder()
                .id(2L).jobId(77L).itemIndex(1).orderId(4L).disbursementItemId(11L).eventId("E2")
                .signedPayload("P2").signature("S2").status(BankReconciliationJobService.ITEM_QUEUED).build();
        BankReconciliationJobItem item2 = BankReconciliationJobItem.builder()
                .id(3L).jobId(77L).itemIndex(2).orderId(4L).disbursementItemId(12L).eventId("E3")
                .signedPayload("P3").signature("S3").status(BankReconciliationJobService.ITEM_QUEUED).build();

        when(jobRepository.findById(77L)).thenReturn(Optional.of(job));
        when(jobItemRepository.findByJobIdOrderByItemIndexAsc(77L)).thenReturn(List.of(item0, item1, item2));
        when(jobItemRepository.findById(1L)).thenReturn(Optional.of(item0));
        when(jobItemRepository.findById(2L)).thenReturn(Optional.of(item1));
        when(jobItemRepository.findById(3L)).thenReturn(Optional.of(item2));
        lenient().when(userRepository.findById(1305L)).thenReturn(Optional.of(operator));
        when(jobRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jobItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        when(disbursementWorkflowService.applySignedBankResult(
                eq(1L), eq(4L), eq(new SignedBankDisbursementResultRequest("P1", "S1")), eq(operator)))
                .thenReturn(new BankDisbursementOrder());
        when(disbursementWorkflowService.applySignedBankResult(
                eq(1L), eq(4L), eq(new SignedBankDisbursementResultRequest("P2", "S2")), eq(operator)))
                .thenThrow(new AppException(ErrorCode.VAL_INVALID_INPUT, "Phản hồi ngân hàng đã được xử lý"));
        when(disbursementWorkflowService.applySignedBankResult(
                eq(1L), eq(4L), eq(new SignedBankDisbursementResultRequest("P3", "S3")), eq(operator)))
                .thenThrow(new AppException(ErrorCode.VALIDATION_FAILED, "Chữ ký phản hồi ngân hàng không hợp lệ"));

        service.processJob(77L, 1L);

        assertThat(item0.getStatus()).isEqualTo(BankReconciliationJobService.ITEM_SUCCEEDED);
        assertThat(item1.getStatus()).isEqualTo(BankReconciliationJobService.ITEM_SKIPPED_DUPLICATE);
        assertThat(item2.getStatus()).isEqualTo(BankReconciliationJobService.ITEM_FAILED_VALIDATION);
        assertThat(job.getStatus()).isEqualTo(BankReconciliationJobService.JOB_COMPLETED_WITH_ERRORS);
        assertThat(job.getProcessedItems()).isEqualTo(3);
        assertThat(job.getSucceededItems()).isEqualTo(1);
        assertThat(job.getSkippedDuplicateItems()).isEqualTo(1);
        assertThat(job.getFailedItems()).isEqualTo(1);
        assertThat(job.getCompletedAt()).isNotNull();
    }

    @Test
    void markJobFailedFromDlqMarksQueuedItemsAsFailedDlq() {
        BankReconciliationJob job = BankReconciliationJob.builder()
                .id(88L).orderId(4L).status(BankReconciliationJobService.JOB_PROCESSING)
                .totalItems(3).processedItems(1).succeededItems(1).skippedDuplicateItems(0).failedItems(0)
                .build();
        BankReconciliationJobItem doneItem = BankReconciliationJobItem.builder()
                .id(10L).jobId(88L).itemIndex(0).status(BankReconciliationJobService.ITEM_SUCCEEDED).build();
        BankReconciliationJobItem queued1 = BankReconciliationJobItem.builder()
                .id(11L).jobId(88L).itemIndex(1).status(BankReconciliationJobService.ITEM_QUEUED).build();
        BankReconciliationJobItem queued2 = BankReconciliationJobItem.builder()
                .id(12L).jobId(88L).itemIndex(2).status(BankReconciliationJobService.ITEM_QUEUED).build();

        when(jobRepository.findById(88L)).thenReturn(Optional.of(job));
        when(jobItemRepository.findByJobIdOrderByItemIndexAsc(88L)).thenReturn(List.of(doneItem, queued1, queued2));
        when(jobItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jobRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.markJobFailedFromDlq(88L, "DLQ system failure");

        assertThat(doneItem.getStatus()).isEqualTo(BankReconciliationJobService.ITEM_SUCCEEDED);
        assertThat(queued1.getStatus()).isEqualTo(BankReconciliationJobService.ITEM_FAILED_DLQ);
        assertThat(queued2.getStatus()).isEqualTo(BankReconciliationJobService.ITEM_FAILED_DLQ);
        assertThat(job.getStatus()).isEqualTo(BankReconciliationJobService.JOB_FAILED);
        assertThat(job.getFailedItems()).isEqualTo(2);
        assertThat(job.getProcessedItems()).isEqualTo(3);
        assertThat(job.getCompletedAt()).isNotNull();
    }

    @Test
    void dispatchOrderToBankPublishesTransferBatchAndSetsWaitingBank() {
        User operator = User.builder().id(1305L).fullName("Phạm Minh Dương").build();
        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(4L)
                .orderCode("DISB-1-1797020119734")
                .payloadHash("hash-abc")
                .bankProvider("VIETINBANK")
                .status(DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION)
                .build();
        when(orderRepository.findById(4L)).thenReturn(Optional.of(order));
        when(jobRepository.findByOrderIdOrderByCreatedAtDesc(4L)).thenReturn(List.of());
        when(disbursementItemRepository.findByOrderId(4L)).thenReturn(List.of(
                DisbursementItem.builder()
                        .id(1L).orderId(4L).amount(new BigDecimal("1000000"))
                        .currency("VND").recipientAccountHash("acc-hash-1")
                        .activeAttempt(true).status(DisbursementItemStatus.EXPORTED).build()));
        when(jobRepository.save(any(BankReconciliationJob.class))).thenAnswer(inv -> {
            BankReconciliationJob saved = inv.getArgument(0);
            if (saved.getId() == null) saved.setId(120L);
            return saved;
        });

        BankReconciliationJobDTO dto = service.dispatchOrderToBank(1L, 4L, operator);

        assertThat(dto.id()).isEqualTo(120L);
        assertThat(dto.status()).isEqualTo(BankReconciliationJobService.JOB_WAITING_BANK);
        assertThat(dto.totalItems()).isEqualTo(1);
        assertThat(dto.expectedSettlementAt()).isNotNull();
        verify(rabbitTemplate).send(eq(""), eq("bank.transfer.request.q"), any(Message.class));
    }

    @Test
    void ingestBankResultBatchSavesItemsAndCompletesJob() {
        User operator = User.builder().id(1305L).fullName("Phạm Minh Dương").build();
        BankReconciliationJob job = BankReconciliationJob.builder()
                .id(120L)
                .orderId(4L)
                .status(BankReconciliationJobService.JOB_WAITING_BANK)
                .totalItems(1)
                .processedItems(0)
                .succeededItems(0)
                .skippedDuplicateItems(0)
                .failedItems(0)
                .submittedByUserId(1305L)
                .build();
        BankReconciliationJobItem item0 = BankReconciliationJobItem.builder()
                .id(701L).jobId(120L).itemIndex(0).orderId(4L).disbursementItemId(1L).eventId("E1")
                .signedPayload("{\"eventId\":\"E1\",\"itemId\":1}").signature("SIG1")
                .status(BankReconciliationJobService.ITEM_QUEUED).build();

        when(jobRepository.findById(120L)).thenReturn(Optional.of(job));
        when(jobItemRepository.findByJobIdOrderByItemIndexAsc(120L))
                .thenReturn(List.of())
                .thenReturn(List.of(item0));
        when(jobItemRepository.save(any(BankReconciliationJobItem.class))).thenReturn(item0);
        when(jobItemRepository.findById(701L)).thenReturn(Optional.of(item0));
        when(jobRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(userRepository.findById(1305L)).thenReturn(Optional.of(operator));
        when(disbursementWorkflowService.applySignedBankResult(
                eq(1L), eq(4L),
                eq(new SignedBankDisbursementResultRequest("{\"eventId\":\"E1\",\"itemId\":1}", "SIG1")),
                eq(operator)))
                .thenReturn(new BankDisbursementOrder());
        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(4L)
                .orderCode("DISB-1-1797020119734")
                .status(DisbursementOrderStatus.SUCCESS)
                .build();
        when(orderRepository.findById(4L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(BankDisbursementOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        service.ingestBankResultBatch(120L, 1L, 4L, "VTB-BATCH-20261212-J120", List.of(
                new SignedBankDisbursementResultRequest("{\"eventId\":\"E1\",\"itemId\":1}", "SIG1")));

        assertThat(job.getStatus()).isEqualTo(BankReconciliationJobService.JOB_COMPLETED);
        assertThat(job.getProcessedItems()).isEqualTo(1);
        assertThat(job.getSucceededItems()).isEqualTo(1);
        assertThat(item0.getStatus()).isEqualTo(BankReconciliationJobService.ITEM_SUCCEEDED);
        assertThat(order.getBankTransactionId()).isEqualTo("VTB-BATCH-20261212-J120");
    }
}
