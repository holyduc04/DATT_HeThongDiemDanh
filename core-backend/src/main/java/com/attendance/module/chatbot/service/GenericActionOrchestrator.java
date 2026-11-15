package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueSession;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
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
public class GenericActionOrchestrator {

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
        String reply = (reason != null && !reason.isBlank() ? reason + " " : "")
                + "Hiện tại trợ lý hỗ trợ tạo các loại yêu cầu: **" + supportedList + "**. "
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
        session.mergeSlots(nlu.extractedSlots(), now);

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

        String reply = null;
        ChatModelClient client = resolveChatClient();
        if (client != null && client.isAvailable()) {
            try {
                String sys = """
                        Bạn là Trợ lý AI Nhân sự lịch sự, thấu cảm.
                        Người dùng đang muốn thực hiện một tác vụ nhưng chưa cung cấp đủ thông tin bắt buộc.
                        Nhiệm vụ của bạn là hỏi lại người dùng một cách tự nhiên, ngắn gọn để thu thập ĐÚNG các thông tin còn thiếu.
                        NGUYÊN TẮC CẤM:
                        - TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai.
                        - TUYỆT ĐỐI KHÔNG tự kết luận là nhân viên có ca hay không có ca làm việc.
                        - TUYỆT ĐỐI KHÔNG bảo người dùng trả lời 'Có' để tạo đơn khi chưa có đủ thông tin.
                        """;
                String usr = String.format(
                        "Tác vụ đang chuẩn bị: %s\nThông tin đã có: %s\nThông tin bắt buộc còn thiếu cần hỏi thêm: %s",
                        contract.getTitle(), session.getCollectedSlots(), missingLabels
                );
                reply = client.generateResponse(sys, usr);
            } catch (Exception e) {
                log.warn("Lỗi gọi LLM sinh câu hỏi Slot-Filling: {}", e.getMessage());
            }
        }

        if (reply == null || reply.isBlank()) {
            reply = String.format(
                    "Để mình hỗ trợ chuẩn bị **%s** giúp bạn, bạn vui lòng cho mình biết thêm thông tin về **%s** nhé!",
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

    private String composeNaturalFactReply(String userMessage, ActionContract contract, String factText) {
        ChatModelClient client = resolveChatClient();
        if (client != null && client.isAvailable()) {
            try {
                String sys = "Bạn là Trợ lý AI Nhân sự chu đáo. Hãy diễn đạt lại kết quả thẩm định sự thật từ CSDL sau đây cho nhân viên một cách tự nhiên, lịch sự và chính xác tuyệt đối số liệu.";
                String usr = "Tác vụ: " + contract.getTitle() + "\nCâu hỏi nhân viên: " + userMessage + "\nSự thật từ hệ thống CSDL:\n" + factText;
                String res = client.generateResponse(sys, usr);
                if (res != null && !res.isBlank()) return res;
            } catch (Exception ignored) { }
        }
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
