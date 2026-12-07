package com.attendance.module.attendance.verification;

import com.attendance.enums.*;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceLog;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VerificationPipelineJobsTest {

    @Mock private FaceVerificationJobRepository jobRepository;
    @Mock private FaceVerificationMessageRepository messageRepository;
    @Mock private UserRepository userRepository;
    @Mock private AttendanceService attendanceService;
    @Mock private FileStorageService fileStorageService;
    @Mock private VerificationNotifier notifier;
    @Mock private AttendanceApplyJob attendanceApplyJob;
    @Mock private RabbitTemplate rabbitTemplate;
    @Mock private PlatformTransactionManager transactionManager;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void outboxPublisher_PublishesPendingAndTransitionsJobToQueued() {
        OutboxPublisherJob publisher = new OutboxPublisherJob(
                messageRepository, jobRepository, notifier, transactionManager);
        org.springframework.test.util.ReflectionTestUtils.setField(publisher, "rabbitTemplate", rabbitTemplate);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        FaceVerificationMessage msg = FaceVerificationMessage.builder()
                .id(1L).messageId("msg-1").jobId(10L)
                .direction(FaceVerificationMessageDirection.OUTBOX_REQUEST)
                .queueName("verify.request.q")
                .deliveryStatus(FaceVerificationDeliveryStatus.PENDING)
                .payloadJson("{\"jobUuid\":\"job-1\"}")
                .build();
        FaceVerificationJob job = FaceVerificationJob.builder()
                .id(10L).jobUuid("job-1").status(FaceVerificationJobStatus.PENDING_PUBLISH).publishAttempts(0)
                .build();

        when(messageRepository.findByDirectionAndDeliveryStatusOrderByCreatedAtAsc(
                eq(FaceVerificationMessageDirection.OUTBOX_REQUEST),
                eq(FaceVerificationDeliveryStatus.PENDING),
                any(Pageable.class))).thenReturn(List.of(msg));
        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));

        publisher.publishPendingMessages();

        ArgumentCaptor<TransactionDefinition> txDefCaptor = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(txDefCaptor.capture());
        assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, txDefCaptor.getValue().getPropagationBehavior());
        verify(rabbitTemplate).send(eq(""), eq("verify.request.q"), any(Message.class));
        assertEquals(FaceVerificationDeliveryStatus.PUBLISHED, msg.getDeliveryStatus());
        assertEquals(FaceVerificationJobStatus.QUEUED, job.getStatus());
        assertEquals(1, job.getPublishAttempts());
    }

    @Test
    void resultInboxConsumer_IsIdempotentAndMapsSpoofVsMatch() {
        ResultInboxConsumer consumer = new ResultInboxConsumer(
                jobRepository, messageRepository, notifier, attendanceApplyJob, objectMapper, transactionManager);

        // Duplicate messageId ignored immediately
        var dupPayload = new VerificationDtos.VerificationResultPayload(
                "dup-id", "req-1", "job-1", "w1", "MATCH", "k1", 0.95, 0.2, 0.7, "arcface", true, null, 200L, null);
        when(messageRepository.existsByMessageId("dup-id")).thenReturn(true);
        consumer.processResultPayload(dupPayload, "{}");
        verify(jobRepository, never()).findByJobUuidForUpdate(anyString());

        // SPOOF notifies immediately and does not move to VERIFIED_MATCH
        FaceVerificationJob spoofJob = FaceVerificationJob.builder()
                .id(20L).jobUuid("job-spoof").userId(5L).status(FaceVerificationJobStatus.QUEUED).retryCount(0).build();
        var spoofPayload = new VerificationDtos.VerificationResultPayload(
                "msg-spoof", "req-2", "job-spoof", "w1", "SPOOF", null, 0.12, null, null, null, true, "SPOOF", 95L, "Fake");
        when(messageRepository.existsByMessageId("msg-spoof")).thenReturn(false);
        when(jobRepository.findByJobUuidForUpdate("job-spoof")).thenReturn(Optional.of(spoofJob));
        when(jobRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        consumer.processResultPayload(spoofPayload, "{\"resultCode\":\"SPOOF\"}");
        assertEquals(FaceVerificationJobStatus.SPOOF_REJECTED, spoofJob.getStatus());
        verify(notifier).notifyUser(spoofJob, null);

        // MATCH sets VERIFIED_MATCH and leaves notification to AttendanceApplyJob
        FaceVerificationJob matchJob = FaceVerificationJob.builder()
                .id(21L).jobUuid("job-match").userId(5L).status(FaceVerificationJobStatus.QUEUED).retryCount(0).build();
        var matchPayload = new VerificationDtos.VerificationResultPayload(
                "msg-match", "req-3", "job-match", "w1", "MATCH", "verification-jobs/job-match/f1.jpg",
                0.96, 0.25, 0.70, "arcface", true, "EARLY_ACCEPT_2_OF_2", 180L, null);
        when(messageRepository.existsByMessageId("msg-match")).thenReturn(false);
        when(jobRepository.findByJobUuidForUpdate("job-match")).thenReturn(Optional.of(matchJob));

        consumer.processResultPayload(matchPayload, "{\"resultCode\":\"MATCH\"}");
        assertEquals(FaceVerificationJobStatus.VERIFIED_MATCH, matchJob.getStatus());
        assertEquals("verification-jobs/job-match/f1.jpg", matchJob.getBestFrameKey());
        verify(notifier, times(1)).notifyUser(any(), any());
    }

    @Test
    void attendanceApplyJob_PreservesCapturedAtAndLinksAttendanceAndLog() {
        AttendanceApplyJob applyJob = new AttendanceApplyJob(
                jobRepository, userRepository, attendanceService, fileStorageService, notifier, transactionManager);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        LocalDateTime capturedAt = LocalDateTime.of(2026, 12, 6, 7, 59, 52);
        FaceVerificationJob job = FaceVerificationJob.builder()
                .id(30L).jobUuid("job-apply").userId(5L).shiftId(1L)
                .workDate(Date.valueOf(LocalDate.of(2026, 12, 6)))
                .eventType(AttendanceLogEventType.CHECK_IN)
                .capturedAt(capturedAt)
                .latitude(21.02).longitude(105.81)
                .bestFrameKey("verification-jobs/job-apply/f1.jpg")
                .status(FaceVerificationJobStatus.VERIFIED_MATCH)
                .build();
        User u = User.builder().id(5L).fullName("Test").build();
        Attendance att = Attendance.builder().id(500L).workedMinutes(null).build();
        AttendanceLog log = AttendanceLog.builder().id(901L).attendanceId(500L).build();

        when(jobRepository.findTop50ByStatusOrderByCapturedAtAsc(FaceVerificationJobStatus.VERIFIED_MATCH))
                .thenReturn(List.of(job));
        when(jobRepository.findByJobUuidForUpdate("job-apply")).thenReturn(Optional.of(job));
        when(userRepository.findById(5L)).thenReturn(Optional.of(u));
        when(fileStorageService.buildObjectUrl("verification-jobs/job-apply/f1.jpg"))
                .thenReturn("http://localhost:9000/attendance/verification-jobs/job-apply/f1.jpg");
        when(attendanceService.saveCheckInAt(eq(u), eq(1L), eq(capturedAt), eq(21.02), eq(105.81),
                eq("http://localhost:9000/attendance/verification-jobs/job-apply/f1.jpg"),
                eq(AttendanceVerifyMethod.FACE_GPS), isNull()))
                .thenReturn(new AttendanceService.AttendanceApplyResult(att, log));
        when(jobRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        applyJob.applyBatch();

        assertEquals(FaceVerificationJobStatus.APPLIED, job.getStatus());
        assertEquals(500L, job.getAttendanceId());
        assertEquals(901L, job.getAttendanceLogId());
        verify(notifier).notifyUser(job, null);
    }

    @Test
    void stuckJobRecoveryJob_RetriesUntilMaxThenMarksFailedSystem() {
        StuckJobRecoveryJob recoveryJob = new StuckJobRecoveryJob(
                jobRepository, messageRepository, userRepository, notifier, objectMapper);

        FaceVerificationJob retryable = FaceVerificationJob.builder()
                .id(40L).jobUuid("job-stuck-1").userId(5L).shiftId(1L)
                .eventType(AttendanceLogEventType.CHECK_IN)
                .capturedAt(LocalDateTime.now().minusMinutes(2))
                .publishedAt(LocalDateTime.now().minusMinutes(2))
                .frameKeysJson("[\"k0\",\"k1\",\"k2\"]")
                .status(FaceVerificationJobStatus.QUEUED).retryCount(1)
                .build();
        FaceVerificationJob exhausted = FaceVerificationJob.builder()
                .id(41L).jobUuid("job-stuck-2").userId(5L).shiftId(1L)
                .eventType(AttendanceLogEventType.CHECK_IN)
                .capturedAt(LocalDateTime.now().minusMinutes(5))
                .publishedAt(LocalDateTime.now().minusMinutes(5))
                .frameKeysJson("[\"k0\",\"k1\",\"k2\"]")
                .status(FaceVerificationJobStatus.QUEUED).retryCount(3)
                .build();

        when(jobRepository.findStuckJobs(anyList(), any(), any())).thenReturn(List.of(retryable, exhausted));
        when(jobRepository.findByJobUuidForUpdate("job-stuck-1")).thenReturn(Optional.of(retryable));
        when(jobRepository.findByJobUuidForUpdate("job-stuck-2")).thenReturn(Optional.of(exhausted));
        when(userRepository.findById(5L)).thenReturn(Optional.of(User.builder().id(5L).faceEncoding("[0.1,0.2]").build()));
        when(jobRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        recoveryJob.recoverStuckJobs();

        assertEquals(2, retryable.getRetryCount());
        assertEquals(FaceVerificationJobStatus.PENDING_PUBLISH, retryable.getStatus());
        ArgumentCaptor<FaceVerificationMessage> captor = ArgumentCaptor.forClass(FaceVerificationMessage.class);
        verify(messageRepository).save(captor.capture());
        assertEquals(3, captor.getValue().getAttemptNo());

        assertEquals(FaceVerificationJobStatus.FAILED_SYSTEM, exhausted.getStatus());
        verify(notifier).notifyUser(exhausted, null);
    }

    @Test
    void resultInboxConsumer_OnResultMessageRunsInsideTransactionAndAcks() throws Exception {
        ResultInboxConsumer consumer = new ResultInboxConsumer(
                jobRepository, messageRepository, notifier, attendanceApplyJob, objectMapper, transactionManager);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        FaceVerificationJob job = FaceVerificationJob.builder()
                .id(30L).jobUuid("job-tx").userId(5L).status(FaceVerificationJobStatus.QUEUED).retryCount(0).build();
        String json = "{\"messageId\":\"msg-tx\",\"jobUuid\":\"job-tx\",\"workerId\":\"w1\",\"resultCode\":\"MATCH\",\"bestFrameKey\":\"k1\"}";
        org.springframework.amqp.core.MessageProperties props = new org.springframework.amqp.core.MessageProperties();
        props.setDeliveryTag(7L);
        Message amqpMessage = new Message(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), props);
        com.rabbitmq.client.Channel channel = mock(com.rabbitmq.client.Channel.class);

        when(messageRepository.existsByMessageId("msg-tx")).thenReturn(false);
        when(jobRepository.findByJobUuidForUpdate("job-tx")).thenReturn(Optional.of(job));
        when(jobRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        consumer.onResultMessage(amqpMessage, channel);

        verify(transactionManager).getTransaction(any());
        verify(transactionManager).commit(any());
        verify(attendanceApplyJob).applySingleJobInTransaction("job-tx");
        verify(channel).basicAck(7L, false);
        assertEquals(FaceVerificationJobStatus.VERIFIED_MATCH, job.getStatus());
    }

    @Test
    void deadLetterAndCleanupJobs_HandleFailureAndDeleteOnlyNonBestFrames() {
        DeadLetterConsumer dlqConsumer = new DeadLetterConsumer(
                jobRepository, messageRepository, notifier, objectMapper, transactionManager);
        FaceVerificationJob dlqJob = FaceVerificationJob.builder()
                .id(50L).jobUuid("job-dlq").userId(5L).status(FaceVerificationJobStatus.QUEUED).retryCount(3).build();
        when(jobRepository.findByJobUuidForUpdate("job-dlq")).thenReturn(Optional.of(dlqJob));
        when(jobRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        dlqConsumer.handleDeadLetter("{\"jobUuid\":\"job-dlq\"}", "NACKED");
        assertEquals(FaceVerificationJobStatus.FAILED_SYSTEM, dlqJob.getStatus());
        verify(messageRepository).save(argThat(m -> m.getDirection() == FaceVerificationMessageDirection.DEAD_LETTER));
        verify(notifier).notifyUser(dlqJob, null);

        FrameCleanupJob cleanupJob = new FrameCleanupJob(jobRepository, fileStorageService, objectMapper);
        FaceVerificationJob doneJob = FaceVerificationJob.builder()
                .id(51L).jobUuid("job-done").status(FaceVerificationJobStatus.APPLIED)
                .frameKeysJson("[\"k0\",\"k1\",\"k2\"]").bestFrameKey("k1").framesCleaned(false)
                .build();
        when(jobRepository.findCleanupCandidates(anyList(), any(), any())).thenReturn(List.of(doneJob));

        cleanupJob.cleanupRedundantFrames();

        verify(fileStorageService).deleteObjectByKey("k0");
        verify(fileStorageService, never()).deleteObjectByKey("k1");
        verify(fileStorageService).deleteObjectByKey("k2");
        assertTrue(doneJob.getFramesCleaned());
    }
}
