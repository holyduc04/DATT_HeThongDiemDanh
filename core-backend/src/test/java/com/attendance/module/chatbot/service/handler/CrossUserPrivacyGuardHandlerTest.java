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
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CrossUserPrivacyGuardHandlerTest {

    private CrossUserPrivacyGuardHandler handler;
    private User manager;
    private User colleague;
    private User employee;
    private Department dept;

    @BeforeEach
    void setUp() {
        handler = new CrossUserPrivacyGuardHandler();

        manager = User.builder()
                .id(1L)
                .fullName("Nguyễn Văn Quản Lý")
                .email("quanly.nv@congty.com")
                .build();

        dept = Department.builder()
                .id(10L)
                .departmentName("Phòng Kỹ thuật")
                .manager(manager)
                .build();

        colleague = User.builder()
                .id(99L)
                .fullName("Lê Đồng Nghiệp")
                .email("dongnghiep.le@congty.com")
                .departmentEntity(dept)
                .build();

        employee = User.builder()
                .id(50L)
                .fullName("Trần Nhân Viên")
                .email("nhanvien.tt@congty.com")
                .departmentEntity(dept)
                .build();
    }

    private UserInquiryContext createContext(
            String msg,
            User actor,
            SubjectContext subject,
            Set<BusinessDomain> domains) {
        return new UserInquiryContext(
                msg,
                actor,
                domains != null ? domains : EnumSet.of(BusinessDomain.ATTENDANCE),
                subject,
                TemporalFactCheckContext.of(LocalDateTime.now(), Optional.empty(), Optional.of(LocalDate.now())),
                ShiftScheduleContext.empty(),
                AttendanceSummaryContext.empty(),
                LeaveSummaryContext.empty(),
                new DirectoryDomainContext(
                        "Trần Nhân Viên",
                        "nhanvien.tt@congty.com",
                        dept.getDepartmentName(),
                        manager.getFullName(),
                        manager.getEmail(),
                        Collections.emptyList(),
                        DirectoryDomainContext.DepartmentHeadcountSummary.notManager()
                ),
                PayrollSummaryContext.empty(),
                AdjustmentSummaryContext.empty(),
                DepartmentManagementContext.notManager(),
                Collections.emptyList(),
                "",
                true,
                "Không có quyền tra cứu dữ liệu chấm công của người khác",
                Collections.emptyMap()
        );
    }

    @Test
    @DisplayName("Cross-user privacy: Employee asks if their direct manager has checked in -> Denied + Manager contact")
    void testEmployeeInquiringAboutDirectManagerAttendance() {
        SubjectContext subject = SubjectContext.forManager(employee, manager);

        UserInquiryContext context = createContext(
                "hôm nay trưởng phòng trực tiếp của t đã điểm danh chưa",
                employee,
                subject,
                EnumSet.of(BusinessDomain.ATTENDANCE, BusinessDomain.AUTH)
        );

        assertTrue(handler.canHandle(context), "Handler phải bắt câu hỏi về trưởng phòng khi không có quyền");
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("không có quyền tra cứu dữ liệu chấm công cá nhân của Quản lý / Trưởng phòng"),
                "Phải giải thích rõ rào cản phân quyền");
        assertTrue(reply.contains("Nguyễn Văn Quản Lý"), "Phải cung cấp tên Quản lý để hỗ trợ công việc");
        assertTrue(reply.contains("quanly.nv@congty.com"), "Phải cung cấp email Quản lý");
        assertFalse(reply.contains("Mã NV:"), "CẤM hiển thị ID nhân sự theo Rule 9");
        assertFalse(reply.contains("(ID:"), "CẤM hiển thị ID nhân sự theo Rule 9");
    }

    @Test
    @DisplayName("Cross-user privacy: Employee asks if colleague has checked in -> Denied + Colleague contact")
    void testEmployeeInquiringAboutColleagueAttendance() {
        SubjectContext subject = SubjectContext.forSpecificPerson(employee, colleague.getFullName(), colleague, false);

        UserInquiryContext context = createContext(
                "anh Lê Đồng Nghiệp đã đến công ty chưa",
                employee,
                subject,
                EnumSet.of(BusinessDomain.ATTENDANCE)
        );

        assertTrue(handler.canHandle(context), "Handler phải chặn khi soi chấm công của đồng nghiệp");
        ChatResponse response = handler.handle(context);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("không có quyền xem dữ liệu chấm công cá nhân của Lê Đồng Nghiệp"),
                "Phải từ chối lịch sự và nêu rõ tên đối tượng");
        assertTrue(reply.contains("dongnghiep.le@congty.com"), "Phải cung cấp email đồng nghiệp");
        assertFalse(reply.contains("99"), "CẤM hiển thị ID nhân viên theo Rule 9");
    }

    @Test
    @DisplayName("Authorized scenario: Self inquiry -> Not handled by CrossUserPrivacyGuard")
    void testSelfInquiryNotHandled() {
        SubjectContext subject = SubjectContext.forSelf(employee);

        UserInquiryContext context = createContext(
                "hôm nay tôi đã điểm danh chưa",
                employee,
                subject,
                EnumSet.of(BusinessDomain.ATTENDANCE)
        );

        assertFalse(handler.canHandle(context), "Không được chặn câu hỏi của chính mình");
    }

    @Test
    @DisplayName("Authorized scenario: Manager inquiring about team member -> Not blocked by CrossUserPrivacyGuard")
    void testManagerInquiringAboutTeamMemberNotBlocked() {
        SubjectContext subject = SubjectContext.forDepartmentTeam(manager, true);

        UserInquiryContext context = createContext(
                "hôm nay phòng mình có những ai chưa điểm danh",
                manager,
                subject,
                EnumSet.of(BusinessDomain.ATTENDANCE, BusinessDomain.AUTH)
        );

        assertFalse(handler.canHandle(context), "Trưởng phòng có quyền không bị chặn bởi privacy guard");
    }
}
