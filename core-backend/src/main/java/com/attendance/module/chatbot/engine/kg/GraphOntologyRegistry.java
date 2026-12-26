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
            "annual_leave_verified_by", "ess_access_until"
    );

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
    private volatile boolean initialized;

    @PostConstruct
    public void init() {
        rebuildOntology();
    }

    public synchronized void rebuildOntology() {
        descriptorsByDomain.clear();
        descriptorByKey.clear();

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

        initialized = true;
        log.info("[KG_ONTOLOGY] Đã tự động lập chỉ mục {} bảng facet trên {} miền: {}",
                descriptorByKey.size(), descriptorsByDomain.size(), descriptorsByDomain.keySet());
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
