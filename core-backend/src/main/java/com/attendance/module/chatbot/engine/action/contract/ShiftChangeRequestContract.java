package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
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
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@NoArgsConstructor
public class ShiftChangeRequestContract implements ActionContract, ActionExecutionPort {

    public static final String DOMAIN = "LEAVE";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private UserShiftScheduleRepository scheduleRepository;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private TimesheetRequestGateService timesheetRequestGateService;

    public ShiftChangeRequestContract(DomainContextCoordinator domainContextCoordinator) {
        this.domainContextCoordinator = domainContextCoordinator;
    }

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_SHIFT_CHANGE_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đơn xin đổi ca làm việc";
    }

    @Override
    public String getDescription() {
        return "Tạo yêu cầu đổi ca làm việc với đồng nghiệp hoặc chuyển sang ca khác cho một ngày đã được phân công ca.";
    }

    @Override
    public String getRequiredPermission() {
        return "shift:swap_propose";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("targetDate", "requestedShift", "reason");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("sourceDate", "peerUserName");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("targetDate", "Ngày muốn đổi ca", SlotDefinition.SlotDataType.DATE,
                        "Ngày muốn đổi ca định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ ngày)")
                        .withAliases("date", "startDate", "shiftDate"),
                SlotDefinition.required("requestedShift", "Ca làm việc mong muốn", SlotDefinition.SlotDataType.ENTITY_SHIFT,
                        "Tên hoặc mã ca làm việc muốn chuyển sang (vd: Ca sáng, Ca chiều, Ca hành chính)")
                        .withAliases("shift", "shiftName", "newShift", "toShift"),
                SlotDefinition.required("reason", "Lý do đổi ca", SlotDefinition.SlotDataType.TEXT,
                        "Lý do đổi ca cụ thể do nhân viên cung cấp (bắt buộc hỏi nếu chưa nêu rõ)"),
                SlotDefinition.optional("peerUserName", "Đồng nghiệp đổi ca cùng", SlotDefinition.SlotDataType.ENTITY_USER,
                        "Họ tên đồng nghiệp cùng phòng ban để đổi ca chéo nếu có")
                        .withAliases("peerName", "colleague", "targetUserName")
        );
    }

    @Override
    public Map<String, Object> enrichDefaults(User user, Map<String, Object> payload) {
        Map<String, Object> enriched = ActionContract.super.enrichDefaults(user, payload);
        if (enriched.get("targetDate") != null && !enriched.containsKey("sourceDate")) {
            enriched.put("sourceDate", enriched.get("targetDate"));
        }
        return enriched;
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        String targetDateStr = String.valueOf(enriched.get("targetDate")).trim();
        String requestedShiftInput = String.valueOf(enriched.get("requestedShift")).trim();
        String reason = enriched.get("reason") != null ? String.valueOf(enriched.get("reason")).trim() : "";

        LocalDate targetDate;
        try {
            targetDate = LocalDate.parse(targetDateStr);
        } catch (Exception e) {
            return ActionEvaluationResult.rejected("Định dạng ngày đổi ca không hợp lệ. Vui lòng cung cấp ngày cụ thể.");
        }
        String dateDisplay = targetDate.format(DATE_FMT);

        if (domainContextCoordinator != null && user != null && user.getId() != null) {
            ToolExecutionContext ctx = new ToolExecutionContext(user, LocalDate.now(), Set.of(), null);
            Map<String, Object> board = domainContextCoordinator.resolveCausalChainIncludingSelf(
                    ctx,
                    DOMAIN,
                    Map.of(
                            DomainContextRequest.KEY_USER_ID, user.getId(),
                            DomainContextRequest.KEY_START_DATE, targetDate,
                            DomainContextRequest.KEY_END_DATE, targetDate
                    ));

            // 1. Cổng LEAVE (20): Nếu ngày đó đã có đơn nghỉ phép được duyệt thì không cần đổi ca
            if (board.get("LEAVE") instanceof Map<?, ?> leave) {
                Object approved = leave.get("approvedLeaveRequestsInPeriod");
                if (approved instanceof Number n && n.intValue() > 0) {
                    return ActionEvaluationResult.noActionNeeded(
                            "Ngày " + dateDisplay + " bạn đã có đơn nghỉ phép được phê duyệt trên hệ thống nên không cần gửi đơn xin đổi ca làm việc.",
                            enriched);
                }
            }

            // 2. Cổng SCHEDULE (10): Phải có ca làm việc gốc và chưa trùng với ca đang yêu cầu đổi sang
            if (board.get("SCHEDULE") instanceof Map<?, ?> sched) {
                Object shiftDays = sched.get("scheduledShiftDays");
                if (shiftDays instanceof Number n && n.intValue() == 0) {
                    return ActionEvaluationResult.rejected(
                            "Ngày " + dateDisplay + " bạn chưa có ca làm việc gốc được phân công trên hệ thống nên chưa thể tạo đơn xin đổi ca.");
                }
                if (sched.get("shiftNames") instanceof List<?> names && !names.isEmpty()) {
                    String currentShift = String.valueOf(names.get(0));
                    enriched.put("currentAssignedShift", currentShift);
                    if (currentShift.equalsIgnoreCase(requestedShiftInput)) {
                        return ActionEvaluationResult.noActionNeeded(
                                "Ngày " + dateDisplay + " bạn đã được xếp sẵn ca " + currentShift + " trên hệ thống nên không cần gửi đơn đổi ca.",
                                enriched);
                    }
                }
            }
        }

        // 3. Đối chiếu ca làm việc thực tế trong DB (nếu repository khả dụng)
        Shift resolvedRequestedShift = resolveShift(requestedShiftInput);
        if (shiftRepository != null && resolvedRequestedShift == null) {
            String availableShifts = shiftRepository.findAll().stream()
                    .map(Shift::getShiftName)
                    .filter(n -> n != null && !n.isBlank())
                    .collect(Collectors.joining(", "));
            return ActionEvaluationResult.rejected(
                    "Không tìm thấy ca làm việc khớp với \"" + requestedShiftInput + "\"."
                            + (availableShifts.isBlank() ? "" : " Các ca hiện có trong hệ thống: " + availableShifts + "."));
        }
        if (resolvedRequestedShift != null) {
            enriched.put("requestedShiftId", resolvedRequestedShift.getId());
            enriched.put("requestedShift", resolvedRequestedShift.getShiftName());
        }

        // 4. Đối chiếu ca gốc thực tế trong lịch của nhân viên
        if (scheduleRepository != null && user != null && user.getId() != null) {
            List<UserShiftSchedule> schedules = scheduleRepository
                    .findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), Date.valueOf(targetDate));
            if (schedules.isEmpty()) {
                return ActionEvaluationResult.rejected(
                        "Ngày " + dateDisplay + " bạn chưa có ca làm việc nào được phân công nên không thể tạo đơn đổi ca.");
            }
            UserShiftSchedule currentSched = schedules.get(0);
            enriched.put("currentShiftId", currentSched.getShift().getId());
            enriched.put("currentAssignedShift", currentSched.getShift().getShiftName());
            if (resolvedRequestedShift != null && currentSched.getShift().getId().equals(resolvedRequestedShift.getId())) {
                return ActionEvaluationResult.noActionNeeded(
                        "Ngày " + dateDisplay + " bạn đã được xếp sẵn " + currentSched.getShift().getShiftName() + " nên không cần gửi đơn đổi ca.",
                        enriched);
            }
        }

        // 5. Đối chiếu đồng nghiệp (nếu có nêu)
        String peerName = enriched.get("peerUserName") != null ? String.valueOf(enriched.get("peerUserName")).trim() : "";
        if (!peerName.isBlank() && userRepository != null && user != null) {
            List<User> matches = userRepository.findByFullNameContainingIgnoreCase(peerName).stream()
                    .filter(u -> u.getId() != null && !u.getId().equals(user.getId()))
                    .filter(u -> user.getDepartmentId() == null || user.getDepartmentId().equals(u.getDepartmentId()))
                    .toList();
            if (matches.isEmpty()) {
                return ActionEvaluationResult.rejected(
                        "Không tìm thấy đồng nghiệp cùng phòng ban tên \"" + peerName + "\" để đổi ca cùng.");
            }
            if (matches.size() > 1) {
                String names = matches.stream().map(User::getFullName).collect(Collectors.joining(", "));
                return ActionEvaluationResult.rejected(
                        "Có nhiều đồng nghiệp trùng tên \"" + peerName + "\" (" + names + "). Vui lòng nêu rõ họ tên đầy đủ.");
            }
            User peer = matches.get(0);
            enriched.put("targetUserId", peer.getId());
            enriched.put("peerUserName", peer.getFullName());
        }

        String displayShift = String.valueOf(enriched.get("requestedShift"));
        boolean hasPeer = enriched.get("peerUserName") != null && !String.valueOf(enriched.get("peerUserName")).isBlank();
        String status = hasPeer ? "AWAITING_PEER_CONFIRMATION" : "READY_TO_SUBMIT";
        String currentShiftLabel = enriched.get("currentAssignedShift") != null
                ? String.valueOf(enriched.get("currentAssignedShift"))
                : "ca hiện tại";
        String note = String.format("Đề nghị đổi từ **%s** sang **%s** vào ngày **%s**%s. Lý do: %s.",
                currentShiftLabel, displayShift, dateDisplay,
                hasPeer ? " (đổi ca cùng đồng nghiệp " + enriched.get("peerUserName") + ", cần đồng nghiệp xác nhận)" : "",
                reason);

        List<ActionEvaluationResult.DisplayField> fields = buildDefaultDisplayFields(enriched);
        if (enriched.get("currentAssignedShift") != null) {
            fields.add(0, new ActionEvaluationResult.DisplayField("Ca hiện tại", String.valueOf(enriched.get("currentAssignedShift"))));
        }

        return new ActionEvaluationResult(
                true, false, status, getTitle(), note, note, enriched, fields
        );
    }

    @Override
    public Long execute(User actor, Map<String, Object> payload) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người thực hiện.");
        }
        if (employeeRequestRepository == null || scheduleRepository == null || shiftRepository == null) {
            throw new IllegalStateException("Hệ thống chưa sẵn sàng xử lý đơn đổi ca.");
        }
        LocalDate targetDate = LocalDate.parse(String.valueOf(payload.get("targetDate")).trim());
        Date sqlDate = Date.valueOf(targetDate);
        String reason = payload.get("reason") != null ? String.valueOf(payload.get("reason")).trim() : "";
        if (reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nêu lý do đổi ca, tối đa 500 ký tự.");
        }

        if (timesheetRequestGateService != null) {
            timesheetRequestGateService.assertOpenForRequest(targetDate, targetDate, actor.getDepartmentId());
        }

        Shift requestedShift = null;
        if (payload.get("requestedShiftId") instanceof Number num) {
            requestedShift = shiftRepository.findById(num.longValue()).orElse(null);
        }
        if (requestedShift == null && payload.get("requestedShift") != null) {
            requestedShift = resolveShift(String.valueOf(payload.get("requestedShift")).trim());
        }
        if (requestedShift == null) {
            throw new AppException(ErrorCode.SHIFT_NOT_FOUND, "Không tìm thấy ca làm việc muốn đổi sang.");
        }

        List<UserShiftSchedule> currentSchedules = scheduleRepository
                .findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(actor.getId(), sqlDate);
        Long currentShiftId = payload.get("currentShiftId") instanceof Number num ? num.longValue() : null;
        UserShiftSchedule currentSchedule = currentSchedules.stream()
                .filter(s -> currentShiftId == null || s.getShift().getId().equals(currentShiftId))
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy ca làm việc hiện tại trong ngày đã chọn."));
        Shift currentShift = currentSchedule.getShift();
        if (currentShift.getId().equals(requestedShift.getId())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Ca muốn đổi phải khác ca hiện tại.");
        }

        User targetUser = null;
        if (payload.get("targetUserId") instanceof Number num && userRepository != null) {
            targetUser = userRepository.findById(num.longValue())
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy đồng nghiệp muốn đổi ca."));
            if (targetUser.getId().equals(actor.getId())) {
                throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Không thể đổi ca với chính mình.");
            }
            if (actor.getDepartmentId() == null || !actor.getDepartmentId().equals(targetUser.getDepartmentId())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ đổi ca với đồng nghiệp cùng phòng ban.");
            }
            if (scheduleRepository.findByUserIdAndScheduleDateAndShiftId(targetUser.getId(), sqlDate, requestedShift.getId()).isEmpty()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Đồng nghiệp không có ca cần đổi trong ngày đã chọn.");
            }
        }

        boolean autoPeerAccepted = targetUser == null;
        Timestamp peerAcceptedAt = autoPeerAccepted ? new Timestamp(System.currentTimeMillis()) : null;
        EmployeeRequestPayload.ShiftChangePayload reqPayload = new EmployeeRequestPayload.ShiftChangePayload(
                targetUser != null ? targetUser.getId() : null,
                targetUser != null ? targetUser.getFullName() : null,
                currentShift.getId(),
                currentShift.getShiftName(),
                requestedShift.getId(),
                requestedShift.getShiftName(),
                EmployeeRequestPayload.formatShiftTime(requestedShift),
                currentSchedule.getId(),
                autoPeerAccepted,
                EmployeeRequestPayload.formatTimestamp(peerAcceptedAt),
                null,
                null,
                null
        );

        EmployeeRequest request = EmployeeRequest.builder()
                .user(actor)
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(sqlDate)
                .endDate(sqlDate)
                .reason(reason)
                .isPostPayroll(false)
                .payloadJson(EmployeeRequestPayload.toJson(reqPayload))
                .status(ApprovalStatus.PENDING)
                .build();

        EmployeeRequest saved = employeeRequestRepository.save(request);
        return saved.getId();
    }

    private Shift resolveShift(String query) {
        if (shiftRepository == null || query == null || query.isBlank()) {
            return null;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Shift> all = shiftRepository.findAll();
        return all.stream()
                .filter(s -> (s.getShiftName() != null && s.getShiftName().trim().toLowerCase(Locale.ROOT).equals(q))
                        || (s.getShiftCode() != null && s.getShiftCode().trim().toLowerCase(Locale.ROOT).equals(q)))
                .findFirst()
                .orElseGet(() -> all.stream()
                        .filter(s -> (s.getShiftName() != null && s.getShiftName().toLowerCase(Locale.ROOT).contains(q))
                                || (s.getShiftCode() != null && s.getShiftCode().toLowerCase(Locale.ROOT).contains(q)))
                        .findFirst()
                        .orElse(null));
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/employee/leaves";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận gửi đơn đổi ca";
    }
}
