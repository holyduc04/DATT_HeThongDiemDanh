package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.learning.ResponseTemplateSpec;
import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
import com.attendance.module.chatbot.service.ConversationReplyComposer;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.Getter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Ngữ cảnh thực thi Tool an toàn tại Core (không bao giờ lấy userId từ tham số của Model).
 * Gom toàn bộ dữ kiện từ các Tool theo đúng cấu trúc {@link CanonicalTurnBundle} để đồng nhất 100% với luồng Offline.
 */
@Getter
public class ToolExecutionContext {
    private final User currentUser;
    private final LocalDate today;
    private final Set<Long> authorizedPolicyIds;
    private final String contactAdvice;
    private final List<String> databaseFactBlocks = Collections.synchronizedList(new ArrayList<>());
    private final List<String> policyChunkBlocks = Collections.synchronizedList(new ArrayList<>());
    private final List<ChatResponse.SourceItem> collectedSources = Collections.synchronizedList(new ArrayList<>());
    private final AtomicReference<ActionStateEnvelope> collectedActionEnvelope = new AtomicReference<>();
    private final AtomicReference<ChatResponse.ActionDraft> collectedDraft = new AtomicReference<>();
    private final AtomicReference<String> singlePassReply = new AtomicReference<>();
    private final AtomicReference<ResponseTemplateSpec> capturedTemplateSpec = new AtomicReference<>();
    private final AtomicReference<String> capturedTemplateEntity = new AtomicReference<>();
    private final AtomicReference<StructuredTemplateRenderer.RenderOutcome> capturedTemplateOutcome = new AtomicReference<>();
    private volatile java.util.concurrent.CompletableFuture<List<com.attendance.module.chatbot.service.PolicyEmbeddingService.ScoredChunk>> prefetchedPolicyFuture;
    private volatile String prefetchedPolicyQuery;

    public ToolExecutionContext(User currentUser, LocalDate today, Set<Long> authorizedPolicyIds, String contactAdvice) {
        this.currentUser = currentUser;
        this.today = today != null ? today : LocalDate.now();
        this.authorizedPolicyIds = authorizedPolicyIds != null ? authorizedPolicyIds : Collections.emptySet();
        this.contactAdvice = contactAdvice;
    }

    public void attachSpeculativePolicyPrefetch(
            String query,
            java.util.concurrent.CompletableFuture<List<com.attendance.module.chatbot.service.PolicyEmbeddingService.ScoredChunk>> future) {
        this.prefetchedPolicyQuery = query;
        this.prefetchedPolicyFuture = future;
    }

    public List<com.attendance.module.chatbot.service.PolicyEmbeddingService.ScoredChunk> tryConsumePrefetchedPolicy(String query) {
        var future = this.prefetchedPolicyFuture;
        if (future == null || query == null || prefetchedPolicyQuery == null) {
            return null;
        }
        if (!prefetchedPolicyQuery.equalsIgnoreCase(query.trim())) {
            return null;
        }
        try {
            return future.getNow(null);
        } catch (Exception e) {
            return null;
        }
    }

    public void addDatabaseFact(String factBlock) {
        if (factBlock != null && !factBlock.isBlank()) {
            databaseFactBlocks.add(factBlock.trim());
        }
    }

    public void addPolicyChunks(List<String> chunkBlocks) {
        if (chunkBlocks != null) {
            for (String block : chunkBlocks) {
                if (block != null && !block.isBlank()) {
                    policyChunkBlocks.add(block.trim());
                }
            }
        }
    }

    public synchronized void addSources(List<ChatResponse.SourceItem> sources) {
        if (sources == null) return;
        for (ChatResponse.SourceItem item : sources) {
            if (item == null) continue;
            boolean exists = collectedSources.stream().anyMatch(existing ->
                    java.util.Objects.equals(existing.getPolicyId(), item.getPolicyId())
                            && java.util.Objects.equals(existing.getSectionCode(), item.getSectionCode())
                            && java.util.Objects.equals(existing.getSectionTitle(), item.getSectionTitle()));
            if (!exists) {
                collectedSources.add(item);
            }
        }
    }

    public void setActionEnvelope(ActionStateEnvelope envelope) {
        if (envelope != null) {
            collectedActionEnvelope.set(envelope);
            if (envelope.draft() != null) {
                collectedDraft.set(envelope.draft());
            }
        }
    }

    public ActionStateEnvelope getActionEnvelope() {
        return collectedActionEnvelope.get();
    }

    public void setDraft(ChatResponse.ActionDraft draft) {
        if (draft != null) {
            collectedDraft.set(draft);
        }
    }

    public ChatResponse.ActionDraft getDraft() {
        return collectedDraft.get();
    }

    public void recordSinglePassTemplateRender(
            String renderedReply,
            ResponseTemplateSpec spec,
            String entityType,
            StructuredTemplateRenderer.RenderOutcome outcome) {
        if (renderedReply != null && !renderedReply.isBlank()) {
            singlePassReply.set(renderedReply.trim());
        }
        if (spec != null) {
            capturedTemplateSpec.set(spec);
        }
        if (entityType != null && !entityType.isBlank()) {
            capturedTemplateEntity.set(entityType.trim());
        }
        if (outcome != null) {
            capturedTemplateOutcome.set(outcome);
        }
    }

    public void recordSinglePassDirectSafetyReply(String canonicalSafetyReply) {
        if (canonicalSafetyReply != null && !canonicalSafetyReply.isBlank()) {
            singlePassReply.set(canonicalSafetyReply.trim());
            capturedTemplateOutcome.set(StructuredTemplateRenderer.RenderOutcome.BYPASSED_SAFETY);
        }
    }

    public String getSinglePassReply() {
        return singlePassReply.get();
    }

    public ResponseTemplateSpec getCapturedTemplateSpec() {
        return capturedTemplateSpec.get();
    }

    public String getCapturedTemplateEntity() {
        return capturedTemplateEntity.get();
    }

    public StructuredTemplateRenderer.RenderOutcome getCapturedTemplateOutcome() {
        return capturedTemplateOutcome.get();
    }

    public CanonicalTurnBundle toCanonicalTurnBundle() {
        return ConversationReplyComposer.buildCanonicalBundle(
                databaseFactBlocks,
                collectedActionEnvelope.get(),
                policyChunkBlocks,
                collectedSources,
                collectedDraft.get(),
                contactAdvice
        );
    }
}
