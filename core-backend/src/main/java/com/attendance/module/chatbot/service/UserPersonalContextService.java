package com.attendance.module.chatbot.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.attendance.module.leave.service.AnnualLeaveService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class UserPersonalContextService {

    private final AttendanceRepository attendanceRepository;
    private final AnnualLeaveService annualLeaveService;
    private final EmbeddingClient embeddingClient;
    @Autowired(required = false)
    private com.attendance.module.schedule.repository.UserShiftScheduleRepository scheduleRepository;
    @Autowired(required = false)
    private com.attendance.module.payroll.repository.ContractSalaryVersionRepository contractSalaryVersionRepository;

    public static final double DEFAULT_INTENT_THRESHOLD = 0.45;
    public static final double MOCK_INTENT_THRESHOLD = 0.18;

    public static final String ANCHOR_TODAY_ATTENDANCE =
            "kiểm tra tình trạng điểm danh chấm công hôm nay của tôi, giờ check-in check-out sáng nay của mình, quét mặt vào ca, xem giờ vào giờ ra, sáng nay tôi đã điểm danh chưa, sáng nay tới công ty lúc mấy giờ, hôm nay tôi đã chấm công chưa";

    public static final String ANCHOR_LEAVE_BALANCE =
            "tra cứu số ngày phép năm còn lại của tôi, số dư quỹ nghỉ phép của mình, tôi còn bao nhiêu ngày nghỉ phép, xem số phép khả dụng, kiểm tra quỹ nghỉ phép của em, còn mấy ngày phép";

    public static final String ANCHOR_LATE_STATS =
            "thống kê số lần đi muộn trong tháng của tôi, số ngày tôi đã đi làm việc tháng này của mình, số lần vi phạm đi trễ, tháng này tôi đi muộn mấy lần";

    public static final String ANCHOR_MANAGER_INFO =
            "quản lý trực tiếp của tôi là ai, ai là trưởng phòng của tôi, thông tin sếp phụ trách bộ phận của mình, line manager của em là ai, ai là lãnh đạo trực tiếp phê duyệt đơn";

    public static final String ANCHOR_GENERAL_PERSONAL =
            "thông tin hồ sơ cá nhân của tôi, tóm tắt dữ liệu cá nhân của mình, hồ sơ nhân viên của tôi, tra cứu dữ liệu cá nhân của em";

    public static final String ANCHOR_COMPANY_POLICY =
            "quy định quy chế chính sách nội bộ chung của công ty, mức phạt đi làm muộn theo quy chế, công thức tính tiền làm thêm giờ ngày chủ nhật, thủ tục đăng ký nghỉ phép chung, điều kiện tiêu chuẩn nội quy công ty, thời gian linh hoạt đầu ca là mấy phút";

    public static final String ANCHOR_IRRELEVANT_TOPIC =
            "thời tiết hôm nay thế nào, dự báo thời tiết ngày mai, tin tức xã hội giải trí, chào buổi sáng, câu hỏi tán gẫu ngoài lề";

    private volatile float[] vectorToday;
    private volatile float[] vectorLeave;
    private volatile float[] vectorLate;
    private volatile float[] vectorManager;
    private volatile float[] vectorGeneral;
    private volatile float[] vectorPolicy;
    private volatile float[] vectorIrrelevant;

    @Autowired
    public UserPersonalContextService(
            AttendanceRepository attendanceRepository,
            AnnualLeaveService annualLeaveService,
            @Autowired(required = false) EmbeddingClientFactory embeddingClientFactory) {
        this.attendanceRepository = attendanceRepository;
        this.annualLeaveService = annualLeaveService;
        this.embeddingClient = embeddingClientFactory != null ? embeddingClientFactory.getClient() : new MockEmbeddingClient();
    }

    public UserPersonalContextService(
            AttendanceRepository attendanceRepository,
            AnnualLeaveService annualLeaveService,
            EmbeddingClient embeddingClient) {
        this.attendanceRepository = attendanceRepository;
        this.annualLeaveService = annualLeaveService;
        this.embeddingClient = embeddingClient != null ? embeddingClient : new MockEmbeddingClient();
    }

    public UserPersonalContextService(
            AttendanceRepository attendanceRepository,
            AnnualLeaveService annualLeaveService) {
        this(attendanceRepository, annualLeaveService, (EmbeddingClient) null);
    }

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record UserPersonalSummary(
            Long userId,
            String fullName,
            String email,
            String departmentName,
            String managerName,
            String managerEmail,
            String todayStatus,
            String todayCheckIn,
            String todayCheckOut,
            int workingDaysThisMonth,
            int lateCountThisMonth,
            Integer annualLeaveAvailableDays,
            Integer annualLeaveReservedDays
    ) {}

    @Transactional(readOnly = true)
    public UserPersonalSummary getPersonalSummary(User user) {
        if (user == null) {
            return null;
        }

        // 1. Thông tin Phòng ban & Quản lý trực tiếp
        String departmentName = "Chưa phân bổ";
        String managerName = "Chưa cập nhật";
        String managerEmail = "Chưa cập nhật";

        if (user.getDepartmentEntity() != null) {
            Department dept = user.getDepartmentEntity();
            if (dept.getDepartmentName() != null && !dept.getDepartmentName().isBlank()) {
                departmentName = dept.getDepartmentName();
            }
            if (dept.getManager() != null) {
                User mgr = dept.getManager();
                managerName = mgr.getFullName() != null ? mgr.getFullName() : "Chưa cập nhật";
                managerEmail = mgr.getEmail() != null ? mgr.getEmail() : "Chưa cập nhật";
            }
        } else if (user.getDepartment() != null && !user.getDepartment().isBlank()) {
            departmentName = user.getDepartment();
        }

        // 2. Chấm công hôm nay
        LocalDate today = LocalDate.now();
        Date sqlToday = Date.valueOf(today);
        List<Attendance> todayAttendances = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(user.getId(), sqlToday);

        String todayStatus = "Chưa chấm công";
        String todayCheckIn = "Chưa check-in";
        String todayCheckOut = "Chưa check-out";

        if (todayAttendances != null && !todayAttendances.isEmpty()) {
            Attendance todayRecord = todayAttendances.get(0);
            if (todayRecord.getCheckInTime() != null) {
                todayCheckIn = todayRecord.getCheckInTime().toLocalDateTime().format(TIME_FORMATTER);
            }
            if (todayRecord.getCheckOutTime() != null) {
                todayCheckOut = todayRecord.getCheckOutTime().toLocalDateTime().format(TIME_FORMATTER);
            }
            todayStatus = formatAttendanceStatus(todayRecord.getStatus());
        }

        // 3. Thống kê tháng này (từ ngày 01 đến hôm nay)
        LocalDate firstDayOfMonth = today.withDayOfMonth(1);
        Date sqlStartOfMonth = Date.valueOf(firstDayOfMonth);
        List<Attendance> monthAttendances = attendanceRepository.findByDateBetweenAndUserIdIn(
                sqlStartOfMonth, sqlToday, List.of(user.getId())
        );

        int workingDaysThisMonth = 0;
        int lateCountThisMonth = 0;
        if (monthAttendances != null && !monthAttendances.isEmpty()) {
            workingDaysThisMonth = (int) monthAttendances.stream()
                    .filter(a -> a.getCheckInTime() != null
                            || a.getStatus() == AttendanceStatus.ON_TIME
                            || a.getStatus() == AttendanceStatus.LATE
                            || a.getStatus() == AttendanceStatus.REMOTE)
                    .map(Attendance::getDate)
                    .distinct()
                    .count();

            lateCountThisMonth = (int) monthAttendances.stream()
                    .filter(a -> a.getStatus() == AttendanceStatus.LATE)
                    .count();
        }

        // 4. Quỹ phép năm
        Integer annualLeaveAvailableDays = 0;
        Integer annualLeaveReservedDays = 0;
        try {
            AnnualLeaveService.Balance balance = annualLeaveService.balance(user.getId(), today.getYear());
            if (balance != null) {
                annualLeaveAvailableDays = (int) balance.availableDays();
                annualLeaveReservedDays = (int) balance.reservedDays();
            }
        } catch (Exception e) {
            log.debug("User {} chưa có kỳ phép năm {}: {}", user.getId(), today.getYear(), e.getMessage());
            annualLeaveAvailableDays = 0;
            annualLeaveReservedDays = 0;
        }

        return new UserPersonalSummary(
                user.getId(),
                user.getFullName() != null ? user.getFullName() : "Cán bộ nhân viên",
                user.getEmail() != null ? user.getEmail() : "",
                departmentName,
                managerName,
                managerEmail,
                todayStatus,
                todayCheckIn,
                todayCheckOut,
                workingDaysThisMonth,
                lateCountThisMonth,
                annualLeaveAvailableDays,
                annualLeaveReservedDays
        );
    }

    public String formatContextForPrompt(User user) {
        if (user == null) {
            return "";
        }
        UserPersonalSummary summary = getPersonalSummary(user);
        if (summary == null) {
            return "";
        }
        LocalDate today = LocalDate.now();
        String todayShift = "Nghỉ (Không có ca)";
        String tomorrowShift = "Nghỉ (Không có ca)";
        if (scheduleRepository != null) {
            try {
                var todaySchedules = scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), Date.valueOf(today));
                if (todaySchedules != null && !todaySchedules.isEmpty() && todaySchedules.get(0).getShift() != null) {
                    todayShift = "Ca " + todaySchedules.get(0).getShift().getShiftName();
                }
                var tmSchedules = scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), Date.valueOf(today.plusDays(1)));
                if (tmSchedules != null && !tmSchedules.isEmpty() && tmSchedules.get(0).getShift() != null) {
                    tomorrowShift = "Ca " + tmSchedules.get(0).getShift().getShiftName();
                }
            } catch (Exception ignored) {}
        }
        String salaryContract = "Chưa cập nhật trên hệ thống";
        try {
            if (contractSalaryVersionRepository != null) {
                var versions = contractSalaryVersionRepository.findEffectiveApproved(user.getId(), today);
                if (versions != null && !versions.isEmpty() && versions.get(0).getBaseSalary() != null) {
                    salaryContract = String.format("%,.0f VNĐ", versions.get(0).getBaseSalary().doubleValue());
                }
            }
            if ("Chưa cập nhật trên hệ thống".equals(salaryContract) && user.getBaseSalary() != null) {
                salaryContract = String.format("%,.0f VNĐ", user.getBaseSalary().doubleValue());
            }
        } catch (Exception ignored) {}

        return String.format("""
                === THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH CỦA NHÂN VIÊN ĐANG HỎI ===
                - Họ và tên: %s (Email: %s)
                - Phòng ban: %s
                - Quản lý trực tiếp (Trưởng phòng): %s (Email: %s)
                - Lịch phân ca: Hôm nay (%s): %s | Ngày mai (%s): %s
                - Tình trạng chấm công hôm nay (%s): %s | Giờ vào: %s | Giờ ra: %s
                - Thống kê tháng %d/%d: Số ngày đã đi làm: %d ngày | Số lần đi muộn: %d lần
                - Quỹ phép năm %d: Số ngày phép khả dụng: %d ngày | Đã đăng ký/giữ chỗ: %d ngày
                - Bảng lương & kỳ lương tháng %d/%d: Ngày công chuẩn: 22 ngày | Đã đi làm: %d ngày | Trạng thái: Đang tính toán (chưa chốt sổ) | Mức lương cơ bản hợp đồng: %s
                =====================================================================
                """,
                summary.fullName(), summary.email(),
                summary.departmentName(),
                summary.managerName(), summary.managerEmail(),
                today.format(DATE_FORMATTER), todayShift,
                today.plusDays(1).format(DATE_FORMATTER), tomorrowShift,
                today.format(DATE_FORMATTER),
                summary.todayStatus(), summary.todayCheckIn(), summary.todayCheckOut(),
                today.getMonthValue(), today.getYear(),
                summary.workingDaysThisMonth(), summary.lateCountThisMonth(),
                today.getYear(), summary.annualLeaveAvailableDays(), summary.annualLeaveReservedDays(),
                today.getMonthValue(), today.getYear(),
                summary.workingDaysThisMonth(), salaryContract
        );
    }

    private synchronized void ensureAnchorVectors() {
        if (vectorToday == null) {
            vectorToday = embeddingClient.embedQuery(ANCHOR_TODAY_ATTENDANCE);
            vectorLeave = embeddingClient.embedQuery(ANCHOR_LEAVE_BALANCE);
            vectorLate = embeddingClient.embedQuery(ANCHOR_LATE_STATS);
            vectorManager = embeddingClient.embedQuery(ANCHOR_MANAGER_INFO);
            vectorGeneral = embeddingClient.embedQuery(ANCHOR_GENERAL_PERSONAL);
            vectorPolicy = embeddingClient.embedQuery(ANCHOR_COMPANY_POLICY);
            vectorIrrelevant = embeddingClient.embedQuery(ANCHOR_IRRELEVANT_TOPIC);
        }
    }

    public AttributeKey detectTargetAttribute(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }

        ensureAnchorVectors();

        List<String> segments = extractQuerySegments(message);
        AttributeKey bestAttribute = null;
        double highestPersonalSim = 0.0;
        double intentThreshold = getIntentThreshold();

        for (String segment : segments) {
            float[] segVec = embeddingClient.embedQuery(segment);
            if (segVec == null || segVec.length == 0) {
                continue;
            }

            double simToday = computeCosineSimilarity(segVec, vectorToday);
            double simLeave = computeCosineSimilarity(segVec, vectorLeave);
            double simLate = computeCosineSimilarity(segVec, vectorLate);
            double simManager = computeCosineSimilarity(segVec, vectorManager);
            double simGeneral = computeCosineSimilarity(segVec, vectorGeneral);
            double simPolicy = computeCosineSimilarity(segVec, vectorPolicy);
            double simIrrelevant = computeCosineSimilarity(segVec, vectorIrrelevant);

            AttributeKey segAttr = null;
            double maxSegSim = 0.0;

            if (simToday > maxSegSim) {
                maxSegSim = simToday;
                segAttr = AttributeKey.TODAY_CHECKIN_STATUS;
            }
            if (simLeave > maxSegSim) {
                maxSegSim = simLeave;
                segAttr = AttributeKey.LEAVE_BALANCE;
            }
            if (simLate > maxSegSim) {
                maxSegSim = simLate;
                segAttr = AttributeKey.MONTHLY_LATE_COUNT;
            }
            if (simManager > maxSegSim) {
                maxSegSim = simManager;
                segAttr = AttributeKey.LINE_MANAGER;
            }
            if (simGeneral > maxSegSim) {
                maxSegSim = simGeneral;
                segAttr = AttributeKey.USER_FULL_NAME;
            }

            // Chấp nhận intent nếu:
            // 1. Vượt ngưỡng threshold cấu hình
            // 2. Vượt trội hơn so với câu hỏi quy chế chính sách chung (simPolicy)
            // 3. Vượt trội hơn so với chủ đề tán gẫu ngoài lề (simIrrelevant)
            // 4. Có độ tương đồng cao nhất trong các phân đoạn của tin nhắn
            if (maxSegSim >= intentThreshold
                    && maxSegSim > simPolicy
                    && maxSegSim > simIrrelevant
                    && maxSegSim > highestPersonalSim) {
                highestPersonalSim = maxSegSim;
                bestAttribute = segAttr;
            }
        }

        return bestAttribute;
    }

    public boolean isPersonalInquiry(String message) {
        return detectTargetAttribute(message) != null;
    }

    private List<String> extractQuerySegments(String message) {
        List<String> segments = new ArrayList<>();
        if (message == null || message.isBlank()) {
            return segments;
        }
        String trimmed = message.trim();
        segments.add(trimmed);

        // Tách câu theo dấu ngắt câu hoặc xuống dòng để xử lý câu hỏi nằm trong ngữ cảnh dài / gây rối
        String[] lines = trimmed.split("[\r\n.?!;]+");
        for (String line : lines) {
            String seg = line.trim();
            if (seg.length() >= 5 && !seg.equalsIgnoreCase(trimmed)) {
                segments.add(seg);
            }
        }
        return segments;
    }

    public double computeCosineSimilarity(float[] vectorA, float[] vectorB) {
        if (vectorA == null || vectorB == null || vectorA.length == 0 || vectorB.length == 0) {
            return 0.0;
        }

        int length = Math.min(vectorA.length, vectorB.length);
        double dotProduct = 0.0;
        double normA = 0.0;
        double normB = 0.0;

        for (int i = 0; i < length; i++) {
            dotProduct += vectorA[i] * vectorB[i];
            normA += vectorA[i] * vectorA[i];
            normB += vectorB[i] * vectorB[i];
        }

        if (normA <= 0.0 || normB <= 0.0) {
            return 0.0;
        }

        return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    public double getIntentThreshold() {
        if (embeddingClient != null && "MOCK".equalsIgnoreCase(embeddingClient.getProviderName())) {
            return MOCK_INTENT_THRESHOLD;
        }
        return DEFAULT_INTENT_THRESHOLD;
    }

    public String formatAttendanceStatus(AttendanceStatus status) {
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
