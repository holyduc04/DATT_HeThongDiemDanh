package com.attendance.module.system.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.chatbot.engine.tool.PendingRemindersTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.system.dto.WorkflowNotificationDTO;
import com.attendance.module.system.dto.WorkflowNotificationDTO.NotificationFeedResponse;
import com.attendance.module.system.dto.WorkflowNotificationDTO.NotificationItem;
import com.attendance.module.system.dto.WorkflowNotificationDTO.PendingRemindersResponse;
import com.attendance.module.system.model.WorkflowNotification;
import com.attendance.module.system.repository.WorkflowNotificationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkflowNotificationServiceTest {

    @Mock
    private WorkflowNotificationRepository notificationRepository;
    @Mock
    private JdbcTemplate jdbc;
    @Mock
    private RbacService rbacService;
    @Mock
    private DataScopeService dataScopeService;
    @Mock
    private AuthenticatedUserService authenticatedUserService;
    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private WorkflowNotificationService service;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        service = new WorkflowNotificationService(
                notificationRepository,
                jdbc,
                rbacService,
                dataScopeService,
                authenticatedUserService
        );
        ReflectionTestUtils.setField(service, "messagingTemplate", messagingTemplate);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    private User user(Long id, String fullName) {
        User u = new User();
        u.setId(id);
        u.setFullName(fullName);
        u.setEmail("user" + id + "@company.local");
        return u;
    }

    // ==================== 1. DISPATCH, PERSISTENCE & SoD ====================

    @Test
    void notifyByPermission_resolvesActiveUsersAndExcludesSoDUsersAndPushesStomp() {
        when(jdbc.queryForList(contains("FROM permission_grants"), eq(Long.class), eq("payroll:verify")))
                .thenReturn(List.of(10L, 11L, 12L));
        when(notificationRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<WorkflowNotification> list = inv.getArgument(0);
            long seq = 100L;
            for (WorkflowNotification item : list) {
                item.setId(seq++);
            }
            return list;
        });

        service.notifyByPermission(
                "payroll:verify",
                Set.of(10L), // Maker bị loại trừ theo SoD
                "PAYROLL_CALCULATED",
                "PAYROLL",
                "Bảng lương Tháng 11/2026 chờ thẩm tra",
                "Cần Kế toán trưởng thẩm tra số liệu",
                "/manager/payroll",
                "PayrollRevision",
                14L,
                "high"
        );

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<WorkflowNotification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());
        List<WorkflowNotification> saved = captor.getValue();
        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(WorkflowNotification::getRecipientUserId)
                .containsExactly(11L, 12L);
        assertThat(saved).allSatisfy(n -> {
            assertThat(n.getIsRead()).isFalse();
            assertThat(n.getSeverity()).isEqualTo("HIGH");
            assertThat(n.getEventType()).isEqualTo("PAYROLL_CALCULATED");
            assertThat(n.getActionUrl()).isEqualTo("/manager/payroll");
            assertThat(n.getEntityId()).isEqualTo(14L);
        });

        verify(messagingTemplate).convertAndSend(eq("/topic/workflow-notifications/11"), any(NotificationItem.class));
        verify(messagingTemplate).convertAndSend(eq("/topic/workflow-notifications/12"), any(NotificationItem.class));
        verify(messagingTemplate, never()).convertAndSend(eq("/topic/workflow-notifications/10"), any(Object.class));
    }

    @Test
    void notifyByPermission_persistsToDbSafelyWhenWebSocketUnavailableForOfflineUsers() {
        ReflectionTestUtils.setField(service, "messagingTemplate", null);
        when(jdbc.queryForList(contains("FROM permission_grants"), eq(Long.class), eq("disbursement:create")))
                .thenReturn(List.of(10L));
        when(notificationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        service.notifyByPermission(
                "disbursement:create",
                Set.of(),
                "PAYROLL_APPROVED",
                "PAYROLL",
                "Bảng lương đã duyệt",
                "Cần tạo lệnh chi",
                "/manager/disbursements",
                "PayrollRevision",
                14L,
                "HIGH"
        );

        verify(notificationRepository).saveAll(argThat(iterable -> {
            List<WorkflowNotification> items = new ArrayList<>();
            iterable.forEach(items::add);
            return items.size() == 1
                    && Objects.equals(items.get(0).getRecipientUserId(), 10L)
                    && Boolean.FALSE.equals(items.get(0).getIsRead());
        }));
        verifyNoInteractions(messagingTemplate);
    }

    @Test
    void notifyUsers_deduplicatesRecipientIdsAndTruncatesLongTitleAndMessage() {
        when(notificationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        String longTitle = "T".repeat(260);
        String longMessage = "M".repeat(1200);

        service.notifyUsers(
                Arrays.asList(10L, 10L, null, 11L),
                "TEST_EVT",
                "SYSTEM",
                longTitle,
                longMessage,
                "/manager/payroll",
                "Test",
                1L,
                null
        );

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<WorkflowNotification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());
        List<WorkflowNotification> saved = captor.getValue();
        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(WorkflowNotification::getRecipientUserId).containsExactly(10L, 11L);
        assertThat(saved.get(0).getTitle()).hasSize(200).endsWith("...");
        assertThat(saved.get(0).getMessage()).hasSize(1000).endsWith("...");
        assertThat(saved.get(0).getSeverity()).isEqualTo("INFO");
    }

    @Test
    void notifyUser_ignoresNullRecipientOrBlankTitleOrBlankMessage() {
        service.notifyUser(null, "EVT", "SYS", "Title", "Msg", "/", "E", 1L, "INFO");
        service.notifyUser(10L, "EVT", "SYS", "   ", "Msg", "/", "E", 1L, "INFO");
        service.notifyUser(10L, "EVT", "SYS", "Title", "", "/", "E", 1L, "INFO");

        verifyNoInteractions(notificationRepository, messagingTemplate);
    }

    // ==================== 2. FEED & READ STATE ====================

    @Test
    void listForCurrentUser_returnsUnreadCountAndClampsLimit() {
        User current = user(10L, "Nguyễn Văn Tuấn");
        when(authenticatedUserService.getCurrentUser()).thenReturn(current);
        when(notificationRepository.countByRecipientUserIdAndIsReadFalse(10L)).thenReturn(3L);
        WorkflowNotification row = WorkflowNotification.builder()
                .id(501L)
                .recipientUserId(10L)
                .eventType("PAYROLL_APPROVED")
                .module("PAYROLL")
                .title("Bảng lương đã duyệt")
                .message("Tạo lệnh chi ngay")
                .actionUrl("/manager/disbursements")
                .severity("HIGH")
                .isRead(false)
                .createdAt(LocalDateTime.of(2026, 12, 26, 23, 0))
                .build();
        when(notificationRepository.findByRecipientUserIdOrderByCreatedAtDescIdDesc(eq(10L), any(Pageable.class)))
                .thenReturn(List.of(row));

        NotificationFeedResponse res = service.listForCurrentUser(500);
        assertThat(res.unreadCount()).isEqualTo(3L);
        assertThat(res.items()).hasSize(1);
        assertThat(res.items().get(0).id()).isEqualTo(501L);

        ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(notificationRepository).findByRecipientUserIdOrderByCreatedAtDescIdDesc(eq(10L), pageCaptor.capture());
        assertThat(pageCaptor.getValue()).isEqualTo(PageRequest.of(0, 100));
    }

    @Test
    void markRead_marksUnreadNotificationAndSetsReadAt() {
        User current = user(10L, "Nguyễn Văn Tuấn");
        when(authenticatedUserService.getCurrentUser()).thenReturn(current);
        WorkflowNotification unread = WorkflowNotification.builder()
                .id(77L)
                .recipientUserId(10L)
                .eventType("PAYROLL_APPROVED")
                .module("PAYROLL")
                .title("Title")
                .message("Msg")
                .isRead(false)
                .createdAt(LocalDateTime.now())
                .build();
        when(notificationRepository.findByIdAndRecipientUserId(77L, 10L)).thenReturn(Optional.of(unread));
        when(notificationRepository.save(any(WorkflowNotification.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationItem result = service.markRead(77L);
        assertThat(result.read()).isTrue();
        assertThat(result.readAt()).isNotNull();
        verify(notificationRepository).save(unread);
    }

    @Test
    void markRead_throwsNotFoundWhenNotificationDoesNotBelongToCurrentUser() {
        User current = user(10L, "Nguyễn Văn Tuấn");
        when(authenticatedUserService.getCurrentUser()).thenReturn(current);
        when(notificationRepository.findByIdAndRecipientUserId(999L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(999L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void markAllRead_updatesAllUnreadRowsForCurrentUser() {
        User current = user(10L, "Nguyễn Văn Tuấn");
        when(authenticatedUserService.getCurrentUser()).thenReturn(current);
        when(notificationRepository.markAllReadForUser(eq(10L), any(LocalDateTime.class))).thenReturn(4);

        int updated = service.markAllRead();
        assertThat(updated).isEqualTo(4);
        verify(notificationRepository).markAllReadForUser(eq(10L), any(LocalDateTime.class));
    }

    // ==================== 3. PENDING REMINDERS BY ROLE & SoD ====================

    @Test
    void getPendingReminders_makerSeesCalculateDisbursementCreateAndDispatch() {
        User maker = user(10L, "Nguyễn Văn Tuấn");
        when(rbacService.getPermissionsForUser(maker)).thenReturn(Set.of(
                "payroll:calculate",
                "disbursement:create",
                "payroll:export_unc"
        ));
        when(jdbc.queryForList(contains("WHERE tp.status = 'LOCKED'"))).thenReturn(List.of(
                Map.of("id", 3L, "month", 12, "year", 2026, "current_revision", 2)
        ));
        when(jdbc.queryForList(contains("WHERE r.state = 'APPROVED'"))).thenReturn(List.of(
                Map.of("id", 14L, "revision_number", 1, "month", 11, "year", 2026)
        ));
        when(jdbc.queryForList(contains("WHERE o.status = 'SIGNED'"))).thenReturn(List.of(
                Map.of("id", 21L, "order_code", "DISB-1-999", "month", 10, "year", 2026)
        ));

        PendingRemindersResponse res = service.getPendingReminders(maker);
        assertThat(res.totalPending()).isEqualTo(3);
        assertThat(res.items()).extracting(WorkflowNotificationDTO.PendingReminderItem::code)
                .containsExactly(
                        "PAYROLL_READY_TO_CALCULATE",
                        "DISBURSEMENT_AWAITING_CREATE",
                        "DISBURSEMENT_AWAITING_DISPATCH"
                );
        assertThat(res.items().get(0).actionUrl()).isEqualTo("/manager/payroll");
        assertThat(res.items().get(1).actionUrl()).isEqualTo("/manager/disbursements");
        assertThat(res.items().get(2).actionUrl()).isEqualTo("/manager/disbursements");
    }

    @Test
    void getPendingReminders_checkerSeesVerifyWithSoDAndBankReconcile() {
        User checker = user(11L, "Trần Thị Mai");
        when(rbacService.getPermissionsForUser(checker)).thenReturn(Set.of(
                "payroll:verify",
                "payroll:reconcile_paid"
        ));
        when(jdbc.queryForList(contains("WHERE r.state = 'CALCULATED'"), eq(11L))).thenReturn(List.of(
                Map.of("id", 15L, "revision_number", 2, "month", 11, "year", 2026)
        ));
        when(jdbc.queryForList(contains("EXPORTED_PENDING_RECONCILIATION"))).thenReturn(List.of(
                Map.of("id", 22L, "order_code", "DISB-1-1000", "month", 11, "year", 2026)
        ));

        PendingRemindersResponse res = service.getPendingReminders(checker);
        assertThat(res.totalPending()).isEqualTo(2);
        assertThat(res.items()).extracting(WorkflowNotificationDTO.PendingReminderItem::code)
                .containsExactly("PAYROLL_AWAITING_VERIFY", "DISBURSEMENT_AWAITING_RECONCILE");
        verify(jdbc).queryForList(contains("r.maker_id <> ?"), eq(11L));
    }

    @Test
    void getPendingReminders_hrManagerSeesHrConfirmWithSoDAndOpenTimesheet() {
        User hr = user(19L, "Đặng Hồng Nhung");
        when(rbacService.getPermissionsForUser(hr)).thenReturn(Set.of(
                "payroll:hr_confirm",
                "timesheet:lock_company"
        ));
        when(jdbc.queryForList(contains("WHERE r.state = 'VERIFIED'"), eq(19L), eq(19L))).thenReturn(List.of(
                Map.of("id", 16L, "revision_number", 1, "month", 11, "year", 2026)
        ));
        when(jdbc.queryForList(contains("WHERE status IN ('OPEN', 'REOPENED')"))).thenReturn(List.of(
                Map.of("id", 4L, "month", 12, "year", 2026, "status", "OPEN")
        ));

        PendingRemindersResponse res = service.getPendingReminders(hr);
        assertThat(res.totalPending()).isEqualTo(2);
        assertThat(res.items()).extracting(WorkflowNotificationDTO.PendingReminderItem::code)
                .containsExactly("PAYROLL_AWAITING_HR_CONFIRM", "TIMESHEET_OPEN");
        verify(jdbc).queryForList(contains("r.checker_id <> ?"), eq(19L), eq(19L));
    }

    @Test
    void getPendingReminders_ceoSeesApprovePayrollAndSignDisbursementWithSoD() {
        User ceo = user(2L, "Nguyễn Minh Anh");
        when(rbacService.getPermissionsForUser(ceo)).thenReturn(Set.of(
                "payroll:approve",
                "disbursement:sign_approve"
        ));
        when(jdbc.queryForList(contains("WHERE r.state = 'HR_CONFIRMED'"), eq(2L), eq(2L), eq(2L))).thenReturn(List.of(
                Map.of("id", 17L, "revision_number", 1, "month", 11, "year", 2026)
        ));
        when(jdbc.queryForList(contains("WHERE o.status = 'DRAFT'"), eq(2L))).thenReturn(List.of(
                Map.of("id", 25L, "order_code", "DISB-1-2026", "total_amount", 227000000L, "month", 11, "year", 2026)
        ));

        PendingRemindersResponse res = service.getPendingReminders(ceo);
        assertThat(res.totalPending()).isEqualTo(2);
        assertThat(res.items()).extracting(WorkflowNotificationDTO.PendingReminderItem::code)
                .containsExactly("PAYROLL_AWAITING_APPROVE", "DISBURSEMENT_AWAITING_SIGN");
        verify(jdbc).queryForList(contains("r.hr_confirmer_id <> ?"), eq(2L), eq(2L), eq(2L));
        verify(jdbc).queryForList(contains("o.created_by_user_id <> ?"), eq(2L));
    }

    @Test
    void getPendingReminders_managerSeesPendingRequestsAndRemoteAttendanceExcludingSelf() {
        User manager = user(5L, "Trần Quốc Bảo");
        when(rbacService.getPermissionsForUser(manager)).thenReturn(Set.of(
                "leave:approve",
                "attendance:approve_remote"
        ));
        when(dataScopeService.visibleUserIds("leave:approve")).thenReturn(new LinkedHashSet<>(List.of(5L, 20L, 21L)));
        when(dataScopeService.visibleUserIds("attendance:approve_remote")).thenReturn(new LinkedHashSet<>(List.of(5L, 20L)));
        when(jdbc.queryForObject(contains("FROM employee_requests"), eq(Long.class), eq(20L), eq(21L))).thenReturn(3L);
        when(jdbc.queryForObject(contains("FROM attendances"), eq(Long.class), eq(20L))).thenReturn(2L);

        PendingRemindersResponse res = service.getPendingReminders(manager);
        assertThat(res.totalPending()).isEqualTo(2);
        assertThat(res.items()).extracting(WorkflowNotificationDTO.PendingReminderItem::code)
                .containsExactly("PENDING_EMPLOYEE_REQUESTS", "PENDING_REMOTE_ATTENDANCE");
        assertThat(res.items().get(0).title()).contains("3 đơn");
        assertThat(res.items().get(1).title()).contains("2 lượt");
    }

    @Test
    void getPendingReminders_regularEmployeeWithNoApprovalPermsGetsEmptyWithoutQueries() {
        User emp = user(30L, "Lê Minh Khôi");
        when(rbacService.getPermissionsForUser(emp)).thenReturn(Set.of("attendance:checkin", "leave:create"));

        PendingRemindersResponse res = service.getPendingReminders(emp);
        assertThat(res.totalPending()).isZero();
        assertThat(res.items()).isEmpty();
        verifyNoInteractions(jdbc);
    }

    // ==================== 4. NEXT OWNERS & CHATBOT TOOL ====================

    @Test
    void findActiveUserNamesWithPermission_excludesSoDUsersAndFormatsJobTitle() {
        Map<String, Object> row1 = new LinkedHashMap<>();
        row1.put("id", 10L);
        row1.put("full_name", "Nguyễn Văn Tuấn");
        row1.put("job_title", "Chuyên viên tiền lương");
        Map<String, Object> row2 = new LinkedHashMap<>();
        row2.put("id", 2L);
        row2.put("full_name", "Nguyễn Minh Anh");
        row2.put("job_title", "Tổng Giám đốc");
        when(jdbc.queryForList(contains("u.full_name, u.job_title"), eq("disbursement:sign_approve")))
                .thenReturn(List.of(row1, row2));

        List<String> names = service.findActiveUserNamesWithPermission("disbursement:sign_approve", List.of(10L));
        assertThat(names).containsExactly("Nguyễn Minh Anh (Tổng Giám đốc)");
    }

    @Test
    void pendingRemindersTool_reportsMyRemindersAndPayrollPipelineAcrossStages() throws Exception {
        ChatbotQuerySupport support = new ChatbotQuerySupport(objectMapper);
        PendingRemindersTool tool = new PendingRemindersTool(support);
        ReflectionTestUtils.setField(tool, "notificationService", service);
        ReflectionTestUtils.setField(tool, "jdbc", jdbc);

        User tuan = user(10L, "Nguyễn Văn Tuấn");
        when(rbacService.getPermissionsForUser(tuan)).thenReturn(Set.of("disbursement:create"));
        when(jdbc.queryForList(contains("WHERE r.state = 'APPROVED'"))).thenReturn(List.of(
                Map.of("id", 14L, "revision_number", 1, "month", 11, "year", 2026)
        ));

        // Pipeline lookup for month 11/2026: LOCKED -> APPROVED -> no order yet
        when(jdbc.queryForList(contains("FROM timesheet_periods WHERE month = ? AND year = ?"), eq(11), eq(2026)))
                .thenReturn(List.of(Map.of("id", 1L, "status", "LOCKED", "current_revision", 5)));
        Map<String, Object> revRow = new LinkedHashMap<>();
        revRow.put("id", 14L);
        revRow.put("revision_number", 1);
        revRow.put("state", "APPROVED");
        revRow.put("maker_id", 10L);
        revRow.put("checker_id", 11L);
        revRow.put("hr_confirmer_id", 19L);
        revRow.put("approver_id", 2L);
        when(jdbc.queryForList(contains("FROM payroll_revisions r"), eq(1L)))
                .thenReturn(List.of(revRow));
        when(jdbc.queryForList(contains("FROM bank_disbursement_orders WHERE payroll_revision_id = ?"), eq(14L)))
                .thenReturn(List.of());
        when(jdbc.queryForList(contains("u.full_name, u.job_title"), eq("disbursement:create")))
                .thenReturn(List.of(Map.of("id", 10L, "full_name", "Nguyễn Văn Tuấn", "job_title", "Chuyên viên tiền lương")));

        ToolExecutionContext ctx = new ToolExecutionContext(tuan, LocalDate.of(2026, 12, 26), Set.of(), null, "lương tháng 11 chờ ai");
        String rawJson = tool.execute(ctx, Map.of("month", 11, "year", 2026));
        JsonNode root = objectMapper.readTree(rawJson);

        assertThat(root.path("status").asText()).isEqualTo("OK");
        assertThat(root.path("totalPendingForMe").asInt()).isEqualTo(1);
        assertThat(root.path("myPendingReminders").get(0).path("code").asText()).isEqualTo("DISBURSEMENT_AWAITING_CREATE");
        assertThat(root.path("payrollPipelineStatus").path("stage").asText()).isEqualTo("AWAITING_DISBURSEMENT_CREATE");
        assertThat(root.path("payrollPipelineStatus").path("nextOwners").get(0).asText())
                .isEqualTo("Nguyễn Văn Tuấn (Chuyên viên tiền lương)");

        // Stage 2: Order DRAFT created by #10 -> AWAITING_DISBURSEMENT_SIGN, nextOwners excludes #10
        when(jdbc.queryForList(contains("FROM bank_disbursement_orders WHERE payroll_revision_id = ?"), eq(14L)))
                .thenReturn(List.of(Map.of("id", 88L, "order_code", "DISB-1-88", "status", "DRAFT", "created_by_user_id", 10L)));
        when(jdbc.queryForList(contains("u.full_name, u.job_title"), eq("disbursement:sign_approve")))
                .thenReturn(List.of(Map.of("id", 2L, "full_name", "Nguyễn Minh Anh", "job_title", "Tổng Giám đốc")));

        String rawJsonDraft = tool.execute(ctx, Map.of("month", 11, "year", 2026));
        JsonNode rootDraft = objectMapper.readTree(rawJsonDraft);
        assertThat(rootDraft.path("payrollPipelineStatus").path("stage").asText()).isEqualTo("AWAITING_DISBURSEMENT_SIGN");
        assertThat(rootDraft.path("payrollPipelineStatus").path("disbursementOrderCode").asText()).isEqualTo("DISB-1-88");
        assertThat(rootDraft.path("payrollPipelineStatus").path("nextOwners").get(0).asText())
                .isEqualTo("Nguyễn Minh Anh (Tổng Giám đốc)");

        // Stage 3: Revision PAID -> COMPLETED_PAID
        revRow.put("state", "PAID");
        String rawJsonPaid = tool.execute(ctx, Map.of("month", 11, "year", 2026));
        JsonNode rootPaid = objectMapper.readTree(rawJsonPaid);
        assertThat(rootPaid.path("payrollPipelineStatus").path("stage").asText()).isEqualTo("COMPLETED_PAID");
    }
}
