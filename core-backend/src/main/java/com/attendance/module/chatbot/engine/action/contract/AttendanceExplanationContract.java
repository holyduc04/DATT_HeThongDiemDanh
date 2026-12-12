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
public class AttendanceExplanationContract implements ActionContract {

    public static final String DOMAIN = "ATTENDANCE";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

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
        return "Tạo đơn giải trình chấm công khi nhân viên quên chấm công, lỗi thiết bị hoặc đi muộn/về sớm có lý do chính đáng.";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("attendanceDate", "reason");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("explanationType", "shiftName");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("attendanceDate", "Ngày cần giải trình", SlotDefinition.SlotDataType.DATE,
                        "Ngày phát sinh sự cố chấm công định dạng YYYY-MM-DD (chỉ điền khi người dùng nêu rõ)")
                        .withAliases("date", "startDate", "targetDate", "workDate"),
                SlotDefinition.required("reason", "Lý do giải trình", SlotDefinition.SlotDataType.TEXT,
                        "Nguyên nhân cụ thể dẫn đến thiếu hoặc sai dữ liệu chấm công"),
                SlotDefinition.optional("explanationType", "Loại giải trình", SlotDefinition.SlotDataType.TEXT,
                        "QUÊN_CHẤM_CÔNG | SỰ_CỐ_THIẾT_BỊ | ĐI_MUỘN_CÓ_LÝ_DO"),
                SlotDefinition.optional("shiftName", "Ca làm việc", SlotDefinition.SlotDataType.ENTITY_SHIFT,
                        "Tên ca làm việc cần giải trình nếu có")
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
            return ActionEvaluationResult.rejected("Định dạng ngày cần giải trình không hợp lệ. Vui lòng cung cấp ngày theo định dạng YYYY-MM-DD.");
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

        List<ActionEvaluationResult.DisplayField> fields = buildDefaultDisplayFields(enriched);
        if (enriched.get("recordedAttendanceStatus") != null) {
            fields.add(new ActionEvaluationResult.DisplayField("Trạng thái ghi nhận", String.valueOf(enriched.get("recordedAttendanceStatus"))));
        }
        String note = "Dự thảo đơn giải trình chấm công ngày " + dateDisplay
                + (enriched.get("shiftName") != null ? " (" + enriched.get("shiftName") + ")" : "")
                + " đã sẵn sàng gửi phê duyệt.";
        return ActionEvaluationResult.ready(getTitle(), note, enriched, fields);
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/attendance/explanations";
    }

    @Override
    public String getConfirmButtonText() {
        return "Gửi đơn giải trình";
    }
}
