package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class SecurityPrivacyInterceptorTest {

    private SecurityPrivacyInterceptor interceptor;

    private User employee;
    private User manager;
    private User colleague;
    private Department department;

    @BeforeEach
    void setUp() {
        interceptor = new SecurityPrivacyInterceptor();

        manager = User.builder()
                .id(1L)
                .fullName("Trần Quản Lý")
                .email("quanly@congty.com")
                .build();

        department = Department.builder()
                .id(10L)
                .departmentName("Phòng Công Nghệ")
                .manager(manager)
                .build();

        employee = User.builder()
                .id(50L)
                .fullName("Nguyễn Nhân Viên")
                .email("nhanvien@congty.com")
                .departmentEntity(department)
                .build();

        colleague = User.builder()
                .id(77L)
                .fullName("Lê Đồng Nghiệp")
                .email("dongnghiep@congty.com")
                .departmentEntity(department)
                .build();
    }

    private UserInquiryContext createContext(
            User currentUser,
            SubjectContext subject,
            Set<BusinessDomain> domains,
            DirectoryDomainContext directory) {
        return new UserInquiryContext(
                "Tin nhắn kiểm thử",
                currentUser,
                domains,
                subject,
                TemporalFactCheckContext.of(LocalDateTime.now(), Optional.empty(), Optional.empty()),
                ShiftScheduleContext.empty(),
                AttendanceSummaryContext.empty(),
                LeaveSummaryContext.empty(),
                directory,
                PayrollSummaryContext.empty(),
                AdjustmentSummaryContext.empty(),
                DepartmentManagementContext.notManager(),
                Collections.emptyList(),
                "",
                false,
                "",
                Collections.emptyMap()
        );
    }

    @Test
    @DisplayName("Self inquiry: Nhân viên tra cứu dữ liệu cá nhân của chính mình -> ALLOWED")
    void testSelfInquiryAllowed() {
        SubjectContext subject = SubjectContext.forSelf(employee);
        UserInquiryContext ctx = createContext(employee, subject, EnumSet.of(BusinessDomain.ATTENDANCE), DirectoryDomainContext.empty());

        SecurityPrivacyInterceptor.InterceptionResult result = interceptor.inspect(ctx);
        assertFalse(result.privacyViolation());
        assertNull(result.noticeMessage());
    }

    @Test
    @DisplayName("Manager authorized: Trưởng phòng có quyền xem dữ liệu cấp dưới -> ALLOWED")
    void testManagerAuthorizedSubordinateInquiryAllowed() {
        SubjectContext subject = SubjectContext.forSpecificPerson(manager, "Nguyễn Nhân Viên", employee, true);
        UserInquiryContext ctx = createContext(manager, subject, EnumSet.of(BusinessDomain.ATTENDANCE), DirectoryDomainContext.empty());

        SecurityPrivacyInterceptor.InterceptionResult result = interceptor.inspect(ctx);
        assertFalse(result.privacyViolation());
    }

    @Test
    @DisplayName("Cross-user Unauthorized: Nhân viên hỏi chấm công của đồng nghiệp -> CHẶN dữ liệu chấm công nhưng BẢO LƯU danh bạ công vụ")
    void testCrossUserUnauthorizedColleagueAttendanceBlockedWithDirectoryPreserved() {
        SubjectContext subject = SubjectContext.forSpecificPerson(employee, "Lê Đồng Nghiệp", colleague, false);
        DirectoryDomainContext directory = new DirectoryDomainContext(
                employee.getFullName(),
                employee.getEmail(),
                department.getDepartmentName(),
                manager.getFullName(),
                manager.getEmail(),
                List.of(new DirectoryDomainContext.PublicDirectoryEntry(
                        colleague.getFullName(),
                        colleague.getEmail(),
                        department.getDepartmentName(),
                        "Cán bộ nhân viên"
                )),
                DirectoryDomainContext.DepartmentHeadcountSummary.notManager()
        );

        UserInquiryContext ctx = createContext(employee, subject, EnumSet.of(BusinessDomain.ATTENDANCE), directory);

        SecurityPrivacyInterceptor.InterceptionResult result = interceptor.inspect(ctx);
        assertTrue(result.privacyViolation(), "Bắt buộc phải chặn vi phạm phân quyền");
        assertNotNull(result.noticeMessage());
        assertTrue(result.noticeMessage().contains("không có quyền xem dữ liệu chấm công"));

        // Bảo lưu danh bạ công khai (Rule 9: cấm hiển thị Mã NV cạnh tên)
        assertTrue(result.publicDirectoryInfo().isPresent(), "Bắt buộc bảo lưu danh bạ công vụ công khai");
        String dirInfo = result.publicDirectoryInfo().get();
        assertTrue(dirInfo.contains("Lê Đồng Nghiệp"));
        assertTrue(dirInfo.contains("dongnghiep@congty.com"));
        assertFalse(dirInfo.contains("77"), "Tuân thủ Rule 9: Tuyệt đối không hiển thị ID/Mã NV");
    }

    @Test
    @DisplayName("Manager Attendance Unauthorized: Nhân viên hỏi chấm công của Trưởng phòng -> CHẶN chấm công nhưng BẢO LƯU thông tin Trưởng phòng")
    void testCrossUserUnauthorizedManagerAttendanceBlockedWithManagerInfoPreserved() {
        SubjectContext subject = SubjectContext.forManager(employee, manager);
        DirectoryDomainContext directory = new DirectoryDomainContext(
                employee.getFullName(),
                employee.getEmail(),
                department.getDepartmentName(),
                manager.getFullName(),
                manager.getEmail(),
                Collections.emptyList(),
                DirectoryDomainContext.DepartmentHeadcountSummary.notManager()
        );

        UserInquiryContext ctx = createContext(employee, subject, EnumSet.of(BusinessDomain.ATTENDANCE), directory);

        SecurityPrivacyInterceptor.InterceptionResult result = interceptor.inspect(ctx);
        assertTrue(result.privacyViolation());
        assertNotNull(result.noticeMessage());
        assertTrue(result.noticeMessage().contains("không có quyền tra cứu dữ liệu chấm công cá nhân của Quản lý / Trưởng phòng"));

        assertTrue(result.publicDirectoryInfo().isPresent());
        String dirInfo = result.publicDirectoryInfo().get();
        assertTrue(dirInfo.contains("Trần Quản Lý"));
        assertTrue(dirInfo.contains("quanly@congty.com"));
    }
}
