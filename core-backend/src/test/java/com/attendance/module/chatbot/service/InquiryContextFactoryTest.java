package com.attendance.module.chatbot.service;

import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.context.SubjectType;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InquiryContextFactoryTest {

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

    private InquiryContextFactory factory;

    private User employee;
    private User manager;
    private Department dept;
    private Shift shift;

    @BeforeEach
    void setUp() {
        MultiDomainClassifier classifier = new MultiDomainClassifier(new com.attendance.module.chatbot.service.client.MockEmbeddingClient(), null);
        classifier.initAnchors();

        factory = new InquiryContextFactory(
                dataScopeService,
                scheduleRepository,
                attendanceRepository,
                annualLeaveService,
                leaveRequestRepository,
                userRepository,
                classifier,
                new SecurityPrivacyInterceptor(),
                null
        );

        manager = User.builder()
                .id(1L)
                .fullName("Lê Trưởng Phòng")
                .email("truongphong@congty.com")
                .build();

        dept = Department.builder()
                .id(10L)
                .departmentName("Phòng CNTT")
                .manager(manager)
                .build();

        employee = User.builder()
                .id(50L)
                .fullName("Trần Nhân Viên")
                .email("nhanvien@congty.com")
                .departmentEntity(dept)
                .build();

        shift = Shift.builder()
                .id(1L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 30))
                .build();
    }

    @Test
    @DisplayName("Subject resolution: Detect manager vs self")
    void testSubjectResolutionManagerVsSelf() {
        // Hỏi về Trưởng phòng / Giám đốc
        UserInquiryContext ctxMgr1 = factory.buildContext("hôm nay trưởng phòng trực tiếp của t đã điểm danh chưa", employee);
        assertEquals(SubjectType.MANAGER, ctxMgr1.subject().targetType());
        assertTrue(ctxMgr1.subject().targetPerson().isPresent());
        assertEquals("Lê Trưởng Phòng", ctxMgr1.subject().targetPerson().get().getFullName());

        UserInquiryContext ctxMgr2 = factory.buildContext("hôm nay giám đốc của tôi đã điểm danh chưa", employee);
        assertEquals(SubjectType.MANAGER, ctxMgr2.subject().targetType());

        // Hỏi về chính mình
        UserInquiryContext ctxSelf = factory.buildContext("hôm nay tôi đã check-in chưa", employee);
        assertEquals(SubjectType.SELF, ctxSelf.subject().targetType());
        assertTrue(ctxSelf.subject().isSelf());
    }

    @Test
    @DisplayName("Shift schedule ground-truth lookup")
    void testShiftContextBuilding() {
        UserShiftSchedule schedule = UserShiftSchedule.builder()
                .id(100L)
                .user(employee)
                .shift(shift)
                .build();

        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(50L), any(Date.class)))
                .thenReturn(List.of(schedule));

        UserInquiryContext context = factory.buildContext("hôm nay tôi làm ca gì", employee);

        assertTrue(context.shift().hasShift());
        assertEquals("Ca hành chính", context.shift().shift().getShiftName());
        assertEquals(LocalTime.of(8, 0), context.shift().shift().getStartTime());
        assertEquals(LocalTime.of(17, 0), context.shift().shift().getEndTime());
    }

    @Test
    @DisplayName("Domain resolution: Classifies business domains during buildContext")
    void testDomainResolutionInBuildContext() {
        UserInquiryContext ctx1 = factory.buildContext("bây h là 7h49, t điểm danh lúc này có được không", employee);
        assertTrue(ctx1.activeDomains().contains(BusinessDomain.SCHEDULE));

        UserInquiryContext ctx2 = factory.buildContext("ca làm việc hôm nay của t kết thúc lúc 12h đúng không", employee);
        assertTrue(ctx2.activeDomains().contains(BusinessDomain.SCHEDULE));

        UserInquiryContext ctx3 = factory.buildContext("hôm nay trưởng phòng trực tiếp của t đã điểm danh chưa", employee);
        assertTrue(ctx3.activeDomains().contains(BusinessDomain.AUTH) || ctx3.activeDomains().contains(BusinessDomain.ATTENDANCE));

        UserInquiryContext ctx4 = factory.buildContext("hiện tại mức lương cơ bản của t là 20 triệu đúng không", employee);
        assertTrue(ctx4.activeDomains().contains(BusinessDomain.PAYROLL));
    }
}
