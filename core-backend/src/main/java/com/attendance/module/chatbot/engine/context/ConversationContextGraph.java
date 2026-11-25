package com.attendance.module.chatbot.engine.context;

import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Đồ thị Ngữ cảnh Hội thoại Có Trọng số Thời gian ({@code ConversationContextGraph}):
 * <ul>
 *   <li>Tham khảo kiến trúc Temporal Knowledge Graph (Zep/Graphiti), Graph Memory Update-in-place (Mem0g)
 *       và Working/Recall Memory (MemGPT): lưu mạng lưới các {@link EntityNode} công khai và {@link ContextEdge}
 *       theo vai trò quan hệ xuyên suốt nhiều lượt chat (không bị lượt mới ghi đè mất lượt cũ).</li>
 *   <li>Chỉ lưu <b>con trỏ định danh công vụ công khai</b> ({@code EntityRef: type, id, name} + cạnh quan hệ),
 *       tuyệt đối không lưu dữ liệu nhạy cảm (lương/công/phép); mọi câu trả lời chi tiết vẫn đọc mới từ DB qua MDO-RBAC.</li>
 *   <li>Tách bạch {@code cardinality == 1} ({@link FocusAnchor}) và {@code LIST > 1} (chỉ nạp Node để Grounding,
 *       xóa {@code currentFocus} đơn lẻ tránh đoán bừa 1 người).</li>
 * </ul>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationContextGraph {

    public static final int MAX_NODES = 60;
    public static final int MAX_EDGES = 120;
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    public static String foldVietnamese(String input) {
        if (input == null || input.isBlank()) return "";
        String norm = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(norm).replaceAll("").replace('đ', 'd').replaceAll("\\s+", " ").trim();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EntityNode(
            EntityRef ref,
            int lastTurnIndex,
            int mentionCount
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ContextEdge(
            String fromKey,
            String role,
            String toKey,
            int lastTurnIndex
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FocusAnchor(
            EntityRef primaryEntity,
            Map<String, EntityRef> linkedByRole
    ) {
        public FocusAnchor {
            linkedByRole = linkedByRole != null
                    ? Collections.unmodifiableMap(new LinkedHashMap<>(linkedByRole))
                    : Collections.emptyMap();
        }
    }

    private int turnCounter = 0;
    private FocusAnchor currentFocus;
    private final LinkedHashMap<String, EntityNode> nodes = new LinkedHashMap<>();
    private final LinkedHashMap<String, ContextEdge> edges = new LinkedHashMap<>();

    public ConversationContextGraph() {
    }

    public synchronized int getTurnCounter() {
        return turnCounter;
    }

    public synchronized void setTurnCounter(int turnCounter) {
        this.turnCounter = turnCounter;
    }

    public synchronized FocusAnchor getCurrentFocus() {
        return currentFocus;
    }

    public synchronized void setCurrentFocus(FocusAnchor currentFocus) {
        this.currentFocus = currentFocus;
    }

    public synchronized Map<String, EntityNode> getNodes() {
        return new LinkedHashMap<>(nodes);
    }

    public synchronized void setNodes(Map<String, EntityNode> incoming) {
        nodes.clear();
        if (incoming != null) {
            nodes.putAll(incoming);
        }
    }

    public synchronized Map<String, ContextEdge> getEdges() {
        return new LinkedHashMap<>(edges);
    }

    public synchronized void setEdges(Map<String, ContextEdge> incoming) {
        edges.clear();
        if (incoming != null) {
            edges.putAll(incoming);
        }
    }

    public static String nodeKey(EntityRef ref) {
        if (ref == null || ref.type() == null) {
            return null;
        }
        String idPart = ref.id() != null
                ? String.valueOf(ref.id())
                : foldVietnamese(ref.displayName());
        if (idPart == null || idPart.isBlank()) {
            return null;
        }
        return ref.type().name() + ":" + idPart;
    }

    public static String edgeKey(String fromKey, String role) {
        return fromKey + "|" + (role != null ? role.trim() : "");
    }

    /**
     * Ghi nhận lượt trả lời có đúng 1 thực thể tiêu điểm ({@code cardinality == 1}) kèm các con trỏ liên kết công khai.
     */
    public synchronized void recordSingleFocus(EntityRef primary, Map<String, EntityRef> linkedByRole) {
        if (primary == null || primary.displayName() == null || primary.displayName().isBlank()) {
            return;
        }
        turnCounter++;
        String primaryKey = upsertNodeInternal(primary, turnCounter);
        Map<String, EntityRef> cleanLinks = new LinkedHashMap<>();
        if (linkedByRole != null) {
            for (Map.Entry<String, EntityRef> entry : linkedByRole.entrySet()) {
                String role = entry.getKey();
                EntityRef target = entry.getValue();
                if (role == null || role.isBlank() || target == null
                        || target.displayName() == null || target.displayName().isBlank()) {
                    continue;
                }
                String targetKey = upsertNodeInternal(target, turnCounter);
                if (primaryKey != null && targetKey != null) {
                    upsertEdgeInternal(primaryKey, role.trim(), targetKey, turnCounter);
                }
                cleanLinks.put(role.trim(), target);
            }
        }
        this.currentFocus = new FocusAnchor(primary, cleanLinks);
        evictIfNeeded();
    }

    /**
     * Ghi nhận lượt trả lời dạng danh sách ({@code LIST > 1}):
     * nạp toàn bộ tên công khai vào đồ thị để phục vụ Grounding/Recall các lượt sau,
     * đồng thời XÓA {@code currentFocus} đơn lẻ để tránh đoán bừa 1 người khi user dùng đại từ mơ hồ.
     */
    public synchronized void recordListMentions(Collection<EntityRef> refs) {
        if (refs == null || refs.isEmpty()) {
            return;
        }
        turnCounter++;
        this.currentFocus = null;
        for (EntityRef ref : refs) {
            if (ref != null && ref.displayName() != null && !ref.displayName().isBlank()) {
                upsertNodeInternal(ref, turnCounter);
            }
        }
        evictIfNeeded();
    }

    public synchronized void upsertNodeAndEdge(EntityRef from, String role, EntityRef to) {
        if (from == null || to == null || role == null || role.isBlank()) {
            return;
        }
        int turn = Math.max(1, turnCounter);
        String fk = upsertNodeInternal(from, turn);
        String tk = upsertNodeInternal(to, turn);
        if (fk != null && tk != null) {
            upsertEdgeInternal(fk, role.trim(), tk, turn);
        }
        evictIfNeeded();
    }

    /**
     * Kiểm tra một tên ứng viên có từng xuất hiện trong đồ thị hội thoại này hay không (so khớp không dấu).
     */
    public synchronized boolean containsMentionedName(String candidateName) {
        return findNodeByName(candidateName, null).isPresent();
    }

    /**
     * Tìm Node gần nhất trong toàn bộ lịch sử đồ thị khớp tên (kể cả cách đây 10–20 lượt).
     */
    public synchronized Optional<EntityRef> findNodeByName(String candidateName, EntityType preferredType) {
        if (candidateName == null || candidateName.isBlank() || nodes.isEmpty()) {
            return Optional.empty();
        }
        String foldedCandidate = foldVietnamese(candidateName);
        if (foldedCandidate.isEmpty()) {
            return Optional.empty();
        }

        EntityNode best = null;
        int bestScore = -1;
        for (EntityNode node : nodes.values()) {
            if (node == null || node.ref() == null || node.ref().displayName() == null) {
                continue;
            }
            if (preferredType != null && node.ref().type() != preferredType) {
                continue;
            }
            String foldedNode = foldVietnamese(node.ref().displayName());
            if (foldedNode.isEmpty()) {
                continue;
            }
            int matchScore = 0;
            if (foldedNode.equals(foldedCandidate)) {
                matchScore = 1000;
            } else if (foldedNode.endsWith(" " + foldedCandidate) || foldedCandidate.endsWith(" " + foldedNode)) {
                matchScore = 700;
            } else if (foldedNode.contains(foldedCandidate) || foldedCandidate.contains(foldedNode)) {
                matchScore = 400;
            }
            if (matchScore > 0) {
                int totalScore = matchScore + node.lastTurnIndex();
                if (totalScore > bestScore) {
                    bestScore = totalScore;
                    best = node;
                }
            }
        }
        return best != null ? Optional.of(best.ref()) : Optional.empty();
    }

    /**
     * Giải tham chiếu vai trò liên quan của tiêu điểm hiện tại (vd {@code "lineManager"}, {@code "branchManager"}, {@code "branch"}).
     */
    public synchronized Optional<EntityRef> resolveFocusLinkedRole(String... roleCandidates) {
        if (currentFocus == null || roleCandidates == null) {
            return Optional.empty();
        }
        for (String role : roleCandidates) {
            if (role == null) continue;
            EntityRef ref = currentFocus.linkedByRole().get(role);
            if (ref != null) {
                return Optional.of(ref);
            }
        }
        return Optional.empty();
    }

    /**
     * Đi cạnh quan hệ từ một thực thể đã xuất hiện ở bất kỳ lượt nào trước đó trong cuộc hội thoại
     * (vd: "người phụ trách của Minh Anh" dù Minh Anh đã được hỏi cách đây 10 lượt!).
     */
    public synchronized Optional<EntityRef> resolveLinkedRoleOf(String subjectName, String... roleCandidates) {
        if (subjectName == null || subjectName.isBlank() || roleCandidates == null) {
            return Optional.empty();
        }
        Optional<EntityRef> subjectOpt = findNodeByName(subjectName, null);
        if (subjectOpt.isEmpty()) {
            return Optional.empty();
        }
        String fromKey = nodeKey(subjectOpt.get());
        if (fromKey == null) {
            return Optional.empty();
        }
        for (String role : roleCandidates) {
            if (role == null) continue;
            ContextEdge edge = edges.get(edgeKey(fromKey, role));
            if (edge != null) {
                EntityNode target = nodes.get(edge.toKey());
                if (target != null && target.ref() != null) {
                    return Optional.of(target.ref());
                }
            }
        }
        return Optional.empty();
    }

    public synchronized boolean isEmpty() {
        return nodes.isEmpty() && currentFocus == null;
    }

    public synchronized void clearFocusOnly() {
        this.currentFocus = null;
    }

    public synchronized ConversationContextGraph copy() {
        ConversationContextGraph clone = new ConversationContextGraph();
        clone.turnCounter = this.turnCounter;
        clone.currentFocus = this.currentFocus;
        clone.nodes.putAll(this.nodes);
        clone.edges.putAll(this.edges);
        return clone;
    }

    private String upsertNodeInternal(EntityRef ref, int turnIdx) {
        String key = nodeKey(ref);
        if (key == null) {
            return null;
        }
        EntityNode existing = nodes.get(key);
        int count = existing != null ? existing.mentionCount() + 1 : 1;
        nodes.remove(key);
        nodes.put(key, new EntityNode(ref, turnIdx, count));
        return key;
    }

    private void upsertEdgeInternal(String fromKey, String role, String toKey, int turnIdx) {
        String ek = edgeKey(fromKey, role);
        edges.remove(ek);
        edges.put(ek, new ContextEdge(fromKey, role, toKey, turnIdx));
    }

    private void evictIfNeeded() {
        while (nodes.size() > MAX_NODES) {
            String oldestKey = nodes.keySet().iterator().next();
            nodes.remove(oldestKey);
            edges.values().removeIf(e -> oldestKey.equals(e.fromKey()) || oldestKey.equals(e.toKey()));
        }
        while (edges.size() > MAX_EDGES) {
            String oldestEdge = edges.keySet().iterator().next();
            edges.remove(oldestEdge);
        }
    }
}
