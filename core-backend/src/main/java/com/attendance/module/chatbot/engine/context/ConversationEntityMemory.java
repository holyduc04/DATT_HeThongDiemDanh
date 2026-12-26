package com.attendance.module.chatbot.engine.context;

import com.attendance.module.chatbot.engine.kg.SubgraphAnchor;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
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
            EntityType entityType,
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
            @JsonProperty("projections") List<String> projections,
            @JsonProperty("updatedAt") Instant updatedAt,
            @JsonProperty("resolvedEntities") java.util.Map<EntityType, List<EntityRef>> resolvedEntities,
            @JsonProperty("contextGraph") ConversationContextGraph contextGraph,
            @JsonProperty("completedReadTools") java.util.Set<String> completedReadTools,
            @JsonProperty("precheckTargetDate") String precheckTargetDate,
            @JsonProperty("lastQueryAnchor") SubgraphAnchor lastQueryAnchor
    ) {
        public TurnSnapshot(
                List<EntityRef> resolvedUsers,
                EntityRef resolvedDepartment,
                EntityRef resolvedBranch,
                List<String> projections,
                Instant updatedAt) {
            this(resolvedUsers, resolvedDepartment, resolvedBranch, projections, updatedAt,
                    Collections.emptyMap(), null, Collections.emptySet(), null, null);
        }

        public TurnSnapshot(
                List<EntityRef> resolvedUsers,
                EntityRef resolvedDepartment,
                EntityRef resolvedBranch,
                List<String> projections,
                Instant updatedAt,
                java.util.Map<EntityType, List<EntityRef>> resolvedEntities) {
            this(resolvedUsers, resolvedDepartment, resolvedBranch, projections, updatedAt,
                    resolvedEntities, null, Collections.emptySet(), null, null);
        }

        public TurnSnapshot(
                List<EntityRef> resolvedUsers,
                EntityRef resolvedDepartment,
                EntityRef resolvedBranch,
                List<String> projections,
                Instant updatedAt,
                java.util.Map<EntityType, List<EntityRef>> resolvedEntities,
                ConversationContextGraph contextGraph) {
            this(resolvedUsers, resolvedDepartment, resolvedBranch, projections, updatedAt,
                    resolvedEntities, contextGraph, Collections.emptySet(), null, null);
        }

        public TurnSnapshot(
                List<EntityRef> resolvedUsers,
                EntityRef resolvedDepartment,
                EntityRef resolvedBranch,
                List<String> projections,
                Instant updatedAt,
                java.util.Map<EntityType, List<EntityRef>> resolvedEntities,
                ConversationContextGraph contextGraph,
                java.util.Set<String> completedReadTools,
                String precheckTargetDate) {
            this(resolvedUsers, resolvedDepartment, resolvedBranch, projections, updatedAt,
                    resolvedEntities, contextGraph, completedReadTools, precheckTargetDate, null);
        }

        @JsonCreator
        public TurnSnapshot {
            resolvedUsers = (resolvedUsers != null) ? List.copyOf(resolvedUsers) : Collections.emptyList();
            projections = (projections != null) ? List.copyOf(projections) : Collections.emptyList();
            resolvedEntities = (resolvedEntities != null) ? java.util.Map.copyOf(resolvedEntities) : Collections.emptyMap();
            contextGraph = (contextGraph != null) ? contextGraph : new ConversationContextGraph();
            completedReadTools = (completedReadTools != null) ? java.util.Set.copyOf(completedReadTools) : Collections.emptySet();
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
            List<String> projections) {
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

        List<String> nextProjections = (projections != null && !projections.isEmpty())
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

        ConversationContextGraph graph = (existing != null && existing.contextGraph() != null)
                ? existing.contextGraph()
                : new ConversationContextGraph();
        java.util.Set<String> prevTools = existing != null ? existing.completedReadTools() : Collections.emptySet();
        String prevDate = existing != null ? existing.precheckTargetDate() : null;
        memoryStore.put(key(requesterUserId), new TurnSnapshot(
                nextUsers, nextDept, nextBranch, nextProjections, now, nextEntities, graph, prevTools, prevDate));
    }

    /**
     * Lưu trạng thái các Read Tool đã hoàn tất trong phiên hội thoại (được persist vào {@code chat_conversations.focus_json})
     * để lượt xác nhận tiếp theo ("xác nhận", "đồng ý") không bị reset về 0 và lặp vô tận.
     */
    public void recordPrecheckState(Long requesterUserId, java.util.Set<String> completedReadTools, String targetDate) {
        if (requesterUserId == null) {
            return;
        }
        Instant now = clock.instant();
        TurnSnapshot existing = getSnapshot(requesterUserId).orElse(null);
        List<EntityRef> users = existing != null ? existing.resolvedUsers() : Collections.emptyList();
        EntityRef dept = existing != null ? existing.resolvedDepartment() : null;
        EntityRef branch = existing != null ? existing.resolvedBranch() : null;
        List<String> projections = existing != null ? existing.projections() : Collections.emptyList();
        java.util.Map<EntityType, List<EntityRef>> entities = existing != null ? existing.resolvedEntities() : Collections.emptyMap();
        ConversationContextGraph graph = (existing != null && existing.contextGraph() != null)
                ? existing.contextGraph()
                : new ConversationContextGraph();
        java.util.Set<String> tools = completedReadTools != null ? java.util.Set.copyOf(completedReadTools) : Collections.emptySet();
        SubgraphAnchor prevAnchor = existing != null ? existing.lastQueryAnchor() : null;
        memoryStore.put(key(requesterUserId), new TurnSnapshot(
                users, dept, branch, projections, now, entities, graph, tools, targetDate, prevAnchor));
    }

    /** Lưu mốc phạm vi & thời gian của truy vấn Knowledge Graph gần nhất trong phiên hội thoại. */
    public void recordQueryAnchor(Long requesterUserId, SubgraphAnchor anchor) {
        if (requesterUserId == null || anchor == null) {
            return;
        }
        Instant now = clock.instant();
        TurnSnapshot existing = getSnapshot(requesterUserId).orElse(null);
        List<EntityRef> users = existing != null ? existing.resolvedUsers() : Collections.emptyList();
        EntityRef dept = existing != null ? existing.resolvedDepartment() : null;
        EntityRef branch = existing != null ? existing.resolvedBranch() : null;
        List<String> projections = existing != null ? existing.projections() : Collections.emptyList();
        java.util.Map<EntityType, List<EntityRef>> entities = existing != null ? existing.resolvedEntities() : Collections.emptyMap();
        ConversationContextGraph graph = (existing != null && existing.contextGraph() != null)
                ? existing.contextGraph()
                : new ConversationContextGraph();
        java.util.Set<String> prevTools = existing != null ? existing.completedReadTools() : Collections.emptySet();
        String prevDate = existing != null ? existing.precheckTargetDate() : null;
        memoryStore.put(key(requesterUserId), new TurnSnapshot(
                users, dept, branch, projections, now, entities, graph, prevTools, prevDate, anchor));
    }

    public Optional<SubgraphAnchor> getLastQueryAnchor(Long requesterUserId) {
        return getSnapshot(requesterUserId).map(TurnSnapshot::lastQueryAnchor);
    }

    /**
     * Ghi nhận 1 thực thể tiêu điểm duy nhất ({@code cardinality == 1}) kèm mạng lưới con trỏ công khai
     * ({@code department, branch, lineManager, branchManager, manager}) vào {@link ConversationContextGraph}.
     * Đồ thị được bảo toàn trong {@code TurnSnapshot} và tự động lưu bền vững xuống {@code chat_conversations.focus_json}.
     */
    public void recordFocusAnchor(
            Long requesterUserId,
            EntityRef primary,
            java.util.Map<String, EntityRef> linkedByRole) {
        if (requesterUserId == null || primary == null) {
            return;
        }
        Instant now = clock.instant();
        TurnSnapshot existing = getSnapshot(requesterUserId).orElse(null);
        ConversationContextGraph graph = (existing != null && existing.contextGraph() != null)
                ? existing.contextGraph()
                : new ConversationContextGraph();
        graph.recordSingleFocus(primary, linkedByRole);
        memoryStore.put(key(requesterUserId), new TurnSnapshot(
                existing != null ? existing.resolvedUsers() : Collections.emptyList(),
                existing != null ? existing.resolvedDepartment() : null,
                existing != null ? existing.resolvedBranch() : null,
                existing != null ? existing.projections() : Collections.emptyList(),
                now,
                existing != null ? existing.resolvedEntities() : Collections.emptyMap(),
                graph
        ));
    }

    /**
     * Ghi nhận lượt trả lời dạng danh sách ({@code LIST > 1}): lưu toàn bộ tên công khai vào đồ thị
     * để phục vụ Grounding/Recall dài hạn, đồng thời xóa {@code currentFocus} đơn lẻ tránh đoán bừa 1 người.
     */
    public void recordListMentions(Long requesterUserId, java.util.Collection<EntityRef> refs) {
        if (requesterUserId == null || refs == null || refs.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        TurnSnapshot existing = getSnapshot(requesterUserId).orElse(null);
        ConversationContextGraph graph = (existing != null && existing.contextGraph() != null)
                ? existing.contextGraph()
                : new ConversationContextGraph();
        graph.recordListMentions(refs);
        memoryStore.put(key(requesterUserId), new TurnSnapshot(
                existing != null ? existing.resolvedUsers() : Collections.emptyList(),
                existing != null ? existing.resolvedDepartment() : null,
                existing != null ? existing.resolvedBranch() : null,
                existing != null ? existing.projections() : Collections.emptyList(),
                now,
                existing != null ? existing.resolvedEntities() : Collections.emptyMap(),
                graph
        ));
    }

    public Optional<ConversationContextGraph> getContextGraph(Long requesterUserId) {
        return getSnapshot(requesterUserId).map(TurnSnapshot::contextGraph);
    }

    /**
     * Kiểm tra một tên ứng viên có từng xuất hiện trong {@link ConversationContextGraph} hoặc lịch sử gần nhất
     * của phiên hội thoại hiện tại hay không (phục vụ Cross-Turn Grounding Gate).
     */
    public boolean isNameGroundedInMemory(Long requesterUserId, String candidateName) {
        if (requesterUserId == null || candidateName == null || candidateName.isBlank()) {
            return false;
        }
        Optional<TurnSnapshot> snapOpt = getSnapshot(requesterUserId);
        if (snapOpt.isPresent()) {
            TurnSnapshot snap = snapOpt.get();
            if (snap.contextGraph() != null && snap.contextGraph().containsMentionedName(candidateName)) {
                return true;
            }
            String folded = ConversationContextGraph.foldVietnamese(candidateName);
            for (EntityRef ref : snap.resolvedUsers()) {
                if (ref != null && ref.displayName() != null
                        && ConversationContextGraph.foldVietnamese(ref.displayName()).contains(folded)) {
                    return true;
                }
            }
        }
        List<com.attendance.module.chatbot.dto.ChatTurnItem> recent = getRecentTurns(requesterUserId);
        if (recent != null && !recent.isEmpty()) {
            String folded = ConversationContextGraph.foldVietnamese(candidateName);
            for (var item : recent) {
                if (item == null) continue;
                if (item.botReply() != null
                        && ConversationContextGraph.foldVietnamese(item.botReply()).contains(folded)) {
                    return true;
                }
                if (item.userMessage() != null
                        && ConversationContextGraph.foldVietnamese(item.userMessage()).contains(folded)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Tra cứu con trỏ liên kết theo vai trò trên {@link ConversationContextGraph} (ưu tiên tiêu điểm hiện tại,
     * hoặc đi cạnh từ một thực thể đã xuất hiện ở các lượt trước trong cuộc hội thoại).
     */
    public Optional<EntityRef> resolveLinkedRole(Long requesterUserId, String subjectName, String... roleCandidates) {
        Optional<ConversationContextGraph> graphOpt = getContextGraph(requesterUserId);
        if (graphOpt.isEmpty()) {
            return Optional.empty();
        }
        ConversationContextGraph graph = graphOpt.get();
        if (subjectName != null && !subjectName.isBlank()) {
            Optional<EntityRef> bySubject = graph.resolveLinkedRoleOf(subjectName, roleCandidates);
            if (bySubject.isPresent()) {
                return bySubject;
            }
        }
        return graph.resolveFocusLinkedRole(roleCandidates);
    }

    /**
     * [GENERIC_ENTITY_MEMORY] Ghi nhận TẤT CẢ các thực thể hệ thống (User, Department, Branch, Shift, Policy,
     * Shift, Policy, JobTitle...) vừa xuất hiện trong câu trả lời vào bộ nhớ hội thoại để giải tham chiếu ở lượt sau.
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

        List<String> nextProjections = existing != null ? existing.projections() : Collections.emptyList();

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

        ConversationContextGraph graph = (existing != null && existing.contextGraph() != null)
                ? existing.contextGraph()
                : new ConversationContextGraph();
        memoryStore.put(key(requesterUserId), new TurnSnapshot(nextUsers, nextDept, nextBranch, nextProjections, now, merged, graph));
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

    public void restoreSnapshot(Long requesterUserId, TurnSnapshot snapshot) {
        if (requesterUserId != null && snapshot != null) {
            memoryStore.put(key(requesterUserId), snapshot);
        }
    }

    public void restoreRecentTurns(Long requesterUserId, List<com.attendance.module.chatbot.dto.ChatTurnItem> history) {
        if (requesterUserId == null || history == null || history.isEmpty()) return;
        int start = Math.max(0, history.size() - MAX_CACHED_TURNS);
        turnsStore.put(key(requesterUserId), List.copyOf(history.subList(start, history.size())));
        turnsUpdatedAtStore.put(key(requesterUserId), clock.instant());
    }

    public void markTurnsCacheLoaded(Long requesterUserId) {
        if (requesterUserId != null) {
            turnsUpdatedAtStore.put(key(requesterUserId), clock.instant());
        }
    }

    public void recordPendingDisambiguation(
            Long requesterUserId,
            EntityType entityType,
            List<EntityRef> candidates,
            int nextOffset) {
        if (requesterUserId == null || entityType == null || candidates == null || candidates.isEmpty()) {
            return;
        }
        pendingDisambiguationStore.put(key(requesterUserId),
                new PendingDisambiguation(entityType, candidates, Math.max(0, nextOffset), clock.instant()));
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
