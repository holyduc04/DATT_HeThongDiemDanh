package com.attendance.module.chatbot.engine.kg.loader;

import com.attendance.module.chatbot.engine.kg.GraphOntologyRegistry;
import com.attendance.module.chatbot.engine.kg.GraphOntologyRegistry.FacetTableDescriptor;
import com.attendance.module.chatbot.engine.kg.GraphOntologyRegistry.ForeignKeyEdge;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Loader tổng quát hướng Schema ({@code Schema-Driven Batch Loader}):
 * đọc danh sách bảng & cột tự động phát hiện từ {@link GraphOntologyRegistry},
 * sinh truy vấn batch {@code WHERE user_id IN (...)} có lọc hiệu lực thời gian,
 * và gắn trực tiếp kết quả vào {@link UserNodeState#putDynamicFacet(String, Object)}.
 */
@Slf4j
@Component
public class SchemaDrivenFacetLoader {

    private static final Pattern SAFE_SQL_IDENT = Pattern.compile("^[a-zA-Z0-9_]+$");

    /** Kết quả 1 dòng gốc đã tự động {@code LEFT JOIN} các bảng cha {@code N->1} theo cạnh FK từ {@link GraphOntologyRegistry}. */
    public record JoinedRow(
            Map<String, Object> baseRow,
            Map<String, Map<String, Object>> linkedByTable
    ) {
        public Map<String, Object> linked(String tableName) {
            if (linkedByTable == null || tableName == null) return Map.of();
            return linkedByTable.getOrDefault(tableName.toLowerCase(Locale.ROOT), Map.of());
        }
    }

    /** Kết quả trạng thái lệnh chi & khoản chi của 1 bản lương + nhân sự từ 1 câu {@code LEFT JOIN}. */
    public record DisbursementLink(
            Long revisionId,
            Long orderId,
            String orderCode,
            String orderStatus,
            Long recipientUserId,
            String itemStatus,
            Object itemAmount,
            String failureReason
    ) {}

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

    /**
     * Truy vấn 1 round-trip theo kiến trúc FK-Driven ({@code Driving Table + N->1 LEFT JOIN}):
     * <ol>
     *   <li>Bảng {@code baseTable} (độ chọn lọc cao nhất) luôn đứng đầu sau {@code FROM}.</li>
     *   <li>Tự động lấy danh sách cạnh khóa ngoại {@code N->1} từ {@link GraphOntologyRegistry#getOutgoingForeignKeys(String)}
     *       để sinh {@code LEFT JOIN <toTable> fk<i> ON fk<i>.<toCol> = base.<fromCol>} ({@code eq_ref} PK lookup).</li>
     *   <li>Đặt điều kiện bằng ({@code =}) trước điều kiện tập hợp ({@code IN}) trong {@code WHERE} để khớp Leftmost Prefix B-Tree Index.</li>
     * </ol>
     */
    public List<JoinedRow> queryWithManyToOneJoins(
            String baseTable,
            String eqColumn,
            Object eqValue,
            String inColumn,
            Collection<?> inValues,
            Set<String> allowedTargetTables) {
        if (ontologyRegistry == null || jdbcTemplate == null || baseTable == null
                || !SAFE_SQL_IDENT.matcher(baseTable).matches()) {
            return List.of();
        }
        String normBase = baseTable.trim().toLowerCase(Locale.ROOT);
        List<String> baseCols = ontologyRegistry.getSafeColumns(normBase);
        if (baseCols.isEmpty()) {
            return List.of();
        }
        boolean hasEq = eqColumn != null && !eqColumn.isBlank() && eqValue != null
                && SAFE_SQL_IDENT.matcher(eqColumn).matches() && baseCols.contains(eqColumn.toLowerCase(Locale.ROOT));
        boolean hasIn = inColumn != null && !inColumn.isBlank() && inValues != null && !inValues.isEmpty()
                && SAFE_SQL_IDENT.matcher(inColumn).matches() && baseCols.contains(inColumn.toLowerCase(Locale.ROOT));
        if (!hasEq && !hasIn) {
            return List.of();
        }

        Set<String> allowedNorm = new LinkedHashSet<>();
        if (allowedTargetTables != null) {
            for (String t : allowedTargetTables) {
                if (t != null) allowedNorm.add(t.trim().toLowerCase(Locale.ROOT));
            }
        }

        // Lọc các cạnh N->1 hợp lệ từ information_schema.KEY_COLUMN_USAGE (mỗi bảng đích 1 alias duy nhất, chống lặp)
        List<ForeignKeyEdge> joinEdges = new ArrayList<>();
        Set<String> joinedTables = new HashSet<>();
        joinedTables.add(normBase);
        for (ForeignKeyEdge edge : ontologyRegistry.getOutgoingForeignKeys(normBase)) {
            String target = edge.toTable().toLowerCase(Locale.ROOT);
            if (!allowedNorm.isEmpty() && !allowedNorm.contains(target)) continue;
            if (!joinedTables.add(target)) continue;
            if (!baseCols.contains(edge.fromColumn().toLowerCase(Locale.ROOT))) continue;
            List<String> targetCols = ontologyRegistry.getSafeColumns(target);
            if (targetCols.isEmpty()) continue;
            joinEdges.add(edge);
        }

        StringBuilder selectClause = new StringBuilder();
        for (String col : baseCols) {
            if (!selectClause.isEmpty()) selectClause.append(", ");
            selectClause.append("base.").append(col).append(" AS base__").append(col);
        }

        StringBuilder joinClause = new StringBuilder();
        Map<String, String> aliasToTable = new LinkedHashMap<>();
        for (int i = 0; i < joinEdges.size(); i++) {
            ForeignKeyEdge edge = joinEdges.get(i);
            String alias = "fk" + i;
            String targetTable = edge.toTable().toLowerCase(Locale.ROOT);
            aliasToTable.put(alias, targetTable);
            joinClause.append(" LEFT JOIN ").append(targetTable).append(" ").append(alias)
                    .append(" ON ").append(alias).append(".").append(edge.toColumn())
                    .append(" = base.").append(edge.fromColumn());
            for (String col : ontologyRegistry.getSafeColumns(targetTable)) {
                selectClause.append(", ").append(alias).append(".").append(col)
                        .append(" AS ").append(alias).append("__").append(col);
            }
        }

        StringBuilder whereClause = new StringBuilder();
        List<Object> params = new ArrayList<>();
        // Thứ tự WHERE tối ưu index: điều kiện bằng (=) trước điều kiện tập hợp (IN)
        if (hasEq) {
            whereClause.append("base.").append(eqColumn.toLowerCase(Locale.ROOT)).append(" = ?");
            params.add(eqValue);
        }
        if (hasIn) {
            if (!whereClause.isEmpty()) whereClause.append(" AND ");
            String placeholders = String.join(", ", Collections.nCopies(inValues.size(), "?"));
            whereClause.append("base.").append(inColumn.toLowerCase(Locale.ROOT))
                    .append(" IN (").append(placeholders).append(")");
            params.addAll(inValues);
        }

        String sql = "SELECT " + selectClause + " FROM " + normBase + " base" + joinClause + " WHERE " + whereClause;
        try {
            List<Map<String, Object>> rawRows = jdbcTemplate.queryForList(sql, params.toArray());
            List<JoinedRow> out = new ArrayList<>(rawRows.size());
            for (Map<String, Object> raw : rawRows) {
                Map<String, Object> baseMap = new LinkedHashMap<>();
                Map<String, Map<String, Object>> linkedMap = new LinkedHashMap<>();
                for (Map.Entry<String, Object> e : raw.entrySet()) {
                    if (e.getValue() == null) continue;
                    String key = e.getKey();
                    int sep = key.indexOf("__");
                    if (sep <= 0) continue;
                    String prefix = key.substring(0, sep);
                    String colName = key.substring(sep + 2);
                    Object normVal = normalizeValue(e.getValue());
                    if ("base".equals(prefix)) {
                        baseMap.put(snakeToCamel(colName), normVal);
                    } else if (aliasToTable.containsKey(prefix)) {
                        String tbl = aliasToTable.get(prefix);
                        linkedMap.computeIfAbsent(tbl, k -> new LinkedHashMap<>())
                                .put(snakeToCamel(colName), normVal);
                    }
                }
                out.add(new JoinedRow(baseMap, linkedMap));
            }
            return out;
        } catch (Exception e) {
            log.warn("[KG_FK_JOIN] Lỗi truy vấn FK-JOIN từ bảng {}: {}", normBase, e.getMessage());
            return List.of();
        }
    }

    /**
     * Truy vấn 1 câu SQL duy nhất cho chuỗi phụ thuộc:
     * {@code bank_disbursement_orders LEFT JOIN disbursement_items}
     * (đặt bộ lọc {@code recipient_user_id} và {@code active_attempt = 1} ngay trong mệnh đề {@code ON}
     * để KHÔNG làm mất bản ghi lệnh chi khi chưa có khoản chi tương ứng).
     */
    public Map<Long, List<DisbursementLink>> queryDisbursementLinks(
            Collection<Long> revisionIds,
            Collection<Long> recipientUserIds) {
        if (jdbcTemplate == null || revisionIds == null || revisionIds.isEmpty()) {
            return Map.of();
        }
        String revPlaceholders = String.join(", ", Collections.nCopies(revisionIds.size(), "?"));
        List<Object> params = new ArrayList<>();

        StringBuilder onExtra = new StringBuilder(" AND di.active_attempt = 1");
        if (recipientUserIds != null && !recipientUserIds.isEmpty()) {
            String userPlaceholders = String.join(", ", Collections.nCopies(recipientUserIds.size(), "?"));
            onExtra.append(" AND di.recipient_user_id IN (").append(userPlaceholders).append(")");
            params.addAll(recipientUserIds);
        }
        params.addAll(revisionIds);

        String sql = "SELECT bdo.payroll_revision_id, bdo.id AS order_id, bdo.order_code, bdo.status AS order_status, "
                + "di.recipient_user_id, di.status AS item_status, di.amount AS item_amount, di.failure_reason "
                + "FROM bank_disbursement_orders bdo "
                + "LEFT JOIN disbursement_items di ON di.order_id = bdo.id" + onExtra + " "
                + "WHERE bdo.payroll_revision_id IN (" + revPlaceholders + ") "
                + "ORDER BY bdo.id DESC";
        try {
            List<DisbursementLink> rows = jdbcTemplate.query(sql, (rs, rn) -> new DisbursementLink(
                    rs.getObject("payroll_revision_id") instanceof Number n ? n.longValue() : null,
                    rs.getObject("order_id") instanceof Number n ? n.longValue() : null,
                    rs.getString("order_code"),
                    rs.getString("order_status"),
                    rs.getObject("recipient_user_id") instanceof Number n ? n.longValue() : null,
                    rs.getString("item_status"),
                    rs.getBigDecimal("item_amount"),
                    rs.getString("failure_reason")
            ), params.toArray());
            Map<Long, List<DisbursementLink>> byRev = new LinkedHashMap<>();
            for (DisbursementLink link : rows) {
                if (link.revisionId() != null) {
                    byRev.computeIfAbsent(link.revisionId(), k -> new ArrayList<>()).add(link);
                }
            }
            return byRev;
        } catch (Exception e) {
            log.debug("[KG_FK_JOIN] Không nạp được bank_disbursement_orders LEFT JOIN disbursement_items: {}", e.getMessage());
            return Map.of();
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
