package com.attendance.module.chatbot.engine.kg;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphEdge;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphNode;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Động cơ Knowledge Graph thống nhất:
 * <ol>
 *   <li>Khởi tạo {@link MaterializedSubgraph} với tập đỉnh {@code USER} gắn sẵn thuộc tính
 *       từ Base Structural Graph ({@link OrganizationGraphService}: phòng ban, chi nhánh, chức danh, quản lý trực tiếp).</li>
 *   <li>Sắp xếp Topo (Topological Sort) các {@link GraphFacetLoader} theo {@code dependsOn()}.</li>
 *   <li>Hydrate lần lượt các lớp cạnh động theo BATCH (mỗi miền 1 query, không N+1).</li>
 * </ol>
 */
@Slf4j
@Service
public class KnowledgeGraphEngine {

    private static final long SUBGRAPH_CACHE_TTL_MS = 20_000L;
    private static final int MAX_SUBGRAPH_CACHE_ENTRIES = 128;

    private record CachedSubgraph(MaterializedSubgraph subgraph, long cachedAtMs) {}

    private final OrganizationGraphService organizationGraphService;
    private final ObjectProvider<GraphFacetLoader> loaderProvider;
    private final ConcurrentHashMap<String, CachedSubgraph> subgraphCache = new ConcurrentHashMap<>();
    private volatile Map<String, GraphFacetLoader> loadersByFacet;

    /** Xóa toàn bộ Subgraph Cache (được gọi tự động bởi GraphMutationListener sau khi DB commit). */
    public void invalidateCache() {
        subgraphCache.clear();
    }

    @Autowired
    public KnowledgeGraphEngine(
            @Autowired(required = false) OrganizationGraphService organizationGraphService,
            ObjectProvider<GraphFacetLoader> loaderProvider) {
        this.organizationGraphService = organizationGraphService;
        this.loaderProvider = loaderProvider;
    }

    /** Constructor thuận tiện cho unit test thuần (không cần Spring container). */
    public KnowledgeGraphEngine(
            OrganizationGraphService organizationGraphService,
            List<GraphFacetLoader> loaders) {
        this.organizationGraphService = organizationGraphService;
        this.loaderProvider = null;
        this.loadersByFacet = indexLoaders(loaders);
    }

    private Map<String, GraphFacetLoader> resolveLoaders() {
        Map<String, GraphFacetLoader> map = this.loadersByFacet;
        if (map != null) return map;
        synchronized (this) {
            if (this.loadersByFacet == null) {
                List<GraphFacetLoader> list = loaderProvider != null
                        ? loaderProvider.orderedStream().toList()
                        : List.of();
                this.loadersByFacet = indexLoaders(list);
            }
            return this.loadersByFacet;
        }
    }

    private Map<String, GraphFacetLoader> indexLoaders(List<GraphFacetLoader> loaders) {
        Map<String, GraphFacetLoader> map = new LinkedHashMap<>();
        if (loaders != null) {
            for (GraphFacetLoader loader : loaders) {
                if (loader != null && loader.facet() != null && !loader.facet().isBlank()) {
                    String key = loader.facet().trim().toUpperCase(Locale.ROOT);
                    map.put(key, loader);
                    log.info("Đã đăng ký GraphFacetLoader: {} (dependsOn={})", key, loader.dependsOn());
                }
            }
        }
        return Collections.unmodifiableMap(map);
    }

    /**
     * Vật thể hóa một {@link MaterializedSubgraph} với đầy đủ thuộc tính {@code ORG} và các lớp cạnh động yêu cầu
     * (tự động kéo theo tất cả facet tiền điều kiện trong DAG).
     */
    @Transactional(readOnly = true)
    public MaterializedSubgraph materialize(
            User requester,
            SubgraphAnchor anchor,
            List<User> targetUsers,
            LocalDate startDate,
            LocalDate endDate,
            LocalDate focusDate,
            Set<String> requestedFacets) {

        LocalDate effStart = startDate != null ? startDate : LocalDate.now();
        LocalDate effEnd = (endDate != null && !endDate.isBefore(effStart)) ? endDate : effStart;
        LocalDate effFocus = focusDate != null ? focusDate : effEnd;

        String cacheKey = buildCacheKey(anchor, targetUsers, effStart, effEnd, effFocus, requestedFacets);
        if (cacheKey != null) {
            CachedSubgraph cached = subgraphCache.get(cacheKey);
            if (cached != null && (System.currentTimeMillis() - cached.cachedAtMs()) < SUBGRAPH_CACHE_TTL_MS) {
                log.debug("[KG_ENGINE] Subgraph Cache HIT key={}", cacheKey);
                return cached.subgraph();
            }
        }

        MaterializedSubgraph subgraph = new MaterializedSubgraph(requester, anchor, effStart, effEnd, effFocus);

        OrgGraphSnapshot snap = null;
        if (organizationGraphService != null) {
            try {
                snap = organizationGraphService.getSnapshot();
            } catch (Exception ignored) { }
        }

        if (targetUsers != null) {
            for (User u : targetUsers) {
                if (u == null || u.getId() == null) continue;
                subgraph.addNode(buildEnrichedUserNode(u, snap));
            }
        }

        if (subgraph.isEmpty() || requestedFacets == null || requestedFacets.isEmpty()) {
            return subgraph;
        }

        List<GraphFacetLoader> orderedLoaders = resolveTopologicalLoaders(requestedFacets);
        for (GraphFacetLoader loader : orderedLoaders) {
            String facetName = loader.facet().trim().toUpperCase(Locale.ROOT);
            if (subgraph.hasFacet(facetName)) continue;
            try {
                loader.hydrate(subgraph);
                subgraph.markFacetHydrated(facetName);
            } catch (Exception e) {
                log.warn("[KG_ENGINE] Lỗi hydrate facet {}: {}", facetName, e.getMessage());
            }
        }
        if (cacheKey != null) {
            if (subgraphCache.size() >= MAX_SUBGRAPH_CACHE_ENTRIES) {
                subgraphCache.clear();
            }
            subgraphCache.put(cacheKey, new CachedSubgraph(subgraph, System.currentTimeMillis()));
        }
        return subgraph;
    }

