package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionExecutionPort;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@NoArgsConstructor
public class OvertimeRequestContract implements ActionContract, ActionExecutionPort {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private UserShiftScheduleRepository scheduleRepository;

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private OvertimePolicyService overtimePolicyService;

    @Autowired(required = false)
    private TimesheetRequestGateService timesheetRequestGateService;

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_OVERTIME_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đơn đăng ký làm thêm giờ (OT)";
    }

    @Override
    public String getDescription() {
        return "Tạo đơn đăng ký làm thêm giờ (OT) cho một ngày cụ thể kèm khung giờ bắt đầu, kết thúc và lý do công việc.";
    }

    @Override
    public String getRequiredPermission() {
        return "leave:submit_own";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("otDate", "startTime", "endTime", "reason");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("shiftName");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("otDate", "Ngày làm thêm giờ", SlotDefinition.SlotDataType.DATE,
                        "Ngày đăng ký làm thêm giờ định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ)")
                        .withAliases("date", "startDate", "targetDate", "workDate"),
                SlotDefinition.required("startTime", "Giờ bắt đầu làm thêm", SlotDefinition.SlotDataType.TIME,
                        "Giờ bắt đầu làm thêm định dạng HH:mm (ví dụ: 18:00)")
                        .withAliases("fromTime", "otStart", "otStartTime"),
                SlotDefinition.required("endTime", "Giờ kết thúc làm thêm", SlotDefinition.SlotDataType.TIME,
                        "Giờ kết thúc làm thêm định dạng HH:mm (ví dụ: 21:00)")
                        .withAliases("toTime", "otEnd", "otEndTime"),
                SlotDefinition.required("reason", "Lý do / nội dung làm thêm giờ", SlotDefinition.SlotDataType.TEXT,
                        "Nội dung công việc hoặc lý do đăng ký làm thêm giờ (bắt buộc hỏi nếu chưa nêu rõ)"),
                SlotDefinition.optional("shiftName", "Ca làm thêm", SlotDefinition.SlotDataType.ENTITY_SHIFT,
                        "Tên ca làm thêm nếu người dùng có chỉ định cụ thể")
                        .withAliases("shift", "otShiftName")
        );
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        LocalDate otDate;
        LocalTime startTime;
        LocalTime endTime;
        try {
            otDate = LocalDate.parse(String.valueOf(enriched.get("otDate")).trim());
            startTime = parseTime(String.valueOf(enriched.get("startTime")));
            endTime = parseTime(String.valueOf(enriched.get("endTime")));
        } catch (Exception e) {
            return ActionEvaluationResult.rejected("Định dạng ngày hoặc khung giờ làm thêm không hợp lệ (ví dụ: ngày 16/12/2026, từ 18:00 đến 21:00).");
        }

        LocalDateTime startAt = LocalDateTime.of(otDate, startTime);
        LocalDateTime endAt = endTime.isAfter(startTime)
                ? LocalDateTime.of(otDate, endTime)
                : LocalDateTime.of(otDate.plusDays(1), endTime);

        long minutes = Duration.between(startAt, endAt).toMinutes();
        if (minutes <= 0 || minutes > 720) {
            return ActionEvaluationResult.rejected("Khoảng giờ làm thêm phải lớn hơn 0 và tối đa 12 giờ.");
        }

        String reason = enriched.get("reason") != null ? String.valueOf(enriched.get("reason")).trim() : "";
        if (reason.isBlank() || reason.length() > 500) {
            return ActionEvaluationResult.rejected("Cần nêu rõ lý do làm thêm giờ (tối đa 500 ký tự).");
        }

        String dateDisplay = otDate.format(DATE_FMT);
        Shift matchedShift = null;
        if (shiftRepository != null && user != null && user.getId() != null) {
            List<UserShiftSchedule> mainSchedules = scheduleRepository != null
                    ? scheduleRepository.findByUserIdAndScheduleDateBetween(
                            user.getId(),
                            Date.valueOf(otDate.minusDays(1)),
                            Date.valueOf(otDate.plusDays(1)))
                    : List.of();

            String requestedShiftName = enriched.get("shiftName") != null ? String.valueOf(enriched.get("shiftName")).trim() : "";
            matchedShift = resolveEligibleOtShift(otDate, startAt, endAt, requestedShiftName, mainSchedules);
            if (matchedShift == null) {
                String available = shiftRepository.findAll().stream()
                        .filter(s -> s.getStatus() == null || s.getStatus() == AccountStatus.ACTIVE)
                        .filter(s -> s.getStartTime() != null && s.getEndTime() != null)
                        .map(s -> s.getShiftName() + " (" + s.getStartTime().format(TIME_FMT)
                                + "–" + s.getEndTime().format(TIME_FMT) + ")")
                        .collect(Collectors.joining(", "));
                return ActionEvaluationResult.rejected(
                        "Không tìm thấy ca làm thêm phù hợp cho khung giờ " + startTime.format(TIME_FMT) + "–" + endTime.format(TIME_FMT)
                                + " ngày " + dateDisplay + " (hoặc khung giờ bị trùng với ca chính đã phân)."
                                + (available.isBlank() ? "" : " Các ca hiện có trong hệ thống: " + available + "."));
            }

            if (employeeRequestRepository != null) {
                long leaveOverlap = employeeRequestRepository.countOverlappingRequests(
                        user.getId(), List.of(EmployeeRequestType.LEAVE),
                        Date.valueOf(otDate), Date.valueOf(endAt.toLocalDate()));
                if (leaveOverlap > 0) {
                    return ActionEvaluationResult.rejected("Ngày " + dateDisplay + " bạn đã có đơn xin nghỉ nên không thể đăng ký làm thêm giờ.");
                }
                List<EmployeeRequest> existingOts = employeeRequestRepository
                        .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                                EmployeeRequestType.OVERTIME,
                                user.getId(),
                                List.of(ApprovalStatus.PENDING, ApprovalStatus.APPROVED),
                                Date.valueOf(endAt.toLocalDate()),
                                Date.valueOf(otDate.minusDays(1)));
                boolean overlapsOt = existingOts.stream().anyMatch(ex -> {
                    EmployeeRequestPayload.LeavePayload p = EmployeeRequestPayload.parseLeave(ex.getPayloadJson());
                    LocalDateTime exS = p.otStartLocalDateTime();
                    LocalDateTime exE = p.otEndLocalDateTime();
                    return exS != null && exE != null && exS.isBefore(endAt) && exE.isAfter(startAt);
                });
                if (overlapsOt) {
                    return ActionEvaluationResult.rejected("Khung giờ này bị trùng với một đơn làm thêm giờ đã gửi trước đó.");
                }
            }

            if (overtimePolicyService != null) {
                try {
                    overtimePolicyService.requireRates(startAt, endAt);
                } catch (AppException ex) {
                    return ActionEvaluationResult.rejected(ex.getMessage());
                }
            }

            enriched.put("otShiftId", matchedShift.getId());
            enriched.put("shiftName", matchedShift.getShiftName());
        }

        enriched.put("otDate", otDate.toString());
        enriched.put("startTime", startTime.format(TIME_FMT));
        enriched.put("endTime", endTime.format(TIME_FMT));
        enriched.put("otStartAt", EmployeeRequestPayload.formatLocalDateTime(startAt));
        enriched.put("otEndAt", EmployeeRequestPayload.formatLocalDateTime(endAt));

        double hours = Math.round((minutes / 60.0) * 100.0) / 100.0;
        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        fields.add(new ActionEvaluationResult.DisplayField("Ngày làm thêm", dateDisplay));
        fields.add(new ActionEvaluationResult.DisplayField("Khung giờ", startTime.format(TIME_FMT) + " – " + endTime.format(TIME_FMT) + " (" + hours + " giờ)"));
        if (matchedShift != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Ca làm thêm", matchedShift.getShiftName()));
        }
        fields.add(new ActionEvaluationResult.DisplayField("Lý do / công việc", reason));

        String note = String.format("Đăng ký làm thêm giờ ngày **%s** từ **%s** đến **%s** (%s giờ)%s. Vui lòng kiểm tra kỹ thông tin trên thẻ bên dưới trước khi bấm xác nhận gửi duyệt.",
                dateDisplay, startTime.format(TIME_FMT), endTime.format(TIME_FMT), hours,
                matchedShift != null ? " thuộc **" + matchedShift.getShiftName() + "**" : "");

        return ActionEvaluationResult.ready(getTitle(), note, enriched, fields);
    }

    @Override
    public Long execute(User actor, Map<String, Object> payload) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người thực hiện.");
        }
        if (employeeRequestRepository == null || shiftRepository == null) {
            throw new IllegalStateException("Hệ thống chưa sẵn sàng xử lý đơn đăng ký làm thêm giờ.");
        }
        LocalDate otDate = LocalDate.parse(String.valueOf(payload.get("otDate")).trim());
        LocalTime startTime = parseTime(String.valueOf(payload.get("startTime")));
        LocalTime endTime = parseTime(String.valueOf(payload.get("endTime")));
        LocalDateTime startAt = LocalDateTime.of(otDate, startTime);
        LocalDateTime endAt = endTime.isAfter(startTime)
                ? LocalDateTime.of(otDate, endTime)
                : LocalDateTime.of(otDate.plusDays(1), endTime);

        String reason = payload.get("reason") != null ? String.valueOf(payload.get("reason")).trim() : "";
        if (reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lý do làm thêm giờ không hợp lệ.");
        }

        if (timesheetRequestGateService != null) {
            timesheetRequestGateService.assertOpenForRequest(otDate, endAt.toLocalDate(), actor.getDepartmentId());
        }

        List<UserShiftSchedule> mainSchedules = scheduleRepository != null
                ? scheduleRepository.findByUserIdAndScheduleDateBetween(
                        actor.getId(), Date.valueOf(otDate.minusDays(1)), Date.valueOf(otDate.plusDays(1)))
                : List.of();

        Shift shift = null;
        if (payload.get("otShiftId") instanceof Number num) {
            shift = shiftRepository.findById(num.longValue()).orElse(null);
        }
        if (shift == null) {
            String shiftName = payload.get("shiftName") != null ? String.valueOf(payload.get("shiftName")).trim() : "";
            shift = resolveEligibleOtShift(otDate, startAt, endAt, shiftName, mainSchedules);
        }
        if (shift == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy ca làm thêm phù hợp hoặc bị trùng với ca chính.");
        }

        long leaveOverlap = employeeRequestRepository.countOverlappingRequests(
                actor.getId(), List.of(EmployeeRequestType.LEAVE),
                Date.valueOf(otDate), Date.valueOf(endAt.toLocalDate()));
        if (leaveOverlap > 0) {
            throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING, "Đã có đơn nghỉ phép trùng ngày làm thêm.");
        }

        if (overtimePolicyService != null) {
            overtimePolicyService.requireRates(startAt, endAt);
        }

        EmployeeRequestPayload.LeavePayload leavePayload = new EmployeeRequestPayload.LeavePayload(
                "OT",
                null,
                false,
                false,
                false,
                null,
                shift.getId(),
                EmployeeRequestPayload.formatLocalDateTime(startAt),
                EmployeeRequestPayload.formatLocalDateTime(endAt),
                List.of()
        );

        EmployeeRequest request = EmployeeRequest.builder()
                .user(actor)
                .requestType(EmployeeRequestType.OVERTIME)
                .startDate(Date.valueOf(otDate))
                .endDate(Date.valueOf(endAt.toLocalDate()))
                .reason(reason)
                .isPostPayroll(false)
                .payloadJson(EmployeeRequestPayload.toJson(leavePayload))
                .status(ApprovalStatus.PENDING)
                .build();

        EmployeeRequest saved = employeeRequestRepository.save(request);
        return saved.getId();
    }

    private Shift resolveEligibleOtShift(
            LocalDate otDate,
            LocalDateTime startAt,
            LocalDateTime endAt,
            String requestedShiftName,
            List<UserShiftSchedule> mainSchedules) {
        List<Shift> activeShifts = shiftRepository.findAll().stream()
                .filter(s -> s.getStatus() == null || s.getStatus() == AccountStatus.ACTIVE)
                .filter(s -> s.getStartTime() != null && s.getEndTime() != null)
                .toList();

        String filter = requestedShiftName != null ? requestedShiftName.trim().toLowerCase(Locale.ROOT) : "";
        for (Shift candidate : activeShifts) {
            if (!filter.isBlank()) {
                boolean nameMatch = candidate.getShiftName() != null && candidate.getShiftName().toLowerCase(Locale.ROOT).contains(filter);
                boolean codeMatch = candidate.getShiftCode() != null && candidate.getShiftCode().toLowerCase(Locale.ROOT).contains(filter);
                if (!nameMatch && !codeMatch) {
                    continue;
                }
            }
            LocalDateTime shiftStart = LocalDateTime.of(otDate, candidate.getStartTime());
            LocalDateTime shiftEnd = candidate.getEndTime().isAfter(candidate.getStartTime())
                    ? LocalDateTime.of(otDate, candidate.getEndTime())
                    : LocalDateTime.of(otDate.plusDays(1), candidate.getEndTime());
            if (startAt.isBefore(shiftStart) || endAt.isAfter(shiftEnd)) {
                continue;
            }
            if (!overlapsAnyMainShift(otDate, candidate, shiftStart, shiftEnd, startAt, endAt, mainSchedules)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean overlapsAnyMainShift(
            LocalDate otDate,
            Shift candidate,
            LocalDateTime otShiftStart,
            LocalDateTime otShiftEnd,
            LocalDateTime startAt,
            LocalDateTime endAt,
            List<UserShiftSchedule> mainSchedules) {
        for (UserShiftSchedule assigned : mainSchedules) {
            Shift mainShift = assigned.getShift();
            if (mainShift == null || assigned.getScheduleDate() == null) {
                continue;
            }
            if (assigned.getScheduleDate().toLocalDate().equals(otDate) && candidate.getId().equals(mainShift.getId())) {
                return true;
            }
            if (mainShift.getStartTime() == null || mainShift.getEndTime() == null) {
                continue;
            }
            LocalDate mainDate = assigned.getScheduleDate().toLocalDate();
            LocalDateTime mainStart = LocalDateTime.of(mainDate, mainShift.getStartTime());
            LocalDateTime mainEnd = mainShift.getEndTime().isAfter(mainShift.getStartTime())
                    ? LocalDateTime.of(mainDate, mainShift.getEndTime())
                    : LocalDateTime.of(mainDate.plusDays(1), mainShift.getEndTime());
            if (otShiftStart.isBefore(mainEnd) && mainStart.isBefore(otShiftEnd)) {
                return true;
            }
            if (startAt.isBefore(mainEnd) && mainStart.isBefore(endAt)) {
                return true;
            }
        }
        return false;
    }

    private LocalTime parseTime(String raw) {
        String s = raw.trim();
        if (s.length() == 4 && s.charAt(1) == ':') {
            s = "0" + s;
        }
        if (s.length() >= 5) {
            s = s.substring(0, 5);
        }
        return LocalTime.parse(s, TIME_FMT);
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/employee/leaves";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận đăng ký OT";
    }
}
