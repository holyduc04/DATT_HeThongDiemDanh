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
}
