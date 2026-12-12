package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.action.SlotNormalizer;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueSession;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.contract.ActionLifecyclePort;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Bộ điều phối Vòng đời Tác vụ Tổng quát (Schema-Driven Dialogue State Machine).
 * Điều hành thống nhất 5 pha:
 * 1. NLU phân loại ý định & trích xuất Slot
 * 2. Thu thập Slot còn thiếu (COLLECTING_SLOTS - cô lập ngữ cảnh, cấm đoán ngày)
 * 3. Thẩm định điều kiện tiên quyết đa hình từ CSDL (EVALUATING_PREREQUISITES)
 * 4. Đề xuất bản dự thảo ActionDraft (DRAFT_PROPOSED)
 * 5. Chờ người dùng xác nhận thực thi
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GenericActionOrchestrator implements ActionLifecyclePort {

    private final ActionRegistry actionRegistry;
    private final GenericActionNluService nluService;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private ChatModelClientFactory chatModelClientFactory;

    private ChatModelClient chatClient;

    private ChatModelClient resolveChatClient() {
        if (chatClient != null) return chatClient;
        return chatModelClientFactory != null ? chatModelClientFactory.getClient() : null;
    }

    @Override
    public Optional<ActionStateEnvelope> evaluateTurn(String userMessage, User currentUser, String contactAdvice) {
        Optional<ChatResponse> orchestrated = orchestrate(userMessage, currentUser, contactAdvice);
        if (orchestrated.isEmpty()) {
            return Optional.empty();
        }
        ChatResponse res = orchestrated.get();
        Long userId = currentUser != null ? currentUser.getId() : null;
        DialogueSession session = conversationEntityMemory != null && userId != null
                ? conversationEntityMemory.getOrCreateDialogueSession(userId)
                : null;
        ActionContract contract = (session != null && session.getActiveActionType() != null && actionRegistry != null)
                ? actionRegistry.getContract(session.getActiveActionType()).orElse(null)
                : null;
        return Optional.of(buildEnvelopeForSession(null, contract, res, session));
    }

    public Optional<ChatResponse> orchestrate(String userMessage, User currentUser, String contactAdvice) {
        if (actionRegistry == null || nluService == null) {
            return Optional.empty();
        }
        Long userId = currentUser != null ? currentUser.getId() : null;
        DialogueSession session = conversationEntityMemory != null && userId != null
                ? conversationEntityMemory.getOrCreateDialogueSession(userId)
                : new DialogueSession();

        NluTurnResult nlu = nluService.analyzeTurn(userMessage, session);
        log.info("[GENERIC_ACTION_ORCHESTRATOR] State={}, NLUIntent={}, ActionType={}, Slots={}",
                session.getState(), nlu.turnIntent(), nlu.actionType(), nlu.extractedSlots());

        return switch (nlu.turnIntent()) {
            case POLICY_OR_DATA_QUERY -> Optional.empty();
            case CANCEL_ACTION -> Optional.of(handleCancel(session, userId, contactAdvice));
            case UNSUPPORTED_ACTION -> Optional.of(handleUnsupported(session, nlu.unsupportedReason(), contactAdvice));
            case CONFIRM_ACTION -> Optional.of(handleConfirm(session, userId, contactAdvice));
            case START_OR_CONTINUE_ACTION -> handleActionTurn(userMessage, nlu, session, currentUser, contactAdvice);
        };
    }

    private record StructuredOutcome(ChatResponse response, ActionStateEnvelope envelope) {}

    /**
     * Điều phối tác vụ trực tiếp từ tham số có cấu trúc do Tool Calling cung cấp (KHÔNG gọi LLM lồng nhau).
     */
    public Optional<ChatResponse> orchestrateStructured(
            String actionCode,
            String intentStr,
            Map<String, Object> preExtractedSlots,
            String userUtterance,
            User currentUser,
            String contactAdvice) {
        return orchestrateStructuredInternal(actionCode, intentStr, preExtractedSlots, userUtterance, currentUser, contactAdvice)
                .map(StructuredOutcome::response);
    }

    /**
     * Phiên bản trả về {@link ActionStateEnvelope} đầy đủ trạng thái vòng đời (gồm {@code COLLECTING_SLOTS} và danh sách slot còn thiếu).
     */
    public Optional<ActionStateEnvelope> orchestrateStructuredEnvelope(
            String actionCode,
            String intentStr,
            Map<String, Object> preExtractedSlots,
            String userUtterance,
            User currentUser,
            String contactAdvice) {
        return orchestrateStructuredInternal(actionCode, intentStr, preExtractedSlots, userUtterance, currentUser, contactAdvice)
                .map(StructuredOutcome::envelope);
    }

    private Optional<StructuredOutcome> orchestrateStructuredInternal(
            String actionCode,
            String intentStr,
            Map<String, Object> preExtractedSlots,
            String userUtterance,
            User currentUser,
            String contactAdvice) {
        if (actionRegistry == null) {
            return Optional.empty();
        }
        Long userId = currentUser != null ? currentUser.getId() : null;
        DialogueSession session = conversationEntityMemory != null && userId != null
                ? conversationEntityMemory.getOrCreateDialogueSession(userId)
                : new DialogueSession();

        Optional<ActionContract> contractOpt = actionRegistry.getContractByName(actionCode);
        if (contractOpt.isEmpty() && session.getActiveActionType() != null) {
            contractOpt = actionRegistry.getContract(session.getActiveActionType());
        }
        ActionContract contract = contractOpt.orElse(null);

        if (intentStr != null && !intentStr.isBlank()) {
            String upper = intentStr.trim().toUpperCase();
            if ("CANCEL_ACTION".equals(upper)) {
                ChatResponse res = handleCancel(session, userId, contactAdvice);
                return Optional.of(new StructuredOutcome(res, buildEnvelopeForSession(actionCode, contract, res, session)));
            }
            if ("CONFIRM_ACTION".equals(upper)) {
                ChatResponse res = handleConfirm(session, userId, contactAdvice);
                return Optional.of(new StructuredOutcome(res, buildEnvelopeForSession(actionCode, contract, res, session)));
            }
        }

        Map<String, Object> mergedSlots = new LinkedHashMap<>();
        if (nluService != null && userUtterance != null && !userUtterance.isBlank()) {
            NluTurnResult det = nluService.analyzeTurnDeterministic(userUtterance, session);
            if (det.turnIntent() == NluTurnResult.TurnIntent.CANCEL_ACTION) {
                ChatResponse res = handleCancel(session, userId, contactAdvice);
                return Optional.of(new StructuredOutcome(res, buildEnvelopeForSession(actionCode, contract, res, session)));
            }
            if (det.turnIntent() == NluTurnResult.TurnIntent.CONFIRM_ACTION) {
                ChatResponse res = handleConfirm(session, userId, contactAdvice);
                return Optional.of(new StructuredOutcome(res, buildEnvelopeForSession(actionCode, contract, res, session)));
            }
            Map<String, Object> detSlots = det.extractedSlots();
            if ((detSlots == null || detSlots.isEmpty()) && contract != null) {
                detSlots = nluService.extractSlotsByDataType(userUtterance, contract);
            }
            if (detSlots != null && !detSlots.isEmpty()) {
                mergedSlots.putAll(SlotNormalizer.normalize(contract, detSlots));
            }
        }
        if (preExtractedSlots != null && !preExtractedSlots.isEmpty()) {
            Map<String, Object> normalizedPre = SlotNormalizer.normalize(contract, preExtractedSlots);
            mergedSlots.putAll(normalizedPre);
        }

        Map<String, Object> finalSlots = SlotNormalizer.normalize(contract, mergedSlots);
        NluTurnResult structuredNlu = NluTurnResult.action(actionCode, finalSlots);
        Optional<ChatResponse> resOpt = handleActionTurn(
                userUtterance != null ? userUtterance : "", structuredNlu, session, currentUser, contactAdvice);
        return resOpt.map(res -> new StructuredOutcome(res, buildEnvelopeForSession(actionCode, contract, res, session)));
    }

    private ActionStateEnvelope buildEnvelopeForSession(
            String actionCode,
            ActionContract contract,
            ChatResponse res,
            DialogueSession session) {
        ChatResponse.ActionDraft draft = res.getActionDraft();
        String resolvedActionType = draft != null && draft.getActionType() != null
                ? draft.getActionType()
                : (contract != null ? contract.getActionCode()
                : (session != null && session.getActiveActionType() != null ? session.getActiveActionType().name()
                : (actionCode != null && !actionCode.isBlank() ? actionCode : "GENERIC_ACTION")));
        String resolvedTitle = draft != null && draft.getTitle() != null
                ? draft.getTitle()
                : (contract != null ? contract.getTitle() : resolvedActionType);

        List<String> missingKeys = Collections.emptyList();
        String lifecycleState;
        if (draft != null) {
            lifecycleState = draft.getStatus() != null ? draft.getStatus() : DialogueState.DRAFT_PROPOSED.name();
        } else if (session != null && session.getState() == DialogueState.COLLECTING_SLOTS) {
            lifecycleState = DialogueState.COLLECTING_SLOTS.name();
            ActionContract activeContract = contract;
            if (activeContract == null && session.getActiveActionType() != null) {
                activeContract = actionRegistry.getContract(session.getActiveActionType()).orElse(null);
            }
            if (activeContract != null) {
                missingKeys = activeContract.getMissingRequiredSlots(session.getCollectedSlots()).stream()
                        .map(SlotDefinition::key)
                        .toList();
            }
        } else if (session != null && session.getState() != null) {
            lifecycleState = session.getState().name();
        } else {
            lifecycleState = "EVALUATED";
        }

        return new ActionStateEnvelope(
                resolvedActionType,
                resolvedTitle,
                lifecycleState,
                draft,
                missingKeys,
                Collections.emptyList(),
                res.getReply()
        );
    }

    private ChatResponse handleCancel(DialogueSession session, Long userId, String contactAdvice) {
        session.reset(Instant.now());
        if (conversationEntityMemory != null && userId != null) {
            conversationEntityMemory.clearPendingDraft(userId);
            conversationEntityMemory.clearActiveDraft(userId);
        }
        return ChatResponse.builder()
                .reply("Vâng, mình đã hủy yêu cầu tạo đơn hiện tại. Nếu bạn cần hỗ trợ tra cứu hay thực hiện yêu cầu khác, cứ nhắn cho mình nhé!")
                .fallback(false)
                .sources(Collections.emptyList())
                .contactAdvice(contactAdvice)
                .build();
    }

    private ChatResponse handleUnsupported(DialogueSession session, String reason, String contactAdvice) {
        session.reset(Instant.now());
        String supportedList = actionRegistry.getAllContracts().stream()
                .map(ActionContract::getTitle)
                .sorted()
                .collect(Collectors.joining(", "));
        String reply = "Hiện tại hệ thống chưa hỗ trợ tạo loại đơn/yêu cầu này qua trợ lý. "
                + "Các loại yêu cầu trợ lý đang hỗ trợ gồm: **" + supportedList + "**.\n"
                + "Với các đề xuất khác, bạn vui lòng liên hệ trực tiếp Quản lý hoặc Phòng Nhân sự để được hướng dẫn nhé.";
        return ChatResponse.builder()
                .reply(reply)
                .fallback(false)
                .sources(Collections.emptyList())
                .contactAdvice(contactAdvice)
                .build();
    }

    private ChatResponse handleConfirm(DialogueSession session, Long userId, String contactAdvice) {
        if (session.getState() == DialogueState.DRAFT_PROPOSED && session.getActiveDraft() != null) {
            ChatResponse.ActionDraft draft = session.getActiveDraft();
            if (!"AWAITING_PEER_CONFIRMATION".equals(draft.getStatus())) {
                draft.setStatus("READY_TO_SUBMIT");
            }
            if (conversationEntityMemory != null && userId != null) {
                conversationEntityMemory.clearPendingDraft(userId);
                conversationEntityMemory.setActiveDraft(userId, draft);
            }
            String reply = "Vâng, mình đã chuẩn bị sẵn thông tin **" + draft.getTitle() + "** theo yêu cầu của bạn. "
                    + (draft.getNote() != null ? draft.getNote() : "")
                    + "\n\n👉 Bạn hãy kiểm tra kỹ thông tin trên thẻ bên dưới và bấm nút xác nhận gửi duyệt nhé!";
            return ChatResponse.builder()
                    .reply(reply)
                    .fallback(false)
                    .actionDraft(draft)
                    .sources(Collections.emptyList())
                    .contactAdvice(contactAdvice)
                    .build();
        }
        // Chưa có draft sẵn sàng (ví dụ đang thiếu thông tin)
        if (session.getActiveActionType() != null) {
            Optional<ActionContract> contractOpt = actionRegistry.getContract(session.getActiveActionType());
            if (contractOpt.isPresent()) {
                List<SlotDefinition> missing = contractOpt.get().getMissingRequiredSlots(session.getCollectedSlots());
                if (!missing.isEmpty()) {
                    return buildSlotCollectionResponse(contractOpt.get(), session, missing, contactAdvice);
                }
            }
        }
        return ChatResponse.builder()
                .reply("Để mình hỗ trợ tạo đơn giúp bạn, bạn vui lòng cho biết loại đơn và đầy đủ thông tin (như ngày, ca làm việc hoặc lý do) nhé!")
                .fallback(false)
                .sources(Collections.emptyList())
                .contactAdvice(contactAdvice)
                .build();
    }

    private Optional<ChatResponse> handleActionTurn(
            String userMessage,
            NluTurnResult nlu,
            DialogueSession session,
            User currentUser,
            String contactAdvice) {

        Optional<ActionContract> contractOpt = actionRegistry.getContractByName(nlu.actionType());
        if (contractOpt.isEmpty() && session.getActiveActionType() != null) {
            contractOpt = actionRegistry.getContract(session.getActiveActionType());
        }
        if (contractOpt.isEmpty()) {
            return Optional.of(handleUnsupported(session, null, contactAdvice));
        }

        ActionContract contract = contractOpt.get();
        Instant now = Instant.now();
        session.startAction(contract.getActionType(), now);
        session.mergeSlots(SlotNormalizer.normalize(contract, nlu.extractedSlots()), now);

        // PHA 2: Kiểm tra tổng quát các Slot bắt buộc theo Schema
        List<SlotDefinition> missing = contract.getMissingRequiredSlots(session.getCollectedSlots());
        if (!missing.isEmpty()) {
            session.setState(DialogueState.COLLECTING_SLOTS);
            return Optional.of(buildSlotCollectionResponse(contract, session, missing, contactAdvice));
        }

        // PHA 3: Đủ Slot -> Thẩm định điều kiện tiên quyết trên CSDL (đa hình theo Contract)
        ActionEvaluationResult eval = contract.evaluatePrerequisites(currentUser, session.getCollectedSlots());
        if (eval.noActionNeeded()) {
            session.reset(now);
            String advisoryReply = composeNaturalFactReply(userMessage, contract, eval.advisoryFactText());
            return Optional.of(ChatResponse.builder()
                    .reply(advisoryReply)
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .contactAdvice(contactAdvice)
                    .build());
        }
        if (!eval.valid()) {
            session.reset(now);
            return Optional.of(ChatResponse.builder()
                    .reply(eval.advisoryFactText())
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .contactAdvice(contactAdvice)
                    .build());
        }

        // PHA 4: Đóng gói ActionDraft chuẩn hóa kèm DisplayFields động
        String title = eval.titleOverride() != null ? eval.titleOverride() : contract.getTitle();
        ChatResponse.ActionDraft draft = ChatResponse.ActionDraft.builder()
                .actionType(contract.getActionType().name())
                .title(title)
                .status(eval.draftStatus())
                .payload(eval.enrichedSlots())
                .actionUrl(contract.getActionUrl(eval.enrichedSlots()))
                .confirmButtonText(contract.getConfirmButtonText())
                .cancelButtonText("Hủy bỏ")
                .note(eval.summaryNote())
                .displayFields(eval.displayFields())
                .build();

        session.proposeDraft(draft, now);
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            conversationEntityMemory.setActiveDraft(currentUser.getId(), draft);
            conversationEntityMemory.clearPendingDraft(currentUser.getId());
        }

        String draftReply = composeDraftProposalReply(userMessage, contract, draft, eval);
        return Optional.of(ChatResponse.builder()
                .reply(draftReply)
                .fallback(false)
                .actionDraft(draft)
                .sources(Collections.emptyList())
                .contactAdvice(contactAdvice)
                .build());
    }

    /**
     * Pha 2: Sinh câu hỏi thu thập thông tin còn thiếu với ngữ cảnh ĐƯỢC CÔ LẬP TUYỆT ĐỐI
     * (Không nạp lịch ca hôm nay/ngày mai để triệt tiêu 100% việc Model tự suy đoán ngày).
     */
    private ChatResponse buildSlotCollectionResponse(
            ActionContract contract,
            DialogueSession session,
            List<SlotDefinition> missing,
            String contactAdvice) {

        String missingLabels = missing.stream()
                .map(SlotDefinition::label)
                .collect(Collectors.joining(", "));

        String reply = String.format(
                "Để mình hỗ trợ chuẩn bị **%s** giúp bạn, bạn vui lòng cho mình biết thêm thông tin về **%s** nhé!",
                contract.getTitle().toLowerCase(), missingLabels
        );

        return ChatResponse.builder()
                .reply(reply)
                .fallback(false)
                .sources(Collections.emptyList())
                .contactAdvice(contactAdvice)
                .build();
    }

    private String composeNaturalFactReply(String userMessage, ActionContract contract, String factText) {
        return factText;
    }

    private String composeDraftProposalReply(
            String userMessage,
            ActionContract contract,
            ChatResponse.ActionDraft draft,
            ActionEvaluationResult eval) {
        StringBuilder sb = new StringBuilder();
        sb.append("Mình đã kiểm tra thông tin và chuẩn bị sẵn **").append(draft.getTitle()).append("** cho bạn.");
        if (eval.summaryNote() != null && !eval.summaryNote().isBlank()) {
            sb.append(" ").append(eval.summaryNote());
        }
        sb.append("\n\n👉 Bạn hãy kiểm tra lại các thông tin trên thẻ bên dưới và bấm nút xác nhận gửi duyệt nhé!");
        return sb.toString();
    }
}
