package com.attendance.controller;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.model.Shift;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real repositories/Hibernate: mocking the query would miss the String-to-enum regression. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PendingApprovalReadIntegrationTest {
    private static final Date TARGET_DATE = Date.valueOf("2026-11-04");

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager entityManager;
    @Autowired private EmployeeRequestRepository requests;
    @MockBean private DataScopeService dataScopeService;

    private User applicant;
    private User otherApplicant;
    private Shift shift;

    @BeforeEach
    void setUp() {
        User manager = persistUser("manager@pending-test.invalid", "Synthetic Manager");
        Department department = Department.builder().departmentCode("PENDING_TEST")
                .departmentName("Synthetic Department").manager(manager).build();
        entityManager.persist(department);
        manager.setDepartmentEntity(department);
        applicant = persistUser("applicant@pending-test.invalid", "Synthetic Applicant");
        applicant.setDepartmentEntity(department);
        applicant.setFaceEncoding("synthetic-face-should-not-leak");
        applicant.setBankAccountNumber("synthetic-bank-should-not-leak");
        otherApplicant = persistUser("other@pending-test.invalid", "Outside Scope");
        shift = Shift.builder().shiftCode("PENDING_TEST").shiftName("Synthetic Shift")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        entityManager.persist(shift);
        when(dataScopeService.visibleUserIds("correction:approve")).thenReturn(Set.of(applicant.getId()));
        when(dataScopeService.canAccessUser(anyLong(), eq("shift:swap_approve")))
                .thenAnswer(invocation -> applicant.getId().equals(invocation.getArgument(0)));
    }

    @Test
    void repositoriesBindEnumAndOnlyReturnPendingInTheRequestedScope() {
        EmployeeRequest pendingShift = persistShift(applicant, ApprovalStatus.PENDING, 1);
        persistShift(applicant, ApprovalStatus.APPROVED, 2);
        EmployeeRequest pending = persistCorrection(applicant, ApprovalStatus.PENDING, 1);
        EmployeeRequest outside = persistCorrection(otherApplicant, ApprovalStatus.PENDING, 2);
        persistCorrection(applicant, ApprovalStatus.APPROVED, 3);
        entityManager.flush();
        entityManager.clear();

        assertThat(requests.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.SHIFT_CHANGE, ApprovalStatus.PENDING))
                .extracting(EmployeeRequest::getId).containsExactly(pendingShift.getId());
        assertThat(requests.findByRequestTypeAndStatusOrderByCreatedAtDesc(
                EmployeeRequestType.ATTENDANCE_CORRECTION, ApprovalStatus.PENDING))
                .extracting(EmployeeRequest::getId).containsExactly(outside.getId(), pending.getId());
        assertThat(requests.findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
                EmployeeRequestType.ATTENDANCE_CORRECTION, ApprovalStatus.PENDING, Set.of(applicant.getId())))
                .extracting(EmployeeRequest::getId).containsExactly(pending.getId());
        assertThat(requests.findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
                EmployeeRequestType.ATTENDANCE_CORRECTION, ApprovalStatus.PENDING, Set.of())).isEmpty();
    }

    @Test
    @WithMockUser(authorities = "shift:swap_approve")
    void shiftQueueReturnsOnlyPendingRequestsVisibleForThePermission() throws Exception {
        EmployeeRequest pending = persistShift(applicant, ApprovalStatus.PENDING, 1);
        persistShift(applicant, ApprovalStatus.APPROVED, 2);
        persistShift(otherApplicant, ApprovalStatus.PENDING, 3);
        entityManager.flush();

        mockMvc.perform(get("/api/v1/shift-requests/pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(pending.getId()))
                .andExpect(jsonPath("$.data[0].userId").value(applicant.getId()))
                .andExpect(jsonPath("$.data[0].status").value("PENDING"));
    }

    @Test
    @WithMockUser(authorities = "correction:approve")
    void correctionQueueSerializesCyclicFixtureAndPreservesApplicantIdentity() throws Exception {
        EmployeeRequest pending = persistCorrection(applicant, ApprovalStatus.PENDING, 1);
        persistCorrection(applicant, ApprovalStatus.APPROVED, 2);
        persistCorrection(otherApplicant, ApprovalStatus.PENDING, 3);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/v1/corrections/pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(pending.getId()))
                .andExpect(jsonPath("$.data[0].user.id").value(applicant.getId()))
                .andExpect(jsonPath("$.data[0].user.fullName").value("Synthetic Applicant"))
                .andExpect(jsonPath("$.data[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data[0].attendance.id").value(pending.getAttendance().getId()))
                .andExpect(jsonPath("$.data[0].user.departmentEntity").doesNotExist())
                .andExpect(jsonPath("$.data[0].user.faceEncoding").doesNotExist())
                .andExpect(jsonPath("$.data[0].user.bankAccountNumber").doesNotExist())
                .andExpect(jsonPath("$.data[0].attendance.user").doesNotExist());
    }

    @Test
    @WithMockUser(authorities = "correction:approve")
    void correctionQueueReturnsEmptyWhenNoVisibleUsersAreGranted() throws Exception {
        persistCorrection(applicant, ApprovalStatus.PENDING, 1);
        entityManager.flush();
        when(dataScopeService.visibleUserIds("correction:approve")).thenReturn(Set.of());
        mockMvc.perform(get("/api/v1/corrections/pending"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @WithMockUser(authorities = "correction:approve")
    void correctionQueueReturnsEmptyWhenVisibleRequestsAreAlreadyApproved() throws Exception {
        persistCorrection(applicant, ApprovalStatus.APPROVED, 1);
        entityManager.flush();
        mockMvc.perform(get("/api/v1/corrections/pending"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @WithMockUser(authorities = "leave:read_own")
    void correctionQueueRejectsMissingApprovalAuthority() throws Exception {
        mockMvc.perform(get("/api/v1/corrections/pending")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "leave:read_own")
    void shiftQueuePreservesExistingEmptyResultForMissingScope() throws Exception {
        persistShift(applicant, ApprovalStatus.PENDING, 1);
        entityManager.flush();
        when(dataScopeService.canAccessUser(anyLong(), eq("shift:swap_approve"))).thenReturn(false);
        mockMvc.perform(get("/api/v1/shift-requests/pending"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void bothQueuesRejectAnonymousRequests() throws Exception {
        for (String path : List.of("/api/v1/shift-requests/pending", "/api/v1/corrections/pending")) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
    }

    private User persistUser(String email, String fullName) {
        User user = User.builder().email(email).fullName(fullName).status(AccountStatus.ACTIVE).build();
        entityManager.persist(user);
        return user;
    }

    private EmployeeRequest persistShift(User user, ApprovalStatus status, int order) {
        EmployeeRequestPayload.ShiftChangePayload payload = new EmployeeRequestPayload.ShiftChangePayload(
                null, null, shift.getId(), shift.getShiftName(),
                shift.getId(), shift.getShiftName(), EmployeeRequestPayload.formatShiftTime(shift),
                null, false, null, null, null, null);
        EmployeeRequest request = EmployeeRequest.builder()
                .user(user)
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(TARGET_DATE)
                .endDate(TARGET_DATE)
                .status(status)
                .reason("Synthetic reason")
                .payloadJson(EmployeeRequestPayload.toJson(payload))
                .createdAt(createdAt(order))
                .build();
        entityManager.persist(request);
        return request;
    }

    private EmployeeRequest persistCorrection(User user, ApprovalStatus status, int order) {
        Attendance attendance = Attendance.builder().user(user).date(TARGET_DATE).build();
        entityManager.persist(attendance);
        EmployeeRequest correction = EmployeeRequest.builder()
                .user(user)
                .requestType(EmployeeRequestType.ATTENDANCE_CORRECTION)
                .attendance(attendance)
                .startDate(TARGET_DATE)
                .endDate(TARGET_DATE)
                .status(status)
                .reason("Synthetic reason")
                .payloadJson(EmployeeRequestPayload.toJson(EmployeeRequestPayload.AttendanceCorrectionPayload.empty()))
                .createdAt(createdAt(order))
                .build();
        entityManager.persist(correction);
        return correction;
    }

    private Timestamp createdAt(int order) {
        return Timestamp.valueOf("2026-11-04 08:00:0" + order);
    }
}
