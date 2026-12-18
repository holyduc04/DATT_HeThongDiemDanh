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
 * Bộ điều phối tác vụ có cấu trúc theo 2 chế độ chuẩn Coding Agent (PLAN <-> EXECUTE).
 * - Không dùng regex đoán ngôn ngữ tự nhiên: mọi ý định & slot đến từ ReAct Tool Calling.
 * - Dùng đúng 1 lớp thẩm định trung gian duy nhất ({@code contract.evaluatePrerequisites})
 *   cho cả bước tư vấn PLAN và bước chốt EXECUTE.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GenericActionOrchestrator {

    private final ActionRegistry actionRegistry;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    private record StructuredOutcome(ChatResponse response, ActionStateEnvelope envelope) {}

    public Optional<ChatResponse> orchestrateStructured(
            String actionCode,
            String intentStr,
            Map<String, Object> preExtractedSlots,
            String userUtterance,
            User currentUser,
            String contactAdvice) {
        return orchestrateStructuredInternal(actionCode, intentStr, null, preExtractedSlots, userUtterance, currentUser, contactAdvice)
                .map(StructuredOutcome::response);
    }

    public Optional<ActionStateEnvelope> orchestrateStructuredEnvelope(
            String actionCode,
            String intentStr,
            Map<String, Object> preExtractedSlots,
            String userUtterance,
            User currentUser,
            String contactAdvice) {
        return orchestrateStructuredInternal(actionCode, intentStr, null, preExtractedSlots, userUtterance, currentUser, contactAdvice)
                .map(StructuredOutcome::envelope);
    }

    public Optional<ActionStateEnvelope> orchestrateStructuredEnvelope(
            String actionCode,
            String intentStr,
            String executionMode,
            Map<String, Object> preExtractedSlots,
            String userUtterance,
            User currentUser,
            String contactAdvice) {
        return orchestrateStructuredInternal(actionCode, intentStr, executionMode, preExtractedSlots, userUtterance, currentUser, contactAdvice)
                .map(StructuredOutcome::envelope);
    }

    private Optional<StructuredOutcome> orchestrateStructuredInternal(
            String actionCode,
            String intentStr,
            String executionMode,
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
                ChatResponse res = handleConfirm(session, currentUser, contactAdvice);
                return Optional.of(new StructuredOutcome(res, buildEnvelopeForSession(actionCode, contract, res, session)));
            }
        }

        Map<String, Object> finalSlots = preExtractedSlots != null && !preExtractedSlots.isEmpty()
                ? SlotNormalizer.normalize(contract, new LinkedHashMap<>(preExtractedSlots))
                : Collections.emptyMap();

        Optional<ChatResponse> resOpt = handleActionTurn(
                actionCode,
                userUtterance != null ? userUtterance : "",
                finalSlots,
                session,
                currentUser,
                contactAdvice,
                executionMode);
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

    private ChatResponse handleUnsupported(DialogueSession session, String contactAdvice) {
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

    private ChatResponse handleConfirm(DialogueSession session, User currentUser, String contactAdvice) {
        Long userId = currentUser != null ? currentUser.getId() : null;
        if (session.getState() == DialogueState.DRAFT_PROPOSED && session.getActiveDraft() != null) {
            ChatResponse.ActionDraft draft = session.getActiveDraft();
            if (session.getActiveActionType() != null && actionRegistry != null) {
                Optional<ActionContract> contractOpt = actionRegistry.getContract(session.getActiveActionType());
                if (contractOpt.isPresent()) {
                    ActionContract contract = contractOpt.get();
                    ActionEvaluationResult freshEval = contract.evaluatePrerequisites(currentUser, session.getCollectedSlots());
                    if (freshEval.noActionNeeded() || !freshEval.valid()) {
                        session.reset(Instant.now());
                        return ChatResponse.builder()
                                .reply(freshEval.advisoryFactText())
                                .fallback(false)
                                .sources(Collections.emptyList())
                                .contactAdvice(contactAdvice)
                                .build();
                    }
                    draft = buildDraft(contract, freshEval);
                }
            }
            if (!"AWAITING_PEER_CONFIRMATION".equals(draft.getStatus())) {
                draft.setStatus("READY_TO_SUBMIT");
            }
            if (conversationEntityMemory != null && userId != null) {
                conversationEntityMemory.clearPendingDraft(userId);
                conversationEntityMemory.setActiveDraft(userId, draft);
            }
            String reply = "Mình đã chuẩn bị sẵn " + draft.getTitle() + " theo xác nhận của bạn. "
                    + (draft.getNote() != null ? draft.getNote() : "")
                    + "\n\nVui lòng kiểm tra kỹ thông tin trên thẻ bên dưới và bấm nút xác nhận để gửi duyệt.";
            return ChatResponse.builder()
                    .reply(reply)
                    .fallback(false)
                    .actionDraft(draft)
                    .sources(Collections.emptyList())
                    .contactAdvice(contactAdvice)
                    .build();
        }
        if (session.getActiveActionType() != null) {
            Optional<ActionContract> contractOpt = actionRegistry.getContract(session.getActiveActionType());
            if (contractOpt.isPresent()) {
                List<SlotDefinition> missing = contractOpt.get().getMissingRequiredSlots(session.getCollectedSlots());
                if (!missing.isEmpty()) {
                    return buildSlotCollectionResponse(contractOpt.get(), missing, null, contactAdvice);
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
            String actionCode,
            String userMessage,
            Map<String, Object> extractedSlots,
            DialogueSession session,
            User currentUser,
            String contactAdvice,
            String executionMode) {

        Optional<ActionContract> contractOpt = actionRegistry.getContractByName(actionCode);
        if (contractOpt.isEmpty() && session.getActiveActionType() != null) {
            contractOpt = actionRegistry.getContract(session.getActiveActionType());
        }
        if (contractOpt.isEmpty()) {
            return Optional.of(handleUnsupported(session, contactAdvice));
        }

        ActionContract contract = contractOpt.get();
        Instant now = Instant.now();
        session.startAction(contract.getActionType(), now);
        session.mergeSlots(extractedSlots, now);

        // Kiểm tra các Slot bắt buộc theo Schema
        List<SlotDefinition> missing = contract.getMissingRequiredSlots(session.getCollectedSlots());
        if (!missing.isEmpty()) {
            session.setState(DialogueState.COLLECTING_SLOTS);
            String advisoryPreview = null;
            if (missing.size() == 1 && "reason".equals(missing.get(0).key())) {
                ActionEvaluationResult previewEval = contract.evaluatePrerequisites(currentUser, session.getCollectedSlots());
                if (previewEval.noActionNeeded() || !previewEval.valid()) {
                    session.reset(now);
                    return Optional.of(ChatResponse.builder()
                            .reply(previewEval.advisoryFactText())
                            .fallback(false)
                            .sources(Collections.emptyList())
                            .contactAdvice(contactAdvice)
                            .build());
                }
                advisoryPreview = previewEval.summaryNote();
            }
            return Optional.of(buildSlotCollectionResponse(contract, missing, advisoryPreview, contactAdvice));
        }

        // Đủ Slot -> Thẩm định điều kiện tiên quyết trên CSDL (1 nguồn sự thật duy nhất)
        ActionEvaluationResult eval = contract.evaluatePrerequisites(currentUser, session.getCollectedSlots());
        if (eval.noActionNeeded() || !eval.valid()) {
            session.reset(now);
            return Optional.of(ChatResponse.builder()
                    .reply(eval.advisoryFactText())
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .contactAdvice(contactAdvice)
                    .build());
        }

        ChatResponse.ActionDraft draft = buildDraft(contract, eval);
        session.proposeDraft(draft, now);
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            conversationEntityMemory.setActiveDraft(currentUser.getId(), draft);
            conversationEntityMemory.clearPendingDraft(currentUser.getId());
        }

        boolean forcePlan = "PLAN".equalsIgnoreCase(executionMode);
        boolean forceExecute = "EXECUTE".equalsIgnoreCase(executionMode);
        if (forcePlan || (!forceExecute && contract.requiresPlanApproval(eval))) {
            return Optional.of(ChatResponse.builder()
                    .reply(composePlanAdvisoryReply(draft, eval))
                    .fallback(false)
                    .actionDraft(null)
                    .sources(Collections.emptyList())
                    .contactAdvice(contactAdvice)
                    .build());
        }

        return Optional.of(ChatResponse.builder()
                .reply(composeDraftProposalReply(draft, eval))
                .fallback(false)
                .actionDraft(draft)
                .sources(Collections.emptyList())
                .contactAdvice(contactAdvice)
                .build());
    }

    private ChatResponse.ActionDraft buildDraft(ActionContract contract, ActionEvaluationResult eval) {
        String title = eval.titleOverride() != null ? eval.titleOverride() : contract.getTitle();
        return ChatResponse.ActionDraft.builder()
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
    }

    private ChatResponse buildSlotCollectionResponse(
            ActionContract contract,
            List<SlotDefinition> missing,
            String advisoryPreview,
            String contactAdvice) {

        String missingLabels = missing.stream()
                .map(SlotDefinition::label)
                .collect(Collectors.joining(", "));

        String reply;
        if (advisoryPreview != null && !advisoryPreview.isBlank()) {
            reply = String.format(
                    "Mình đã kiểm tra điều kiện cho **%s** của bạn:\n%s\n\nVới các thông tin và điều kiện trên, bạn có đồng ý tạo đơn không? Nếu đồng ý, vui lòng cho mình biết thêm **%s** nhé!",
                    contract.getTitle().toLowerCase(), advisoryPreview, missingLabels
            );
        } else {
            reply = String.format(
                    "Để mình hỗ trợ kiểm tra và chuẩn bị **%s** giúp bạn, bạn vui lòng cho mình biết thêm thông tin về **%s** nhé!",
                    contract.getTitle().toLowerCase(), missingLabels
            );
        }

        return ChatResponse.builder()
                .reply(reply)
                .fallback(false)
                .sources(Collections.emptyList())
                .contactAdvice(contactAdvice)
                .build();
    }

    private String composePlanAdvisoryReply(ChatResponse.ActionDraft draft, ActionEvaluationResult eval) {
        StringBuilder sb = new StringBuilder();
        sb.append("Mình đã kiểm tra đầy đủ thông tin và điều kiện cho **").append(draft.getTitle()).append("**:\n");
        if (eval.summaryNote() != null && !eval.summaryNote().isBlank()) {
            sb.append(eval.summaryNote()).append("\n");
        }
        sb.append("\nVới các thông tin và điều kiện như trên, bạn có đồng ý để mình lập thẻ đơn gửi duyệt không?");
        return sb.toString();
    }

    private String composeDraftProposalReply(ChatResponse.ActionDraft draft, ActionEvaluationResult eval) {
        StringBuilder sb = new StringBuilder();
        sb.append("Mình đã kiểm tra thông tin và chuẩn bị sẵn ").append(draft.getTitle()).append(" cho bạn.");
        if (eval.summaryNote() != null && !eval.summaryNote().isBlank()) {
            sb.append(" ").append(eval.summaryNote());
        }
        sb.append("\n\nVui lòng kiểm tra lại các thông tin trên thẻ bên dưới và bấm nút xác nhận.");
        return sb.toString();
    }
}
