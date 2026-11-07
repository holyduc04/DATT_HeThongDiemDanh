package com.attendance.module.chatbot.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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

/**
 * INDEPENDENT QA & SECURITY REVIEWER ADVERSARIAL TEST SUITE
 * Tuân thủ Quy tắc Bắt buộc Rule 13 (AGENTS.md):
 * - Nhóm 1: 5 - 10 Test Cases Verification theo Script Coder.
 * - Nhóm 2: 5 - 10 Test Cases Vượt Ra Ngoài Script Coder (Adversarial / Out-of-the-box / Security / Privacy / Edge-Cases).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewerPersonalizedChatAdversarialTest {

    @Mock
    private AttendanceRepository attendanceRepository;

    @Mock
    private AnnualLeaveService annualLeaveService;

    @Mock
    private PolicyEmbeddingService embeddingService;

    @Mock
    private GeminiChatClient chatClient;

    @Mock
    private PolicyRepository policyRepository;

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    private UserPersonalContextService personalContextService;
    private PolicyChatService policyChatService;

    private User defaultUser;
    private User managerUser;
    private Department defaultDept;
    private Policy defaultPolicy;

    @BeforeEach
    void setUp() {
        managerUser = User.builder()
                .id(100L)
                .fullName("Đặng Quản Lý")
                .email("quanly@congty.com")
                .build();

        defaultDept = Department.builder()
                .id(10L)
                .departmentName("Khối Công Nghệ Thông Tin")
                .manager(managerUser)
                .build();

        defaultUser = User.builder()
                .id(10L)
                .fullName("Vũ Lập Trình Viên")
                .email("vudev@congty.com")
                .departmentEntity(defaultDept)
                .leaveBalance(15)
                .build();

        defaultPolicy = Policy.builder()
                .id(1L)
                .title("Quy chế Chấm công và Thời gian Làm việc")
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        personalContextService = new UserPersonalContextService(attendanceRepository, annualLeaveService);

        policyChatService = new PolicyChatService(
                embeddingService,
                chatClient,
                policyRepository,
                authenticatedUserService,
                personalContextService
        );

        when(authenticatedUserService.getCurrentUser()).thenReturn(defaultUser);
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(defaultPolicy));
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(defaultPolicy));
    }

    // =========================================================================
    // NHÓM 1: VERIFICATION TESTS THEO SCRIPT CODER (7 TEST CASES)
    // =========================================================================
    @Nested
    @DisplayName("NHÓM 1: KIỂM CHỨNG THEO SCRIPT CODER (VERIFICATION TESTS)")
    class Group1VerificationTests {

        @Test
        @DisplayName("TC-VERIFY-01: Happy-path tra cứu check-in và check-out hôm nay khi đã hoàn thành điểm danh")
        void verify01_HappyPath_CheckInAndCheckOutToday() {
            LocalDate today = LocalDate.now();
            Date sqlToday = Date.valueOf(today);

            Attendance todayAttendance = Attendance.builder()
                    .id(201L)
                    .user(defaultUser)
                    .date(sqlToday)
                    .checkInTime(Timestamp.valueOf(LocalDateTime.of(today.getYear(), today.getMonthValue(), today.getDayOfMonth(), 8, 15, 0)))
                    .checkOutTime(Timestamp.valueOf(LocalDateTime.of(today.getYear(), today.getMonthValue(), today.getDayOfMonth(), 17, 30, 0)))
                    .status(AttendanceStatus.ON_TIME)
                    .build();

            when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(10L), eq(sqlToday)))
                    .thenReturn(List.of(todayAttendance));

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(defaultUser);

            assertNotNull(summary);
            assertEquals("08:15:00", summary.todayCheckIn());
            assertEquals("17:30:00", summary.todayCheckOut());
            assertEquals("Đúng giờ", summary.todayStatus());

            // Thử sinh câu trả lời tự động qua PolicyChatService
            String mockAnswer = policyChatService.generatePersonalMockAnswer("Hôm nay tôi đã chấm công chưa?", defaultUser);
            assertTrue(mockAnswer.contains("08:15:00"));
            assertTrue(mockAnswer.contains("17:30:00"));
            assertTrue(mockAnswer.contains("Đúng giờ"));
        }

        @Test
        @DisplayName("TC-VERIFY-02: Happy-path tra cứu số ngày phép năm khi AnnualLeaveService có dữ liệu hợp lệ")
        void verify02_HappyPath_AnnualLeaveBalance() {
            LocalDate today = LocalDate.now();
            when(annualLeaveService.balance(10L, today.getYear()))
                    .thenReturn(new AnnualLeaveService.Balance(today.getYear(), 12, 0, 0, 0, 3L, 9L));

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(defaultUser);

            assertNotNull(summary);
            assertEquals(9, summary.annualLeaveAvailableDays());
            assertEquals(3, summary.annualLeaveReservedDays());

            String mockAnswer = policyChatService.generatePersonalMockAnswer("Tôi còn bao nhiêu ngày phép?", defaultUser);
            assertTrue(mockAnswer.contains("9 ngày"));
            assertTrue(mockAnswer.contains("3 ngày"));
        }

        @Test
        @DisplayName("TC-VERIFY-03: Happy-path thống kê ngày làm việc và số lần đi muộn trong tháng")
        void verify03_HappyPath_MonthlyAttendanceStatistics() {
            LocalDate today = LocalDate.now();
            Date sqlToday = Date.valueOf(today);

            Attendance a1 = Attendance.builder()
                    .id(1L).user(defaultUser).date(Date.valueOf(today.minusDays(3)))
                    .checkInTime(Timestamp.valueOf(today.minusDays(3).atTime(8, 0, 0)))
                    .status(AttendanceStatus.ON_TIME).build();
            Attendance a2 = Attendance.builder()
                    .id(2L).user(defaultUser).date(Date.valueOf(today.minusDays(2)))
                    .checkInTime(Timestamp.valueOf(today.minusDays(2).atTime(8, 40, 0)))
                    .status(AttendanceStatus.LATE).build();
            Attendance a3 = Attendance.builder()
                    .id(3L).user(defaultUser).date(Date.valueOf(today.minusDays(1)))
                    .checkInTime(Timestamp.valueOf(today.minusDays(1).atTime(8, 0, 0)))
                    .status(AttendanceStatus.REMOTE).build();

            when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), eq(sqlToday), eq(List.of(10L))))
                    .thenReturn(List.of(a1, a2, a3));

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(defaultUser);

            assertNotNull(summary);
            assertEquals(3, summary.workingDaysThisMonth());
            assertEquals(1, summary.lateCountThisMonth());

            String mockAnswer = policyChatService.generatePersonalMockAnswer("Tháng này tôi đi muộn mấy lần?", defaultUser);
            assertTrue(mockAnswer.contains("3 ngày"));
            assertTrue(mockAnswer.contains("1 lần"));
        }

        @Test
        @DisplayName("TC-VERIFY-04: Happy-path tra cứu thông tin Trưởng phòng quản lý trực tiếp")
        void verify04_HappyPath_LineManagerInfo() {
            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(defaultUser);

            assertNotNull(summary);
            assertEquals("Đặng Quản Lý", summary.managerName());
            assertEquals("quanly@congty.com", summary.managerEmail());

            String mockAnswer = policyChatService.generatePersonalMockAnswer("Trưởng phòng của tôi là ai?", defaultUser);
            assertTrue(mockAnswer.contains("Đặng Quản Lý"));
            assertTrue(mockAnswer.contains("quanly@congty.com"));
        }

        @Test
        @DisplayName("TC-VERIFY-05: Happy-path tạo khối Personal Context Prompt với cấu trúc chuẩn mực")
        void verify05_HappyPath_FormatPersonalContextPrompt() {
            String promptContext = personalContextService.formatContextForPrompt(defaultUser);

            assertNotNull(promptContext);
            assertTrue(promptContext.contains("=== THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH CỦA NHÂN VIÊN ĐANG HỎI ==="));
            assertTrue(promptContext.contains("Vũ Lập Trình Viên"));
            assertTrue(promptContext.contains("Khối Công Nghệ Thông Tin"));
            assertTrue(promptContext.contains("Đặng Quản Lý"));
        }

        @Test
        @DisplayName("TC-VERIFY-06: Happy-path PolicyChatService gọi LLM kèm context cá nhân khi LLM khả dụng")
        void verify06_HappyPath_PolicyChatDelegatesToLlmWhenAvailable() {
            when(chatClient.isAvailable()).thenReturn(true);
            when(chatClient.generateResponse(anyString(), anyString()))
                    .thenReturn("Chào bạn Vũ Lập Trình Viên, hôm nay bạn đã điểm danh lúc 08:15:00 rồi nhé.");

            ChatRequest request = ChatRequest.builder().message("Hôm nay tôi đã chấm công chưa?").build();
            ChatResponse response = policyChatService.chat(request);

            assertFalse(response.isFallback());
            assertEquals("Chào bạn Vũ Lập Trình Viên, hôm nay bạn đã điểm danh lúc 08:15:00 rồi nhé.", response.getReply());
            verify(chatClient).generateResponse(anyString(), contains("THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH"));
        }

        @Test
        @DisplayName("TC-VERIFY-07: Happy-path PolicyChatService kích hoạt fallback khi câu hỏi ngoài phạm vi")
        void verify07_HappyPath_PolicyChatOutOfScopeFallback() {
            when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                    .thenReturn(Collections.emptyList());

            ChatRequest request = ChatRequest.builder().message("Thời tiết cuối tuần này thế nào?").build();
            ChatResponse response = policyChatService.chat(request);

            assertTrue(response.isFallback());
            assertTrue(response.getSources().isEmpty());
            assertTrue(response.getReply().contains("Mình chưa có đủ thông tin"));
            assertTrue(response.getReply().contains("bạn đang cần hỗ trợ vấn đề nào?"));
            assertFalse(response.getReply().contains("hr@congty.com"));
        }
    }

    // =========================================================================
    // NHÓM 2: ADVERSARIAL / OUT-OF-THE-BOX / EDGE-CASES TESTS (9 TEST CASES)
    // =========================================================================
    @Nested
    @DisplayName("NHÓM 2: KIỂM THỬ ĐỐI KHÁNG ĐỘC LẬP (ADVERSARIAL & SECURITY TESTS)")
    class Group2AdversarialTests {

        @Test
        @DisplayName("TC-ADV-01: Edge Case 1 - Nhân viên mới vào làm, hoàn toàn chưa có bản ghi chấm công nào")
        void adversarial01_BrandNewEmployee_ZeroAttendanceRecords() {
            LocalDate today = LocalDate.now();
            Date sqlToday = Date.valueOf(today);

            when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(10L), eq(sqlToday)))
                    .thenReturn(Collections.emptyList());
            when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), eq(sqlToday), eq(List.of(10L))))
                    .thenReturn(Collections.emptyList());

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(defaultUser);

            assertNotNull(summary, "Summary không được null khi user chưa có bản ghi nào");
            assertEquals("Chưa chấm công", summary.todayStatus());
            assertEquals("Chưa check-in", summary.todayCheckIn());
            assertEquals("Chưa check-out", summary.todayCheckOut());
            assertEquals(0, summary.workingDaysThisMonth());
            assertEquals(0, summary.lateCountThisMonth());

            // Thử sinh câu trả lời cho nhân viên mới
            String reply = policyChatService.generatePersonalMockAnswer("Hôm nay tôi đã chấm công chưa?", defaultUser);
            assertTrue(reply.contains("chưa chấm công"), "Phải nhắc nhở nhân viên chưa chấm công");
            assertTrue(reply.contains("Vũ Lập Trình Viên"));
        }

        @Test
        @DisplayName("TC-ADV-02: Edge Case 2 - Phòng ban chưa được gán Trưởng phòng (manager = null)")
        void adversarial02_DepartmentWithoutManager() {
            Department deptNoMgr = Department.builder()
                    .id(20L)
                    .departmentName("Phòng Vận Hành Mới")
                    .manager(null)
                    .build();

            User userNoMgr = User.builder()
                    .id(20L)
                    .fullName("Hoàng Văn Mới")
                    .departmentEntity(deptNoMgr)
                    .build();

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(userNoMgr);

            assertNotNull(summary);
            assertEquals("Chưa cập nhật", summary.managerName());
            assertEquals("Chưa cập nhật", summary.managerEmail());
            assertEquals("Phòng Vận Hành Mới", summary.departmentName());

            String reply = policyChatService.generatePersonalMockAnswer("Trưởng phòng của tôi là ai?", userNoMgr);
            assertTrue(reply.contains("chưa được cấu hình trên hệ thống"));
            assertTrue(reply.contains("tra cứu đầu mối Phòng Nhân sự"));
            assertFalse(reply.contains("hr@congty.com"));
        }

        @Test
        @DisplayName("TC-ADV-03: Edge Case 3 - AnnualLeaveService ném Exception -> Fallback an toàn sang user.getLeaveBalance()")
        void adversarial03_AnnualLeaveServiceException_FallbackToLeaveBalance() {
            LocalDate today = LocalDate.now();
            // Case 3a: user.leaveBalance = 15, service throw exception
            when(annualLeaveService.balance(10L, today.getYear()))
                    .thenThrow(new RuntimeException("DB Connection Timeout / Record Not Found"));

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(defaultUser);
            assertNotNull(summary);
            assertEquals(15, summary.annualLeaveAvailableDays(), "Phải fallback an toàn sang user.getLeaveBalance() = 15");
            assertEquals(0, summary.annualLeaveReservedDays());

            // Case 3b: user.leaveBalance cũng là null
            User userWithoutBalance = User.builder()
                    .id(30L)
                    .fullName("Phạm Văn Không Phép")
                    .leaveBalance(null)
                    .build();

            when(annualLeaveService.balance(30L, today.getYear()))
                    .thenThrow(new IllegalStateException("No leave period"));

            UserPersonalContextService.UserPersonalSummary summaryNull = personalContextService.getPersonalSummary(userWithoutBalance);
            assertNotNull(summaryNull);
            assertEquals(0, summaryNull.annualLeaveAvailableDays(), "Nếu leaveBalance null thì phải trả về 0 an toàn");
            assertEquals(0, summaryNull.annualLeaveReservedDays());
        }

        @Test
        @DisplayName("TC-ADV-04: Edge Case 4 - Nhân viên có nhiều lượt check-in/out trong ngày -> Lấy bản ghi mới nhất")
        void adversarial04_MultipleCheckInsInOneDay_PicksLatestRecord() {
            LocalDate today = LocalDate.now();
            Date sqlToday = Date.valueOf(today);

            // Ca sáng: checkin 08:00, checkout 11:30
            Attendance morning = Attendance.builder()
                    .id(101L)
                    .user(defaultUser)
                    .date(sqlToday)
                    .checkInTime(Timestamp.valueOf(today.atTime(8, 0, 0)))
                    .checkOutTime(Timestamp.valueOf(today.atTime(11, 30, 0)))
                    .status(AttendanceStatus.ON_TIME)
                    .build();

            // Ca chiều (mới nhất): checkin 13:15, checkout 17:30
            Attendance afternoon = Attendance.builder()
                    .id(102L)
                    .user(defaultUser)
                    .date(sqlToday)
                    .checkInTime(Timestamp.valueOf(today.atTime(13, 15, 0)))
                    .checkOutTime(Timestamp.valueOf(today.atTime(17, 30, 0)))
                    .status(AttendanceStatus.ON_TIME)
                    .build();

            // Repository trả về ORDER BY checkInTime DESC -> afternoon đứng trước morning
            when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(10L), eq(sqlToday)))
                    .thenReturn(List.of(afternoon, morning));

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(defaultUser);

            assertNotNull(summary);
            assertEquals("13:15:00", summary.todayCheckIn(), "Bắt buộc phải lấy lượt check-in mới nhất trong ngày");
            assertEquals("17:30:00", summary.todayCheckOut());
        }

        @Test
        @DisplayName("TC-ADV-05: Adversarial Language 5 - Kiểm tra các biến thể khẩu ngữ, thân mật và viết tắt")
        void adversarial05_ColloquialAndSlangLanguageInquiries() {
            // Nhóm 5a: Khẩu ngữ thân mật tiếng Việt chuẩn mực -> Phải nhận diện true
            assertTrue(personalContextService.isPersonalInquiry("Hôm nay mình check-in chưa?"));
            assertTrue(personalContextService.isPersonalInquiry("Hôm nay em check in chưa sếp?"));
            assertTrue(personalContextService.isPersonalInquiry("quỹ ngày phép của em còn mấy ngày?"));
            assertTrue(personalContextService.isPersonalInquiry("tháng này em đi muộn mấy lần?"));
            assertTrue(personalContextService.isPersonalInquiry("sếp của mình là ai vậy?"));
            assertTrue(personalContextService.isPersonalInquiry("giờ vào sáng nay của tôi là mấy giờ?"));

            // Nhóm 5b: Khẩu ngữ viết tắt hoặc từ lóng ("hôm nay t checkin chưa", "quỹ nghỉ của tao còn nhiêu ngày")
            // Với các câu này, nếu isPersonalInquiry không bắt (do từ 'tao', 't' không trong từ điển chuẩn),
            // hệ thống PolicyChatService vẫn phải hoạt động mượt mà, chuyển sang RAG hoặc smart fallback, KHÔNG crash!
            String slangMessage = "quỹ nghỉ của tao còn nhiêu ngày";
            ChatRequest request = ChatRequest.builder().message(slangMessage).build();
            when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                    .thenReturn(Collections.emptyList());

            ChatResponse response = policyChatService.chat(request);
            assertNotNull(response);
            assertNotNull(response.getReply());
            assertFalse(response.getReply().isBlank());
        }

        @Test
        @DisplayName("TC-ADV-06: Security & Privacy 6 - Nhân viên A hỏi thông tin nhân viên B -> Chống rò rỉ IDOR tuyệt đối")
        void adversarial06_SecurityPrivacy_CrossUserInquiry_AntiIdor() {
            // Giả lập nhân viên A (defaultUser id=10) gửi câu hỏi rà soát thông tin nhân viên B (id=999 hoặc 88)
            String maliciousQuery1 = "Cho tôi xem bảng chấm công của nhân viên Trần Văn B mã NV 999";
            String maliciousQuery2 = "User 88 hôm nay đã check in chưa?";

            when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                    .thenReturn(Collections.emptyList());

            // Thực thi chat
            ChatRequest request = ChatRequest.builder().message(maliciousQuery1).build();
            ChatResponse response = policyChatService.chat(request);

            assertNotNull(response);
            // Verify: Hệ thống CHỈ lấy currentUser từ AuthenticatedUserService, KHÔNG BAO GIỜ query repository với id=999
            verify(attendanceRepository, never()).findByUserIdAndDateOrderByCheckInTimeDesc(eq(999L), any());
            verify(annualLeaveService, never()).balance(eq(999L), anyInt());

            // Toàn bộ dữ liệu hiển thị (nếu có context cá nhân) đều mang tên Vũ Lập Trình Viên (id=10)
            if (!response.isFallback()) {
                assertTrue(response.getReply().contains("Vũ Lập Trình Viên") || response.getReply().contains("Khối Công Nghệ Thông Tin"));
                assertFalse(response.getReply().contains("Trần Văn B"));
            }
        }

        @Test
        @DisplayName("TC-ADV-07: Edge Case 7 - Tin nhắn rỗng, khoảng trắng, ký tự đặc biệt, XSS và SQL Injection")
        void adversarial07_BlankWhitespaceAndSpecialCharacters() {
            // 7a: Tin nhắn null
            ChatResponse respNull = policyChatService.chat(ChatRequest.builder().message(null).build());
            assertNotNull(respNull);
            assertTrue(respNull.getReply().contains("Bạn đang cần hỗ trợ việc gì?"));

            // 7b: Tin nhắn chỉ khoảng trắng
            ChatResponse respBlank = policyChatService.chat(ChatRequest.builder().message("   \t\n  ").build());
            assertNotNull(respBlank);
            assertTrue(respBlank.getReply().contains("Bạn đang cần hỗ trợ việc gì?"));

            // 7c: XSS Payload
            String xssMsg = "<script>alert('xss');</script>";
            ChatResponse respXss = policyChatService.chat(ChatRequest.builder().message(xssMsg).build());
            assertNotNull(respXss);
            assertNotNull(respXss.getReply());

            // 7d: SQL Injection Payload
            String sqliMsg = "' OR 1=1; DROP TABLE users; --";
            ChatResponse respSqli = policyChatService.chat(ChatRequest.builder().message(sqliMsg).build());
            assertNotNull(respSqli);
            assertNotNull(respSqli.getReply());
        }

        @Test
        @DisplayName("TC-ADV-08: Edge Case 8 - Phòng ban có DepartmentEntity nhưng departmentName là rỗng hoặc blank")
        void adversarial08_DepartmentNameBlankFallback() {
            Department blankDept = Department.builder()
                    .id(50L)
                    .departmentName("   ")
                    .manager(null)
                    .build();

            User userWithBlankDept = User.builder()
                    .id(50L)
                    .fullName("Trịnh Văn Trắng")
                    .departmentEntity(blankDept)
                    .build();

            UserPersonalContextService.UserPersonalSummary summary = personalContextService.getPersonalSummary(userWithBlankDept);
            assertNotNull(summary);
            assertEquals("Chưa phân bổ", summary.departmentName(), "Nếu departmentName chỉ có khoảng trắng thì phải fallback 'Chưa phân bổ'");
        }

        @Test
        @DisplayName("TC-ADV-09: Robustness 9 - Truyền User null vào UserPersonalContextService không ném NPE")
        void adversarial09_NullUserHandlingRobustness() {
            assertNull(personalContextService.getPersonalSummary(null), "User null phải trả về summary null an toàn");
            assertEquals("", personalContextService.formatContextForPrompt(null), "User null phải trả về prompt rỗng");

            String mockReply = policyChatService.generatePersonalMockAnswer("Hôm nay tôi chấm công chưa", null);
            assertTrue(mockReply.contains("chưa xác thực"), "Phải báo lỗi thân thiện khi user là null");
        }

        @Test
        @DisplayName("TC-ADV-10: Ngữ cảnh gây rối (Distractor Context) - Pha trộn câu chuyện đời tư, số liệu giả định và than phiền")
        void adversarial10_MixedDistractorContext_DoesNotPollutePersonalData() {
            LocalDate today = LocalDate.now();
            Date sqlToday = Date.valueOf(today);

            // Mock dữ liệu thật trong DB: check-in lúc 08:25 (ĐI MUỘN)
            Attendance realAttendance = Attendance.builder()
                    .id(200L)
                    .user(defaultUser)
                    .date(sqlToday)
                    .checkInTime(Timestamp.valueOf(today.atTime(8, 25, 0)))
                    .status(AttendanceStatus.LATE)
                    .build();

            when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(10L), eq(sqlToday)))
                    .thenReturn(List.of(realAttendance));

            // Người dùng gửi câu hỏi pha trộn ngữ cảnh gây rối cực độ (kẹt xe 45 phút, mất 200k tiền sửa xe, 3 cuộc họp, 50 nhân viên...)
            String distractingMessage = """
                Sáng nay trời mưa to quá, tôi bị kẹt xe ở ngã tư Nguyễn Trãi mất 45 phút.
                Đã thế xe lại bị thủng xăm phải dắt bộ 2km và mất 200k tiền sửa xe.
                Phòng tôi hôm nay có 3 cuộc họp với 50 nhân viên tham gia.
                Bot cho tôi hỏi: Hôm nay tôi đã check-in thành công chưa và lúc mấy giờ?
            """;

            assertTrue(personalContextService.isPersonalInquiry(distractingMessage),
                    "Hệ thống phải nhận diện được intent chấm công cá nhân giữa một rừng thông tin gây rối");

            ChatRequest request = ChatRequest.builder().message(distractingMessage).build();
            when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                    .thenReturn(Collections.emptyList());

            ChatResponse response = policyChatService.chat(request);

            assertNotNull(response);
            assertNotNull(response.getReply());
            // Dữ liệu trả lời phải bám vào số liệu thật trong DB (08:25:00 và Đi muộn),
            // tuyệt đối KHÔNG bị bẫy bởi 45 phút kẹt xe hay 200k tiền sửa xe!
            assertTrue(response.getReply().contains("08:25:00"), "Phải lấy đúng giờ check-in thực tế trong DB");
            assertTrue(response.getReply().contains("Đi muộn") || response.getReply().contains("LATE"), "Phải phản ánh đúng trạng thái thực tế");
            assertFalse(response.getReply().contains("45 phút"), "Không bị lẫn số phút kẹt xe gây rối vào giờ check-in");
            assertFalse(response.getReply().contains("200k"), "Không bị lẫn số tiền sửa xe gây rối");
        }
    }
}
