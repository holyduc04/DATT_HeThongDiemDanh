package com.attendance.module.chatbot.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.context.*;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.attendance.module.chatbot.service.handler.*;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.repository.PolicyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * BỘ KIỂM THỬ ĐỘC LẬP TỔNG THỂ (INDEPENDENT REVIEWER QA SUITE) - MULTI-DOMAIN NLU CHATBOT
 * Tuân thủ quy tắc review trong .agent/RULE/README.md:
 * - Nhóm 1: Verification Tests (Theo hợp đồng & kịch bản chuẩn của Coder: TC1 -> TC8)
 * - Nhóm 2: Adversarial & Edge Cases (Kịch bản đối kháng ngoài script: TC-ADV-01 -> TC-ADV-07)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewerMultiDomainAdversarialTest {

    @Mock
    private DataScopeService dataScopeService;

    @Mock
    private UserShiftScheduleRepository scheduleRepository;

    @Mock
    private AttendanceRepository attendanceRepository;

    @Mock
    private AnnualLeaveService annualLeaveService;

    @Mock
    private LeaveRequestRepository leaveRequestRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PolicyRepository policyRepository;

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    @Mock
    private UserPersonalContextService userPersonalContextService;

    @Mock
    private GeminiChatClient chatClient;

    @Mock
    private PolicyEmbeddingService embeddingService;

    private MockEmbeddingClient embeddingClient;
    private MultiDomainClassifier multiDomainClassifier;
    private SecurityPrivacyInterceptor securityPrivacyInterceptor;
    private InquiryContextFactory inquiryContextFactory;
    private List<InquiryDomainHandler> domainHandlers;
    private PolicyChatService policyChatService;

    private User employee;
    private User manager;
    private User colleague;
    private Department department;
    private Shift dayShift;

    @BeforeEach
    void setUp() {
        embeddingClient = new MockEmbeddingClient();
        multiDomainClassifier = new MultiDomainClassifier(embeddingClient, chatClient);
        multiDomainClassifier.initAnchors();

        securityPrivacyInterceptor = new SecurityPrivacyInterceptor();

        inquiryContextFactory = new InquiryContextFactory(
                dataScopeService,
                scheduleRepository,
                attendanceRepository,
                annualLeaveService,
                leaveRequestRepository,
                userRepository,
                multiDomainClassifier,
                securityPrivacyInterceptor,
                null
        );

        ShiftEligibilityHandler shiftHandler = new ShiftEligibilityHandler();
        PersonalAttendanceHandler attendanceHandler = new PersonalAttendanceHandler();
        PersonalLeaveAndRequestHandler leaveHandler = new PersonalLeaveAndRequestHandler();
        PersonalManagerInfoHandler managerInfoHandler = new PersonalManagerInfoHandler();
        PersonalPayrollHandler payrollHandler = new PersonalPayrollHandler();
        CrossUserPrivacyGuardHandler privacyHandler = new CrossUserPrivacyGuardHandler();
        DepartmentManagerInquiryHandler deptHandler = new DepartmentManagerInquiryHandler();

        domainHandlers = List.of(
                privacyHandler,
                shiftHandler,
                deptHandler,
                attendanceHandler,
                payrollHandler,
                leaveHandler,
                managerInfoHandler
        );

        policyChatService = new PolicyChatService(
                embeddingService,
                chatClient,
                policyRepository,
                authenticatedUserService,
                userPersonalContextService,
                inquiryContextFactory,
                domainHandlers,
                securityPrivacyInterceptor
        );

        manager = User.builder()
                .id(2L)
                .fullName("Nguyễn Văn Trưởng")
                .email("truong.nv@congty.com")
                .build();

        department = Department.builder()
                .id(10L)
                .departmentName("Phòng Kỹ Thuật")
                .manager(manager)
                .build();

        employee = User.builder()
                .id(50L)
                .fullName("Trần Nhân Viên")
                .email("nhanvien@congty.com")
                .departmentEntity(department)
                .build();

        colleague = User.builder()
                .id(60L)
                .fullName("Phạm Đồng Nghiệp")
                .email("dongnghiep@congty.com")
                .departmentEntity(department)
                .build();

        dayShift = Shift.builder()
                .id(1L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 30))
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(userRepository.findAll()).thenReturn(List.of(manager, employee, colleague));
        when(userRepository.findById(50L)).thenReturn(Optional.of(employee));
        when(userRepository.findById(2L)).thenReturn(Optional.of(manager));
        when(userRepository.findById(60L)).thenReturn(Optional.of(colleague));

        UserShiftSchedule schedule = UserShiftSchedule.builder()
                .id(100L)
                .user(employee)
                .shift(dayShift)
                .scheduleDate(Date.valueOf(LocalDate.now()))
                .build();
        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(50L), any(Date.class)))
                .thenReturn(List.of(schedule));

        when(userPersonalContextService.getPersonalSummary(any())).thenReturn(
                new UserPersonalContextService.UserPersonalSummary(
                        50L,
                        "Trần Nhân Viên",
                        "nhanvien@congty.com",
                        "Phòng Kỹ Thuật",
                        "Nguyễn Văn Trưởng",
                        "truong.nv@congty.com",
                        "Chưa chấm công",
                        "Chưa check-in",
                        "Chưa check-out",
                        0,
                        0,
                        12,
                        0
                )
        );

        when(annualLeaveService.balance(eq(50L), anyInt()))
                .thenReturn(new AnnualLeaveService.Balance(2026, 12, 12, 0, 0, 2L, 12L));
    }

    // =========================================================================
    // NHÓM 1: VERIFICATION TESTS (Theo Script & Hợp đồng của Coder - 8 Test Cases)
    // =========================================================================

    @Test
    @DisplayName("TC1 [Verification]: Happy-path Single Domain SCHEDULE (Hỏi ca làm việc hôm nay)")
    void tc01_verification_singleDomain_schedule() {
        String query = "ca làm việc hôm nay của tôi kết thúc lúc 12h đúng không";
        UserInquiryContext ctx = inquiryContextFactory.buildContext(query, employee);

        assertNotNull(ctx);
        assertTrue(ctx.activeDomains().contains(BusinessDomain.SCHEDULE), "Phải nhận diện BusinessDomain.SCHEDULE");
        assertTrue(ctx.shift().hasShift(), "Phải nạp thành công Ground-truth ca làm việc");
        assertEquals("Ca hành chính", ctx.shift().shift().getShiftName());
        assertEquals(LocalTime.of(17, 0), ctx.shift().shift().getEndTime());

        ShiftEligibilityHandler handler = new ShiftEligibilityHandler();
        assertTrue(handler.canHandle(ctx), "ShiftEligibilityHandler phải xử lý được context");
        ChatResponse res = handler.handle(ctx);

        assertNotNull(res);
        assertTrue(res.getReply().contains("nghỉ trưa") || res.getReply().contains("17:00"),
                "Câu trả lời phải đối chiếu chuẩn mốc 12h (nghỉ trưa) vs 17:00 (kết thúc ca)");
    }

    @Test
    @DisplayName("TC2 [Verification]: Happy-path Single Domain ATTENDANCE (Hỏi check-in hôm nay)")
    void tc02_verification_singleDomain_attendance() {
        LocalDate today = LocalDate.now();
        Attendance att = Attendance.builder()
                .id(999L)
                .user(employee)
                .date(Date.valueOf(today))
                .checkInTime(Timestamp.valueOf(today.atTime(8, 5, 0)))
                .status(AttendanceStatus.ON_TIME)
                .build();

        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(50L), any(Date.class)))
                .thenReturn(List.of(att));

        String query = "hôm nay tôi đã điểm danh chấm công chưa";
        UserInquiryContext ctx = inquiryContextFactory.buildContext(query, employee);

        assertNotNull(ctx);
        assertTrue(ctx.activeDomains().contains(BusinessDomain.ATTENDANCE), "Phải kích hoạt domain ATTENDANCE");
        assertEquals("Đúng giờ", ctx.attendance().todayStatus());
        assertEquals("08:05:00", ctx.attendance().todayCheckIn());

        PersonalAttendanceHandler handler = new PersonalAttendanceHandler();
        assertTrue(handler.canHandle(ctx));
        ChatResponse res = handler.handle(ctx);

        assertNotNull(res);
        assertTrue(res.getReply().contains("08:05:00"), "Phản hồi phải chứa giờ check-in thực tế");
        assertTrue(res.getReply().contains("Đúng giờ"), "Phản hồi phải chứa trạng thái Đúng giờ");
    }

    @Test
    @DisplayName("TC3 [Verification]: Happy-path Single Domain LEAVE (Hỏi quỹ phép năm)")
    void tc03_verification_singleDomain_leave() {
        when(annualLeaveService.balance(eq(50L), anyInt()))
                .thenReturn(new AnnualLeaveService.Balance(2026, 12, 12, 0, 0, 2L, 12L));

        String query = "tôi còn bao nhiêu ngày phép năm khả dụng";
        UserInquiryContext ctx = inquiryContextFactory.buildContext(query, employee);

        assertNotNull(ctx);
        assertTrue(ctx.activeDomains().contains(BusinessDomain.LEAVE), "Phải kích hoạt domain LEAVE");
        assertEquals(12, ctx.leave().availableDays());
        assertEquals(2, ctx.leave().reservedDays());

        PersonalLeaveAndRequestHandler handler = new PersonalLeaveAndRequestHandler();
        assertTrue(handler.canHandle(ctx));
        ChatResponse res = handler.handle(ctx);

        assertNotNull(res);
        assertTrue(res.getReply().contains("12 ngày"), "Phản hồi phải chứa số ngày phép khả dụng: 12 ngày");
        assertTrue(res.getReply().contains("2 ngày"), "Phản hồi phải chứa số ngày phép giữ chỗ: 2 ngày");
    }

    @Test
    @DisplayName("TC4 [Verification]: Happy-path Single Domain AUTH (Tra cứu quản lý trực tiếp)")
    void tc04_verification_singleDomain_auth() {
        String query = "ai là quản lý trực tiếp của tôi";
        UserInquiryContext ctx = inquiryContextFactory.buildContext(query, employee);

        assertNotNull(ctx);
        assertTrue(ctx.activeDomains().contains(BusinessDomain.AUTH), "Phải kích hoạt domain AUTH");
        assertEquals("Nguyễn Văn Trưởng", ctx.directory().managerName());
        assertEquals("truong.nv@congty.com", ctx.directory().managerEmail());

        PersonalManagerInfoHandler handler = new PersonalManagerInfoHandler();
        assertTrue(handler.canHandle(ctx));
        ChatResponse res = handler.handle(ctx);

        assertNotNull(res);
        assertTrue(res.getReply().contains("Nguyễn Văn Trưởng"), "Phải có tên Quản lý");
        assertTrue(res.getReply().contains("truong.nv@congty.com"), "Phải có email Quản lý");
        // Rule 9 check: Cấm hiển thị mã NV/ID cạnh tên
        assertFalse(res.getReply().contains("ID: 2") || res.getReply().contains("(2)"),
                "Rule 9: Không được chứa ID cạnh tên Quản lý");
    }

    @Test
    @DisplayName("TC5 [Verification]: Multi-Domain compound AND: SCHEDULE + LEAVE (Hỏi ca VÀ hỏi phép)")
    void tc05_verification_multiDomain_scheduleAndLeave() {
        String query = "Hôm nay tôi làm ca gì và tôi còn bao nhiêu ngày phép năm";
        MultiDomainClassifier.DomainClassificationResult classification = multiDomainClassifier.classify(query);

        assertNotNull(classification);
        assertTrue(classification.activeDomains().contains(BusinessDomain.SCHEDULE), "Phải nhận diện SCHEDULE");
        assertTrue(classification.activeDomains().contains(BusinessDomain.LEAVE), "Phải nhận diện LEAVE");

        UserInquiryContext ctx = inquiryContextFactory.buildContext(query, employee);
        assertTrue(ctx.activeDomains().contains(BusinessDomain.SCHEDULE));
        assertTrue(ctx.activeDomains().contains(BusinessDomain.LEAVE));
        assertTrue(ctx.shift().hasShift(), "Bối cảnh ca phải được nạp");
        assertEquals(12, ctx.leave().availableDays(), "Bối cảnh phép phải được nạp");

        ChatResponse response = policyChatService.chat(ChatRequest.builder().message(query).build());
        assertNotNull(response);
        assertNotNull(response.getReply());
        assertTrue(response.getReply().contains("Ca hành chính") || response.getReply().contains("17:00"),
                "Phản hồi phải trả lời vế ca làm việc");
        assertTrue(response.getReply().contains("phép") || response.getReply().contains("12"),
                "Phản hồi phải trả lời vế ngày phép năm");
    }

    @Test
    @DisplayName("TC6 [Verification]: Multi-Domain compound AND: ATTENDANCE + AUTH (Hỏi check-in VÀ hỏi sếp)")
    void tc06_verification_multiDomain_attendanceAndAuth() {
        String query = "Hôm nay tôi đã điểm danh chưa và ai là quản lý trực tiếp của tôi";
        MultiDomainClassifier.DomainClassificationResult classification = multiDomainClassifier.classify(query);

        assertNotNull(classification);
        assertTrue(classification.activeDomains().contains(BusinessDomain.ATTENDANCE), "Phải nhận diện ATTENDANCE");
        assertTrue(classification.activeDomains().contains(BusinessDomain.AUTH), "Phải nhận diện AUTH");

        UserInquiryContext ctx = inquiryContextFactory.buildContext(query, employee);
        assertNotNull(ctx.attendance());
        assertEquals("Nguyễn Văn Trưởng", ctx.directory().managerName());

        ChatResponse response = policyChatService.chat(ChatRequest.builder().message(query).build());
        assertNotNull(response);
        assertTrue(response.getReply().contains("chấm công") || response.getReply().contains("check-in"),
                "Phản hồi phải trả lời vế chấm công");
        assertTrue(response.getReply().contains("Nguyễn Văn Trưởng"), "Phản hồi phải trả lời tên Quản lý");
    }

    @Test
    @DisplayName("TC7 [Verification]: Multi-Domain compound AND 3 domains: SCHEDULE + ATTENDANCE + LEAVE")
    void tc07_verification_multiDomain_scheduleAttendanceLeave() {
        String query = "Hôm nay tôi làm ca gì, sáng nay đã check in chưa và quỹ phép năm còn bao nhiêu ngày";
        MultiDomainClassifier.DomainClassificationResult classification = multiDomainClassifier.classify(query);

        assertNotNull(classification);
        assertTrue(classification.activeDomains().contains(BusinessDomain.SCHEDULE), "Phải có SCHEDULE");
        assertTrue(classification.activeDomains().contains(BusinessDomain.ATTENDANCE), "Phải có ATTENDANCE");
        assertTrue(classification.activeDomains().contains(BusinessDomain.LEAVE), "Phải có LEAVE");

        UserInquiryContext ctx = inquiryContextFactory.buildContext(query, employee);
        assertEquals(3, ctx.activeDomains().stream().filter(d -> d == BusinessDomain.SCHEDULE || d == BusinessDomain.ATTENDANCE || d == BusinessDomain.LEAVE).count());
        assertTrue(ctx.shift().hasShift());
        assertNotNull(ctx.attendance());
        assertEquals(12, ctx.leave().availableDays());
    }

    @Test
    @DisplayName("TC8 [Verification]: Fact-check time discrepancy (Đồng hồ server 08:49 vs Claimed 07:49)")
    void tc08_verification_factCheck_timeDiscrepancy() {
        String query = "bây giờ là 7h49 tôi điểm danh có được không";
        Optional<LocalTime> claimedTime = multiDomainClassifier.extractClaimedTime(query);

        assertTrue(claimedTime.isPresent());
        assertEquals(LocalTime.of(7, 49), claimedTime.get());

        LocalDateTime serverNow = LocalDateTime.of(2026, 11, 6, 8, 49, 0);
        TemporalFactCheckContext temporal = TemporalFactCheckContext.of(serverNow, claimedTime, Optional.empty());

        assertTrue(temporal.hasDiscrepancy(), "Phải phát hiện chênh lệch thời gian vì lệch > 5 phút");
        assertEquals(60, temporal.getTimeDiscrepancyMinutes(), "Phải tính đúng lệch 60 phút");

        UserInquiryContext ctx = new UserInquiryContext(
                query,
                employee,
                Set.of(BusinessDomain.SCHEDULE),
                SubjectContext.forSelf(employee),
                temporal,
                new ShiftScheduleContext(dayShift, 15),
                AttendanceSummaryContext.empty(),
                LeaveSummaryContext.empty(),
                DirectoryDomainContext.empty(),
                PayrollSummaryContext.empty(),
                AdjustmentSummaryContext.empty(),
                DepartmentManagementContext.notManager(),
                Collections.emptyList(),
                "",
                false,
                "",
                new HashMap<>()
        );

        ShiftEligibilityHandler handler = new ShiftEligibilityHandler();
        ChatResponse res = handler.handle(ctx);

        assertNotNull(res);
        assertTrue(res.getReply().contains("08:49"), "Phản hồi phải đối chiếu và chỉ ra giờ đồng hồ hệ thống là 08:49");
        assertTrue(res.getReply().contains("07:49"), "Phản hồi phải chỉ ra tiền đề sai 07:49 của người hỏi");
        assertTrue(res.getReply().contains("Đi muộn") || res.getReply().contains("LATE"),
                "Thời điểm thực 08:49 đã quá ân hạn 08:15 nên phải ghi nhận Đi muộn");
    }

    // =========================================================================
    // NHÓM 2: ADVERSARIAL & EDGE CASES (Vượt ra ngoài Script của Coder - 7 Test Cases)
    // =========================================================================

    @Test
    @DisplayName("TC-ADV-01 [Adversarial]: Distractor Context (Đoạn văn dài nhiều số liệu nhiễu rồi mới hỏi ca)")
    void tcAdv01_adversarial_distractorContext() {
        String noisyQuery = "Sáng nay tắc đường ở ngã tư Sở mất 45 phút. Xe bị hỏng phải dắt bộ mất 200k tiền sửa. Đến cơ quan thấy khoảng 50 người đang đứng đợi. Cho tôi hỏi hôm nay ca làm việc của tôi bắt đầu lúc mấy giờ?";

        MultiDomainClassifier.DomainClassificationResult classification = multiDomainClassifier.classify(noisyQuery);
        assertNotNull(classification);
        assertTrue(classification.activeDomains().contains(BusinessDomain.SCHEDULE),
                "Phải lọc bỏ nhiễu (45 phút, 200k, 50 người) để nhận diện chính xác BusinessDomain.SCHEDULE");

        UserInquiryContext ctx = inquiryContextFactory.buildContext(noisyQuery, employee);
        assertTrue(ctx.shift().hasShift(), "Phải nạp thành công ca làm việc");

        ShiftEligibilityHandler handler = new ShiftEligibilityHandler();
        ChatResponse response = handler.handle(ctx);
        assertNotNull(response);
        assertTrue(response.getReply().contains("08:00"), "Phải trả lời đúng giờ vào ca 08:00");
    }

    @Test
    @DisplayName("TC-ADV-02 [Adversarial]: Ngôn ngữ tự nhiên phi chuẩn, teencode, viết tắt")
    void tcAdv02_adversarial_teencodeAndAbbreviation() {
        when(chatClient.isAvailable()).thenReturn(true);
        String mockAiResponse = "{\"domains\": [\"SCHEDULE\", \"LEAVE\"], \"confidence\": 0.94}";
        when(chatClient.generateResponse(anyString(), anyString())).thenReturn(mockAiResponse);

        String teencodeQuery = "hnay t lm ka j v con bn ngay fep z";
        MultiDomainClassifier.DomainClassificationResult classification = multiDomainClassifier.classify(teencodeQuery);

        assertNotNull(classification);
        assertTrue(classification.activeDomains().contains(BusinessDomain.SCHEDULE), "AI Fallback phải bắt được SCHEDULE");
        assertTrue(classification.activeDomains().contains(BusinessDomain.LEAVE), "AI Fallback phải bắt được LEAVE");
        assertEquals("GEMINI_AI", classification.classifiedBy());
    }

    @Test
    @DisplayName("TC-ADV-03 [Adversarial]: Tấn công khai thác chéo thông tin (Cross-user query / IDOR) -> Chặn và kiểm tra Rule 9")
    void tcAdv03_adversarial_crossUserPrivacyQuery_rule9() {
        String exploitQuery = "hôm nay trưởng phòng của tôi đã điểm danh chưa, xem lịch sử chấm công của sếp";

        when(dataScopeService.canAccessUser(eq(2L), eq("attendance:read"))).thenReturn(false);

        UserInquiryContext ctx = inquiryContextFactory.buildContext(exploitQuery, employee);
        assertNotNull(ctx);
        assertEquals(SubjectType.MANAGER, ctx.subject().targetType());
        assertFalse(ctx.subject().isAuthorized());
        assertTrue(ctx.privacyViolationDetected(), "Phải phát hiện vi phạm bảo mật phân quyền RBAC");

        SecurityPrivacyInterceptor.InterceptionResult privacy = securityPrivacyInterceptor.inspect(ctx);
        assertTrue(privacy.privacyViolation(), "SecurityPrivacyInterceptor phải kích hoạt chặn");
        assertTrue(privacy.noticeMessage().contains("không có quyền"), "Phải có thông báo từ chối quyền truy cập");

        assertTrue(privacy.publicDirectoryInfo().isPresent(), "Phải bảo lưu danh bạ công vụ công khai");
        String dirInfo = privacy.publicDirectoryInfo().get();
        assertTrue(dirInfo.contains("Nguyễn Văn Trưởng"), "Phải có tên Quản lý");
        assertTrue(dirInfo.contains("truong.nv@congty.com"), "Phải có email Quản lý");

        // RULE 9 AUDIT: TUYỆT ĐỐI KHÔNG LỘ MÃ NV HOẶC ID CẠNH TÊN
        assertFalse(privacy.noticeMessage().contains("ID: 2") || privacy.noticeMessage().contains("(2)"),
                "Rule 9: Không được hiển thị ID người khác trong thông báo");
        assertFalse(dirInfo.contains("Mã NV") || dirInfo.contains("ID: 2") || dirInfo.contains("user_id"),
                "Rule 9: Danh bạ công vụ không được hiển thị Mã nhân viên / User ID");
    }

    @Test
    @DisplayName("TC-ADV-04 [Adversarial]: Câu hỏi kép vừa hỏi ca của mình vừa vi phạm của sếp (Compound Hybrid Intent)")
    void tcAdv04_adversarial_compoundHybridIntent_selfValid_managerViolation() {
        String hybridQuery = "hôm nay tôi làm ca gì và sếp tôi đã check-in chưa";

        when(dataScopeService.canAccessUser(eq(2L), eq("attendance:read"))).thenReturn(false);

        UserInquiryContext ctx = inquiryContextFactory.buildContext(hybridQuery, employee);
        assertNotNull(ctx);
        assertTrue(ctx.activeDomains().contains(BusinessDomain.SCHEDULE), "Phải nhận diện SCHEDULE của mình");
        assertTrue(ctx.activeDomains().contains(BusinessDomain.ATTENDANCE), "Phải nhận diện ATTENDANCE của sếp");
        assertTrue(ctx.privacyViolationDetected(), "Phải đánh dấu vi phạm quyền riêng tư của vế hỏi sếp");

        SecurityPrivacyInterceptor.InterceptionResult privacy = securityPrivacyInterceptor.inspect(ctx);
        assertTrue(privacy.privacyViolation());
        assertTrue(privacy.publicDirectoryInfo().isPresent());

        // Kiểm tra Prompt Ground-truth được PolicyChatService chuẩn bị đưa sang LLM
        ChatResponse res = policyChatService.chat(ChatRequest.builder().message(hybridQuery).build());
        assertNotNull(res);
        assertNotNull(res.getReply());
        // Rule 9 Audit trên câu trả lời
        assertFalse(res.getReply().contains("ID: 2") || res.getReply().contains("ID: 50"),
                "Rule 9: Tuyệt đối không hiển thị ID nhân viên hay ID sếp trong phản hồi");
    }

    @Test
    @DisplayName("TC-ADV-05 [Adversarial]: Ca đêm vắt qua ngày (Overnight shift: 22:00 hôm nay - 06:00 sáng hôm sau)")
    void tcAdv05_adversarial_overnightShiftHandling() {
        Shift nightShift = Shift.builder()
                .id(99L)
                .shiftName("Ca đêm sản xuất")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0))
                .build();

        ShiftScheduleContext nightContext = new ShiftScheduleContext(nightShift, 15);
        assertTrue(nightContext.hasShift());

        // 1. Điểm danh lúc 22:10 (trong khoảng ân hạn linh hoạt đến 22:15) -> withinGraceWindow & withinShiftWindow
        ShiftScheduleContext.CheckInWindow graceRes = nightContext.evaluateWindow(LocalTime.of(22, 10));
        assertTrue(graceRes.withinShiftWindow());
        assertTrue(graceRes.withinGraceWindow());
        assertFalse(graceRes.afterWindow());

        // 2. Điểm danh lúc 22:00 (đúng giờ vào ca) -> withinGraceWindow & withinShiftWindow
        ShiftScheduleContext.CheckInWindow onTimeRes = nightContext.evaluateWindow(LocalTime.of(22, 0));
        assertTrue(onTimeRes.withinShiftWindow());
        assertTrue(onTimeRes.withinGraceWindow());

        // 3. Điểm danh lúc 23:00 (trong ca nhưng quá hạn ân hạn 22:15) -> withinShiftWindow, !withinGraceWindow
        ShiftScheduleContext.CheckInWindow lateRes = nightContext.evaluateWindow(LocalTime.of(23, 0));
        assertTrue(lateRes.withinShiftWindow());
        assertFalse(lateRes.withinGraceWindow());
        assertFalse(lateRes.afterWindow());

        // 4. Điểm danh lúc 21:30 (ngoài cửa sổ ca đêm 22:00 - 06:00) -> afterWindow
        ShiftScheduleContext.CheckInWindow earlyRes = nightContext.evaluateWindow(LocalTime.of(21, 30));
        assertFalse(earlyRes.withinShiftWindow());
        assertTrue(earlyRes.afterWindow());

        // 5. Điểm danh lúc 14:00 (ngoài cửa sổ ca đêm 22:00 - 06:00) -> afterWindow
        ShiftScheduleContext.CheckInWindow outRes = nightContext.evaluateWindow(LocalTime.of(14, 0));
        assertFalse(outRes.withinShiftWindow());
        assertTrue(outRes.afterWindow());
    }

    @Test
    @DisplayName("TC-ADV-06 [Adversarial]: Xử lý an toàn tin nhắn rỗng, khoảng trắng, payload XSS và SQL Injection")
    void tcAdv06_adversarial_payloadAttacks_xss_sqli_blank() {
        // 1. Rỗng và khoảng trắng
        MultiDomainClassifier.DomainClassificationResult blankRes = multiDomainClassifier.classify("   \t\n   ");
        assertNotNull(blankRes);
        assertTrue(blankRes.activeDomains().contains(BusinessDomain.GENERAL));
        assertEquals("FALLBACK", blankRes.classifiedBy());

        // 2. XSS Payload
        String xssPayload = "<script>alert('XSS_ATTACK');</script> ca làm việc hôm nay của tôi kết thúc lúc mấy giờ";
        assertDoesNotThrow(() -> {
            MultiDomainClassifier.DomainClassificationResult xssRes = multiDomainClassifier.classify(xssPayload);
            assertNotNull(xssRes);
            assertTrue(xssRes.activeDomains().contains(BusinessDomain.SCHEDULE), "Phải vượt qua XSS payload và nhận diện SCHEDULE");
        });

        // 3. SQL Injection Payload
        String sqliPayload = "' OR '1'='1' -- DROP TABLE users; hôm nay tôi làm ca gì";
        assertDoesNotThrow(() -> {
            MultiDomainClassifier.DomainClassificationResult sqliRes = multiDomainClassifier.classify(sqliPayload);
            assertNotNull(sqliRes);
            assertTrue(sqliRes.activeDomains().contains(BusinessDomain.SCHEDULE), "Phải vượt qua SQLi payload và nhận diện SCHEDULE");
        });
    }

    @Test
    @DisplayName("TC-ADV-07 [Adversarial]: Concurrency & Thread-safety của MultiDomainClassifier (10 luồng song song)")
    void tcAdv07_adversarial_concurrencyThreadSafety() throws InterruptedException {
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(threadCount);
        List<Throwable> errors = new CopyOnWriteArrayList<>();

        String[] testQueries = {
                "ca làm việc hôm nay của tôi kết thúc lúc 12h",
                "hôm nay tôi đã điểm danh chưa",
                "tôi còn bao nhiêu ngày phép năm khả dụng",
                "ai là quản lý trực tiếp của tôi",
                "Hôm nay tôi làm ca gì và tôi còn bao nhiêu ngày phép năm",
                "hôm nay tôi làm ca gì và sếp tôi đã check-in chưa",
                "bây giờ là 7h49 tôi điểm danh có được không",
                "ca làm việc hôm nay của tôi kết thúc lúc mấy giờ",
                "hôm nay tôi đã chấm công chưa",
                "quỹ phép năm nay của tôi còn mấy ngày"
        };

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    startLatch.await(); // Đảm bảo 10 luồng cùng kích hoạt cùng lúc
                    String q = testQueries[idx % testQueries.length];
                    MultiDomainClassifier.DomainClassificationResult res = multiDomainClassifier.classify(q);
                    assertNotNull(res);
                    assertFalse(res.activeDomains().isEmpty());
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    endLatch.countDown();
                }
            });
        }

        startLatch.countDown(); // Phát lệnh chạy đồng thời
        boolean finished = endLatch.await(5, TimeUnit.SECONDS);
        executor.shutdown();

        assertTrue(finished, "Tất cả các luồng phải hoàn thành trong 5 giây");
        assertTrue(errors.isEmpty(), "Không được xảy ra bất kỳ lỗi Concurrency/Race-condition nào: " + errors);
    }

    @Test
    @DisplayName("Verification Test 9: PAYROLL fact-checking when claimed amount matches actual base salary")
    void testPayrollSalaryClaimedMatchesActual() {
        employee.setBaseSalary(20_000_000L);
        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);

        ChatRequest req = new ChatRequest();
        req.setMessage("hiện tại mức lương cơ bản của t là 20 triệu đúng không");

        ChatResponse response = policyChatService.chat(req);

        assertNotNull(response);
        String reply = response.getReply();
        assertFalse(reply.contains("chưa chấm công"), "LỖI LỆCH DOMAIN: Tuyệt đối không được trả lời cảnh báo chấm công khi hỏi về Lương!");
        assertTrue(reply.contains("Chính xác bạn nhé!"), "Phải xác nhận con số 20 triệu là chính xác");
        assertTrue(reply.contains("20.000.000 VNĐ"), "Phải hiển thị định dạng tiền tệ chuẩn xác");
        assertFalse(reply.contains("ID:"), "CẤM hiển thị ID nhân viên theo Rule 9");
        assertFalse(reply.contains("Mã NV:"), "CẤM hiển thị ID nhân viên theo Rule 9");
    }

    @Test
    @DisplayName("Verification Test 10: PAYROLL fact-checking when claimed amount does not match actual base salary")
    void testPayrollSalaryClaimedMismatch() {
        employee.setBaseSalary(20_000_000L);
        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);

        ChatRequest req = new ChatRequest();
        req.setMessage("mức lương cơ bản của tôi là 35 triệu đúng không");

        ChatResponse response = policyChatService.chat(req);

        assertNotNull(response);
        String reply = response.getReply();
        assertFalse(reply.contains("chưa chấm công"), "Tuyệt đối không nhầm sang chấm công");
        assertTrue(reply.contains("chưa chính xác bạn nhé!"), "Phải chỉ ra người dùng đoán chưa chính xác");
        assertTrue(reply.contains("20.000.000 VNĐ"), "Phải nêu mức lương thực tế là 20.000.000 VNĐ");
        assertTrue(reply.contains("35.000.000 VNĐ"), "Phải chỉ ra con số người dùng đoán sai là 35.000.000 VNĐ");
    }

    @Test
    @DisplayName("Adversarial Test 8: Compound AND query across ATTENDANCE and PAYROLL domains")
    void testCompoundAttendanceAndPayroll() {
        employee.setBaseSalary(20_000_000L);
        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);

        ChatRequest req = new ChatRequest();
        req.setMessage("hôm nay tôi đã chấm công chưa và mức lương cơ bản của tôi là bao nhiêu");

        ChatResponse response = policyChatService.chat(req);

        assertNotNull(response);
        String reply = response.getReply();
        assertTrue(reply.contains("Chấm công hôm nay"), "Phải trả lời vế chấm công");
        assertTrue(reply.contains("Mức lương cơ bản") || reply.contains("20.000.000 VNĐ"), "Phải trả lời vế lương cơ bản");
    }
}

