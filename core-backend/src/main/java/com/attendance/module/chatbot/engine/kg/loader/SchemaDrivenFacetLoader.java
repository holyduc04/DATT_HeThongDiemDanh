package com.attendance.module.chatbot.engine.kg.loader;

import com.attendance.module.chatbot.engine.kg.GraphOntologyRegistry;
import com.attendance.module.chatbot.engine.kg.GraphOntologyRegistry.FacetTableDescriptor;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/**
 * Loader tổng quát hướng Schema ({@code Schema-Driven Batch Loader}):
 * đọc danh sách bảng & cột tự động phát hiện từ {@link GraphOntologyRegistry},
 * sinh truy vấn batch {@code WHERE user_id IN (...)} có lọc hiệu lực thời gian,
 * và gắn trực tiếp kết quả vào {@link UserNodeState#putDynamicFacet(String, Object)}.
 */
@Slf4j
@Component
public class SchemaDrivenFacetLoader {

    @Autowired(required = false)
    private GraphOntologyRegistry ontologyRegistry;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    public SchemaDrivenFacetLoader() {
    }

    public SchemaDrivenFacetLoader(GraphOntologyRegistry ontologyRegistry, JdbcTemplate jdbcTemplate) {
        this.ontologyRegistry = ontologyRegistry;
        this.jdbcTemplate = jdbcTemplate;
    }

    public void hydrateDomain(MaterializedSubgraph subgraph, String domain) {
        if (ontologyRegistry == null || jdbcTemplate == null || subgraph == null || subgraph.isEmpty()) {
            return;
        }
        List<FacetTableDescriptor> descriptors = ontologyRegistry.getDescriptorsForDomain(domain);
        if (descriptors.isEmpty()) {
            return;
        }
        LocalDate focusDate = subgraph.getFocusDate() != null ? subgraph.getFocusDate() : LocalDate.now();
        List<Long> userIds = new ArrayList<>(subgraph.userIds());
        for (FacetTableDescriptor desc : descriptors) {
            if (!desc.hasUserFk() || desc.discoveredColumns().isEmpty()) {
                continue;
            }
            hydrateTable(subgraph, desc, userIds, focusDate);
        }
    }

    private void hydrateTable(
            MaterializedSubgraph subgraph,
            FacetTableDescriptor desc,
            List<Long> userIds,
            LocalDate focusDate) {
        String colList = String.join(", ", desc.discoveredColumns());
        String placeholders = String.join(", ", Collections.nCopies(userIds.size(), "?"));

        StringBuilder sql = new StringBuilder("SELECT ")
                .append(colList)
                .append(" FROM ")
                .append(desc.tableName())
                .append(" WHERE ")
                .append(desc.userIdColumn())
                .append(" IN (")
                .append(placeholders)
                .append(")");

        List<Object> params = new ArrayList<>(userIds);
        if (desc.effectiveFromColumn() != null && !desc.effectiveFromColumn().isBlank()) {
            sql.append(" AND ").append(desc.effectiveFromColumn()).append(" <= ?");
            params.add(Date.valueOf(focusDate));
        }
        if (desc.effectiveToColumn() != null && !desc.effectiveToColumn().isBlank()) {
            sql.append(" AND (").append(desc.effectiveToColumn()).append(" IS NULL OR ")
                    .append(desc.effectiveToColumn()).append(" >= ?)");
            params.add(Date.valueOf(focusDate));
        }
        sql.append(" ORDER BY ").append(desc.orderByColumn()).append(" DESC");
        if (!"id".equalsIgnoreCase(desc.orderByColumn()) && desc.discoveredColumns().contains("id")) {
            sql.append(", id DESC");
        }

        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), params.toArray());
            Map<Long, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
            for (Map<String, Object> rawRow : rows) {
                Object uidObj = rawRow.get(desc.userIdColumn());
                if (!(uidObj instanceof Number num)) continue;
                Long uid = num.longValue();
                Map<String, Object> clean = new LinkedHashMap<>();
                for (Map.Entry<String, Object> e : rawRow.entrySet()) {
                    if (e.getValue() == null) continue;
                    if (e.getKey().equals(desc.userIdColumn())) continue;
                    clean.put(snakeToCamel(e.getKey()), normalizeValue(e.getValue()));
                }
                grouped.computeIfAbsent(uid, k -> new ArrayList<>()).add(clean);
            }

            for (Map.Entry<Long, List<Map<String, Object>>> entry : grouped.entrySet()) {
                UserNodeState node = subgraph.getNode(entry.getKey());
                if (node == null || entry.getValue().isEmpty()) continue;
                if (desc.latestOnly()) {
                    node.putDynamicFacet(desc.facetKey(), entry.getValue().get(0));
                } else {
                    node.putDynamicFacet(desc.facetKey(), entry.getValue());
                }
            }
        } catch (Exception e) {
            log.warn("[KG_SCHEMA_LOADER] Lỗi nạp bảng {}: {}", desc.tableName(), e.getMessage());
        }
    }

    private static Object normalizeValue(Object val) {
        if (val instanceof Date d) return d.toLocalDate().toString();
        if (val instanceof java.sql.Timestamp ts) return ts.toLocalDateTime().toString();
        return val;
    }

    private static String snakeToCamel(String snake) {
        if (snake == null || !snake.contains("_")) return snake;
        StringBuilder sb = new StringBuilder();
        boolean upper = false;
        for (int i = 0; i < snake.length(); i++) {
            char c = snake.charAt(i);
            if (c == '_') {
                upper = true;
            } else {
                sb.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return sb.toString();
    }
}
