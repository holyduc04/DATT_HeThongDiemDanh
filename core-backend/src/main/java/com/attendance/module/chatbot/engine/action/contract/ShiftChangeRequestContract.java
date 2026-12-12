package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.tool.DomainContextCoordinator;
import com.attendance.module.chatbot.engine.tool.DomainContextRequest;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@NoArgsConstructor
public class ShiftChangeRequestContract implements ActionContract {

    public static final String DOMAIN = "LEAVE";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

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
        return "Tạo yêu cầu đổi ca làm việc với đồng nghiệp hoặc chuyển ca đã phân cho một ngày cụ thể (không dùng cho đăng ký lịch làm việc mới).";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("targetDate", "requestedShift");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("sourceDate", "peerUserName", "reason");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("targetDate", "Ngày làm việc mong muốn", SlotDefinition.SlotDataType.DATE,
                        "Ngày muốn đổi hoặc đăng ký ca định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ ngày)")
                        .withAliases("date", "startDate", "shiftDate"),
                SlotDefinition.required("requestedShift", "Ca làm việc mong muốn", SlotDefinition.SlotDataType.ENTITY_SHIFT,
                        "Tên hoặc khung giờ ca làm việc muốn chuyển sang hoặc đăng ký (vd: Ca sáng, Ca chiều, Ca hành chính)")
                        .withAliases("shift", "shiftName", "newShift", "toShift"),
                SlotDefinition.optional("peerUserName", "Đồng nghiệp đổi ca cùng", SlotDefinition.SlotDataType.ENTITY_USER,
                        "Họ tên đồng nghiệp đổi ca chéo nếu có")
                        .withAliases("peerName", "colleague", "targetUserName"),
                SlotDefinition.optional("reason", "Lý do", SlotDefinition.SlotDataType.TEXT,
                        "Lý do đổi hoặc đăng ký ca")
        );
    }

    @Override
    public Map<String, Object> enrichDefaults(User user, Map<String, Object> payload) {
        Map<String, Object> enriched = ActionContract.super.enrichDefaults(user, payload);
        if (enriched.get("targetDate") != null && !enriched.containsKey("sourceDate")) {
            enriched.put("sourceDate", enriched.get("targetDate"));
        }
        enriched.putIfAbsent("reason", "Đổi / đăng ký ca theo nhu cầu công việc");
        return enriched;
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        String targetDateStr = String.valueOf(enriched.get("targetDate")).trim();
        String requestedShift = String.valueOf(enriched.get("requestedShift")).trim();

        LocalDate targetDate = null;
        try {
            targetDate = LocalDate.parse(targetDateStr);
        } catch (Exception ignored) {
        }

        if (targetDate != null && domainContextCoordinator != null && user != null && user.getId() != null) {
            String dateDisplay = targetDate.format(DATE_FMT);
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
                    if (currentShift.equalsIgnoreCase(requestedShift)) {
                        return ActionEvaluationResult.noActionNeeded(
                                "Ngày " + dateDisplay + " bạn đã được xếp sẵn ca " + currentShift + " trên hệ thống nên không cần gửi đơn đổi ca.",
                                enriched);
                    }
                }
            }
        }

        boolean hasPeer = enriched.get("peerUserName") != null && !String.valueOf(enriched.get("peerUserName")).isBlank();
        String status = hasPeer ? "AWAITING_PEER_CONFIRMATION" : "READY_TO_SUBMIT";
        String note = String.format("Yêu cầu ca %s ngày %s%s.",
                requestedShift, targetDateStr,
                hasPeer ? " (chờ xác nhận đồng nghiệp " + enriched.get("peerUserName") + ")" : "");

        List<ActionEvaluationResult.DisplayField> fields = buildDefaultDisplayFields(enriched);
        if (enriched.get("currentAssignedShift") != null) {
            fields.add(0, new ActionEvaluationResult.DisplayField("Ca hiện tại", String.valueOf(enriched.get("currentAssignedShift"))));
        }

        return new ActionEvaluationResult(
                true, false, status, getTitle(), note, note, enriched, fields
        );
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/schedule/shift-change";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận gửi yêu cầu ca";
    }
}
