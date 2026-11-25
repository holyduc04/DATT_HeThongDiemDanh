package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.context.DraftSlot;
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
        props.put("intent", Map.of(
                "type", "string",
                "enum", List.of("START_OR_CONTINUE_ACTION", "CONFIRM_ACTION", "CANCEL_ACTION"),
                "description", "Tùy chọn: ý định tác vụ (mặc định START_OR_CONTINUE_ACTION)."
        ));
        props.put("slots", Map.of(
                "type", "object",
                "description", "Tùy chọn: các slot đã trích xuất sẵn (vd: startDate, endDate, reason dạng YYYY-MM-DD) để bỏ qua phân tích lại."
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
    @SuppressWarnings("unchecked")
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (actionRegistry == null || actionOrchestrator == null) {
            return "ACTION_UNAVAILABLE: Bộ điều phối tác vụ chưa sẵn sàng.";
        }
        Map<String, Object> safeArgs = arguments != null ? arguments : Collections.emptyMap();
        String actionCode = safeArgs.get("actionCode") != null ? String.valueOf(safeArgs.get("actionCode")).trim() : "";
        String utterance = safeArgs.get("userUtterance") != null ? String.valueOf(safeArgs.get("userUtterance")).trim() : "";
        String intent = safeArgs.get("intent") != null ? String.valueOf(safeArgs.get("intent")).trim() : null;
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
            String userFriendlyUnsupported = "Hiện tại hệ thống chưa hỗ trợ tạo loại đơn/yêu cầu này qua trợ lý. "
                    + "Các loại yêu cầu bạn có thể thực hiện gồm: **" + supportedList + "**.";
            String toolUnsupported = "UNSUPPORTED_ACTION: Hệ thống hiện chưa hỗ trợ loại tác vụ '" + actionCode
                    + "'. Các loại được hỗ trợ gồm: " + actionRegistry.buildCapabilitySummaryPrompt(context.getCurrentUser(), dataScopeService);
            ToolExecutionContext.CallMeta callMeta = context.currentCallMeta();
            DraftSlot unsupportedSlot = context.getDraftBoard().openSlot(
                    callMeta.callId(),
                    callMeta.orderIndex(),
                    DraftSlot.SlotDomainType.ACTION_LIFECYCLE,
                    "ACTION",
                    utterance
            );
            unsupportedSlot.fillPrimaryEvidence(
                    com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                    userFriendlyUnsupported,
                    null,
                    false,
                    null,
                    false
            );
            context.getDraftBoard().convergeSlot(unsupportedSlot, null);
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
            ToolExecutionContext.CallMeta callMeta = context.currentCallMeta();
            DraftSlot unauthSlot = context.getDraftBoard().openSlot(
                    callMeta.callId(),
                    callMeta.orderIndex(),
                    DraftSlot.SlotDomainType.ACTION_LIFECYCLE,
                    "ACTION",
                    utterance
            );
            unauthSlot.fillPrimaryEvidence(
                    com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL,
                    userFriendlyUnauthorized,
                    null,
                    false,
                    null,
                    false
            );
            context.getDraftBoard().convergeSlot(unauthSlot, null);
            context.setActionEnvelope(new ActionStateEnvelope(
                    actionCode, contractOpt.get().getTitle(), "UNAUTHORIZED", null, List.of(), List.of(), userFriendlyUnauthorized));
            return toolUnauthorized;
        }

        // [ROOT_FIX] MỌI Action hợp lệ từ Tool Calling LUÔN đi thẳng orchestrateStructured(...) (0 LLM lồng nhau!),
        // không bao giờ gọi lại LLM NLU lần 2 gây chậm hoặc tự phủ định lại actionCode mà Model đã chọn.
        // Chỉ fallback sang orchestrate(...) khi orchestrateStructured trả empty (vd: Mockito mock trong unit test).
        Optional<ChatResponse> res = actionOrchestrator.orchestrateStructured(
                actionCode, intent, slots, utterance, context.getCurrentUser(), context.getContactAdvice());
        if (res.isEmpty()) {
            res = actionOrchestrator.orchestrate(utterance, context.getCurrentUser(), context.getContactAdvice());
            if (res.isEmpty() && !actionCode.isBlank()) {
                String seededUtterance = utterance.isBlank()
                        ? contractOpt.get().getTitle()
                        : contractOpt.get().getTitle() + ": " + utterance;
                res = actionOrchestrator.orchestrate(seededUtterance, context.getCurrentUser(), context.getContactAdvice());
            }
        }
        if (res.isEmpty()) {
            return "NO_ACTION_CHANGE: Yêu cầu chưa kích hoạt thay đổi trạng thái đơn.";
        }
        ChatResponse actionRes = res.get();
        ToolExecutionContext.CallMeta callMeta = context.currentCallMeta();
        DraftSlot actionSlot = context.getDraftBoard().openSlot(
                callMeta.callId(),
                callMeta.orderIndex(),
                DraftSlot.SlotDomainType.ACTION_LIFECYCLE,
                "ACTION",
                utterance
        );
        actionSlot.fillPrimaryEvidence(
                com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                actionRes.getReply(),
                null,
                false,
                null,
                false
        );
        context.getDraftBoard().convergeSlot(actionSlot, null);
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
