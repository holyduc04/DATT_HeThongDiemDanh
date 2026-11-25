package com.attendance.module.chatbot.engine.context;

import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bộ nhớ ngữ cảnh thực thể đa lượt (Multi-turn Entity Context Memory) cô lập theo từng requesterUserId.
 * Tự động hết hạn sau TTL = 15 phút không tương tác.
 */
@Component
public class ConversationEntityMemory {

    public static final Duration TTL = Duration.ofMinutes(15);
    public static final Duration TURNS_CACHE_TTL = Duration.ofMinutes(30);
    private static final int MAX_CACHED_TURNS = 10;

    private final ConcurrentHashMap<String, TurnSnapshot> memoryStore = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<com.attendance.module.chatbot.dto.ChatTurnItem>> turnsStore = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> turnsUpdatedAtStore = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, com.attendance.module.chatbot.dto.ChatResponse.ActionDraft> pendingDraftStore = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, com.attendance.module.chatbot.dto.ChatResponse.ActionDraft> activeDraftStore = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, DialogueSession> dialogueSessionStore = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PendingDisambiguation> pendingDisambiguationStore = new ConcurrentHashMap<>();
    private final ThreadLocal<String> conversationScope = new ThreadLocal<>();
    private volatile Clock clock;

    public record PendingDisambiguation(
            SeedType seedType,
            List<EntityRef> allCandidates,
            int nextOffset,
            Instant updatedAt
    ) {
        public PendingDisambiguation {
            allCandidates = (allCandidates != null) ? List.copyOf(allCandidates) : Collections.emptyList();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TurnSnapshot(
            @JsonProperty("resolvedUsers") List<EntityRef> resolvedUsers,
            @JsonProperty("resolvedDepartment") EntityRef resolvedDepartment,
            @JsonProperty("resolvedBranch") EntityRef resolvedBranch,
            @JsonProperty("projections") List<ProjectionClause> projections,
            @JsonProperty("updatedAt") Instant updatedAt,
            @JsonProperty("resolvedEntities") java.util.Map<com.attendance.module.chatbot.engine.subject.EntityType, List<EntityRef>> resolvedEntities
    ) {
        public TurnSnapshot(
                List<EntityRef> resolvedUsers,
                EntityRef resolvedDepartment,
                EntityRef resolvedBranch,
                List<ProjectionClause> projections,
                Instant updatedAt) {
            this(resolvedUsers, resolvedDepartment, resolvedBranch, projections, updatedAt, Collections.emptyMap());
        }

        @JsonCreator
        public TurnSnapshot {
            resolvedUsers = (resolvedUsers != null) ? List.copyOf(resolvedUsers) : Collections.emptyList();
            projections = (projections != null) ? List.copyOf(projections) : Collections.emptyList();
            resolvedEntities = (resolvedEntities != null) ? java.util.Map.copyOf(resolvedEntities) : Collections.emptyMap();
        }
    }

    @Autowired
    public ConversationEntityMemory() {
        this(Clock.systemDefaultZone());
    }

    public ConversationEntityMemory(Clock clock) {
        this.clock = (clock != null) ? clock : Clock.systemDefaultZone();
    }

    public void setClock(Clock clock) {
        if (clock != null) {
            this.clock = clock;
        }
    }

    public void recordTurn(
            Long requesterUserId,
            List<EntityRef> users,
            EntityRef department,
            EntityRef branch,
            List<ProjectionClause> projections) {
        if (requesterUserId == null) {
            return;
        }
        Instant now = clock.instant();
        TurnSnapshot existing = getSnapshot(requesterUserId).orElse(null);

        List<EntityRef> nextUsers = (users != null && !users.isEmpty())
                ? users
                : (existing != null ? existing.resolvedUsers() : Collections.emptyList());

        EntityRef nextDept = (department != null)
                ? department
                : (existing != null ? existing.resolvedDepartment() : null);

        EntityRef nextBranch = (branch != null)
                ? branch
                : (existing != null ? existing.resolvedBranch() : null);

        List<ProjectionClause> nextProjections = (projections != null && !projections.isEmpty())
                ? projections
                : (existing != null ? existing.projections() : Collections.emptyList());

        java.util.Map<com.attendance.module.chatbot.engine.subject.EntityType, List<EntityRef>> nextEntities =
                new java.util.EnumMap<>(com.attendance.module.chatbot.engine.subject.EntityType.class);
        if (existing != null && existing.resolvedEntities() != null) {
            nextEntities.putAll(existing.resolvedEntities());
        }
        if (!nextUsers.isEmpty()) nextEntities.put(com.attendance.module.chatbot.engine.subject.EntityType.USER, nextUsers);
        if (nextDept != null) nextEntities.put(com.attendance.module.chatbot.engine.subject.EntityType.DEPARTMENT, List.of(nextDept));
        if (nextBranch != null) nextEntities.put(com.attendance.module.chatbot.engine.subject.EntityType.BRANCH, List.of(nextBranch));

        memoryStore.put(key(requesterUserId), new TurnSnapshot(nextUsers, nextDept, nextBranch, nextProjections, now, nextEntities));
    }

    /**
     * [GENERIC_ENTITY_MEMORY] Ghi nhận TẤT CẢ các thực thể hệ thống (User, Department, Branch, Shift, Policy,
     * LeaveType, JobTitle...) vừa xuất hiện trong câu trả lời vào bộ nhớ hội thoại để giải tham chiếu ở lượt sau.
     */
    public void recordMentionedEntities(
            Long requesterUserId,
            java.util.Map<com.attendance.module.chatbot.engine.subject.EntityType, List<EntityRef>> mentioned) {
        if (requesterUserId == null || mentioned == null || mentioned.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        TurnSnapshot existing = getSnapshot(requesterUserId).orElse(null);

        List<EntityRef> nextUsers = mentioned.containsKey(com.attendance.module.chatbot.engine.subject.EntityType.USER)
                ? mentioned.get(com.attendance.module.chatbot.engine.subject.EntityType.USER)
                : (existing != null ? existing.resolvedUsers() : Collections.emptyList());

        EntityRef nextDept = mentioned.containsKey(com.attendance.module.chatbot.engine.subject.EntityType.DEPARTMENT)
                && !mentioned.get(com.attendance.module.chatbot.engine.subject.EntityType.DEPARTMENT).isEmpty()
                ? mentioned.get(com.attendance.module.chatbot.engine.subject.EntityType.DEPARTMENT).get(0)
                : (existing != null ? existing.resolvedDepartment() : null);

        EntityRef nextBranch = mentioned.containsKey(com.attendance.module.chatbot.engine.subject.EntityType.BRANCH)
                && !mentioned.get(com.attendance.module.chatbot.engine.subject.EntityType.BRANCH).isEmpty()
                ? mentioned.get(com.attendance.module.chatbot.engine.subject.EntityType.BRANCH).get(0)
                : (existing != null ? existing.resolvedBranch() : null);

        List<ProjectionClause> nextProjections = existing != null ? existing.projections() : Collections.emptyList();

        java.util.Map<com.attendance.module.chatbot.engine.subject.EntityType, List<EntityRef>> merged =
                new java.util.EnumMap<>(com.attendance.module.chatbot.engine.subject.EntityType.class);
        if (existing != null && existing.resolvedEntities() != null) {
            merged.putAll(existing.resolvedEntities());
        }
        mentioned.forEach((type, refs) -> {
            if (type != null && refs != null && !refs.isEmpty()) {
                merged.put(type, List.copyOf(refs));
            }
        });

        memoryStore.put(key(requesterUserId), new TurnSnapshot(nextUsers, nextDept, nextBranch, nextProjections, now, merged));
    }

    public enum MemoryStatus {
        COLD_START,
        ACTIVE,
        EXPIRED
    }

    public MemoryStatus getStatus(Long requesterUserId) {
        if (requesterUserId == null) {
            return MemoryStatus.COLD_START;
        }
        TurnSnapshot snapshot = memoryStore.get(key(requesterUserId));
        if (snapshot == null) {
            return MemoryStatus.COLD_START;
        }
        Instant now = clock.instant();
        if (Duration.between(snapshot.updatedAt(), now).compareTo(TTL) > 0) {
            return MemoryStatus.EXPIRED;
        }
        return MemoryStatus.ACTIVE;
    }

    public Optional<TurnSnapshot> getSnapshot(Long requesterUserId) {
        if (requesterUserId == null) {
            return Optional.empty();
        }
        TurnSnapshot snapshot = memoryStore.get(key(requesterUserId));
        if (snapshot == null) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        if (Duration.between(snapshot.updatedAt(), now).compareTo(TTL) > 0) {
            memoryStore.remove(key(requesterUserId), snapshot);
            return Optional.empty();
        }
        return Optional.of(snapshot);
    }

    public void setRecentTurns(Long requesterUserId, List<com.attendance.module.chatbot.dto.ChatTurnItem> turns) {
        if (requesterUserId != null && turns != null) {
            turnsStore.put(key(requesterUserId), List.copyOf(turns));
        }
    }

    public void setPendingDraft(Long requesterUserId, com.attendance.module.chatbot.dto.ChatResponse.ActionDraft draft) {
        if (requesterUserId != null && draft != null) {
            pendingDraftStore.put(key(requesterUserId), draft);
        }
    }

    public Optional<com.attendance.module.chatbot.dto.ChatResponse.ActionDraft> getPendingDraft(Long requesterUserId) {
        if (requesterUserId == null) return Optional.empty();
        return Optional.ofNullable(pendingDraftStore.get(key(requesterUserId)));
    }

    public void clearPendingDraft(Long requesterUserId) {
        if (requesterUserId != null) {
            pendingDraftStore.remove(key(requesterUserId));
        }
    }

    public void setActiveDraft(Long requesterUserId, com.attendance.module.chatbot.dto.ChatResponse.ActionDraft draft) {
        if (requesterUserId != null && draft != null) {
            activeDraftStore.put(key(requesterUserId), draft);
        }
    }

    public Optional<com.attendance.module.chatbot.dto.ChatResponse.ActionDraft> getActiveDraft(Long requesterUserId) {
        if (requesterUserId == null) return Optional.empty();
        return Optional.ofNullable(activeDraftStore.get(key(requesterUserId)));
    }

    public void clearActiveDraft(Long requesterUserId) {
        if (requesterUserId != null) {
            activeDraftStore.remove(key(requesterUserId));
        }
    }

    public DialogueSession getOrCreateDialogueSession(Long requesterUserId) {
        if (requesterUserId == null) {
            return new DialogueSession();
        }
        String k = key(requesterUserId);
        DialogueSession existing = dialogueSessionStore.get(k);
        Instant now = clock.instant();
        if (existing != null && existing.getUpdatedAt() != null
                && Duration.between(existing.getUpdatedAt(), now).compareTo(TTL) > 0) {
            dialogueSessionStore.remove(k, existing);
            existing = null;
        }
        if (existing == null) {
            existing = new DialogueSession();
            dialogueSessionStore.put(k, existing);
        }
        return existing;
    }

    public Optional<DialogueSession> getDialogueSession(Long requesterUserId) {
        if (requesterUserId == null) return Optional.empty();
        DialogueSession existing = dialogueSessionStore.get(key(requesterUserId));
        if (existing == null) return Optional.empty();
        if (existing.getUpdatedAt() != null
                && Duration.between(existing.getUpdatedAt(), clock.instant()).compareTo(TTL) > 0) {
            dialogueSessionStore.remove(key(requesterUserId), existing);
            return Optional.empty();
        }
        return Optional.of(existing);
    }

    public void clearDialogueSession(Long requesterUserId) {
        if (requesterUserId != null) {
            dialogueSessionStore.remove(key(requesterUserId));
        }
    }

    public List<com.attendance.module.chatbot.dto.ChatTurnItem> getRecentTurns(Long requesterUserId) {
        if (requesterUserId == null) return Collections.emptyList();
        return turnsStore.getOrDefault(key(requesterUserId), Collections.emptyList());
    }

    /**
     * [WRITE_BEHIND_CACHE] Kiểm tra cache lịch sử chuẩn hóa trong RAM còn hiệu lực TTL (30p) hay không.
     * Nếu còn hiệu lực -> lượt sau đọc thẳng từ RAM (< 0.1ms, 0 query MySQL chat_turns).
     */
    public boolean hasValidTurnsCache(Long requesterUserId) {
        if (requesterUserId == null) return false;
        String k = key(requesterUserId);
        Instant updated = turnsUpdatedAtStore.get(k);
        if (updated == null) return false;
        if (Duration.between(updated, clock.instant()).compareTo(TURNS_CACHE_TTL) > 0) {
            turnsUpdatedAtStore.remove(k);
            turnsStore.remove(k);
            return false;
        }
        return turnsStore.containsKey(k);
    }

    /**
     * [WRITE_BEHIND_CACHE] Cập nhật tức thì lượt hỏi/đáp vừa xong vào RAM cache chuẩn hóa (giữ tối đa 10 lượt gần nhất)
     * và gia hạn TTL trước khi trả response cho user, tránh race condition với tác vụ ghi MySQL @Async.
     */
    public void appendTurnToCache(Long requesterUserId, String userMessage, String botReply) {
        if (requesterUserId == null || userMessage == null || botReply == null) return;
        String k = key(requesterUserId);
        Instant now = clock.instant();
        turnsStore.compute(k, (keyStr, existing) -> {
            java.util.ArrayList<com.attendance.module.chatbot.dto.ChatTurnItem> next =
                    existing != null ? new java.util.ArrayList<>(existing) : new java.util.ArrayList<>();
            next.add(new com.attendance.module.chatbot.dto.ChatTurnItem(userMessage, botReply, now));
            if (next.size() > MAX_CACHED_TURNS) {
                return List.copyOf(next.subList(next.size() - MAX_CACHED_TURNS, next.size()));
            }
            return List.copyOf(next);
        });
        turnsUpdatedAtStore.put(k, now);
    }

    public void markTurnsCacheLoaded(Long requesterUserId) {
        if (requesterUserId != null) {
            turnsUpdatedAtStore.put(key(requesterUserId), clock.instant());
        }
    }

    public void recordPendingDisambiguation(
            Long requesterUserId,
            SeedType seedType,
            List<EntityRef> candidates,
            int nextOffset) {
        if (requesterUserId == null || seedType == null || candidates == null || candidates.isEmpty()) {
            return;
        }
        pendingDisambiguationStore.put(key(requesterUserId),
                new PendingDisambiguation(seedType, candidates, Math.max(0, nextOffset), clock.instant()));
    }

    public Optional<PendingDisambiguation> getPendingDisambiguation(Long requesterUserId) {
        if (requesterUserId == null) {
            return Optional.empty();
        }
        String k = key(requesterUserId);
        PendingDisambiguation pending = pendingDisambiguationStore.get(k);
        if (pending == null) {
            return Optional.empty();
        }
        if (Duration.between(pending.updatedAt(), clock.instant()).compareTo(TTL) > 0) {
            pendingDisambiguationStore.remove(k);
            return Optional.empty();
        }
        return Optional.of(pending);
    }

    public void clearPendingDisambiguation(Long requesterUserId) {
        if (requesterUserId != null) {
            pendingDisambiguationStore.remove(key(requesterUserId));
        }
    }

    /**
     * Chỉ xóa focus thực thể &amp; trạng thái phân giải nhập nhằng hiện tại,
     * giữ nguyên lịch sử hội thoại ({@code turnsStore}), bản nháp đơn và phiên đối thoại.
     */
    public void clearEntityFocus(Long requesterUserId) {
        if (requesterUserId != null) {
            String k = key(requesterUserId);
            memoryStore.remove(k);
            pendingDisambiguationStore.remove(k);
        }
    }

    public void clear(Long requesterUserId) {
        if (requesterUserId != null) {
            memoryStore.remove(key(requesterUserId));
            turnsStore.remove(key(requesterUserId));
            pendingDraftStore.remove(key(requesterUserId));
            activeDraftStore.remove(key(requesterUserId));
            dialogueSessionStore.remove(key(requesterUserId));
            pendingDisambiguationStore.remove(key(requesterUserId));
        }
    }

    public void clearAll() {
        memoryStore.clear();
        turnsStore.clear();
        pendingDraftStore.clear();
        activeDraftStore.clear();
        dialogueSessionStore.clear();
        pendingDisambiguationStore.clear();
    }

    public void useConversation(String conversationId) {
        if (conversationId == null) conversationScope.remove();
        else conversationScope.set(conversationId);
    }

    public String currentConversationId() {
        return conversationScope.get();
    }

    public void restore(Long requesterUserId, TurnSnapshot snapshot) {
        if (requesterUserId != null && snapshot != null && snapshot.updatedAt() != null
                && Duration.between(snapshot.updatedAt(), clock.instant()).compareTo(TTL) <= 0) {
            memoryStore.put(key(requesterUserId), snapshot);
        }
    }

    private String key(Long requesterUserId) {
        String conversationId = conversationScope.get();
        return requesterUserId + ":" + (conversationId == null ? "legacy" : conversationId);
    }
}
