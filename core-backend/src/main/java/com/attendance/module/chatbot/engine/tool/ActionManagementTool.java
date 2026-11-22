package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.service.GenericActionOrchestrator;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Tool #3: Quản lý tạo đơn / tác vụ động qua ActionRegistry & GenericActionOrchestrator (lọc quyền 2 lớp).
 * Ghi ActionStateEnvelope + ActionDraft vào ToolExecutionContext giống hệt luồng Offline.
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

        return new ToolSpec(
                TOOL_NAME,
                "Khởi tạo, kiểm tra điều kiện 2 chiều, thu thập thông tin còn thiếu hoặc xác nhận các loại đơn hệ thống hỗ trợ:\n" + summary,
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("actionCode", "userUtterance")
                )
        );
    }

    @Override
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (actionRegistry == null || actionOrchestrator == null) {
            return "ACTION_UNAVAILABLE: Bộ điều phối tác vụ chưa sẵn sàng.";
        }
        Map<String, Object> safeArgs = arguments != null ? arguments : Collections.emptyMap();
        String actionCode = safeArgs.get("actionCode") != null ? String.valueOf(safeArgs.get("actionCode")).trim() : "";
        String utterance = safeArgs.get("userUtterance") != null ? String.valueOf(safeArgs.get("userUtterance")).trim() : "";

        Optional<ActionContract> contractOpt = actionRegistry.getContractByName(actionCode);
        if (contractOpt.isEmpty()) {
            String supportedList = actionRegistry.getAuthorizedContracts(context.getCurrentUser(), dataScopeService).stream()
                    .map(ActionContract::getTitle)
                    .sorted()
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("chưa có tác vụ khả dụng");
            String userFriendlyUnsupported = "Hiện tại hệ thống chưa hỗ trợ tạo loại đơn/yêu cầu này qua trợ lý. "
                    + "Các loại yêu cầu bạn có thể thực hiện gồm: **" + supportedList + "**.";
            String toolUnsupported = "UNSUPPORTED_ACTION: Hệ thống hiện chưa hỗ trợ loại tác vụ '" + actionCode
                    + "'. Các loại được hỗ trợ gồm: " + actionRegistry.buildCapabilitySummaryPrompt(context.getCurrentUser(), dataScopeService);
            context.setActionEnvelope(new ActionStateEnvelope(
                    actionCode, actionCode, "UNSUPPORTED", null, List.of(), List.of(), userFriendlyUnsupported));
            return toolUnsupported;
        }

        // Lớp 2 Hard Boundary: kiểm tra lại quyền trước khi chạy Orchestrator
        String reqPerm = contractOpt.get().getRequiredPermission();
        if (reqPerm != null && !reqPerm.isBlank()
                && (context.getCurrentUser() == null || dataScopeService == null
                    || !dataScopeService.canAccessUser(context.getCurrentUser().getId(), reqPerm))) {
            String userFriendlyUnauthorized = "Bạn không có quyền thực hiện tác vụ **" + contractOpt.get().getTitle() + "**.";
            String toolUnauthorized = "UNAUTHORIZED_ACTION: Bạn không có quyền thực hiện tác vụ '" + contractOpt.get().getTitle() + "'.";
            context.setActionEnvelope(new ActionStateEnvelope(
                    actionCode, contractOpt.get().getTitle(), "UNAUTHORIZED", null, List.of(), List.of(), userFriendlyUnauthorized));
            return toolUnauthorized;
        }

        Optional<ChatResponse> res = actionOrchestrator.orchestrate(utterance, context.getCurrentUser(), context.getContactAdvice());
        if (res.isEmpty() && !actionCode.isBlank()) {
            String seededUtterance = utterance.isBlank()
                    ? contractOpt.get().getTitle()
                    : contractOpt.get().getTitle() + ": " + utterance;
            res = actionOrchestrator.orchestrate(seededUtterance, context.getCurrentUser(), context.getContactAdvice());
        }
        if (res.isEmpty()) {
            return "NO_ACTION_CHANGE: Yêu cầu chưa kích hoạt thay đổi trạng thái đơn.";
        }
        ChatResponse actionRes = res.get();
        ActionStateEnvelope envelope = new ActionStateEnvelope(
                actionCode,
                contractOpt.get().getTitle(),
                actionRes.getActionDraft() != null ? actionRes.getActionDraft().getStatus() : "EVALUATED",
                actionRes.getActionDraft(),
                List.of(),
                List.of(),
                actionRes.getReply()
        );
        context.setActionEnvelope(envelope);
        return actionRes.getReply();
    }
}
