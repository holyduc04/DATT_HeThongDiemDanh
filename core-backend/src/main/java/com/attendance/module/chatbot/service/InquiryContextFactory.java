package com.attendance.module.chatbot.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.context.*;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Factory lắp ráp Ngữ cảnh tổng hợp đa chiều (Composite Context Tree) từ các Repository nghiệp vụ.
 * Tích hợp MultiDomainClassifier nhận diện tập hợp các Domain được kích hoạt (quan hệ AND).
 */
@Slf4j
@Service
public class InquiryContextFactory {

    private final DataScopeService dataScopeService;
    private final UserShiftScheduleRepository scheduleRepository;
    private final AttendanceRepository attendanceRepository;
    private final AnnualLeaveService annualLeaveService;
    private final LeaveRequestRepository leaveRequestRepository;
    private final UserRepository userRepository;
    private final com.attendance.module.auth.repository.DepartmentRepository departmentRepository;
    private final MultiDomainClassifier multiDomainClassifier;
    private final SecurityPrivacyInterceptor securityPrivacyInterceptor;
    private final ContractSalaryVersionRepository contractSalaryVersionRepository;
    private final com.attendance.module.chatbot.service.client.EmbeddingClient subjectEmbeddingClient;

    private static final String ANCHOR_SUBJECT_MANAGER = "trưởng phòng quản lý giám đốc";
    private static final String ANCHOR_SUBJECT_BOSS = "sếp";
    private static final String ANCHOR_SUBJECT_TEAM = "phòng mình quân số";
    private static final String ANCHOR_SUBJECT_COLLEAGUE = "đồng nghiệp nhân viên khác";

    private volatile float[] vecSubjectManager;
    private volatile float[] vecSubjectBoss;
    private volatile float[] vecSubjectTeam;
    private volatile float[] vecSubjectColleague;

    private static final Pattern TIME_PATTERN = Pattern.compile("(?i)\\b(\\d{1,2})(?:[h:](?:(\\d{1,2}))?)\\b");

    @Autowired
    public InquiryContextFactory(
            @Autowired(required = false) DataScopeService dataScopeService,
            @Autowired(required = false) UserShiftScheduleRepository scheduleRepository,
            @Autowired(required = false) AttendanceRepository attendanceRepository,
            @Autowired(required = false) AnnualLeaveService annualLeaveService,
            @Autowired(required = false) LeaveRequestRepository leaveRequestRepository,
            @Autowired(required = false) UserRepository userRepository,
            @Autowired(required = false) com.attendance.module.auth.repository.DepartmentRepository departmentRepository,
            @Autowired(required = false) MultiDomainClassifier multiDomainClassifier,
            @Autowired(required = false) SecurityPrivacyInterceptor securityPrivacyInterceptor,
            @Autowired(required = false) ContractSalaryVersionRepository contractSalaryVersionRepository) {
        this.dataScopeService = dataScopeService;
        this.scheduleRepository = scheduleRepository;
        this.attendanceRepository = attendanceRepository;
        this.annualLeaveService = annualLeaveService;
        this.leaveRequestRepository = leaveRequestRepository;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.subjectEmbeddingClient = new com.attendance.module.chatbot.service.client.MockEmbeddingClient();
        this.multiDomainClassifier = (multiDomainClassifier != null)
                ? multiDomainClassifier
                : new MultiDomainClassifier(this.subjectEmbeddingClient, null);
        this.securityPrivacyInterceptor = (securityPrivacyInterceptor != null)
                ? securityPrivacyInterceptor
                : new SecurityPrivacyInterceptor();
        this.contractSalaryVersionRepository = contractSalaryVersionRepository;
    }

    public InquiryContextFactory(
            DataScopeService dataScopeService,
            UserShiftScheduleRepository scheduleRepository,
            AttendanceRepository attendanceRepository,
            AnnualLeaveService annualLeaveService,
            LeaveRequestRepository leaveRequestRepository,
            UserRepository userRepository,
            MultiDomainClassifier multiDomainClassifier,
            SecurityPrivacyInterceptor securityPrivacyInterceptor,
            ContractSalaryVersionRepository contractSalaryVersionRepository) {
        this(dataScopeService, scheduleRepository, attendanceRepository, annualLeaveService, leaveRequestRepository, userRepository, null, multiDomainClassifier, securityPrivacyInterceptor, contractSalaryVersionRepository);
    }

