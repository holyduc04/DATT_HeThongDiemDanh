package com.attendance.module.adjustment.service;

import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.model.ChatbotActionJob;
import com.attendance.module.chatbot.repository.ChatbotActionJobRepository;
import com.attendance.module.chatbot.service.ChatbotActionExecutionWorker;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.system.service.AuditLogService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LateRequestIntakeRefactorTest {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    @DisplayName("LateIntakePayload tuần tự hóa/chuyển trạng thái chuẩn và phân biệt hết hạn")
    void lateIntakePayloadLifecycleTransitions() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 4, 22, 0);
        EmployeeRequestPayload.LateIntakePayload initial = new EmployeeRequestPayload.LateIntakePayload(
                1, 10L, "LEAVE", "LEAVE", null, null, null,
                "REQUESTED", 5L, null, null,
                EmployeeRequestPayload.formatLocalDateTime(now.plusDays(7)),
                null, null, null, null);

        String json = EmployeeRequestPayload.toJson(initial);
        EmployeeRequestPayload.LateIntakePayload parsed = EmployeeRequestPayload.parseLateIntake(json);
        assertThat(parsed.periodId()).isEqualTo(10L);
        assertThat(parsed.intakeStatus()).isEqualTo("REQUESTED");
        assertThat(parsed.isUnexpired(now)).isTrue();
        assertThat(parsed.isUnexpired(now.plusDays(8))).isFalse();

        EmployeeRequestPayload.LateIntakePayload authorized = parsed.withAuthorized(9L, now.plusHours(1));
        assertThat(authorized.intakeStatus()).isEqualTo("AUTHORIZED");
        assertThat(authorized.authorizedBy()).isEqualTo(9L);
        assertThat(EmployeeRequestPayload.LateIntakePayload.toCoarseApprovalStatus(authorized.intakeStatus()))
                .isEqualTo("PENDING");

        EmployeeRequestPayload.LateIntakePayload opened = authorized.withOpened(3, now.plusHours(2), now.plusDays(2));
        assertThat(opened.intakeStatus()).isEqualTo("OPENED");
        assertThat(opened.openedRevision()).isEqualTo(3);

        EmployeeRequestPayload.LateIntakePayload submitted = opened.withSubmitted(77L, 88L);
        assertThat(submitted.intakeStatus()).isEqualTo("SUBMITTED");
        assertThat(submitted.sourceId()).isEqualTo(77L);
        assertThat(submitted.adjustmentCaseId()).isEqualTo(88L);
        assertThat(EmployeeRequestPayload.LateIntakePayload.toCoarseApprovalStatus(submitted.intakeStatus()))
                .isEqualTo("APPROVED");
        assertThat(EmployeeRequestPayload.LateIntakePayload.toCoarseApprovalStatus("REJECTED"))
                .isEqualTo("REJECTED");
        assertThat(EmployeeRequestPayload.LateIntakePayload.toCoarseApprovalStatus("EXPIRED"))
                .isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("ChatbotActionJob giữ đồng thời resultRequestId và alias JSON resultId")
    void chatbotActionJobExposesResultRequestIdAndLegacyJsonAlias() throws Exception {
        ChatbotActionJob job = ChatbotActionJob.builder()
                .id(12L)
                .trackingId("trk-1")
                .userId(4L)
                .actionType("CREATE_LEAVE_REQUEST")
                .payload("{}")
                .status("COMPLETED")
                .resultRequestId(456L)
                .build();

        JsonNode tree = mapper.readTree(mapper.writeValueAsString(job));
        assertThat(tree.path("resultRequestId").asLong()).isEqualTo(456L);
        assertThat(tree.path("resultId").asLong()).isEqualTo(456L);
    }

    @Test
    @DisplayName("executeJobAsync cho BOOK_APPOINTMENT_REQUEST giữ resultRequestId = null để bảo toàn FK")
    void bookAppointmentJobKeepsResultRequestIdNull() {
        ChatbotActionJobRepository jobRepository = mock(ChatbotActionJobRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        EmployeeRequestRepository employeeRequestRepository = mock(EmployeeRequestRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        SimpMessagingTemplate messagingTemplate = mock(SimpMessagingTemplate.class);

        ChatbotActionExecutionWorker worker = new ChatbotActionExecutionWorker(
                jobRepository, userRepository, employeeRequestRepository,
                mapper, auditLogService, messagingTemplate);

        ChatbotActionJob job = ChatbotActionJob.builder()
                .id(99L)
                .trackingId("trk-appt")
                .userId(7L)
                .actionType("BOOK_APPOINTMENT_REQUEST")
                .payload("{}")
                .status("PENDING")
                .build();

        when(jobRepository.findById(99L)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(ChatbotActionJob.class))).thenAnswer(inv -> inv.getArgument(0));

        worker.executeJobAsync(99L);

        assertThat(job.getStatus()).isEqualTo("COMPLETED");
        assertThat(job.getResultRequestId()).isNull();
        assertThat(job.getResultId()).isNull();
    }
}
