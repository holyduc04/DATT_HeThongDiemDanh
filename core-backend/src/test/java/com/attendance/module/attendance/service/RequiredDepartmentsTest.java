package com.attendance.module.attendance.service;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.enums.AccountStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
@ExtendWith(MockitoExtension.class)
class RequiredDepartmentsTest {
    @InjectMocks TimesheetService service;
    @Mock DepartmentRepository departments;
    @Mock JdbcTemplate jdbc;
    @Test void activeAndHistoricalDepartmentsRemainButEmptyInactiveDoesNotBlock() {
        when(departments.findAll()).thenReturn(List.of(
                Department.builder().id(1L).status(AccountStatus.ACTIVE).build(),
                Department.builder().id(2L).status(AccountStatus.INACTIVE).build(),
                Department.builder().id(3L).status(AccountStatus.INACTIVE).build()));
        when(jdbc.queryForList(anyString(),eq(Long.class),any(),any(),any(),any(),any())).thenReturn(List.of(2L));
        var result=service.requiredDepartments(TimesheetPeriod.builder().id(1L).month(10).year(2026).build());
        assertEquals(List.of(1L,2L),result.stream().map(Department::getId).toList());
    }
}
