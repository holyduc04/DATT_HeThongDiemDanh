package com.attendance.module.chatbot.engine.kg;

import com.attendance.module.auth.model.User;

import java.time.LocalDate;
import java.util.*;

/**
 * Đồ thị con đã vật thể hóa (Materialized Subgraph) trong bộ nhớ cho một truy vấn duy nhất:
 * chứa phạm vi truy vấn, khoảng thời gian, tập {@link UserNodeState} (đã nối Base Graph {@code ORG})
 * và các lớp cạnh động đã được hydrate bởi {@link GraphFacetLoader}.
 */
public class MaterializedSubgraph {

    private final User requester;
    private final SubgraphAnchor anchor;
    private final LocalDate startDate;
    private final LocalDate endDate;
    private final LocalDate focusDate;
    private final Map<Long, UserNodeState> nodes = new LinkedHashMap<>();
    private final Set<String> hydratedFacets = new LinkedHashSet<>();
    private final Map<String, Object> metadata = new LinkedHashMap<>();

    public MaterializedSubgraph(
            User requester,
            SubgraphAnchor anchor,
            LocalDate startDate,
            LocalDate endDate,
            LocalDate focusDate) {
        this.requester = requester;
        this.anchor = anchor;
        this.startDate = startDate;
        this.endDate = endDate;
        this.focusDate = focusDate != null ? focusDate : endDate;
    }

    public User getRequester() { return requester; }
    public SubgraphAnchor getAnchor() { return anchor; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public LocalDate getFocusDate() { return focusDate; }
    public boolean isSingleDay() { return startDate != null && startDate.equals(endDate); }

    public void addNode(UserNodeState node) {
        if (node != null && node.getUserId() != null) {
            nodes.put(node.getUserId(), node);
        }
    }

    public Map<Long, UserNodeState> getNodes() { return nodes; }
    public Collection<UserNodeState> allNodes() { return nodes.values(); }
    public Set<Long> userIds() { return nodes.keySet(); }
    public UserNodeState getNode(Long userId) { return nodes.get(userId); }
    public boolean isEmpty() { return nodes.isEmpty(); }
    public int size() { return nodes.size(); }

    public Set<String> getHydratedFacets() { return hydratedFacets; }
    public void markFacetHydrated(String facet) {
        if (facet != null && !facet.isBlank()) {
            hydratedFacets.add(facet.trim().toUpperCase(Locale.ROOT));
        }
    }
    public boolean hasFacet(String facet) {
        return facet != null && hydratedFacets.contains(facet.trim().toUpperCase(Locale.ROOT));
    }

    public Map<String, Object> getMetadata() { return metadata; }
    public void putMetadata(String key, Object value) {
        if (key != null && value != null) metadata.put(key, value);
    }

    /** Kiểm tra có ít nhất 1 nhân sự trong subgraph được phân ca trên ngày {@code date} hay không. */
    public boolean hasAnyScheduleOn(LocalDate date) {
        if (date == null) return false;
        for (UserNodeState n : nodes.values()) {
            if (n.getScheduledDates().contains(date)) {
                return true;
            }
        }
        return false;
    }
}
