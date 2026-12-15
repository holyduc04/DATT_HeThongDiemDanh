package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionExecutionPort;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.tool.DomainContextCoordinator;
import com.attendance.module.chatbot.engine.tool.DomainContextRequest;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Component
@NoArgsConstructor
public class AttendanceExplanationContract implements ActionContract, ActionExecutionPort {

    public static final String DOMAIN = "ATTENDANCE";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private TimesheetRequestGateService timesheetRequestGateService;

    public AttendanceExplanationContract(DomainContextCoordinator domainContextCoordinator) {
        this.domainContextCoordinator = domainContextCoordinator;
    }

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_ATTENDANCE_EXPLANATION;
    }

    @Override
    public String getTitle() {
        return "Đơn giải trình chấm công";
    }

    @Override
    public String getDescription() {
        return "Tạo đơn giải trình sai giờ chấm công khi nhân viên quên chấm công vào/ra, lỗi thiết bị hoặc sai lệch giờ vào/ra có lý do chính đáng.";
    }

    @Override
    public String getRequiredPermission() {
        return "correction:submit";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("attendanceDate", "reason");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("requestedCheckIn", "requestedCheckOut", "shiftName");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("attendanceDate", "Ngày cần giải trình", SlotDefinition.SlotDataType.DATE,
                        "Ngày phát sinh sự cố chấm công định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ)")
                        .withAliases("date", "startDate", "targetDate", "workDate"),
                SlotDefinition.required("reason", "Lý do giải trình", SlotDefinition.SlotDataType.TEXT,
                        "Nguyên nhân cụ thể dẫn đến thiếu hoặc sai dữ liệu chấm công (bắt buộc hỏi nếu chưa nêu rõ)"),
                SlotDefinition.optional("requestedCheckIn", "Giờ vào đề nghị sửa", SlotDefinition.SlotDataType.TIME,
                        "Giờ vào đề nghị chỉnh sửa định dạng HH:mm (ví dụ: 08:00)")
                        .withAliases("checkIn", "checkInTime", "startTime"),
                SlotDefinition.optional("requestedCheckOut", "Giờ ra đề nghị sửa", SlotDefinition.SlotDataType.TIME,
                        "Giờ ra đề nghị chỉnh sửa định dạng HH:mm (ví dụ: 17:30)")
                        .withAliases("checkOut", "checkOutTime", "endTime"),
                SlotDefinition.optional("shiftName", "Ca làm việc", SlotDefinition.SlotDataType.ENTITY_SHIFT,
                        "Tên ca làm việc cần giải trình nếu ngày đó có nhiều ca")
        );
    }

    @Override
    @SuppressWarnings("unchecked")
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        LocalDate attendanceDate;
        try {
            attendanceDate = LocalDate.parse(String.valueOf(enriched.get("attendanceDate")).trim());
        } catch (Exception e) {
            return ActionEvaluationResult.rejected("Định dạng ngày cần giải trình không hợp lệ. Vui lòng cung cấp ngày cụ thể.");
        }

        LocalDate today = LocalDate.now();
        String dateDisplay = attendanceDate.format(DATE_FMT);
        if (attendanceDate.isAfter(today)) {
            return ActionEvaluationResult.rejected(
                    "Ngày " + dateDisplay + " nằm ở tương lai nên chưa phát sinh dữ liệu chấm công để lập đơn giải trình.");
        }

        if (domainContextCoordinator != null && user != null && user.getId() != null) {
            ToolExecutionContext ctx = new ToolExecutionContext(user, today, Set.of(), null);
            Map<String, Object> board = domainContextCoordinator.resolveCausalChainIncludingSelf(
                    ctx,
                    DOMAIN,
                    Map.of(
                            DomainContextRequest.KEY_USER_ID, user.getId(),
                            DomainContextRequest.KEY_START_DATE, attendanceDate,
                            DomainContextRequest.KEY_END_DATE, attendanceDate
                    ));

            // 1. Cổng SCHEDULE (10): Ngày đó phải có ca làm việc được phân công
            if (board.get("SCHEDULE") instanceof Map<?, ?> sched) {
                Object shiftDays = sched.get("scheduledShiftDays");
                if (shiftDays instanceof Number n && n.intValue() == 0) {
                    return ActionEvaluationResult.noActionNeeded(
                            "Ngày " + dateDisplay + " bạn chưa được phân công ca làm việc nào trên hệ thống nên không phát sinh vi phạm chấm công và không cần nộp đơn giải trình.",
                            enriched);
                }
                if (enriched.get("shiftName") == null && sched.get("shiftNames") instanceof List<?> names && !names.isEmpty()) {
                    enriched.put("shiftName", String.valueOf(names.get(0)));
                }
            }

            // 2. Cổng LEAVE (20): Ngày đó nếu đã nghỉ có phép được duyệt thì không cần giải trình
            if (board.get("LEAVE") instanceof Map<?, ?> leave) {
                Object approved = leave.get("approvedLeaveRequestsInPeriod");
                if (approved instanceof Number n && n.intValue() > 0) {
                    return ActionEvaluationResult.noActionNeeded(
                            "Ngày " + dateDisplay + " bạn đã có đơn nghỉ phép được phê duyệt trên hệ thống nên không cần nộp đơn giải trình chấm công.",
                            enriched);
                }
            }

            // 3. Cổng ATTENDANCE (30): Nếu đã chấm công đúng giờ đầy đủ thì không cần giải trình
            if (board.get("ATTENDANCE") instanceof Map<?, ?> att) {
                int onTimeComplete = att.get("onTimeCompleteCount") instanceof Number n ? n.intValue() : 0;
                int late = att.get("lateCount") instanceof Number n ? n.intValue() : 0;
                int early = att.get("earlyLeaveCount") instanceof Number n ? n.intValue() : 0;
                int forgotOut = att.get("forgotCheckoutCount") instanceof Number n ? n.intValue() : 0;
                int absent = att.get("absentCount") instanceof Number n ? n.intValue() : 0;
                if (onTimeComplete > 0 && late == 0 && early == 0 && forgotOut == 0 && absent == 0) {
                    return ActionEvaluationResult.noActionNeeded(
                            "Ngày " + dateDisplay + " hệ thống đã ghi nhận bạn chấm công đúng giờ đầy đủ cả giờ vào và giờ ra, bạn không cần nộp đơn giải trình.",
                            enriched);
                }
                if (att.get("statusSummary") != null) {
                    enriched.put("recordedAttendanceStatus", String.valueOf(att.get("statusSummary")));
                }
            }
        }

        // 4. Tra bản ghi chấm công thực tế trong DB để gắn attendanceId và đề xuất giờ sửa hợp lệ
        if (attendanceRepository != null && user != null && user.getId() != null) {
            List<Attendance> records = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(
                    user.getId(), Date.valueOf(attendanceDate));
            if (records.isEmpty()) {
                return ActionEvaluationResult.rejected(
                        "Ngày " + dateDisplay + " chưa có bản ghi chấm công trên hệ thống để gắn đơn giải trình. Vui lòng kiểm tra lại ngày chấm công.");
            }
            Attendance att = selectMatchingAttendance(records, enriched.get("shiftName"));
            if (employeeRequestRepository != null
                    && employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                            EmployeeRequestType.ATTENDANCE_CORRECTION, att.getId(), ApprovalStatus.PENDING)) {
                return ActionEvaluationResult.rejected(
                        "Bản chấm công ngày " + dateDisplay + " đã có một đơn giải trình đang chờ phê duyệt.");
            }
            enriched.put("attendanceId", att.getId());
            if (att.getShift() != null) {
                enriched.put("shiftName", att.getShift().getShiftName());
            }

            // Điền mặc định giờ đề nghị từ khung giờ ca nếu nhân viên quên vào/ra mà chưa ghi giờ cụ thể
            if ((enriched.get("requestedCheckIn") == null || String.valueOf(enriched.get("requestedCheckIn")).isBlank())
                    && att.getCheckInTime() == null && att.getShift() != null && att.getShift().getStartTime() != null) {
                enriched.put("requestedCheckIn", att.getShift().getStartTime().format(TIME_FMT));
            }
            if ((enriched.get("requestedCheckOut") == null || String.valueOf(enriched.get("requestedCheckOut")).isBlank())
                    && att.getCheckOutTime() == null && att.getShift() != null && att.getShift().getEndTime() != null) {
                enriched.put("requestedCheckOut", att.getShift().getEndTime().format(TIME_FMT));
            }
            if ((enriched.get("requestedCheckIn") == null || String.valueOf(enriched.get("requestedCheckIn")).isBlank())
                    && (enriched.get("requestedCheckOut") == null || String.valueOf(enriched.get("requestedCheckOut")).isBlank())) {
                return ActionEvaluationResult.rejected(
                        "Vui lòng cho biết cụ thể giờ vào hoặc giờ ra bạn muốn đề nghị chỉnh sửa cho ngày " + dateDisplay + " (ví dụ: giờ vào 08:00, giờ ra 17:30).");
            }
        }

        List<ActionEvaluationResult.DisplayField> fields = buildDefaultDisplayFields(enriched);
        if (enriched.get("recordedAttendanceStatus") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Trạng thái ghi nhận", String.valueOf(enriched.get("recordedAttendanceStatus"))));
        }
        String note = "Dự thảo đơn giải trình chấm công ngày **" + dateDisplay + "**"
                + (enriched.get("shiftName") != null ? " (" + enriched.get("shiftName") + ")" : "")
                + (enriched.get("requestedCheckIn") != null ? ", giờ vào đề nghị: " + enriched.get("requestedCheckIn") : "")
                + (enriched.get("requestedCheckOut") != null ? ", giờ ra đề nghị: " + enriched.get("requestedCheckOut") : "")
                + ". Vui lòng kiểm tra kỹ thông tin trước khi bấm xác nhận gửi duyệt.";
        return ActionEvaluationResult.ready(getTitle(), note, enriched, fields);
    }

    @Override
    public Long execute(User actor, Map<String, Object> payload) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người thực hiện.");
        }
        if (attendanceRepository == null || employeeRequestRepository == null) {
            throw new IllegalStateException("Hệ thống chưa sẵn sàng xử lý đơn giải trình chấm công.");
        }
        String reason = payload.get("reason") != null ? String.valueOf(payload.get("reason")).trim() : "";
        if (reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nêu lý do giải trình chấm công, tối đa 500 ký tự.");
        }

        Attendance attendance = null;
        if (payload.get("attendanceId") instanceof Number num) {
            attendance = attendanceRepository.findByIdForUpdate(num.longValue()).orElse(null);
        }
        if (attendance == null && payload.get("attendanceDate") != null) {
            LocalDate date = LocalDate.parse(String.valueOf(payload.get("attendanceDate")).trim());
            List<Attendance> records = attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(actor.getId(), Date.valueOf(date));
            if (!records.isEmpty()) {
                Attendance candidate = selectMatchingAttendance(records, payload.get("shiftName"));
                attendance = attendanceRepository.findByIdForUpdate(candidate.getId()).orElse(candidate);
            }
        }
        if (attendance == null) {
            throw new AppException(ErrorCode.ATT_RECORD_NOT_FOUND, "Không tìm thấy bản ghi chấm công cần giải trình.");
        }
        if (attendance.getUser() == null || !attendance.getUser().getId().equals(actor.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền gửi giải trình cho bản ghi chấm công này.");
        }
        if (employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                EmployeeRequestType.ATTENDANCE_CORRECTION, attendance.getId(), ApprovalStatus.PENDING)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Bản chấm công đã có một giải trình đang chờ xử lý.");
        }

        LocalDate attDate = attendance.getDate().toLocalDate();
        Timestamp reqInTs = resolveTimestamp(attDate, payload.get("requestedCheckIn"), attendance.getCheckInTime(), false, attendance);
        Timestamp reqOutTs = resolveTimestamp(attDate, payload.get("requestedCheckOut"), attendance.getCheckOutTime(), true, attendance);

        if (reqInTs != null && reqOutTs != null && reqOutTs.before(reqInTs)) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Giờ ra phải diễn ra sau giờ vào.");
        }
        if (Objects.equals(reqInTs, attendance.getCheckInTime())
                && Objects.equals(reqOutTs, attendance.getCheckOutTime())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Giải trình phải thay đổi ít nhất giờ vào hoặc giờ ra.");
        }

        if (timesheetRequestGateService != null) {
            timesheetRequestGateService.assertOpenForRequest(attDate, attDate, actor.getDepartmentId());
        }

        EmployeeRequestPayload.AttendanceCorrectionPayload correctionPayload =
                new EmployeeRequestPayload.AttendanceCorrectionPayload(
                        EmployeeRequestPayload.formatTimestamp(reqInTs),
                        EmployeeRequestPayload.formatTimestamp(reqOutTs),
                        null,
                        null,
                        null
                );

        EmployeeRequest correction = EmployeeRequest.builder()
                .user(actor)
                .requestType(EmployeeRequestType.ATTENDANCE_CORRECTION)
                .attendance(attendance)
                .startDate(attendance.getDate())
                .endDate(attendance.getDate())
                .reason(reason)
                .isPostPayroll(false)
                .payloadJson(EmployeeRequestPayload.toJson(correctionPayload))
                .status(ApprovalStatus.PENDING)
                .createdAt(new Timestamp(System.currentTimeMillis()))
                .build();

        EmployeeRequest saved = employeeRequestRepository.save(correction);
        return saved.getId();
    }

    private Attendance selectMatchingAttendance(List<Attendance> records, Object shiftNameObj) {
        if (shiftNameObj != null) {
            String target = String.valueOf(shiftNameObj).trim().toLowerCase();
            if (!target.isBlank()) {
                for (Attendance a : records) {
                    if (a.getShift() != null && a.getShift().getShiftName() != null
                            && a.getShift().getShiftName().toLowerCase().contains(target)) {
                        return a;
                    }
                }
            }
        }
        return records.get(0);
    }

    private Timestamp resolveTimestamp(LocalDate baseDate, Object rawTime, Timestamp fallback, boolean isCheckOut, Attendance att) {
        if (rawTime == null || String.valueOf(rawTime).isBlank()) {
            return fallback;
        }
        String text = String.valueOf(rawTime).trim();
        try {
            if (text.length() > 8) {
                return Timestamp.valueOf(LocalDateTime.parse(text, TS_FMT));
            }
            LocalTime parsed = LocalTime.parse(text.length() == 5 ? text : text.substring(0, 5), TIME_FMT);
            LocalDate dateToUse = baseDate;
            if (isCheckOut && att.getShift() != null
                    && att.getShift().getEndTime() != null && att.getShift().getStartTime() != null
                    && att.getShift().getEndTime().isBefore(att.getShift().getStartTime())
                    && parsed.isBefore(att.getShift().getStartTime())) {
                dateToUse = baseDate.plusDays(1);
            }
            return Timestamp.valueOf(LocalDateTime.of(dateToUse, parsed));
        } catch (Exception e) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Định dạng giờ không hợp lệ: " + text);
        }
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/employee/leaves";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận gửi giải trình";
    }
}
