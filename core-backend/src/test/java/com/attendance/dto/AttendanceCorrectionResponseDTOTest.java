package com.attendance.dto;

import com.attendance.enums.ApprovalStatus;
import com.attendance.module.attendance.dto.AttendanceCorrectionResponseDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceCorrection;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.sql.Date;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AttendanceCorrectionResponseDTOTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void projectsCyclicEntitiesWithoutExposingUserOrAttendanceInternals() throws Exception {
        User manager = User.builder().id(10L).fullName("Synthetic Manager").build();
        Department department = Department.builder()
                .id(20L).departmentName("Synthetic Department").manager(manager).build();
        manager.setDepartmentEntity(department);
        User applicant = User.builder().id(30L).fullName("Synthetic Applicant")
                .password("synthetic-secret").faceEncoding("synthetic-face")
                .bankAccountNumber("synthetic-bank").baseSalary(123L).build();
        applicant.setDepartmentEntity(department);
        Attendance attendance = Attendance.builder().id(40L).user(applicant)
                .date(Date.valueOf("2026-11-04")).actualIp("synthetic-private-ip")
                .snapshotBase64("synthetic-snapshot").build();
        AttendanceCorrection correction = AttendanceCorrection.builder()
                .id(50L).user(applicant).attendance(attendance).approver(manager)
                .targetDate(attendance.getDate()).reason("Synthetic reason")
                .status(ApprovalStatus.PENDING).build();

        // This graph really is cyclic; DTO serialization must not walk those links.
        assertSame(department, manager.getDepartmentEntity().getManager().getDepartmentEntity());

        String json = mapper.writeValueAsString(AttendanceCorrectionResponseDTO.fromEntity(correction));
        JsonNode body = mapper.readTree(json);
        assertEquals(50L, body.path("id").asLong());
        assertEquals(30L, body.path("user").path("id").asLong());
        assertEquals("Synthetic Applicant", body.path("user").path("fullName").asText());
        assertEquals(10L, body.path("approver").path("id").asLong());
        assertEquals(40L, body.path("attendance").path("id").asLong());
        assertEquals("PENDING", body.path("status").asText());
        assertEquals(Set.of("id", "fullName"), fieldNames(body.path("user")));
        assertEquals(Set.of("id", "fullName"), fieldNames(body.path("approver")));
        assertEquals(Set.of("id", "date", "checkInTime", "checkOutTime"), fieldNames(body.path("attendance")));
        for (String privateValue : Set.of("synthetic-secret", "synthetic-face", "synthetic-bank",
                "synthetic-private-ip", "synthetic-snapshot")) {
            assertFalse(json.contains(privateValue));
        }
        assertFalse(json.contains("departmentEntity"));
        assertFalse(json.contains("baseSalary"));
    }

    @Test
    void handlesMissingLegacyRelationsAndStatusWithoutDereferencingThem() throws Exception {
        AttendanceCorrection correction = AttendanceCorrection.builder().id(50L).status(null).build();
        JsonNode body = mapper.readTree(mapper.writeValueAsString(
                AttendanceCorrectionResponseDTO.fromEntity(correction)));
        assertTrue(body.path("user").isNull());
        assertTrue(body.path("attendance").isNull());
        assertTrue(body.path("approver").isNull());
        assertTrue(body.path("status").isNull());
        assertNull(AttendanceCorrectionResponseDTO.fromEntity(null));
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> fields = new HashSet<>();
        node.fieldNames().forEachRemaining(fields::add);
        return fields;
    }
}
