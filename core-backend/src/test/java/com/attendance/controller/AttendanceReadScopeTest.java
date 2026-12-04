package com.attendance.controller;

import com.attendance.module.system.controller.ReportController;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.attendance.repository.AttendanceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.sql.Date;
import java.util.Set;
import java.util.List;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.attendance.model.Attendance;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceReadScopeTest {
    @Mock DataScopeService scope;
    @Mock AttendanceRepository attendance;
    @InjectMocks ReportController controller;

    @Test void scopedGrantIsUsedAndForeignFilterCannotExpandIt() {
        when(scope.visibleUserIds(anyString())).thenAnswer(call ->
                "attendance:read_scope".equals(call.getArgument(0)) ? Set.of(1L,2L) : Set.of());
        controller.getDailyAttendances("2026-11-03", null, null, null);
        verify(attendance).findByDateAndUserIdIn(Date.valueOf("2026-11-03"), Set.of(1L,2L));
        clearInvocations(attendance);
        controller.getDailyAttendances("2026-11-03", null, null, 9L);
        verifyNoInteractions(attendance);
    }

    @Test void shiftFilterUsesRecordedShiftInsteadOfUserDefault() {
        when(scope.visibleUserIds(anyString())).thenAnswer(call ->
                "attendance:read_scope".equals(call.getArgument(0)) ? Set.of(1L) : Set.of());
        Shift workedShift = new Shift();
        workedShift.setId(5L);
        User user = User.builder().id(1L).fullName("QA").build();
        Attendance record = Attendance.builder().id(2L).user(user).shift(workedShift)
                .date(Date.valueOf("2026-11-03")).build();
        when(attendance.findByDateAndUserIdIn(Date.valueOf("2026-11-03"), Set.of(1L)))
                .thenReturn(List.of(record));
        assertEquals(1, controller.getDailyAttendances("2026-11-03", null, "5", null).getData().size());
        assertTrue(controller.getDailyAttendances("2026-11-03", null, "6", null).getData().isEmpty());
    }
}
