package com.attendance.dto;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.dto.AttendanceCorrectionResponseDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.schedule.dto.ShiftChangeRequestDTO;
import com.attendance.module.schedule.model.Shift;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalTime;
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
                .bankAccountNumber("synthetic-bank").build();
        applicant.setDepartmentEntity(department);
        Attendance attendance = Attendance.builder().id(40L).user(applicant)
                .date(Date.valueOf("2026-11-04"))
                .snapshotBase64("synthetic-snapshot").build();
        EmployeeRequestPayload.AttendanceCorrectionPayload payload =
                new EmployeeRequestPayload.AttendanceCorrectionPayload(
                        "2026-11-04 08:00:00", null, manager.getId(), manager.getFullName(), null);
        EmployeeRequest correction = EmployeeRequest.builder()
                .id(50L).user(applicant).requestType(EmployeeRequestType.ATTENDANCE_CORRECTION)
                .attendance(attendance).startDate(attendance.getDate()).endDate(attendance.getDate())
                .reason("Synthetic reason").payloadJson(EmployeeRequestPayload.toJson(payload))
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
        EmployeeRequest correction = EmployeeRequest.builder()
                .id(50L)
                .requestType(EmployeeRequestType.ATTENDANCE_CORRECTION)
                .status(null)
                .build();
        JsonNode body = mapper.readTree(mapper.writeValueAsString(
                AttendanceCorrectionResponseDTO.fromEntity(correction)));
        assertTrue(body.path("user").isNull());
        assertTrue(body.path("attendance").isNull());
        assertTrue(body.path("approver").isNull());
        assertTrue(body.path("status").isNull());
        assertNull(AttendanceCorrectionResponseDTO.fromEntity(null));
    }

    @Test
    void shiftChangeRequestDtoProjectsPayloadAndDefaults() {
        User applicant = User.builder().id(11L).fullName("Peer A").employeeCode("NV011").department("IT").build();
        Shift reqShift = Shift.builder().id(2L).shiftName("Ca Chieu")
                .startTime(LocalTime.of(13, 0)).endTime(LocalTime.of(21, 0)).build();
        EmployeeRequestPayload.ShiftChangePayload payload = new EmployeeRequestPayload.ShiftChangePayload(
                22L, "Peer B", null, null,
                reqShift.getId(), reqShift.getShiftName(), EmployeeRequestPayload.formatShiftTime(reqShift),
                99L, true, "2026-11-04 09:15:00", 10L, "Manager", null);
        EmployeeRequest req = EmployeeRequest.builder()
                .id(70L).user(applicant).requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(Date.valueOf("2026-11-05")).endDate(Date.valueOf("2026-11-05"))
                .reason("Đổi ca").payloadJson(EmployeeRequestPayload.toJson(payload))
                .status(ApprovalStatus.APPROVED).build();

        ShiftChangeRequestDTO dto = ShiftChangeRequestDTO.fromEntity(req);
        assertNotNull(dto);
        assertEquals(70L, dto.getId());
        assertEquals(22L, dto.getTargetUserId());
        assertEquals("Peer B", dto.getTargetUserName());
        assertEquals("Mặc định", dto.getCurrentShiftName());
        assertEquals("Ca Chieu", dto.getRequestedShiftName());
        assertEquals("13:00 - 21:00", dto.getRequestedShiftTime());
        assertTrue(dto.getPeerAccepted());
        assertEquals(Timestamp.valueOf("2026-11-04 09:15:00"), dto.getPeerAcceptedAt());
        assertEquals("Manager", dto.getApproverName());
        assertEquals("APPROVED", dto.getStatus());
        assertNull(ShiftChangeRequestDTO.fromEntity(null));
    }

    @Test
    void employeeRequestPayloadParsesFormatsAndHandlesInvalidJson() {
        assertEquals(EmployeeRequestPayload.ShiftChangePayload.empty(),
                EmployeeRequestPayload.parseShiftChange("{not-json"));
        assertEquals(EmployeeRequestPayload.AttendanceCorrectionPayload.empty(),
                EmployeeRequestPayload.parseCorrection("{not-json"));
        assertEquals(Timestamp.valueOf("2026-11-04 08:30:00"),
                EmployeeRequestPayload.parseTimestamp("2026-11-04 08:30:00"));
        assertEquals(Timestamp.valueOf("2026-11-04 08:30:00"),
                EmployeeRequestPayload.parseTimestamp("2026-11-04T08:30:00"));
        assertNull(EmployeeRequestPayload.parseTimestamp("invalid"));
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> fields = new HashSet<>();
        node.fieldNames().forEachRemaining(fields::add);
        return fields;
    }
}
