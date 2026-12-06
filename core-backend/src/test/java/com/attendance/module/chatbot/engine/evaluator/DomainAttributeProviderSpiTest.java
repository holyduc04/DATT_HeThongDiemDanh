package com.attendance.module.chatbot.engine.evaluator;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.evaluator.provider.DomainAttributeProvider;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DomainAttributeProviderSpiTest {

    @Test
    @DisplayName("SPI: AttributeDataProvider tự động phân phối truy vấn tới đúng DomainAttributeProvider tương ứng")
    void shouldDispatchAttributeQueryToRegisteredProvider() {
        DomainAttributeProvider mockAttendanceProvider = mock(DomainAttributeProvider.class);
        when(mockAttendanceProvider.supportedAttributes()).thenReturn(Set.of(AttributeKey.CHECKIN_TIME));
        when(mockAttendanceProvider.resolveAttribute(eq(100L), eq(AttributeKey.CHECKIN_TIME), any()))
                .thenReturn("08:30:00");

        DomainAttributeProvider mockPayrollProvider = mock(DomainAttributeProvider.class);
        when(mockPayrollProvider.supportedAttributes()).thenReturn(Set.of(AttributeKey.BASE_SALARY));
        when(mockPayrollProvider.resolveAttribute(eq(100L), eq(AttributeKey.BASE_SALARY), any()))
                .thenReturn(25_000_000.0);

        AttributeDataProvider dataProvider = new AttributeDataProvider(
                List.of(mockAttendanceProvider, mockPayrollProvider)
        );

        // 1. Truy vấn chấm công -> Phải tới AttendanceProvider
        Object checkIn = dataProvider.getAttributeValue(100L, AttributeKey.CHECKIN_TIME, TimeWindow.today());
        assertEquals("08:30:00", checkIn);
        verify(mockAttendanceProvider, times(1)).resolveAttribute(eq(100L), eq(AttributeKey.CHECKIN_TIME), any());
        verify(mockPayrollProvider, never()).resolveAttribute(eq(100L), eq(AttributeKey.CHECKIN_TIME), any());

        // 2. Truy vấn lương -> Phải tới PayrollProvider
        Object salary = dataProvider.getAttributeValue(100L, AttributeKey.BASE_SALARY, TimeWindow.today());
        assertEquals(25_000_000.0, salary);
        verify(mockPayrollProvider, times(1)).resolveAttribute(eq(100L), eq(AttributeKey.BASE_SALARY), any());
    }

    @Test
    @DisplayName("SPI: Thêm Domain mới (Open-Closed Principle) mà không sửa bất kỳ dòng code nào trong AttributeDataProvider")
    void shouldSupportNewDomainWithoutModifyingAttributeDataProvider() {
        // Giả lập một Domain mới trong tương lai: Khen thưởng / Điểm tích lũy (REWARD_POINTS)
        DomainAttributeProvider futureDomainProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.GENERAL;
            }

            @Override
            public Set<AttributeKey> supportedAttributes() {
                // Giả sử mượn một key chưa gán hoặc mở rộng
                return Set.of(AttributeKey.COMPANY_POLICY);
            }

            @Override
            public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
                return "100 điểm thưởng tháng " + (window != null && window.date() != null ? window.date().getMonthValue() : 11);
            }
        };

        AttributeDataProvider dataProvider = new AttributeDataProvider(List.of(futureDomainProvider));

        Object result = dataProvider.getAttributeValue(10L, AttributeKey.COMPANY_POLICY, TimeWindow.today());
        assertNotNull(result);
        assertTrue(result.toString().contains("100 điểm thưởng"));
    }

    @Test
    @DisplayName("VERTICAL AXIS: AuthDomainAttributeProvider giải quyết đủ các thuộc tính trục dọc của DEPARTMENT & BRANCH")
    void shouldResolveVerticalDepartmentAndBranchAspects() {
        var userRepo = mock(com.attendance.module.auth.repository.UserRepository.class);
        var deptRepo = mock(com.attendance.module.auth.repository.DepartmentRepository.class);
        var branchRepo = mock(com.attendance.module.auth.repository.BranchRepository.class);

        var mgr = com.attendance.module.auth.model.User.builder()
                .id(2L).fullName("Nguyễn Trưởng Phòng").email("tp@congty.com").jobTitle("Trưởng phòng").build();
        var hq = com.attendance.module.auth.model.Branch.builder()
                .id(1L).branchName("Trụ sở chính").address("123 Nguyễn Trãi, Hà Nội").isHeadquarters(true).manager(mgr).build();
        var dept = com.attendance.module.auth.model.Department.builder()
                .id(10L).departmentCode("TECH").departmentName("Phòng Kỹ thuật")
                .description("Phát triển và vận hành phần mềm").branch(hq).manager(mgr).build();
        var user = com.attendance.module.auth.model.User.builder()
                .id(5L).fullName("Trần Nhân Viên").email("nv@congty.com").departmentEntity(dept).branch(hq).build();

        when(userRepo.findById(5L)).thenReturn(java.util.Optional.of(user));
        when(userRepo.countByDepartmentEntityId(10L)).thenReturn(12L);
        when(deptRepo.findByBranchId(1L)).thenReturn(List.of(dept));

        var provider = new com.attendance.module.chatbot.engine.evaluator.provider.AuthDomainAttributeProvider(
                userRepo, deptRepo, branchRepo);

        assertEquals("Phòng Kỹ thuật", provider.resolveAttribute(5L, AttributeKey.DEPARTMENT_NAME, TimeWindow.today()));
        assertEquals("TECH", provider.resolveAttribute(5L, AttributeKey.DEPARTMENT_CODE, TimeWindow.today()));
        assertEquals("Phát triển và vận hành phần mềm", provider.resolveAttribute(5L, AttributeKey.DEPARTMENT_DESCRIPTION, TimeWindow.today()));
        assertTrue(String.valueOf(provider.resolveAttribute(5L, AttributeKey.DEPARTMENT_MANAGER, TimeWindow.today())).contains("Nguyễn Trưởng Phòng"));
        assertTrue(String.valueOf(provider.resolveAttribute(5L, AttributeKey.DEPARTMENT_BRANCH, TimeWindow.today())).contains("Trụ sở chính"));
        assertEquals(12L, provider.resolveAttribute(5L, AttributeKey.DEPARTMENT_MEMBER_COUNT, TimeWindow.today()));
        assertEquals("123 Nguyễn Trãi, Hà Nội", provider.resolveAttribute(5L, AttributeKey.BRANCH_ADDRESS, TimeWindow.today()));
        assertTrue(String.valueOf(provider.resolveAttribute(5L, AttributeKey.BRANCH_DEPARTMENTS, TimeWindow.today())).contains("Phòng Kỹ thuật (TECH)"));
    }
}
