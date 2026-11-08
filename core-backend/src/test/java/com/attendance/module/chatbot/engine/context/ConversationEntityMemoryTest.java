package com.attendance.module.chatbot.engine.context;

import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConversationEntityMemoryTest {

    @Test
    @DisplayName("MEMORY: Lưu trữ và cô lập ngữ cảnh theo từng requesterUserId")
    void shouldIsolateContextPerRequesterUserId() {
        ConversationEntityMemory memory = new ConversationEntityMemory();

        EntityRef userA = EntityRef.user(10L, "Nguyễn Văn A");
        EntityRef deptTech = EntityRef.department(100L, "Phòng Kỹ thuật");
        EntityRef branchHn = EntityRef.branch(1000L, "Chi nhánh Hà Nội");
        List<ProjectionClause> projs1 = List.of(ProjectionClause.ask(AttributeKey.BASE_SALARY));

        EntityRef userB = EntityRef.user(20L, "Trần Thị B");
        EntityRef deptHr = EntityRef.department(200L, "Phòng Nhân sự");
        List<ProjectionClause> projs2 = List.of(ProjectionClause.ask(AttributeKey.LEAVE_BALANCE));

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
        memory.recordTurn(1L, List.of(userA), null, null, List.of(ProjectionClause.ask(AttributeKey.CHECKIN_TIME)));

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
}
