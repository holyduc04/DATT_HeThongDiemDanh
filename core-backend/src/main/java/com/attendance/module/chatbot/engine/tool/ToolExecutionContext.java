package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.Getter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Ngữ cảnh thực thi Tool an toàn tại Core (không bao giờ lấy requester userId từ tham số của Model).
 */
@Getter
public class ToolExecutionContext {

    private final User currentUser;
    private final LocalDate today;
    private final Set<Long> authorizedPolicyIds;
    private final String contactAdvice;
    private final String userMessage;
    private final List<String> databaseFactBlocks = Collections.synchronizedList(new ArrayList<>());
    private final List<String> policyChunkBlocks = Collections.synchronizedList(new ArrayList<>());
    private final List<ChatResponse.SourceItem> collectedSources = Collections.synchronizedList(new ArrayList<>());
    private final AtomicReference<ActionStateEnvelope> collectedActionEnvelope = new AtomicReference<>();
    private final AtomicReference<ChatResponse.ActionDraft> collectedDraft = new AtomicReference<>();
    private final AtomicBoolean anyDataObserved = new AtomicBoolean(false);
    private final AtomicReference<String> permissionDeniedMessage = new AtomicReference<>();
    private final ConcurrentHashMap<String, Optional<Map<String, Object>>> turnBlackboard = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> permissionBlackboard = new ConcurrentHashMap<>();
    private volatile CompletableFuture<List<PolicyEmbeddingService.ScoredChunk>> prefetchedPolicyFuture;
    private volatile String prefetchedPolicyQuery;

    public ToolExecutionContext(User currentUser, LocalDate today, Set<Long> authorizedPolicyIds, String contactAdvice) {
        this(currentUser, today, authorizedPolicyIds, contactAdvice, "");
    }

    public ToolExecutionContext(
            User currentUser,
            LocalDate today,
            Set<Long> authorizedPolicyIds,
            String contactAdvice,
            String userMessage) {
        this.currentUser = currentUser;
        this.today = today != null ? today : LocalDate.now();
        this.authorizedPolicyIds = authorizedPolicyIds != null ? authorizedPolicyIds : Collections.emptySet();
        this.contactAdvice = contactAdvice;
        this.userMessage = userMessage != null ? userMessage.trim() : "";
    }

    public void attachSpeculativePolicyPrefetch(
            String query,
            CompletableFuture<List<PolicyEmbeddingService.ScoredChunk>> future) {
        this.prefetchedPolicyQuery = query;
        this.prefetchedPolicyFuture = future;
    }

    public Optional<Map<String, Object>> getBlackboardEntry(String key) {
        return key != null ? turnBlackboard.get(key) : null;
    }

    public void putBlackboardEntry(String key, Optional<Map<String, Object>> value) {
        if (key != null && value != null) {
            turnBlackboard.put(key, value);
        }
    }

    public Boolean getPermissionBlackboardEntry(String key) {
        return key != null ? permissionBlackboard.get(key) : null;
    }

    public void putPermissionBlackboardEntry(String key, boolean allowed) {
        if (key != null) {
            permissionBlackboard.put(key, allowed);
        }
    }

    public List<PolicyEmbeddingService.ScoredChunk> tryConsumePrefetchedPolicy(String query) {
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
            anyDataObserved.set(true);
        }
    }

    public void markPermissionDenied(String message) {
        if (message != null && !message.isBlank()) {
            permissionDeniedMessage.compareAndSet(null, message.trim());
        }
    }

    public boolean isHardPermissionDeniedOnly() {
        return permissionDeniedMessage.get() != null
                && !anyDataObserved.get()
                && policyChunkBlocks.isEmpty()
                && collectedActionEnvelope.get() == null;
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
                    Objects.equals(existing.getPolicyId(), item.getPolicyId())
                            && Objects.equals(existing.getSectionCode(), item.getSectionCode()));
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

    public CanonicalTurnBundle toCanonicalTurnBundle() {
        List<String> dbCopy = new ArrayList<>(databaseFactBlocks);
        List<String> policyCopy = new ArrayList<>(policyChunkBlocks);
        List<ChatResponse.SourceItem> srcCopy = new ArrayList<>(collectedSources);
        ActionStateEnvelope actionEnv = collectedActionEnvelope.get();
        ChatResponse.ActionDraft draft = collectedDraft.get();

        boolean hasAny = !dbCopy.isEmpty() || !policyCopy.isEmpty() || actionEnv != null;
        String canonical = null;
        if (hasAny) {
            List<String> parts = new ArrayList<>();
            if (actionEnv != null && actionEnv.offlineFallbackText() != null && !actionEnv.offlineFallbackText().isBlank()) {
                parts.add(actionEnv.offlineFallbackText());
            }
            if (!dbCopy.isEmpty()) {
                parts.add(String.join("\n\n", dbCopy));
            }
            if (!policyCopy.isEmpty()) {
                parts.add(String.join("\n\n", policyCopy));
            }
            canonical = String.join("\n\n", parts);
        }
        return new CanonicalTurnBundle(dbCopy, actionEnv, policyCopy, srcCopy, draft, contactAdvice, canonical, hasAny);
    }
}
