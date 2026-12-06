package com.attendance.module.chatbot.engine.graph;

import java.util.*;

/**
 * Ảnh chụp bất biến (Immutable Snapshot) của Đồ thị Tri thức Tổ chức trên RAM (tương tự CodeGraph Index).
 * <p>
 * Chỉ chứa dữ liệu danh bạ & cấu trúc công khai ({@code BRANCH}, {@code DEPARTMENT}, {@code USER} công vụ,
 * {@code JOB_TITLE}, {@code SHIFT}) cùng 2 danh sách kề có hướng {@code outEdges} và {@code inEdges}.
 * Tuyệt đối không lưu dữ liệu nhạy cảm (SĐT cá nhân, địa chỉ nhà, ngày sinh, lương, chấm công, phép).
 */
public final class OrgGraphSnapshot {

    public static final String TYPE_BRANCH = "BRANCH";
    public static final String TYPE_DEPARTMENT = "DEPARTMENT";
    public static final String TYPE_USER = "USER";
    public static final String TYPE_JOB_TITLE = "JOB_TITLE";
    public static final String TYPE_SHIFT = "SHIFT";
    public static final String TYPE_POLICY = "POLICY";

    public static final String REL_BELONGS_TO = "BELONGS_TO";
    public static final String REL_MEMBER_OF = "MEMBER_OF";
    public static final String REL_MANAGES = "MANAGES";
    public static final String REL_REPORTS_TO = "REPORTS_TO";
    public static final String REL_HAS_TITLE = "HAS_TITLE";
    public static final String REL_ASSIGNED_BRANCH = "ASSIGNED_BRANCH";
    public static final String REL_AMENDS = "AMENDS";

    public record GraphNode(
            String id,
            String type,
            Long entityId,
            String label,
            Map<String, Object> props
    ) {
        public GraphNode {
            props = props != null ? Collections.unmodifiableMap(new LinkedHashMap<>(props)) : Map.of();
        }
    }

    public record GraphEdge(
            String fromId,
            String relation,
            String toId,
            String note
    ) {}

    private final Map<String, GraphNode> nodesById;
    private final Map<String, List<GraphNode>> nodesByType;
    private final Map<String, List<GraphEdge>> outEdges;
    private final Map<String, List<GraphEdge>> inEdges;
    private final long builtAtEpochMs;

    public OrgGraphSnapshot(
            Map<String, GraphNode> nodesById,
            List<GraphEdge> edges,
            long builtAtEpochMs) {
        this.nodesById = Collections.unmodifiableMap(new LinkedHashMap<>(nodesById));
        Map<String, List<GraphNode>> byType = new LinkedHashMap<>();
        for (GraphNode node : this.nodesById.values()) {
            byType.computeIfAbsent(node.type(), k -> new ArrayList<>()).add(node);
        }
        Map<String, List<GraphNode>> frozenByType = new LinkedHashMap<>();
        byType.forEach((k, v) -> frozenByType.put(k, Collections.unmodifiableList(v)));
        this.nodesByType = Collections.unmodifiableMap(frozenByType);

        Map<String, List<GraphEdge>> out = new HashMap<>();
        Map<String, List<GraphEdge>> in = new HashMap<>();
        if (edges != null) {
            for (GraphEdge e : edges) {
                if (e == null || e.fromId() == null || e.toId() == null) continue;
                out.computeIfAbsent(e.fromId(), k -> new ArrayList<>()).add(e);
                in.computeIfAbsent(e.toId(), k -> new ArrayList<>()).add(e);
            }
        }
        Map<String, List<GraphEdge>> frozenOut = new HashMap<>();
        out.forEach((k, v) -> frozenOut.put(k, Collections.unmodifiableList(v)));
        Map<String, List<GraphEdge>> frozenIn = new HashMap<>();
        in.forEach((k, v) -> frozenIn.put(k, Collections.unmodifiableList(v)));

        this.outEdges = Collections.unmodifiableMap(frozenOut);
        this.inEdges = Collections.unmodifiableMap(frozenIn);
        this.builtAtEpochMs = builtAtEpochMs;
    }

    public static String branchNodeId(Long id) {
        return "BRANCH:" + id;
    }

    public static String deptNodeId(Long id) {
        return "DEPT:" + id;
    }

    public static String userNodeId(Long id) {
        return "USER:" + id;
    }

    public static String titleNodeId(String codeOrKey) {
        return "TITLE:" + codeOrKey;
    }

    public static String shiftNodeId(Long id) {
        return "SHIFT:" + id;
    }

    public static String policyNodeId(Long id) {
        return "POLICY:" + id;
    }

    public GraphNode getNode(String id) {
        return id != null ? nodesById.get(id) : null;
    }

    public Collection<GraphNode> allNodes() {
        return nodesById.values();
    }

    public List<GraphNode> getNodesByType(String type) {
        if (type == null) return List.of();
        return nodesByType.getOrDefault(type.toUpperCase(Locale.ROOT), List.of());
    }

    public List<GraphEdge> getOutEdges(String nodeId) {
        return nodeId != null ? outEdges.getOrDefault(nodeId, List.of()) : List.of();
    }

    public List<GraphEdge> getInEdges(String nodeId) {
        return nodeId != null ? inEdges.getOrDefault(nodeId, List.of()) : List.of();
    }

    public long getBuiltAtEpochMs() {
        return builtAtEpochMs;
    }
}