    public InquiryContextFactory(
            DataScopeService dataScopeService,
            UserShiftScheduleRepository scheduleRepository,
            AttendanceRepository attendanceRepository,
            AnnualLeaveService annualLeaveService,
            LeaveRequestRepository leaveRequestRepository,
            UserRepository userRepository) {
        this(dataScopeService, scheduleRepository, attendanceRepository, annualLeaveService, leaveRequestRepository, userRepository, null, null, null, null);
    }

    @Transactional(readOnly = true)
    public UserInquiryContext buildContext(String userMessage, User currentUser) {
        LocalDateTime now = LocalDateTime.now();

        // 0. Phân loại đa miền bằng Vector Embedding + Gemini AI NLU (Multi-Domain Classifier)
        MultiDomainClassifier.DomainClassificationResult domainResult = (multiDomainClassifier != null)
                ? multiDomainClassifier.classify(userMessage)
                : null;

        Set<BusinessDomain> activeDomains = (domainResult != null && !domainResult.activeDomains().isEmpty())
                ? domainResult.activeDomains()
                : EnumSet.of(BusinessDomain.GENERAL);

        // 1. Phân tích thời gian và đối chiếu Fact-check (TemporalFactCheckContext)
        TemporalFactCheckContext temporal = buildTemporalContext(userMessage, domainResult != null ? domainResult.claimedTime() : Optional.empty(), now);
        LocalDate targetDate = temporal.claimedDate().orElse(now.toLocalDate());

        // 2. Phân tích chủ thể và quyền hạn (SubjectContext)
        SubjectContext subject = buildSubjectContext(userMessage, currentUser);

        // 3. Luôn nạp dữ liệu ca kíp hôm nay và ngày mai để Model có bối cảnh phân ca thực tế đầy đủ
        ShiftScheduleContext shift = buildShiftContext(currentUser, targetDate);
        ShiftScheduleContext tomorrowShift = buildShiftContext(currentUser, now.toLocalDate().plusDays(1));

        // 4. Luôn nạp dữ liệu chấm công của ngày khảo sát và tháng này
        AttendanceSummaryContext attendance = buildAttendanceContext(currentUser, targetDate);

        // 5. Luôn nạp dữ liệu nghỉ phép và quỹ phép năm
        LeaveSummaryContext leave = buildLeaveContext(currentUser, now.getYear());

        // 6. Nạp danh bạ công vụ, thông tin quản lý và cơ cấu chức năng phòng ban
        DirectoryDomainContext directory = buildDirectoryContext(currentUser, subject);

        // 7. Domain PAYROLL & ADJUSTMENT: Luôn nạp dữ liệu nền tảng cho Model làm bộ não suy luận
        PayrollSummaryContext payroll = buildPayrollContext(currentUser, now, attendance.monthWorkingDays());
        AdjustmentSummaryContext adjustment = buildAdjustmentContext(currentUser);

        // 8. Quản trị phòng ban (nếu là Trưởng phòng)
        DepartmentManagementContext departmentMgmt = buildDepartmentContextIfManager(currentUser, now.toLocalDate());

        // 9. Bổ sung siêu dữ liệu hỗ trợ Model suy luận
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("tomorrowShift", tomorrowShift);
        metadata.put("weeklySchedule", buildWeeklyScheduleSummary(currentUser, now.toLocalDate()));

        // 10. Kiểm tra chốt chặn bảo mật RBAC
        UserInquiryContext preContext = new UserInquiryContext(
                userMessage != null ? userMessage.trim() : "",
                currentUser,
                activeDomains,
                subject,
                temporal,
                shift,
                attendance,
                leave,
                directory,
                payroll,
                adjustment,
                departmentMgmt,
                Collections.emptyList(),
                "",
                false,
                "",
                metadata
        );

        SecurityPrivacyInterceptor.InterceptionResult privacy = (securityPrivacyInterceptor != null)
                ? securityPrivacyInterceptor.inspect(preContext)
                : SecurityPrivacyInterceptor.InterceptionResult.allowed();

        return new UserInquiryContext(
                preContext.rawMessage(),
                preContext.currentUser(),
                preContext.activeDomains(),
                preContext.subject(),
                preContext.temporal(),
                preContext.shift(),
                preContext.attendance(),
                preContext.leave(),
                preContext.directory(),
                preContext.payroll(),
                preContext.adjustment(),
                preContext.departmentMgmt(),
                Collections.emptyList(),
                "",
                privacy.privacyViolation(),
                privacy.privacyViolation() ? privacy.noticeMessage() : "",
                preContext.metadata()
        );
    }

