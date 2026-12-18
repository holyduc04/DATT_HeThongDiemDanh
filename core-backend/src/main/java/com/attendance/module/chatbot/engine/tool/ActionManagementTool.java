package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.service.GenericActionOrchestrator;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Tool #3: Quản lý tạo đơn / tác vụ động qua ActionRegistry & GenericActionOrchestrator (lọc quyền 2 lớp).
 */
@Component
@RequiredArgsConstructor
public class ActionManagementTool implements ChatbotTool {

    public static final String TOOL_NAME = "manage_action";

    @Autowired(required = false)
    private ActionRegistry actionRegistry;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired(required = false)
    private GenericActionOrchestrator actionOrchestrator;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        List<ActionContract> allowed = actionRegistry != null
                ? actionRegistry.getAuthorizedContracts(currentUser, dataScopeService)
                : List.of();
        List<String> codes = allowed.stream().map(ActionContract::getActionCode).toList();
        String summary = actionRegistry != null
                ? actionRegistry.buildCapabilitySummaryPrompt(currentUser, dataScopeService)
                : "";

        Map<String, Object> actionCodeSchema = new LinkedHashMap<>();
        actionCodeSchema.put("type", "string");
        if (!codes.isEmpty()) {
            actionCodeSchema.put("enum", codes);
        }
        actionCodeSchema.put("description", "Mã loại đơn/tác vụ được hỗ trợ. Nếu người dùng đòi loại đơn KHÔNG nằm trong danh sách hỗ trợ thì KHÔNG gọi tool với mã khác.");

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("actionCode", actionCodeSchema);
        props.put("userUtterance", Map.of(
                "type", "string",
                "description", "Câu yêu cầu hoặc thông tin bổ sung (ngày, ca, lý do...) từ người dùng."
        ));
        props.put("intent", Map.of(
                "type", "string",
                "enum", List.of("START_OR_CONTINUE_ACTION", "CONFIRM_ACTION", "CANCEL_ACTION"),
                "description", "Tùy chọn: ý định tác vụ (mặc định START_OR_CONTINUE_ACTION; dùng CONFIRM_ACTION khi người dùng trả lời đồng ý với bản giải thích/kế hoạch trước đó)."
        ));
        props.put("mode", Map.of(
                "type", "string",
                "enum", List.of("PLAN", "EXECUTE"),
                "description", "BẮT BUỘC chọn chế độ theo đúng nguyên tắc Plan-before-Execute: "
                        + "dùng 'PLAN' khi người dùng mới hỏi thăm dò ('có được không?', 'thì sao?'), mới đề xuất lần đầu cần giải thích điều kiện/ảnh hưởng, hoặc còn thiếu lý do/thông tin; "
                        + "chỉ dùng 'EXECUTE' khi người dùng đã xác nhận đồng ý với bản giải thích trước đó HOẶC đã nêu yêu cầu tạo rõ ràng kèm đầy đủ thông tin và lý do cụ thể (không phải câu hỏi thăm dò)."
        ));
        StringBuilder slotSchemaDesc = new StringBuilder();
        slotSchemaDesc.append("CHỈ truyền các slot người dùng THỰC SỰ NÊU trong câu nói hoặc lịch sử hội thoại ")
                .append("(vd: 'tuần sau' -> truyền startDate và endDate chuẩn YYYY-MM-DD; ")
                .append("nếu xin nghỉ nhiều khoảng rời -> truyền dateRanges: [{startDate, endDate}, ...]; ")
                .append("nếu trừ ngày cụ thể -> truyền excludedDates: ['YYYY-MM-DD']). ")
                .append("CẤM TUYỆT ĐỐI tự bịa hoặc tự điền 'reason' (như 'Việc cá nhân', 'Nghỉ phép', 'Cần tiền') nếu người dùng CHƯA nêu lý do thật — hãy để trống 'reason' để hệ thống kiểm tra điều kiện và hỏi lại người dùng. ")
                .append("LUẬT BẮT BUỘC: CHỈ dùng đúng tên key trong danh sách slot chuẩn của actionCode tương ứng dưới đây:");
        for (ActionContract contract : allowed) {
            List<SlotDefinition> defs = contract.getSlotDefinitions();
            if (defs == null || defs.isEmpty()) {
                continue;
            }
            slotSchemaDesc.append("\n- ").append(contract.getActionCode()).append(": ");
            StringJoiner sj = new StringJoiner(", ");
            for (SlotDefinition def : defs) {
                sj.add(def.key() + " (" + def.dataType().name() + ", " + (def.required() ? "bắt buộc" : "tùy chọn") + ")");
            }
            slotSchemaDesc.append(sj);
        }

