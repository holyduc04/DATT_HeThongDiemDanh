package com.attendance.module.chatbot.engine.context;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.meta.PendingApiDraftStore;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.chatbot.engine.tool.LeaveQueryTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConversationEntityMemoryTest {

    @Test
    @DisplayName("MEMORY: Lưu trữ và cô lập ngữ cảnh theo từng requesterUserId")
    void shouldIsolateContextPerRequesterUserId() {
        ConversationEntityMemory memory = new ConversationEntityMemory();

        EntityRef userA = EntityRef.user(10L, "Nguyễn Văn A");
        EntityRef deptTech = EntityRef.department(100L, "Phòng Kỹ thuật");
        EntityRef branchHn = EntityRef.branch(1000L, "Chi nhánh Hà Nội");
        List<String> projs1 = List.of("PAYROLL.baseSalary");

        EntityRef userB = EntityRef.user(20L, "Trần Thị B");
        EntityRef deptHr = EntityRef.department(200L, "Phòng Nhân sự");
        List<String> projs2 = List.of("LEAVE.balance");

        memory.recordTurn(1L, List.of(userA), deptTech, branchHn, projs1);
        memory.recordTurn(2L, List.of(userB), deptHr, null, projs2);

        var snap1 = memory.getSnapshot(1L);
        assertTrue(snap1.isPresent());
        assertEquals(List.of(userA), snap1.get().resolvedUsers());
        assertEquals(deptTech, snap1.get().resolvedDepartment());
        assertEquals(branchHn, snap1.get().resolvedBranch());
        assertEquals(projs1, snap1.get().projections());

        var snap2 = memory.getSnapshot(2L);
        assertTrue(snap2.isPresent());
        assertEquals(List.of(userB), snap2.get().resolvedUsers());
        assertEquals(deptHr, snap2.get().resolvedDepartment());
        assertNull(snap2.get().resolvedBranch());
        assertEquals(projs2, snap2.get().projections());
    }

    @Test
    @DisplayName("MEMORY: Tự động hết hạn và xóa ngữ cảnh khi vượt quá TTL 15 phút")
    void shouldExpireSnapshotAfter15MinutesTtl() {
        Instant t0 = Instant.parse("2026-11-06T08:00:00Z");
        Clock baseClock = Clock.fixed(t0, ZoneId.of("UTC"));
        ConversationEntityMemory memory = new ConversationEntityMemory(baseClock);

        EntityRef userA = EntityRef.user(10L, "Nguyễn Văn A");
        memory.recordTurn(1L, List.of(userA), null, null, List.of("ATTENDANCE.checkinTime"));

        // Sau 14 phút: vẫn còn hiệu lực
        memory.setClock(Clock.offset(baseClock, Duration.ofMinutes(14)));
        assertTrue(memory.getSnapshot(1L).isPresent(), "Sau 14 phút ngữ cảnh vẫn phải còn hiệu lực");

        // Sau 16 phút (> 15 phút TTL): tự động hết hạn và trả về Optional.empty()
        memory.setClock(Clock.offset(baseClock, Duration.ofMinutes(16)));
        assertTrue(memory.getSnapshot(1L).isEmpty(), "Sau 16 phút ngữ cảnh phải tự động hết hạn");
    }

    @Test
    @DisplayName("MEMORY: Hỗ trợ clear theo user và clearAll")
    void shouldClearContextCleanly() {
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.recordTurn(1L, List.of(EntityRef.user(10L, "A")), null, null, List.of());
        memory.recordTurn(2L, List.of(EntityRef.user(20L, "B")), null, null, List.of());

        memory.clear(1L);
        assertTrue(memory.getSnapshot(1L).isEmpty());
        assertTrue(memory.getSnapshot(2L).isPresent());

        memory.clearAll();
        assertTrue(memory.getSnapshot(2L).isEmpty());
    }

    @Test
    @DisplayName("MEMORY: Persist và deserialize completedReadTools + precheckTargetDate qua focus_json của chat_conversations")
    void shouldPersistAndDeserializePrecheckStateAcrossTurns() throws Exception {
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-123");
        memory.recordPrecheckState(19L, Set.of("query_schedule", "query_leave"), "2027-01-15");

        var snap = memory.getSnapshot(19L).orElseThrow();
        assertEquals(Set.of("query_schedule", "query_leave"), snap.completedReadTools());
        assertEquals("2027-01-15", snap.precheckTargetDate());

        ObjectMapper om = new ObjectMapper().registerModule(new JavaTimeModule());
        String focusJson = om.writeValueAsString(snap);
        ConversationEntityMemory.TurnSnapshot restored =
                om.readValue(focusJson, ConversationEntityMemory.TurnSnapshot.class);

        assertEquals(Set.of("query_schedule", "query_leave"), restored.completedReadTools());
        assertEquals("2027-01-15", restored.precheckTargetDate());
    }

    @Test
    @DisplayName("DRAFT_STORE: findForUser giữ nguyên draft khi API trả lỗi 4xx; chỉ remove mới xóa draft")
    void pendingApiDraftStoreKeepsDraftUntilExplicitRemove() {
        PendingApiDraftStore store = new PendingApiDraftStore();
        var saved = store.save(19L, "create_leave_request", "Đơn xin nghỉ phép",
                "POST", "/api/v1/leaves/submit-leave", false, Map.of("startDate", "2026-12-24"));

        // Lần đọc 1 & 2 (tương ứng sau lỗi 4xx) -> draft vẫn còn nguyên
        assertTrue(store.findForUser(saved.draftId(), 19L).isPresent());
        assertTrue(store.findForUser(saved.draftId(), 19L).isPresent());
        // Sai userId -> chặn tuyệt đối
        assertTrue(store.findForUser(saved.draftId(), 99L).isEmpty());

        // Chỉ sau khi 2xx gọi remove -> draft mới bị xóa
        store.remove(saved.draftId());
        assertTrue(store.findForUser(saved.draftId(), 19L).isEmpty());
    }

    @Test
    @DisplayName("LEAVE_TOOL: Tra quỹ phép theo tham số year=2027 và hỗ trợ khoảng nghỉ vắt qua 2 năm (2026..2027)")
    void leaveQueryToolRespectsExplicitYearAndCrossYearBalance() {
        ChatbotQuerySupport support = mock(ChatbotQuerySupport.class);
        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        LeaveQueryTool tool = new LeaveQueryTool(support);
        ReflectionTestUtils.setField(tool, "annualLeaveService", annualLeaveService);

        User user = User.builder().id(19L).fullName("Đặng Hồng Nhung").build();
        when(support.asBoolean(true)).thenReturn(true);
        when(support.parsePositiveLong(null)).thenReturn(null);
        when(support.parsePositiveInt(2027)).thenReturn(2027);
        when(support.parseDate(null, null)).thenReturn(null);
        when(support.resolveTargetUser(any(), org.mockito.ArgumentMatchers.eq(true), any(), org.mockito.ArgumentMatchers.eq(user)))
                .thenReturn(java.util.Optional.of(user));
        when(support.canAccessPrivateUser(19L, user, "leave:read")).thenReturn(true);
        when(support.buildUserBrief(user)).thenReturn(Map.of("id", 19L, "fullName", "Đặng Hồng Nhung"));
        when(support.toJson(any())).thenAnswer(inv -> new ObjectMapper().writeValueAsString(inv.getArgument(0)));
        when(annualLeaveService.balance(19L, 2027)).thenReturn(new AnnualLeaveService.Balance(2027, 0, 12, 0, 0, 0, 12));

        ToolExecutionContext ctx = new ToolExecutionContext(user, LocalDate.of(2026, 12, 24), Set.of(), null);
        String json2027 = tool.execute(ctx, Map.of("self", true, "year", 2027));
        verify(annualLeaveService).balance(19L, 2027);
        assertTrue(json2027.contains("\"year\":2027"));
        assertTrue(json2027.contains("\"annualLeaveAvailableDays\":12.0"));

        // Khoảng nghỉ vắt qua 2 năm: 2026-12-30 -> 2027-01-03
        when(support.parsePositiveInt(null)).thenReturn(null);
        when(support.parseDate("2026-12-30", null)).thenReturn(LocalDate.of(2026, 12, 30));
        when(support.parseDate("2027-01-03", LocalDate.of(2026, 12, 30))).thenReturn(LocalDate.of(2027, 1, 3));
        when(annualLeaveService.balance(19L, 2026)).thenReturn(new AnnualLeaveService.Balance(2026, 0, 12, 0, 0, 12, 0));

        String jsonCross = tool.execute(ctx, Map.of("self", true, "startDate", "2026-12-30", "endDate", "2027-01-03"));
        assertTrue(jsonCross.contains("\"annualLeaveByYear\""));
        assertTrue(jsonCross.contains("\"2026\":0.0"));
        assertTrue(jsonCross.contains("\"2027\":12.0"));
    }
}
