package com.attendance.module.chatbot.service.contract;

import com.attendance.module.chatbot.dto.ChatResponse;

import java.util.Collections;
import java.util.List;

/**
 * Bản đóng gói nội dung chuẩn duy nhất (Single Canonical Content Fill) cho 1 lượt hội thoại.
 * Mọi luồng (Online Tool Calling hay Offline In-System) đều fill dữ kiện CSDL, trạng thái tác vụ
 * và trích đoạn quy chế vào đúng cấu trúc này, đảm bảo 100% không sai lệch nội dung.
 */
public record CanonicalTurnBundle(
        List<String> databaseFactBlocks,
        ActionStateEnvelope actionEnvelope,
        List<String> policyChunkBlocks,
        List<ChatResponse.SourceItem> sources,
        ChatResponse.ActionDraft actionDraft,
        String contactAdvice,
        String canonicalReply,
        boolean hasDataOrPolicyOrAction
) {
    public CanonicalTurnBundle {
        databaseFactBlocks = databaseFactBlocks != null ? List.copyOf(databaseFactBlocks) : Collections.emptyList();
        policyChunkBlocks = policyChunkBlocks != null ? List.copyOf(policyChunkBlocks) : Collections.emptyList();
        sources = sources != null ? List.copyOf(sources) : Collections.emptyList();
    }

    public static CanonicalTurnBundle empty(String contactAdvice) {
        return new CanonicalTurnBundle(
                Collections.emptyList(),
                null,
                Collections.emptyList(),
                Collections.emptyList(),
                null,
                contactAdvice,
                null,
                false
        );
    }

    public ChatResponse toChatResponse(boolean fallback) {
        return ChatResponse.builder()
                .reply(canonicalReply)
                .fallback(fallback)
                .actionDraft(actionDraft)
                .sources(sources)
                .contactAdvice(contactAdvice)
                .build();
    }

    /**
     * Chữ ký tình huống tất định (không chứa PII) dùng để gắn kết với kho ResponsePattern tự học.
     */
    public String situationSignature() {
        if (!hasDataOrPolicyOrAction) {
            return "EMPTY";
        }
        StringBuilder sig = new StringBuilder();
        if (actionEnvelope != null) {
            String code = actionEnvelope.actionType() != null ? actionEnvelope.actionType() : "ACTION";
            String state = actionEnvelope.lifecycleState() != null ? actionEnvelope.lifecycleState() : "EVALUATED";
            sig.append("ACTION[").append(code).append(":").append(state).append("]");
        }
        if (!databaseFactBlocks.isEmpty()) {
            if (!sig.isEmpty()) sig.append("+");
            sig.append("DB[").append(databaseFactBlocks.size()).append("]");
        }
        if (!policyChunkBlocks.isEmpty()) {
            if (!sig.isEmpty()) sig.append("+");
            sig.append("POLICY[").append(policyChunkBlocks.size()).append("]");
        }
        return sig.isEmpty() ? "EMPTY" : sig.toString();
    }
}
