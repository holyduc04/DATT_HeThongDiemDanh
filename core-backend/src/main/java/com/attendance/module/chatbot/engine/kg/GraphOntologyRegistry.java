package com.attendance.module.chatbot.engine.kg;

import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.EntityType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Sổ cái Ontology tự động phát hiện cấu trúc Schema ({@code Schema-Driven Auto-Discovery}):
 * <ol>
 *   <li>Quét toàn bộ JPA Entity gắn {@link GraphFacetEntity} từ {@link EntityManager#getMetamodel()}.</li>
 *   <li>Đăng ký thêm các bảng thuần SQL (không có JPA Entity như {@code employee_insurance_enrollments},
 *       {@code employment_assignment_versions}, {@code role_compensation_policies}, {@code branch_wage_rules}).</li>
 *   <li>Tự động đọc toàn bộ cột thực tế từ {@code information_schema.COLUMNS} và lọc sạch cột nhạy cảm/kỹ thuật.</li>
 * </ol>
 * Nhờ vậy, khi schema bổ sung cột mới, Knowledge Graph tự nhận diện mà không phải sửa tay code Chatbot.
 */
@Slf4j
@Component
public class GraphOntologyRegistry {

    private static final Pattern SAFE_SQL_IDENT = Pattern.compile("^[a-zA-Z0-9_]+$");

    private static final Set<String> GLOBAL_EXCLUDED_COLUMNS = Set.of(
            "password", "password_hash", "face_encoding", "secret", "token", "refresh_token",
            "recipient_account_hash", "bank_event_id", "bank_transaction_id", "bank_provider",
            "created_at", "updated_at", "approved_by", "proposed_by", "verified_by",
            "annual_leave_verified_by", "ess_access_until", "signature", "payload_hash"
    );

    /** Các cột FK chỉ phục vụ vết audit/người tạo/người duyệt — KHÔNG dùng để mở rộng cạnh nghiệp vụ (tránh nổ cạnh quay về users). */
    private static final Set<String> AUDIT_FK_COLUMNS = Set.of(
            "created_by", "updated_by", "approved_by", "verified_by", "proposed_by",
            "maker_id", "checker_id", "approver_id", "hr_confirmer_id",
            "performed_by_user_id", "reconciled_by_user_id", "assigned_by",
            "reviewed_by_user_id", "submitted_by_user_id", "received_by",
            "received_by_user_id", "reported_by", "frozen_by",
            "created_by_user_id", "signed_by_user_id"
    );

    /** Các bảng kỹ thuật/nhạy cảm không cho phép tự động đi qua cạnh FK. */
    private static final Set<String> EXCLUDED_FK_TABLES = Set.of(
            "audit_logs", "face_verification_jobs", "face_verification_messages",
            "chat_conversations", "chat_turns", "chatbot_action_jobs", "chatbot_handoffs"
    );

    /** Cạnh khóa ngoại phát hiện trực tiếp từ {@code information_schema.KEY_COLUMN_USAGE}. */
    public record ForeignKeyEdge(
            String fromTable,
            String fromColumn,
            String toTable,
            String toColumn
    ) {}

    public record FacetTableDescriptor(
            String domain,
            String facetKey,
            String tableName,
            String requiredPermission,
            String userIdColumn,
            String effectiveFromColumn,
            String effectiveToColumn,
            String orderByColumn,
            boolean latestOnly,
            List<String> discoveredColumns
    ) {
        public boolean hasUserFk() {
            return userIdColumn != null && !userIdColumn.isBlank();
        }
    }

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    private final Map<String, List<FacetTableDescriptor>> descriptorsByDomain = new LinkedHashMap<>();
    private final Map<String, FacetTableDescriptor> descriptorByKey = new LinkedHashMap<>();
    private final Map<String, List<ForeignKeyEdge>> outgoingFksByTable = new LinkedHashMap<>();
    private final Map<String, List<ForeignKeyEdge>> incomingFksByTable = new LinkedHashMap<>();
    private final Map<String, List<String>> safeColumnsByTable = new LinkedHashMap<>();
    private volatile boolean initialized;

    @PostConstruct
    public void init() {
        rebuildOntology();
    }

    public synchronized void rebuildOntology() {
        descriptorsByDomain.clear();
        descriptorByKey.clear();
        outgoingFksByTable.clear();
        incomingFksByTable.clear();
        safeColumnsByTable.clear();

        // 1. Tự động quét tất cả JPA Entity có gắn @GraphFacetEntity
        if (entityManager != null && entityManager.getMetamodel() != null) {
            for (EntityType<?> et : entityManager.getMetamodel().getEntities()) {
                Class<?> javaType = et.getJavaType();
                if (javaType == null) continue;
                GraphFacetEntity ann = javaType.getAnnotation(GraphFacetEntity.class);
                if (ann == null) continue;
                Table tableAnn = javaType.getAnnotation(Table.class);
                String tableName = (tableAnn != null && !tableAnn.name().isBlank())
                        ? tableAnn.name().trim()
                        : camelToSnake(javaType.getSimpleName());
                Set<String> extraExcluded = new HashSet<>(Arrays.asList(ann.excludedColumns()));
                registerTable(
                        ann.domain(),
                        ann.facetKey(),
                        tableName,
                        ann.requiredPermission(),
                        ann.userIdColumn(),
                        ann.effectiveFromColumn(),
                        ann.effectiveToColumn(),
                        ann.orderByColumn(),
                        ann.latestOnly(),
                        extraExcluded);
            }
        }

        // 2. Đăng ký các bảng thuần SQL thuộc miền PAYROLL/COMPENSATION (không có JPA Entity)
        // Danh sách cột vẫn được tự động quét 100% từ information_schema.COLUMNS!
        registerTable("PAYROLL", "insuranceEnrollment", "employee_insurance_enrollments",
                "payroll:read", "user_id", "effective_from", "effective_to", "effective_from", true, Set.of());
        registerTable("PAYROLL", "assignmentVersion", "employment_assignment_versions",
                "payroll:read", "user_id", "effective_from", "effective_to", "effective_from", true, Set.of());

        // 3. Tự động phát hiện toàn bộ cạnh Khóa ngoại (FK) từ information_schema.KEY_COLUMN_USAGE
        int fkCount = discoverForeignKeyGraph();

        initialized = true;
        log.info("[KG_ONTOLOGY] Đã tự động lập chỉ mục {} bảng facet trên {} miền {}, {} cạnh khóa ngoại (FK) từ KEY_COLUMN_USAGE",
                descriptorByKey.size(), descriptorsByDomain.size(), descriptorsByDomain.keySet(), fkCount);
    }

    public List<ForeignKeyEdge> getOutgoingForeignKeys(String tableName) {
        if (!initialized) {
            rebuildOntology();
        }
        if (tableName == null || tableName.isBlank()) return List.of();
        return outgoingFksByTable.getOrDefault(tableName.trim().toLowerCase(Locale.ROOT), List.of());
    }

    public List<ForeignKeyEdge> getIncomingForeignKeys(String tableName) {
        if (!initialized) {
            rebuildOntology();
        }
        if (tableName == null || tableName.isBlank()) return List.of();
        return incomingFksByTable.getOrDefault(tableName.trim().toLowerCase(Locale.ROOT), List.of());
    }

    public List<String> getSafeColumns(String tableName) {
        if (!initialized) {
            rebuildOntology();
        }
        if (tableName == null || tableName.isBlank() || !SAFE_SQL_IDENT.matcher(tableName.trim()).matches()) {
            return List.of();
        }
        String norm = tableName.trim().toLowerCase(Locale.ROOT);
        if (EXCLUDED_FK_TABLES.contains(norm)) return List.of();
        return safeColumnsByTable.computeIfAbsent(norm, t -> List.copyOf(discoverSafeColumns(t, Set.of())));
    }

    /** Hỗ trợ đăng ký metadata bảng & cạnh FK cho unit test thuần không cần MySQL. */
    public synchronized void registerTableColumnsAndFkForTest(
            String tableName, List<String> columns, List<ForeignKeyEdge> outgoingEdges) {
        initialized = true;
        if (tableName != null && columns != null) {
            safeColumnsByTable.put(tableName.trim().toLowerCase(Locale.ROOT), List.copyOf(columns));
        }
        if (outgoingEdges != null) {
            for (ForeignKeyEdge e : outgoingEdges) {
                if (e == null) continue;
                String from = e.fromTable().toLowerCase(Locale.ROOT);
                String to = e.toTable().toLowerCase(Locale.ROOT);
                outgoingFksByTable.computeIfAbsent(from, k -> new ArrayList<>()).add(e);
                incomingFksByTable.computeIfAbsent(to, k -> new ArrayList<>()).add(e);
            }
        }
    }

    private int discoverForeignKeyGraph() {
        if (jdbcTemplate == null) {
            return 0;
        }
        try {
            List<ForeignKeyEdge> rawEdges = jdbcTemplate.query(
                    "SELECT TABLE_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME "
                            + "FROM information_schema.KEY_COLUMN_USAGE "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME IS NOT NULL "
                            + "ORDER BY TABLE_NAME, COLUMN_NAME",
                    (rs, rn) -> new ForeignKeyEdge(
                            rs.getString("TABLE_NAME"),
                            rs.getString("COLUMN_NAME"),
                            rs.getString("REFERENCED_TABLE_NAME"),
                            rs.getString("REFERENCED_COLUMN_NAME")
                    ));
            int count = 0;
            Set<String> seen = new HashSet<>();
            for (ForeignKeyEdge edge : rawEdges) {
                if (edge.fromTable() == null || edge.fromColumn() == null
                        || edge.toTable() == null || edge.toColumn() == null) {
                    continue;
                }
                if (!SAFE_SQL_IDENT.matcher(edge.fromTable()).matches()
                        || !SAFE_SQL_IDENT.matcher(edge.fromColumn()).matches()
                        || !SAFE_SQL_IDENT.matcher(edge.toTable()).matches()
                        || !SAFE_SQL_IDENT.matcher(edge.toColumn()).matches()) {
                    continue;
                }
                String from = edge.fromTable().toLowerCase(Locale.ROOT);
                String col = edge.fromColumn().toLowerCase(Locale.ROOT);
                String to = edge.toTable().toLowerCase(Locale.ROOT);
                String toCol = edge.toColumn().toLowerCase(Locale.ROOT);
                if (EXCLUDED_FK_TABLES.contains(from) || EXCLUDED_FK_TABLES.contains(to)) continue;
                if (AUDIT_FK_COLUMNS.contains(col)) continue;
                String dedupKey = from + "." + col + "->" + to + "." + toCol;
                if (!seen.add(dedupKey)) continue;

                ForeignKeyEdge normalized = new ForeignKeyEdge(from, col, to, toCol);
                outgoingFksByTable.computeIfAbsent(from, k -> new ArrayList<>()).add(normalized);
                incomingFksByTable.computeIfAbsent(to, k -> new ArrayList<>()).add(normalized);
                count++;
            }
            return count;
        } catch (Exception e) {
            log.debug("[KG_ONTOLOGY] Không đọc được KEY_COLUMN_USAGE: {}", e.getMessage());
            return 0;
        }
    }

    public List<FacetTableDescriptor> getDescriptorsForDomain(String domain) {
        if (!initialized) {
            rebuildOntology();
        }
        if (domain == null || domain.isBlank()) return List.of();
        return descriptorsByDomain.getOrDefault(domain.trim().toUpperCase(Locale.ROOT), List.of());
    }

    public Optional<FacetTableDescriptor> getDescriptor(String facetKey) {
        if (!initialized) {
            rebuildOntology();
        }
        return Optional.ofNullable(descriptorByKey.get(facetKey));
    }

    public Map<String, List<FacetTableDescriptor>> snapshotAll() {
        if (!initialized) {
            rebuildOntology();
        }
        return Collections.unmodifiableMap(descriptorsByDomain);
    }

    public void registerTable(
            String domain,
            String facetKey,
            String tableName,
            String requiredPermission,
            String userIdColumn,
            String effectiveFromColumn,
            String effectiveToColumn,
            String orderByColumn,
            boolean latestOnly,
            Set<String> extraExcluded) {
        if (domain == null || facetKey == null || tableName == null || !SAFE_SQL_IDENT.matcher(tableName).matches()) {
            return;
        }
        String normDomain = domain.trim().toUpperCase(Locale.ROOT);
        List<String> cols = discoverSafeColumns(tableName, extraExcluded);
        if (cols.isEmpty()) {
            return;
        }
        String safeUserCol = (userIdColumn != null && cols.contains(userIdColumn)) ? userIdColumn : "";
        String safeEffFrom = (effectiveFromColumn != null && cols.contains(effectiveFromColumn)) ? effectiveFromColumn : "";
        String safeEffTo = (effectiveToColumn != null && cols.contains(effectiveToColumn)) ? effectiveToColumn : "";
        String safeOrder = (orderByColumn != null && cols.contains(orderByColumn)) ? orderByColumn : cols.get(0);

        FacetTableDescriptor desc = new FacetTableDescriptor(
                normDomain,
                facetKey.trim(),
                tableName,
                requiredPermission != null ? requiredPermission.trim() : "",
                safeUserCol,
                safeEffFrom,
                safeEffTo,
                safeOrder,
                latestOnly,
                List.copyOf(cols)
        );
        descriptorsByDomain.computeIfAbsent(normDomain, k -> new ArrayList<>()).add(desc);
        descriptorByKey.put(desc.facetKey(), desc);
        safeColumnsByTable.put(tableName.toLowerCase(Locale.ROOT), List.copyOf(cols));
    }

    private List<String> discoverSafeColumns(String tableName, Set<String> extraExcluded) {
        if (jdbcTemplate == null) {
            return List.of();
        }
        try {
            List<String> rawCols = jdbcTemplate.queryForList(
                    "SELECT COLUMN_NAME FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION",
                    String.class,
                    tableName);
            List<String> safe = new ArrayList<>();
            for (String col : rawCols) {
                if (col == null || !SAFE_SQL_IDENT.matcher(col).matches()) continue;
                String lower = col.toLowerCase(Locale.ROOT);
                if (GLOBAL_EXCLUDED_COLUMNS.contains(lower)) continue;
                if (extraExcluded != null && extraExcluded.contains(lower)) continue;
                if (lower.contains("password") || lower.contains("secret") || lower.contains("token")) continue;
                safe.add(col);
            }
            return safe;
        } catch (Exception e) {
            log.debug("[KG_ONTOLOGY] Không đọc được schema bảng {}: {}", tableName, e.getMessage());
            return List.of();
        }
    }

    private static String camelToSnake(String name) {
        return name.replaceAll("([a-z])([A-Z]+)", "$1_$2").toLowerCase(Locale.ROOT);
    }
}
