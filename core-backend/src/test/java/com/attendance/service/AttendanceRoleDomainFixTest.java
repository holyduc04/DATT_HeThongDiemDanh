package com.attendance.service;

import com.attendance.module.auth.service.RoleDomainPermissionPolicy;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.Department;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.dto.RemoteAttendanceResponseDTO;
import com.attendance.module.attendance.dto.AttendanceCorrectionResponseDTO;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class AttendanceRoleDomainFixTest {
    @Test void scopesFollowRoleDomainAndAppointment() {
        for (String domain : Set.of("HR", "TECH", "PAYROLL", "BUSINESS")) {
            var grants = RoleDomainPermissionPolicy.attendanceGrants("ROLE_MANAGER", domain, 1);
            assertTrue(grants.contains(new RoleDomainPermissionPolicy.Grant("attendance:approve_remote", "SCOPE_DEPT_DIRECT")));
            assertTrue(grants.contains(new RoleDomainPermissionPolicy.Grant("attendance:read_scope",
                    domain.equals("HR") ? "SCOPE_TENANT" : "SCOPE_DEPT_DIRECT")));
            for (String role : Set.of("ROLE_STAFF", "ROLE_INTERN", "ROLE_ADMIN"))
                assertTrue(RoleDomainPermissionPolicy.attendanceGrants(role, domain, 1).isEmpty());
        }
        assertTrue(RoleDomainPermissionPolicy.attendanceGrants("ROLE_DIRECTOR", "BUSINESS", 1)
                .contains(new RoleDomainPermissionPolicy.Grant("attendance:approve_remote", "SCOPE_ASSIGNED_BRANCH")));
        assertTrue(RoleDomainPermissionPolicy.attendanceGrants("ROLE_DIRECTOR", "GENERAL", 2)
                .contains(new RoleDomainPermissionPolicy.Grant("attendance:approve_remote", "SCOPE_TENANT")));
        assertTrue(RoleDomainPermissionPolicy.attendanceGrants("ROLE_DIRECTOR", "HR", 2).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.attendanceGrants("ROLE_MANAGER", "BUSINESS", 0).isEmpty());
    }

    @Test void responsesRemainBoundedWithCircularEntityGraph() throws Exception {
        User user = User.builder().id(1L).fullName("QA").citizenId("PRIVATE").build();
        Department department = new Department();
        department.setManager(user);
        user.setDepartmentEntity(department);
        Attendance attendance = Attendance.builder().id(2L).user(user).build();
        EmployeeRequest correction = EmployeeRequest.builder()
                .id(3L)
                .user(user)
                .requestType(EmployeeRequestType.ATTENDANCE_CORRECTION)
                .attendance(attendance)
                .payloadJson(EmployeeRequestPayload.toJson(
                        EmployeeRequestPayload.AttendanceCorrectionPayload.empty()))
                .build();
        ObjectMapper mapper = new ObjectMapper();
        for (Object dto : new Object[]{RemoteAttendanceResponseDTO.fromEntity(attendance), AttendanceCorrectionResponseDTO.fromEntity(correction)}) {
            String json = mapper.writeValueAsString(dto);
            assertTrue(json.length() < 1000);
            assertFalse(json.contains("PRIVATE"));
            assertFalse(json.contains("departmentEntity"));
            assertEquals(1L, mapper.readTree(json).at("/user/id").asLong());
        }
    }
}
