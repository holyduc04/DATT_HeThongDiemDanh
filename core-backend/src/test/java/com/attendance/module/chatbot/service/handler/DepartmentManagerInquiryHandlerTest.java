package com.attendance.module.chatbot.service.handler;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.*;
import com.attendance.module.chatbot.dto.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DepartmentManagerInquiryHandlerTest {

    private DepartmentManagerInquiryHandler handler;
    private User manager;
    private User emp1;
    private User emp2;
    private Department dept;

    @BeforeEach
    void setUp() {
        handler = new DepartmentManagerInquiryHandler();

        manager = User.builder()
                .id(1L)
                .fullName("Trần Trưởng Phòng")
                .email("truongphong.tt@congty.com")
                .build();

        dept = Department.builder()
                .id(10L)
                .departmentName("Phòng Kỹ Thuật")
                .manager(manager)
                .build();

        manager.setDepartmentEntity(dept);

        emp1 = User.builder()
                .id(10L)
                .fullName("Nguyễn Văn A")
                .email("a.nv@congty.com")
                .build();

        emp2 = User.builder()
                .id(11L)
                .fullName("Lê Thị B")
                .email("b.lt@congty.com")
                .build();
    }

    private UserInquiryContext createContext(
            String msg,
            User actor,
            DepartmentManagementContext deptContext,
            Set<BusinessDomain> domains) {
        return new UserInquiryContext(
                msg,
                actor,
                domains != null ? domains : EnumSet.of(BusinessDomain.AUTH, BusinessDomain.ATTENDANCE),
                SubjectContext.forDepartmentTeam(actor, true),
                TemporalFactCheckContext.of(LocalDateTime.now(), Optional.empty(), Optional.of(LocalDate.now())),
                ShiftScheduleContext.empty(),
                AttendanceSummaryContext.empty(),
                LeaveSummaryContext.empty(),
                DirectoryDomainContext.empty(),
                PayrollSummaryContext.empty(),
                AdjustmentSummaryContext.empty(),
                deptContext,
                Collections.emptyList(),
                "",
                false,
                "",
                Collections.emptyMap()
        );
    }

    @Test
    @DisplayName("Department Manager: Inquires about absent / un-checked-in members")
    void testManagerInquiringAboutUncheckedInMembers() {
        DepartmentManagementContext deptContext = new DepartmentManagementContext(
                true,
                "Phòng Kỹ Thuật",
                List.of(emp1, emp2),
                10,
                8,
                3
        );

        UserInquiryContext context = createContext(
                "hôm nay phòng mình có những ai chưa điểm danh",
                manager,
                deptContext,
                EnumSet.of(BusinessDomain.AUTH, BusinessDomain.ATTENDANCE)
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("Phòng Kỹ Thuật"), "Phải nêu tên phòng ban");
        assertTrue(reply.contains("8 / 10"), "Phải nêu quân số có mặt");
        assertTrue(reply.contains("Nguyễn Văn A"), "Phải liệt kê tên người chưa điểm danh");
        assertTrue(reply.contains("Lê Thị B"), "Phải liệt kê tên người chưa điểm danh");
        assertTrue(reply.contains("3 đơn từ"), "Phải nêu số đơn chờ duyệt");
        assertFalse(reply.contains("ID:"), "CẤM hiển thị ID nhân viên theo Rule 9");
        assertFalse(reply.contains("Mã NV:"), "CẤM hiển thị ID nhân sự theo Rule 9");
    }

    @Test
    @DisplayName("Department Manager: All team members have checked in")
    void testManagerInquiringWhenAllMembersCheckedIn() {
        DepartmentManagementContext deptContext = new DepartmentManagementContext(
                true,
                "Phòng Kỹ Thuật",
                Collections.emptyList(),
                10,
                10,
                0
        );

        UserInquiryContext context = createContext(
                "hôm nay phòng mình có những ai chưa điểm danh",
                manager,
                deptContext,
                EnumSet.of(BusinessDomain.AUTH, BusinessDomain.ATTENDANCE)
        );

        assertTrue(handler.canHandle(context));
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("10 / 10"), "Phải báo đủ quân số 10/10");
        assertTrue(reply.contains("Toàn bộ nhân viên trong phòng ban đã hoàn thành điểm danh"), "Phải chúc mừng toàn bộ điểm danh");
    }

    @Test
    @DisplayName("Non-manager employee inquires about department: cannotHandle")
    void testNonManagerCannotHandle() {
        DepartmentManagementContext deptContext = DepartmentManagementContext.notManager();

        UserInquiryContext context = createContext(
                "hôm nay phòng mình có những ai chưa điểm danh",
                emp1,
                deptContext,
                EnumSet.of(BusinessDomain.AUTH, BusinessDomain.ATTENDANCE)
        );

        assertFalse(handler.canHandle(context), "Nhân viên thường không được xử lý qua DepartmentManagerInquiryHandler");
    }
}
