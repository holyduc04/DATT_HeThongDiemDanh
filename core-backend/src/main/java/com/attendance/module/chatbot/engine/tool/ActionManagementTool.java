package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.meta.ApiCatalogRegistry;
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

    private static final Set<String> MIGRATED_TO_META_API = Set.of(
            "CREATE_LEAVE_REQUEST",
            "CREATE_OVERTIME_REQUEST",
            "CREATE_SHIFT_CHANGE_REQUEST",
            "CREATE_ATTENDANCE_EXPLANATION",
            "CREATE_SALARY_ADVANCE_REQUEST",
            "CANCEL_SUBMITTED_REQUEST"
    );

    @Autowired(required = false)
    private ActionRegistry actionRegistry;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired(required = false)
    private GenericActionOrchestrator actionOrchestrator;

    @Autowired(required = false)
    private ApiCatalogRegistry apiCatalogRegistry;

    private boolean isMetaApiActive() {
        return apiCatalogRegistry != null && apiCatalogRegistry.hasOperations();
    }

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        boolean metaActive = isMetaApiActive();
        List<ActionContract> allowed = actionRegistry != null
                ? actionRegistry.getAuthorizedContracts(currentUser, dataScopeService).stream()
                        .filter(c -> !metaActive || !MIGRATED_TO_META_API.contains(c.getActionCode()))
                        .toList()
                : List.of();
        List<String> codes = allowed.stream().map(ActionContract::getActionCode).toList();
        String summary = allowed.stream()
                .map(c -> "- " + c.getActionCode() + " (" + c.getTitle() + "): " + c.getDescription())
                .reduce((a, b) -> a + "\n" + b)
                .orElse("");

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

        String toolDescription = metaActive
                ? "CHỈ dùng cho yêu cầu cập nhật hồ sơ cấu trúc hoặc chuyển hỗ trợ HR/Admin (MANAGE_PROFILE_OR_SUPPORT). "
                        + "KHÔNG dùng cho đơn nghỉ phép, tăng ca, đổi ca, giải trình, tạm ứng hay hủy đơn (các nghiệp vụ đó đi qua Read Tools + inspect_api_catalog + propose_api_action):\n" + summary
                : "Công cụ hỗ trợ chuẩn bị/tạo đơn hoặc chuyển hỗ trợ nhân sự:\n" + summary;

        return new ToolSpec(
                TOOL_NAME,
                toolDescription,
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

        if (isMetaApiActive() && MIGRATED_TO_META_API.contains(actionCode)) {
            return "REDIRECT_TO_META_API: Nghiệp vụ '" + actionCode + "' đã chuyển sang luồng chuẩn: "
                    + "trước hết hãy gọi Read Tools (query_schedule, query_leave, query_attendance, query_payroll) để kiểm tra dữ liệu thực tế trong DB, "
                    + "giải thích cho người dùng và chỉ gọi inspect_api_catalog + propose_api_action khi đủ điều kiện và người dùng đồng ý.";
        }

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
