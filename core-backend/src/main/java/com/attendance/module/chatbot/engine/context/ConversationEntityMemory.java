package com.attendance.module.chatbot.engine.context;

import com.attendance.module.chatbot.engine.model.EntityRef;
import com.attendance.module.chatbot.engine.model.ProjectionClause;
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

    private final ConcurrentHashMap<Long, TurnSnapshot> memoryStore = new ConcurrentHashMap<>();
    private volatile Clock clock;

    public record TurnSnapshot(
            List<EntityRef> resolvedUsers,
            EntityRef resolvedDepartment,
            EntityRef resolvedBranch,
            List<ProjectionClause> projections,
            Instant updatedAt
    ) {
        public TurnSnapshot {
            resolvedUsers = (resolvedUsers != null) ? List.copyOf(resolvedUsers) : Collections.emptyList();
            projections = (projections != null) ? List.copyOf(projections) : Collections.emptyList();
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

        memoryStore.put(requesterUserId, new TurnSnapshot(nextUsers, nextDept, nextBranch, nextProjections, now));
    }

    public Optional<TurnSnapshot> getSnapshot(Long requesterUserId) {
        if (requesterUserId == null) {
            return Optional.empty();
        }
        TurnSnapshot snapshot = memoryStore.get(requesterUserId);
        if (snapshot == null) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        if (Duration.between(snapshot.updatedAt(), now).compareTo(TTL) > 0) {
            memoryStore.remove(requesterUserId, snapshot);
            return Optional.empty();
        }
        return Optional.of(snapshot);
    }

    public void clear(Long requesterUserId) {
        if (requesterUserId != null) {
            memoryStore.remove(requesterUserId);
        }
    }

    public void clearAll() {
        memoryStore.clear();
    }
}