        props.put("slots", Map.of(
                "type", "object",
                "description", slotSchemaDesc.toString()
        ));

        return new ToolSpec(
                TOOL_NAME,
                "BẮT BUỘC GỌI NGAY khi người dùng muốn xin nghỉ phép, đăng ký làm thêm giờ (OT), đổi ca, giải trình chấm công, tạm ứng lương HOẶC thu hồi / hủy đơn đã gửi. Tool này tự động kiểm tra lịch phân ca, quỹ phép, chính sách hạn mức & điều kiện tiên quyết trong DB:\n" + summary,
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("actionCode", "userUtterance")
                )
        );
    }

    @Override
    @SuppressWarnings("unchecked")
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (actionRegistry == null || actionOrchestrator == null) {
            return "ACTION_UNAVAILABLE: Bộ điều phối tác vụ chưa sẵn sàng.";
        }
        Map<String, Object> safeArgs = arguments != null ? arguments : Collections.emptyMap();
        String actionCode = safeArgs.get("actionCode") != null ? String.valueOf(safeArgs.get("actionCode")).trim() : "";
        String utterance = safeArgs.get("userUtterance") != null ? String.valueOf(safeArgs.get("userUtterance")).trim() : "";
        String intent = safeArgs.get("intent") != null ? String.valueOf(safeArgs.get("intent")).trim() : null;
        String mode = safeArgs.get("mode") != null ? String.valueOf(safeArgs.get("mode")).trim() : null;
        Map<String, Object> slots = safeArgs.get("slots") instanceof Map<?, ?> rawSlots
                ? (Map<String, Object>) rawSlots
                : null;

        Optional<ActionContract> contractOpt = actionRegistry.getContractByName(actionCode);
        if (contractOpt.isEmpty()) {
            String supportedList = actionRegistry.getAuthorizedContracts(context.getCurrentUser(), dataScopeService).stream()
                    .map(ActionContract::getTitle)
                    .sorted()
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("chưa có tác vụ khả dụng");
            String msg = "Hiện tại hệ thống chưa hỗ trợ tạo loại đơn/yêu cầu này qua trợ lý. Các loại yêu cầu hỗ trợ gồm: " + supportedList + ".";
            context.setActionEnvelope(new ActionStateEnvelope(actionCode, actionCode, "UNSUPPORTED", null, List.of(), List.of(), msg));
            return "UNSUPPORTED_ACTION: " + msg;
        }

        String reqPerm = contractOpt.get().getRequiredPermission();
        if (reqPerm != null && !reqPerm.isBlank()
                && (context.getCurrentUser() == null || dataScopeService == null
                    || !dataScopeService.canAccessUser(context.getCurrentUser().getId(), reqPerm))) {
            String msg = "Bạn không có quyền thực hiện tác vụ " + contractOpt.get().getTitle() + ".";
            context.markPermissionDenied(msg);
            context.setActionEnvelope(new ActionStateEnvelope(
                    actionCode, contractOpt.get().getTitle(), "UNAUTHORIZED", null, List.of(), List.of(), msg));
            return "PERMISSION_DENIED: " + msg;
        }

        Optional<ActionStateEnvelope> envelopeOpt = actionOrchestrator.orchestrateStructuredEnvelope(
                actionCode, intent, mode, slots, utterance, context.getCurrentUser(), context.getContactAdvice());
        if (envelopeOpt.isEmpty()) {
            return "NO_ACTION_CHANGE: Yêu cầu chưa kích hoạt thay đổi trạng thái đơn.";
        }
        ActionStateEnvelope envelope = envelopeOpt.get();
        context.setActionEnvelope(envelope);
        return envelope.offlineFallbackText() != null ? envelope.offlineFallbackText() : "";
    }
}