    private TemporalFactCheckContext buildTemporalContext(String message, Optional<LocalTime> classifierClaimedTime, LocalDateTime now) {
        Optional<LocalTime> claimedTime = classifierClaimedTime.isPresent()
                ? classifierClaimedTime
                : extractTimeFromMessage(message);
        Optional<LocalDate> claimedDate = extractDateFromMessage(message, now.toLocalDate());
        return TemporalFactCheckContext.of(now, claimedTime, claimedDate);
    }

    private Optional<LocalDate> extractDateFromMessage(String message, LocalDate today) {
        if (message == null || message.isBlank()) {
            return Optional.of(today);
        }
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.matches("(?iu).*(?:\\s|^)(?:hôm qua|hom qua|ngay hom qua|ngày hôm qua)(?:\\s|[?!.,;:]|$).*")) {
            return Optional.of(today.minusDays(1));
        }
        if (lower.matches("(?iu).*(?:\\s|^)(?:ngày mai|ngay mai|sáng mai|chiều mai|toi mai|tối mai)(?:\\s|[?!.,;:]|$).*")) {
            return Optional.of(today.plusDays(1));
        }
        if (lower.matches("(?iu).*(?:\\s|^)(?:hôm nay|hom nay)(?:\\s|[?!.,;:]|$).*")) {
            return Optional.of(today);
        }
        Matcher dateMatcher = Pattern.compile("(?i)(?:ngày|ngay)\\s+(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?").matcher(message);
        if (dateMatcher.find()) {
            try {
                int day = Integer.parseInt(dateMatcher.group(1));
                int month = Integer.parseInt(dateMatcher.group(2));
                int year = dateMatcher.group(3) != null ? Integer.parseInt(dateMatcher.group(3)) : today.getYear();
                return Optional.of(LocalDate.of(year, month, day));
            } catch (Exception ignored) {}
        }
        return Optional.of(today);
    }

    private Optional<LocalTime> extractTimeFromMessage(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        Matcher matcher = TIME_PATTERN.matcher(message);
        if (matcher.find()) {
            try {
                int hour = Integer.parseInt(matcher.group(1));
                int minute = (matcher.group(2) != null) ? Integer.parseInt(matcher.group(2)) : 0;
                if (hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59) {
                    return Optional.of(LocalTime.of(hour, minute));
                }
            } catch (Exception ignored) {}
        }
        return Optional.empty();
    }

    private synchronized void ensureSubjectVectors() {
        if (vecSubjectManager == null) {
            vecSubjectManager = subjectEmbeddingClient.embedQuery(ANCHOR_SUBJECT_MANAGER);
            vecSubjectBoss = subjectEmbeddingClient.embedQuery(ANCHOR_SUBJECT_BOSS);
            vecSubjectTeam = subjectEmbeddingClient.embedQuery(ANCHOR_SUBJECT_TEAM);
            vecSubjectColleague = subjectEmbeddingClient.embedQuery(ANCHOR_SUBJECT_COLLEAGUE);
        }
    }

    private SubjectContext buildSubjectContext(String message, User currentUser) {
        if (message == null || message.isBlank() || currentUser == null) {
            return SubjectContext.forSelf(currentUser);
        }

        // Nếu câu hỏi về tác vụ, quy trình xin nghỉ, lý do, hoặc hỏi thông tin liên hệ/người duyệt của chính mình:
        // Chủ thể của tác vụ/vấn đề là SELF (chính người dùng), KHÔNG PHẢI tra cứu dữ liệu riêng tư của Quản lý.
        // Lưu ý: Không chặn các câu hỏi dữ liệu cá nhân của đối tượng khác kiểu "giám đốc của tôi đã điểm danh chưa".
        boolean asksOtherPersonStatus = message.matches("(?iu).*\\b(?:trưởng phòng|giám đốc|quản lý|sếp|đồng nghiệp)\\b.*")
                && message.matches("(?iu).*(?:điểm danh|chấm công|check[- ]?in|check[- ]?out|đến chưa|có mặt|lịch làm|ca làm|nghỉ phép|ngày phép|lương).*")
                && !message.matches("(?iu).*(?:liên hệ ai|gặp ai|ai duyệt|báo cho ai|hỏi ai|ai là người duyệt|quản lý của tôi là ai).*");
        boolean isWorkflowOrSelfContact = message.matches("(?iu).*(?:tôi|mình|em|xin nghỉ|nghỉ phép|đổi ca|giải trình|quên chấm công|tạo đơn|lập đơn|lý do|liên hệ ai|gặp ai|ai duyệt|báo cho ai|hỏi ai|ai là người duyệt|quản lý của tôi).*");
        boolean isPrivateTargetQuery = message.matches("(?iu).*(?:chấm công của|lịch sử của|giờ vào của|giờ ra của|bảng lương của|ngày phép của|dữ liệu của)\\s+(?:sếp|quản lý|trưởng phòng|giám đốc|anh|chị|đồng nghiệp).*");
        if (isWorkflowOrSelfContact && !isPrivateTargetQuery && !asksOtherPersonStatus) {
            return SubjectContext.forSelf(currentUser);
        }

        ensureSubjectVectors();

        String[] clauses = message.split("(?i)[\\r\\n.?!;]+|,\\s+|\\s+(?:và|đồng thời|cùng với|với lại)\\s+");
        double maxManagerSim = 0.0;
        double maxTeamSim = 0.0;
        double maxColleagueSim = 0.0;

        for (String clause : clauses) {
            String trimmed = clause.trim();
            if (trimmed.isEmpty()) continue;
            float[] cVec = subjectEmbeddingClient.embedQuery(trimmed);

            double simMgr = Math.max(
                    MultiDomainClassifier.computeCosineSimilarity(cVec, vecSubjectManager),
                    MultiDomainClassifier.computeCosineSimilarity(cVec, vecSubjectBoss)
            );
            double simTeam = MultiDomainClassifier.computeCosineSimilarity(cVec, vecSubjectTeam);
            double simCol = MultiDomainClassifier.computeCosineSimilarity(cVec, vecSubjectColleague);

            if (simMgr > maxManagerSim) maxManagerSim = simMgr;
            if (simTeam > maxTeamSim) maxTeamSim = simTeam;
            if (simCol > maxColleagueSim) maxColleagueSim = simCol;
        }

        boolean asksTeam = maxTeamSim >= 0.18 && maxTeamSim > maxManagerSim;
        boolean asksManager = maxManagerSim >= 0.15;
        boolean asksColleague = maxColleagueSim >= 0.18;

        if (!asksTeam && !asksManager && !asksColleague) {
            return SubjectContext.forSelf(currentUser);
        }

        if (asksTeam) {
            return SubjectContext.forDepartmentTeam(currentUser, true);
        }

        if (asksManager) {
            User manager = (currentUser.getDepartmentEntity() != null) ? currentUser.getDepartmentEntity().getManager() : null;
            boolean authorized = (manager != null && dataScopeService != null && dataScopeService.canAccessUser(manager.getId(), "attendance:read"));
            if (authorized) {
                return SubjectContext.forSpecificPerson(currentUser, manager.getFullName(), manager, true);
            }
            return SubjectContext.forManager(currentUser, manager);
        }

        return SubjectContext.forSpecificPerson(currentUser, "Đồng nghiệp", null, false);
    }

    private ShiftScheduleContext buildShiftContext(User user, LocalDate date) {
        if (user == null || scheduleRepository == null) {
            return ShiftScheduleContext.empty();
        }
        try {
            List<UserShiftSchedule> schedules = scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(
                    user.getId(), Date.valueOf(date)
            );
            if (schedules != null && !schedules.isEmpty() && schedules.get(0).getShift() != null) {
                return new ShiftScheduleContext(schedules.get(0).getShift(), 15);
            }
        } catch (Exception e) {
            log.warn("Lỗi khi nạp ShiftScheduleContext cho user {}: {}", user.getId(), e.getMessage());
        }
        return ShiftScheduleContext.empty();
    }

    private AttendanceSummaryContext buildAttendanceContext(User user, LocalDate date) {
        if (user == null || attendanceRepository == null) {
            return AttendanceSummaryContext.empty();
        }
        String todayStatus = "Chưa chấm công";
        String todayCheckIn = "Chưa check-in";
        String todayCheckOut = "Chưa check-out";
        int monthWorkingDays = 0;
        int monthLateCount = 0;
        Optional<Attendance> todayAtt = Optional.empty();

        try {
            Date sqlToday = Date.valueOf(date);
            List<Attendance> todayRecords = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(user.getId(), sqlToday);
            if (todayRecords != null && !todayRecords.isEmpty()) {
                Attendance today = todayRecords.get(0);
                todayAtt = Optional.of(today);
                if (today.getCheckInTime() != null) {
                    todayCheckIn = today.getCheckInTime().toLocalDateTime().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                }
                if (today.getCheckOutTime() != null) {
                    todayCheckOut = today.getCheckOutTime().toLocalDateTime().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                }
                todayStatus = formatAttendanceStatus(today.getStatus());
            } else if (date.isAfter(LocalDate.now())) {
                todayStatus = "Chưa đến ngày làm việc";
                todayCheckIn = "Chưa diễn ra";
                todayCheckOut = "Chưa diễn ra";
            } else if (date.isBefore(LocalDate.now())) {
                todayStatus = "Không có dữ liệu chấm công (chưa điểm danh hoặc vắng mặt)";
                todayCheckIn = "Không có";
                todayCheckOut = "Không có";
            }

            LocalDate firstDayOfMonth = date.withDayOfMonth(1);
            List<Attendance> monthRecords = attendanceRepository.findByDateBetweenAndUserIdIn(
                    Date.valueOf(firstDayOfMonth), sqlToday, List.of(user.getId())
            );
            if (monthRecords != null && !monthRecords.isEmpty()) {
                monthWorkingDays = (int) monthRecords.stream()
                        .filter(a -> a.getCheckInTime() != null
                                || a.getStatus() == AttendanceStatus.ON_TIME
                                || a.getStatus() == AttendanceStatus.LATE
                                || a.getStatus() == AttendanceStatus.REMOTE)
                        .map(Attendance::getDate)
                        .distinct()
                        .count();

                monthLateCount = (int) monthRecords.stream()
                        .filter(a -> a.getStatus() == AttendanceStatus.LATE)
                        .count();
            }
        } catch (Exception e) {
            log.warn("Lỗi khi nạp AttendanceSummaryContext cho user {}: {}", user.getId(), e.getMessage());
        }

        return new AttendanceSummaryContext(
                todayAtt,
                todayStatus,
                todayCheckIn,
                todayCheckOut,
                monthWorkingDays,
                monthLateCount
        );
    }

    private LeaveSummaryContext buildLeaveContext(User user, int year) {
        if (user == null) {
            return LeaveSummaryContext.empty();
        }
        int availableDays = 0;
        int reservedDays = 0;

        try {
            if (annualLeaveService != null) {
                AnnualLeaveService.Balance balance = annualLeaveService.balance(user.getId(), year);
                if (balance != null) {
                    availableDays = (int) balance.availableDays();
                    reservedDays = (int) balance.reservedDays();
                }
            }
        } catch (Exception e) {
            log.debug("User {} leave balance inquiry failed for year {}: {}", user.getId(), year, e.getMessage());
            availableDays = 0;
            reservedDays = 0;
        }

        List<LeaveRequest> recentRequests = Collections.emptyList();
        try {
            if (leaveRequestRepository != null) {
                recentRequests = leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
                if (recentRequests.size() > 5) {
                    recentRequests = recentRequests.subList(0, 5);
                }
            }
        } catch (Exception ignored) {}

        return new LeaveSummaryContext(
                availableDays,
                reservedDays,
                recentRequests
        );
    }

    private DirectoryDomainContext buildDirectoryContext(User user, SubjectContext subject) {
        if (user == null) {
            return DirectoryDomainContext.empty();
        }

        String deptName = "Chưa phân bổ";
        String mgrName = "Chưa cập nhật";
        String mgrEmail = "Chưa cập nhật";

        if (user.getDepartmentEntity() != null) {
            Department dept = user.getDepartmentEntity();
            if (dept.getDepartmentName() != null && !dept.getDepartmentName().isBlank()) {
                deptName = dept.getDepartmentName();
            }
            if (dept.getManager() != null) {
                User m = dept.getManager();
                mgrName = m.getFullName() != null ? m.getFullName() : "Chưa cập nhật";
                mgrEmail = m.getEmail() != null ? m.getEmail() : "Chưa cập nhật";
            }
        } else if (user.getDepartment() != null && !user.getDepartment().isBlank()) {
            deptName = user.getDepartment();
        }

        List<DirectoryDomainContext.DepartmentOverview> deptOverviews = new ArrayList<>();
        if (departmentRepository != null) {
            try {
                List<Department> allDepts = departmentRepository.findAll();
                if (allDepts != null) {
                    for (Department d : allDepts) {
                        String mName = (d.getManager() != null && d.getManager().getFullName() != null)
                                ? d.getManager().getFullName() : "Chưa cập nhật";
                        Long bId = null;
                        String bName = "Chưa xác định";
                        boolean isHq = false;
                        if (d.getBranch() != null) {
                            bId = d.getBranch().getId();
                            if (d.getBranch().getBranchName() != null) {
                                bName = d.getBranch().getBranchName();
                            }
                            isHq = Boolean.TRUE.equals(d.getBranch().getIsHeadquarters());
                        }
                        deptOverviews.add(new DirectoryDomainContext.DepartmentOverview(
                                d.getDepartmentCode() != null ? d.getDepartmentCode() : "",
                                d.getDepartmentName() != null ? d.getDepartmentName() : "",
                                d.getDescription() != null ? d.getDescription() : "",
                                mName,
                                bId,
                                bName,
                                isHq
                        ));
                    }
                }
            } catch (Exception ignored) {}
        }

        return new DirectoryDomainContext(
                user.getFullName() != null ? user.getFullName() : "",
                user.getEmail() != null ? user.getEmail() : "",
                deptName,
                mgrName,
                mgrEmail,
                Collections.emptyList(),
                DirectoryDomainContext.DepartmentHeadcountSummary.notManager(),
                deptOverviews
        );
    }

    public String buildWeeklyScheduleSummary(User user, LocalDate today) {
        if (user == null || scheduleRepository == null) return "Chưa có thông tin lịch tuần";
        LocalDate monday = today.with(java.time.DayOfWeek.MONDAY);
        LocalDate sunday = today.with(java.time.DayOfWeek.SUNDAY);
        List<UserShiftSchedule> schedules = scheduleRepository.findByUserIdAndScheduleDateBetween(
                user.getId(), Date.valueOf(monday), Date.valueOf(sunday)
        );
        Map<LocalDate, String> shiftByDate = new HashMap<>();
        if (schedules != null) {
            for (UserShiftSchedule s : schedules) {
                if (s.getScheduleDate() != null && s.getShift() != null) {
                    shiftByDate.put(s.getScheduleDate().toLocalDate(), s.getShift().getShiftName());
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        String[] dayNames = {"Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ Nhật"};
        for (int i = 0; i < 7; i++) {
            LocalDate d = monday.plusDays(i);
            String shiftName = shiftByDate.getOrDefault(d, "Nghỉ (Không có ca)");
            sb.append(String.format("- %s (%s): %s\n", dayNames[i], d.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), shiftName));
        }
        return sb.toString().trim();
    }

    private PayrollSummaryContext buildPayrollContext(User user, LocalDateTime now, int actualWorkingDays) {
        if (user == null) {
            return PayrollSummaryContext.empty();
        }
        Optional<Double> baseSalary = Optional.empty();
        try {
            if (contractSalaryVersionRepository != null) {
                List<ContractSalaryVersion> versions = contractSalaryVersionRepository.findEffectiveApproved(user.getId(), now.toLocalDate());
                if (versions != null && !versions.isEmpty() && versions.get(0).getBaseSalary() != null) {
                    baseSalary = Optional.of(versions.get(0).getBaseSalary().doubleValue());
                }
            }
        } catch (Exception e) {
            log.debug("Lỗi tra cứu ContractSalaryVersion cho user {}: {}", user.getId(), e.getMessage());
        }

        if (baseSalary.isEmpty() && user.getBaseSalary() != null) {
            baseSalary = Optional.of(user.getBaseSalary().doubleValue());
        }

        double actual = actualWorkingDays > 0 ? (double) actualWorkingDays : 20.0;

        return new PayrollSummaryContext(
                now.getMonthValue(),
                now.getYear(),
                22.0,
                actual,
                "Đang tính toán",
                baseSalary,
                Optional.empty()
        );
    }

    private AdjustmentSummaryContext buildAdjustmentContext(User user) {
        return AdjustmentSummaryContext.empty();
    }

    private DepartmentManagementContext buildDepartmentContextIfManager(User user, LocalDate today) {
        if (user == null || user.getDepartmentId() == null || dataScopeService == null) {
            return DepartmentManagementContext.notManager();
        }
        try {
            if (dataScopeService.canAccessDepartment(user.getDepartmentId(), "attendance:read")) {
                Set<Long> allowedUserIds = dataScopeService.visibleUserIds("attendance:read");
                if (allowedUserIds != null && !allowedUserIds.isEmpty() && attendanceRepository != null && userRepository != null) {
                    List<Attendance> todayAtts = attendanceRepository.findByDateAndUserIdIn(Date.valueOf(today), allowedUserIds);
                    Set<Long> checkedInIds = new HashSet<>();
                    for (Attendance a : todayAtts) {
                        if (a.getCheckInTime() != null && a.getUser() != null) {
                            checkedInIds.add(a.getUser().getId());
                        }
                    }

                    List<User> notCheckedIn = userRepository.findAllById(allowedUserIds).stream()
                            .filter(u -> !checkedInIds.contains(u.getId()))
                            .toList();

                    String deptName = user.getDepartmentEntity() != null ? user.getDepartmentEntity().getDepartmentName() : "Phòng ban";
                    return new DepartmentManagementContext(
                            true,
                            deptName,
                            notCheckedIn,
                            allowedUserIds.size(),
                            checkedInIds.size(),
                            0
                    );
                }
            }
        } catch (Exception ignored) {}
        return DepartmentManagementContext.notManager();
    }

    private String formatAttendanceStatus(AttendanceStatus status) {
        if (status == null) {
            return "Chưa xác định";
        }
        return switch (status) {
            case ON_TIME -> "Đúng giờ";
            case LATE -> "Đi muộn";
            case EARLY_LEAVE -> "Về sớm";
            case LATE_AND_EARLY_LEAVE -> "Muộn và về sớm";
            case HALF_DAY -> "Nửa ngày";
            case FORGOT_CHECKOUT -> "Quên check-out";
            case ABSENT -> "Vắng mặt";
            case APPROVED_LEAVE -> "Nghỉ có phép";
            case REMOTE -> "Làm từ xa";
            case PENDING_REMOTE -> "Chờ duyệt làm từ xa";
            case OUT_TIME -> "Ngoài ca làm việc";
            case REJECTED -> "Từ chối";
        };
    }
}
