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
}