    private String buildCacheKey(
            SubgraphAnchor anchor,
            List<User> targetUsers,
            LocalDate start,
            LocalDate end,
            LocalDate focus,
            Set<String> facets) {
        if (targetUsers == null || targetUsers.isEmpty() || facets == null || facets.isEmpty()) {
            return null;
        }
        List<Long> sortedIds = targetUsers.stream()
                .filter(Objects::nonNull)
                .map(User::getId)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
        if (sortedIds.isEmpty()) return null;
        List<String> sortedFacets = facets.stream()
                .filter(Objects::nonNull)
                .map(f -> f.trim().toUpperCase(Locale.ROOT))
                .sorted()
                .toList();
        String scope = anchor != null && anchor.scope() != null ? anchor.scope() : "UNIT";
        return scope + "|" + sortedIds.hashCode() + ":" + sortedIds.size()
                + "|" + start + ".." + end + "@" + focus
                + "|" + String.join(",", sortedFacets);
    }

    private UserNodeState buildEnrichedUserNode(User u, OrgGraphSnapshot snap) {
        Department dept = u.getDepartmentEntity();
        Long deptId = dept != null ? dept.getId() : null;
        String deptName = dept != null && dept.getDepartmentName() != null
                ? dept.getDepartmentName()
                : (u.getDepartment() != null && !u.getDepartment().isBlank() ? u.getDepartment() : null);

        Branch branch = u.getBranch();
        if (branch == null && dept != null) {
            branch = dept.getBranch();
        }
        Long branchId = branch != null ? branch.getId() : null;
        String branchName = branch != null ? branch.getBranchName() : null;

        String jobTitle = u.getJobTitleEntity() != null && u.getJobTitleEntity().getTitleName() != null
                ? u.getJobTitleEntity().getTitleName()
                : null;

        String managerName = null;
        if (snap != null) {
            String uNodeId = OrgGraphSnapshot.userNodeId(u.getId());
            GraphNode uNode = snap.getNode(uNodeId);
            if (uNode != null) {
                if (jobTitle == null && uNode.props().get("jobTitle") != null) {
                    jobTitle = String.valueOf(uNode.props().get("jobTitle"));
                }
                for (GraphEdge e : snap.getOutEdges(uNodeId)) {
                    GraphNode target = snap.getNode(e.toId());
                    if (target == null) continue;
                    if (OrgGraphSnapshot.REL_REPORTS_TO.equals(e.relation()) && managerName == null) {
                        managerName = target.label();
                    } else if (OrgGraphSnapshot.REL_MEMBER_OF.equals(e.relation()) && deptName == null) {
                        deptId = target.entityId();
                        deptName = target.label();
                    } else if (OrgGraphSnapshot.REL_ASSIGNED_BRANCH.equals(e.relation()) && branchName == null) {
                        branchId = target.entityId();
                        branchName = target.label();
                    }
                }
            }
        }
        if (managerName == null && dept != null && dept.getManager() != null
                && !Objects.equals(dept.getManager().getId(), u.getId())) {
            managerName = dept.getManager().getFullName();
        }
        if (deptName == null) {
            deptName = "Chưa xếp phòng";
        }
        return new UserNodeState(u, jobTitle, deptId, deptName, branchId, branchName, managerName);
    }

    /** Topological Sort bảo đảm mọi facet phụ thuộc (vd SCHEDULE, LEAVE) luôn chạy trước facet phụ thuộc vào nó (ATTENDANCE). */
    private List<GraphFacetLoader> resolveTopologicalLoaders(Set<String> requestedFacets) {
        Map<String, GraphFacetLoader> registry = resolveLoaders();
        List<GraphFacetLoader> ordered = new ArrayList<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();

        for (String raw : requestedFacets) {
            if (raw == null || raw.isBlank()) continue;
            visitDfs(raw.trim().toUpperCase(Locale.ROOT), registry, visiting, visited, ordered);
        }
        return ordered;
    }

    private void visitDfs(
            String facet,
            Map<String, GraphFacetLoader> registry,
            Set<String> visiting,
            Set<String> visited,
            List<GraphFacetLoader> ordered) {
        if (visited.contains(facet) || visiting.contains(facet)) return;
        GraphFacetLoader loader = registry.get(facet);
        if (loader == null) return;
        visiting.add(facet);
        if (loader.dependsOn() != null) {
            for (String dep : loader.dependsOn()) {
                if (dep != null && !dep.isBlank()) {
                    visitDfs(dep.trim().toUpperCase(Locale.ROOT), registry, visiting, visited, ordered);
                }
            }
        }
        visiting.remove(facet);
        visited.add(facet);
        ordered.add(loader);
    }
}
