package com.attendance.module.schedule.controller;

import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.dto.ShiftDefinitionRequest;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.AuthenticatedUserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShiftControllerTest {
    @Mock private ShiftRepository shiftRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private AuthenticatedUserService authenticatedUserService;
    @InjectMocks private ShiftController controller;

    @Test
    void createShiftGeneratesRequiredTechnicalCodeWhenFormOmitsIt() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(User.builder().email("operator@test.local").build());
        when(shiftRepository.save(any(Shift.class))).thenAnswer(invocation -> {
            Shift shift = invocation.getArgument(0);
            shift.setId(7L);
            return shift;
        });

        controller.createShift(new ShiftDefinitionRequest(" Ca sáng ", LocalTime.of(8, 0), LocalTime.of(17, 0)));

        ArgumentCaptor<Shift> captor = ArgumentCaptor.forClass(Shift.class);
        verify(shiftRepository).save(captor.capture());
        assertThat(captor.getValue().getShiftCode()).startsWith("SHIFT_").hasSize(38);
        assertThat(captor.getValue().getShiftName()).isEqualTo("Ca sáng");
    }
}
