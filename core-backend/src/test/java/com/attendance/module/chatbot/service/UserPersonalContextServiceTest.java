package com.attendance.module.chatbot.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.service.AnnualLeaveService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserPersonalContextServiceTest {

    @Mock
    private AttendanceRepository attendanceRepository;

    @Mock
    private AnnualLeaveService annualLeaveService;

    private UserPersonalContextService contextService;

    private User testUser;
    private User managerUser;
    private Department testDept;

    @BeforeEach
    void setUp() {
        managerUser = User.builder()
                .id(1L)
                .fullName("Lê Trưởng Phòng")
                .email("truongphong@congty.com")
                .build();

        testDept = Department.builder()
                .id(100L)
                .departmentName("Phòng Công Nghệ")
                .manager(managerUser)
                .build();

        testUser = User.builder()
                .id(10L)
                .fullName("Nguyễn Văn Dev")
                .email("dev@congty.com")
                .departmentEntity(testDept)
                .leaveBalance(14)
                .build();

        contextService = new UserPersonalContextService(attendanceRepository, annualLeaveService);
    }

    @Test
    @DisplayName("LẤY TÓM TẮT: Nhân viên đã check-in hôm nay, có số ngày làm và phép năm đầy đủ")
    void shouldReturnCompleteSummaryWhenUserCheckedInToday() {
        LocalDate today = LocalDate.now();
        Date sqlToday = Date.valueOf(today);

        Attendance todayAtt = Attendance.builder()
                .id(501L)
                .user(testUser)
                .date(sqlToday)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(today.getYear(), today.getMonthValue(), today.getDayOfMonth(), 8, 20, 15)))
                .checkOutTime(null)
                .status(AttendanceStatus.ON_TIME)
                .build();

        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(10L), eq(sqlToday)))
                .thenReturn(List.of(todayAtt));

        // Thống kê tháng: 2 ngày làm, 1 ngày đi muộn
        Attendance monthAtt1 = Attendance.builder()
                .id(500L)
                .user(testUser)
                .date(Date.valueOf(today.minusDays(1)))
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(today.getYear(), today.getMonthValue(), today.minusDays(1).getDayOfMonth(), 8, 45, 0)))
                .status(AttendanceStatus.LATE)
                .build();

        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(Date.class), eq(sqlToday), eq(List.of(10L))))
                .thenReturn(List.of(monthAtt1, todayAtt));

        when(annualLeaveService.balance(10L, today.getYear()))
                .thenReturn(new AnnualLeaveService.Balance(today.getYear(), 12, 0, 0, 0, 2L, 10L));

        UserPersonalContextService.UserPersonalSummary summary = contextService.getPersonalSummary(testUser);

        assertNotNull(summary);
        assertEquals(10L, summary.userId());
        assertEquals("Nguyễn Văn Dev", summary.fullName());
        assertEquals("Phòng Công Nghệ", summary.departmentName());
        assertEquals("Lê Trưởng Phòng", summary.managerName());
        assertEquals("truongphong@congty.com", summary.managerEmail());
        assertEquals("Đúng giờ", summary.todayStatus());
        assertEquals("08:20:15", summary.todayCheckIn());
        assertEquals("Chưa check-out", summary.todayCheckOut());
        assertEquals(2, summary.workingDaysThisMonth());
        assertEquals(1, summary.lateCountThisMonth());
        assertEquals(10, summary.annualLeaveAvailableDays());
        assertEquals(2, summary.annualLeaveReservedDays());
    }

    @Test
    @DisplayName("LẤY TÓM TẮT: Nhân viên chưa chấm công hôm nay và fallback phép năm khi AnnualLeaveService lỗi")
    void shouldHandleNotCheckedInAndFallbackAnnualLeave() {
        LocalDate today = LocalDate.now();
        Date sqlToday = Date.valueOf(today);

        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(10L), eq(sqlToday)))
                .thenReturn(Collections.emptyList());
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(Date.class), eq(sqlToday), eq(List.of(10L))))
                .thenReturn(Collections.emptyList());

        // Giả lập AnnualLeaveService ném Exception (ví dụ chưa có kỳ phép)
        when(annualLeaveService.balance(10L, today.getYear()))
                .thenThrow(new RuntimeException("Chưa cấu hình kỳ phép"));

        UserPersonalContextService.UserPersonalSummary summary = contextService.getPersonalSummary(testUser);

        assertNotNull(summary);
        assertEquals("Chưa chấm công", summary.todayStatus());
        assertEquals("Chưa check-in", summary.todayCheckIn());
        assertEquals("Chưa check-out", summary.todayCheckOut());
        assertEquals(0, summary.workingDaysThisMonth());
        assertEquals(0, summary.lateCountThisMonth());
        // Fallback lấy từ user.getLeaveBalance() = 14
        assertEquals(14, summary.annualLeaveAvailableDays());
        assertEquals(0, summary.annualLeaveReservedDays());
    }

    @Test
    @DisplayName("FORMAT PROMPT: Chuỗi ngữ cảnh cá nhân sinh ra có cấu trúc chuẩn mực")
    void shouldFormatPersonalContextPromptCorrectly() {
        LocalDate today = LocalDate.now();
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(anyLong(), any()))
                .thenReturn(Collections.emptyList());
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), any()))
                .thenReturn(Collections.emptyList());
        when(annualLeaveService.balance(anyLong(), anyInt()))
                .thenReturn(new AnnualLeaveService.Balance(today.getYear(), 12, 0, 0, 0, 0L, 12L));

        String promptContext = contextService.formatContextForPrompt(testUser);

        assertTrue(promptContext.contains("=== THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH CỦA NHÂN VIÊN ĐANG HỎI ==="));
        assertTrue(promptContext.contains("Nguyễn Văn Dev"));
        assertTrue(promptContext.contains("Phòng Công Nghệ"));
        assertTrue(promptContext.contains("Lê Trưởng Phòng"));
        assertTrue(promptContext.contains("Chưa chấm công"));
        assertTrue(promptContext.contains("Số ngày phép khả dụng: 12 ngày"));
    }

    @Test
    @DisplayName("NHẬN DIỆN Ý ĐỊNH: Phân biệt chính xác câu hỏi cá nhân và câu hỏi quy chế chung")
    void shouldAccuratelyDetectPersonalInquiries() {
        // Nhóm câu hỏi cá nhân -> true
        assertTrue(contextService.isPersonalInquiry("Hôm nay tôi đã chấm công chưa?"));
        assertTrue(contextService.isPersonalInquiry("Tôi còn bao nhiêu ngày phép?"));
        assertTrue(contextService.isPersonalInquiry("Tháng này tôi đi muộn mấy lần?"));
        assertTrue(contextService.isPersonalInquiry("Trưởng phòng của tôi là ai?"));
        assertTrue(contextService.isPersonalInquiry("Giờ vào sáng nay của mình là mấy giờ?"));
        assertTrue(contextService.isPersonalInquiry("Quản lý trực tiếp của em là ai?"));
        assertTrue(contextService.isPersonalInquiry("Hôm nay đã chấm công chưa"));
        assertTrue(contextService.isPersonalInquiry("Còn mấy ngày phép"));

        // Nhóm câu hỏi quy chế chung -> false
        assertFalse(contextService.isPersonalInquiry("Quy định đi muộn phạt bao nhiêu tiền?"));
        assertFalse(contextService.isPersonalInquiry("Làm thêm giờ ngày chủ nhật tính hệ số mấy?"));
        assertFalse(contextService.isPersonalInquiry("Thời gian linh hoạt đầu ca là mấy phút?"));
        assertFalse(contextService.isPersonalInquiry("Quy chế nghỉ phép năm của công ty"));
        assertFalse(contextService.isPersonalInquiry("Thời tiết hôm nay thế nào?"));
        assertFalse(contextService.isPersonalInquiry(null));
        assertFalse(contextService.isPersonalInquiry(""));
    }

    @Test
    @DisplayName("MAPPING TRẠNG THÁI: Ánh xạ chuẩn xác toàn bộ enum AttendanceStatus sang Tiếng Việt")
    void shouldFormatAllAttendanceStatusesToVietnamese() {
        assertEquals("Đúng giờ", contextService.formatAttendanceStatus(AttendanceStatus.ON_TIME));
        assertEquals("Đi muộn", contextService.formatAttendanceStatus(AttendanceStatus.LATE));
        assertEquals("Về sớm", contextService.formatAttendanceStatus(AttendanceStatus.EARLY_LEAVE));
        assertEquals("Muộn và về sớm", contextService.formatAttendanceStatus(AttendanceStatus.LATE_AND_EARLY_LEAVE));
        assertEquals("Nửa ngày", contextService.formatAttendanceStatus(AttendanceStatus.HALF_DAY));
        assertEquals("Quên check-out", contextService.formatAttendanceStatus(AttendanceStatus.FORGOT_CHECKOUT));
        assertEquals("Vắng mặt", contextService.formatAttendanceStatus(AttendanceStatus.ABSENT));
        assertEquals("Nghỉ có phép", contextService.formatAttendanceStatus(AttendanceStatus.APPROVED_LEAVE));
        assertEquals("Làm từ xa", contextService.formatAttendanceStatus(AttendanceStatus.REMOTE));
        assertEquals("Chờ duyệt làm từ xa", contextService.formatAttendanceStatus(AttendanceStatus.PENDING_REMOTE));
        assertEquals("Ngoài ca làm việc", contextService.formatAttendanceStatus(AttendanceStatus.OUT_TIME));
        assertEquals("Từ chối", contextService.formatAttendanceStatus(AttendanceStatus.REJECTED));
        assertEquals("Chưa xác định", contextService.formatAttendanceStatus(null));
    }
}
