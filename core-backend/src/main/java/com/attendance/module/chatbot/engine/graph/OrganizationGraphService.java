package com.attendance.module.chatbot.engine.graph;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphEdge;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphNode;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Dịch vụ xây dựng, cache (TTL 30s + {@link #invalidate()}) và duyệt Đồ thị Tri thức Tổ chức ({@link OrgGraphSnapshot}).
 * <p>
 * Cung cấp các phép đọc chuẩn kiểu MCP/CodeGraph:
 * - {@link #searchNodes(String, String)}: tìm kiếm 3 tầng (Exact ID -> Ranked Vietnamese Match -> Alias fallback)
 * - {@link #inspectNode(OrgGraphSnapshot, GraphNode)}: soi 1 đỉnh + toàn bộ vệ tinh ({@code outEdges} & {@code inEdges})
 * - {@link #filterNodes(String, String, String, String)}: giao tập đỉnh trên đồ thị theo chi nhánh / phòng ban / chức danh
 * - {@link #traceRelation(String, String)}: BFS tìm đường đi ngắn nhất & xác minh quan hệ quản lý trực tiếp ({@code REPORTS_TO})
 * - {@link #renderEgoSubgraphForPrompt(Long)}: xuất Ego-Subgraph quanh người đang trò chuyện nạp vào System Prompt
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrganizationGraphService {

    private static final long SNAPSHOT_TTL_MS = 30_000L;

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private BranchRepository branchRepository;

    @Autowired(required = false)
    private DepartmentRepository departmentRepository;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Autowired(required = false)
    private com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository policyChunkRepository;

    @Autowired(required = false)
    private com.attendance.module.chatbot.service.client.EmbeddingClientFactory embeddingClientFactory;

    private volatile OrgGraphSnapshot cachedSnapshot;

    public void invalidate() {
        this.cachedSnapshot = null;
    }

    @Transactional(readOnly = true)
    public OrgGraphSnapshot getSnapshot() {
        OrgGraphSnapshot snap = this.cachedSnapshot;
        long now = System.currentTimeMillis();
        if (snap != null && (now - snap.getBuiltAtEpochMs()) < SNAPSHOT_TTL_MS) {
            return snap;
        }
        synchronized (this) {
            snap = this.cachedSnapshot;
            now = System.currentTimeMillis();
            if (snap != null && (now - snap.getBuiltAtEpochMs()) < SNAPSHOT_TTL_MS) {
                return snap;
            }
            OrgGraphSnapshot rebuilt = buildSnapshot(now);
            this.cachedSnapshot = rebuilt;
            return rebuilt;
        }
    }

    private OrgGraphSnapshot buildSnapshot(long builtAtMs) {
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        List<GraphEdge> edges = new ArrayList<>();

        List<Branch> branches = branchRepository != null ? branchRepository.findAll() : List.of();
        List<Department> departments = departmentRepository != null ? departmentRepository.findAll() : List.of();
        List<User> users = userRepository != null ? userRepository.findAll() : List.of();
        List<Shift> shifts = shiftRepository != null ? shiftRepository.findAll() : List.of();

        // 1. BRANCH nodes
        for (Branch b : branches) {
            if (b == null || b.getId() == null) continue;
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("code", b.getBranchCode());
            props.put("address", b.getAddress());
            props.put("radiusMeters", b.getRadiusMeters());
            props.put("isHeadquarters", Boolean.TRUE.equals(b.getIsHeadquarters()));
            nodes.put(OrgGraphSnapshot.branchNodeId(b.getId()),
                    new GraphNode(OrgGraphSnapshot.branchNodeId(b.getId()), OrgGraphSnapshot.TYPE_BRANCH, b.getId(), b.getBranchName(), props));
        }

        // 2. DEPARTMENT nodes + BELONGS_TO -> BRANCH
        for (Department d : departments) {
            if (d == null || d.getId() == null) continue;
            String dId = OrgGraphSnapshot.deptNodeId(d.getId());
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("code", d.getDepartmentCode());
            props.put("description", d.getDescription());
            nodes.put(dId, new GraphNode(dId, OrgGraphSnapshot.TYPE_DEPARTMENT, d.getId(), d.getDepartmentName(), props));
            if (d.getBranch() != null && d.getBranch().getId() != null) {
                edges.add(new GraphEdge(dId, OrgGraphSnapshot.REL_BELONGS_TO, OrgGraphSnapshot.branchNodeId(d.getBranch().getId()), null));
            }
        }

        // 3. USER nodes (public directory only!) + JOB_TITLE shared nodes + MEMBER_OF / HAS_TITLE / ASSIGNED_BRANCH
        for (User u : users) {
            if (u == null || u.getId() == null) continue;
            String uId = OrgGraphSnapshot.userNodeId(u.getId());
            String titleDisplay = support.resolveJobTitleDisplay(u);
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("email", u.getEmail());
            if (titleDisplay != null) props.put("jobTitle", titleDisplay);
            nodes.put(uId, new GraphNode(uId, OrgGraphSnapshot.TYPE_USER, u.getId(), u.getFullName(), props));

            if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getId() != null) {
                edges.add(new GraphEdge(uId, OrgGraphSnapshot.REL_MEMBER_OF,
                        OrgGraphSnapshot.deptNodeId(u.getDepartmentEntity().getId()), titleDisplay));
            }

            Branch effBranch = support.resolveEffectiveBranch(u);
            if (effBranch != null && effBranch.getId() != null) {
                edges.add(new GraphEdge(uId, OrgGraphSnapshot.REL_ASSIGNED_BRANCH,
                        OrgGraphSnapshot.branchNodeId(effBranch.getId()), null));
            }

            if (titleDisplay != null && !titleDisplay.isBlank()) {
                JobTitle jt = u.getJobTitleEntity();
                String titleCode = (jt != null && jt.getTitleCode() != null && !jt.getTitleCode().isBlank())
                        ? jt.getTitleCode().trim().toUpperCase(Locale.ROOT)
                        : support.fold(titleDisplay).replace(' ', '_').toUpperCase(Locale.ROOT);
                String tId = OrgGraphSnapshot.titleNodeId(titleCode);
                nodes.computeIfAbsent(tId, k -> {
                    Map<String, Object> tProps = new LinkedHashMap<>();
                    tProps.put("code", titleCode);
                    boolean isManagerTitle = "DEPT_HEAD".equals(titleCode);
                    boolean isDirectorTitle = "CEO".equals(titleCode) || "DIRECTOR".equals(titleCode)
                            || (jt != null && jt.getLevel() != null && jt.getLevel() >= 2);
                    tProps.put("isManager", isManagerTitle);
                    tProps.put("isDirector", isDirectorTitle);
                    return new GraphNode(tId, OrgGraphSnapshot.TYPE_JOB_TITLE, jt != null ? jt.getId() : null, titleDisplay, tProps);
                });
                edges.add(new GraphEdge(uId, OrgGraphSnapshot.REL_HAS_TITLE, tId, null));
            }
        }

        // 4. MANAGES edges (DEPARTMENT & BRANCH managers)
        for (Department d : departments) {
            if (d == null || d.getId() == null || d.getManager() == null || d.getManager().getId() == null) continue;
            String mId = OrgGraphSnapshot.userNodeId(d.getManager().getId());
            if (nodes.containsKey(mId)) {
                edges.add(new GraphEdge(mId, OrgGraphSnapshot.REL_MANAGES, OrgGraphSnapshot.deptNodeId(d.getId()), "Trưởng phòng"));
            }
        }
        for (Branch b : branches) {
            if (b == null || b.getId() == null || b.getManager() == null || b.getManager().getId() == null) continue;
            String mId = OrgGraphSnapshot.userNodeId(b.getManager().getId());
            if (nodes.containsKey(mId)) {
                edges.add(new GraphEdge(mId, OrgGraphSnapshot.REL_MANAGES, OrgGraphSnapshot.branchNodeId(b.getId()), "Quản lý chi nhánh"));
            }
        }

        // 5. REPORTS_TO edges (derived cleanly: dept manager for staff; branch manager for dept manager)
        for (User u : users) {
            if (u == null || u.getId() == null) continue;
            String uId = OrgGraphSnapshot.userNodeId(u.getId());
            Long lineMgrId = null;
            if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getManager() != null
                    && !Objects.equals(u.getDepartmentEntity().getManager().getId(), u.getId())) {
                lineMgrId = u.getDepartmentEntity().getManager().getId();
            } else {
                Branch effBranch = support.resolveEffectiveBranch(u);
                if (effBranch != null && effBranch.getManager() != null
                        && !Objects.equals(effBranch.getManager().getId(), u.getId())) {
                    lineMgrId = effBranch.getManager().getId();
                }
            }
            if (lineMgrId != null) {
                String mgrNodeId = OrgGraphSnapshot.userNodeId(lineMgrId);
                if (nodes.containsKey(mgrNodeId)) {
                    edges.add(new GraphEdge(uId, OrgGraphSnapshot.REL_REPORTS_TO, mgrNodeId, "Quản lý trực tiếp"));
                }
            }
        }

        // 6. SHIFT catalog nodes
        for (Shift s : shifts) {
            if (s == null || s.getId() == null) continue;
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("code", s.getShiftCode());
            if (s.getStartTime() != null) props.put("startTime", s.getStartTime().format(ChatbotQuerySupport.TIME_FMT));
            if (s.getEndTime() != null) props.put("endTime", s.getEndTime().format(ChatbotQuerySupport.TIME_FMT));
            nodes.put(OrgGraphSnapshot.shiftNodeId(s.getId()),
                    new GraphNode(OrgGraphSnapshot.shiftNodeId(s.getId()), OrgGraphSnapshot.TYPE_SHIFT, s.getId(), s.getShiftName(), props));
        }

        // 7. POLICY catalog nodes + clause-level lifecycle & AMENDS edges
        buildPolicyGraphNodes(nodes, edges);

        return new OrgGraphSnapshot(nodes, edges, builtAtMs);
    }

    private void buildPolicyGraphNodes(Map<String, GraphNode> nodes, List<GraphEdge> edges) {
        List<Policy> policies = policyRepository != null ? policyRepository.findAll() : List.of();
        if (policies == null || policies.isEmpty()) {
            return;
        }
        java.time.LocalDate today = java.time.LocalDate.now();
        String activeProvider = (embeddingClientFactory != null && embeddingClientFactory.getClient() != null)
                ? embeddingClientFactory.getClient().getProviderName()
                : null;

        Map<Long, Policy> policyById = new LinkedHashMap<>();
        for (Policy p : policies) {
            if (p == null || p.getId() == null || !Boolean.TRUE.equals(p.getIsActive())) continue;
            if (p.getEffectiveFrom() != null && p.getEffectiveFrom().isAfter(today)) continue;
            if (p.getEffectiveTo() != null && p.getEffectiveTo().isBefore(today)) continue;
            policyById.put(p.getId(), p);
        }
        if (policyById.isEmpty()) {
            return;
        }

        if (policyChunkRepository == null) {
            for (Policy p : policyById.values()) {
                Map<String, Object> props = new LinkedHashMap<>();
                if (p.getCategory() != null) props.put("category", p.getCategory());
                if (p.getEffectiveFrom() != null) props.put("effectiveFrom", p.getEffectiveFrom().toString());
                if (p.getEffectiveTo() != null) props.put("effectiveTo", p.getEffectiveTo().toString());
                if (p.getVisibility() != null) props.put("visibility", p.getVisibility().name());
                props.put("lifecycleStatus", "ACTIVE_FULL");
                nodes.put(OrgGraphSnapshot.policyNodeId(p.getId()),
                        new GraphNode(OrgGraphSnapshot.policyNodeId(p.getId()), OrgGraphSnapshot.TYPE_POLICY, p.getId(), p.getTitle(), props));
            }
            return;
        }

        Map<Long, List<com.attendance.module.chatbot.model.PolicyKnowledgeChunk>> chunksByPolicy = new LinkedHashMap<>();
        Map<Long, com.attendance.module.chatbot.model.PolicyKnowledgeChunk> chunkById = new LinkedHashMap<>();
        for (Policy p : policyById.values()) {
            List<com.attendance.module.chatbot.model.PolicyKnowledgeChunk> allForPolicy =
                    policyChunkRepository.findByPolicyId(p.getId());
            if (allForPolicy == null || allForPolicy.isEmpty()) {
                chunksByPolicy.put(p.getId(), List.of());
                continue;
            }
            List<com.attendance.module.chatbot.model.PolicyKnowledgeChunk> filtered = allForPolicy;
            if (activeProvider != null) {
                List<com.attendance.module.chatbot.model.PolicyKnowledgeChunk> byProvider = allForPolicy.stream()
                        .filter(c -> c != null && activeProvider.equalsIgnoreCase(c.getEmbeddingProvider()))
                        .toList();
                if (!byProvider.isEmpty()) {
                    filtered = byProvider;
                }
            }
            // Chỉ lấy các chunk đang ACTIVE hoặc các chunk đã ARCHIVED thông qua con trỏ supersededByChunkId
            List<com.attendance.module.chatbot.model.PolicyKnowledgeChunk> relevant = filtered.stream()
                    .filter(c -> c != null && (Boolean.TRUE.equals(c.getIsActive()) || c.getSupersededByChunkId() != null))
                    .toList();
            if (relevant.isEmpty()) {
                relevant = filtered;
            }
            chunksByPolicy.put(p.getId(), relevant);
            for (com.attendance.module.chatbot.model.PolicyKnowledgeChunk c : relevant) {
                if (c.getId() != null) {
                    chunkById.put(c.getId(), c);
                }
            }
        }

        Set<Long> completelySupersededPolicyIds = new LinkedHashSet<>();
        Map<Long, List<String>> activeClauseTitlesByPolicy = new LinkedHashMap<>();
        Map<Long, List<String>> supersededClauseTitlesByPolicy = new LinkedHashMap<>();

        for (Policy p : policyById.values()) {
            List<com.attendance.module.chatbot.model.PolicyKnowledgeChunk> pChunks =
                    chunksByPolicy.getOrDefault(p.getId(), List.of());
            if (pChunks.isEmpty()) {
                activeClauseTitlesByPolicy.put(p.getId(), List.of());
                supersededClauseTitlesByPolicy.put(p.getId(), List.of());
                continue;
            }
            List<String> activeTitles = new ArrayList<>();
            List<String> supersededTitles = new ArrayList<>();
            for (com.attendance.module.chatbot.model.PolicyKnowledgeChunk c : pChunks) {
                if (Boolean.TRUE.equals(c.getIsActive())) {
                    activeTitles.add(c.getTitle());
                } else {
                    supersededTitles.add(c.getTitle());
                }
            }
            if (activeTitles.isEmpty()) {
                completelySupersededPolicyIds.add(p.getId());
            } else {
                activeClauseTitlesByPolicy.put(p.getId(), activeTitles);
                supersededClauseTitlesByPolicy.put(p.getId(), supersededTitles);
            }
        }

        // Xác định quan hệ sửa đổi/thay thế giữa các Policy dựa trên con trỏ supersededByChunkId
        Map<Long, Set<Long>> amendsTargetsByNewPolicy = new LinkedHashMap<>();
        Map<Long, List<String>> completelyReplacedTitlesByNewPolicy = new LinkedHashMap<>();

        for (Policy oldP : policyById.values()) {
            List<com.attendance.module.chatbot.model.PolicyKnowledgeChunk> pChunks =
                    chunksByPolicy.getOrDefault(oldP.getId(), List.of());
            for (com.attendance.module.chatbot.model.PolicyKnowledgeChunk oc : pChunks) {
                if (oc.getSupersededByChunkId() == null) continue;
                com.attendance.module.chatbot.model.PolicyKnowledgeChunk targetChunk = chunkById.get(oc.getSupersededByChunkId());
                if (targetChunk == null || targetChunk.getPolicy() == null || targetChunk.getPolicy().getId() == null) continue;
                Long newPid = targetChunk.getPolicy().getId();
                if (Objects.equals(newPid, oldP.getId())) continue;

                if (completelySupersededPolicyIds.contains(oldP.getId())) {
                    String label = oldP.getTitle() + (oldP.getEffectiveFrom() != null ? " (Hiệu lực " + oldP.getEffectiveFrom() + " — Đã hết hiệu lực do bị thay thế toàn bộ)" : " (Đã bị thay thế toàn bộ)");
                    List<String> list = completelyReplacedTitlesByNewPolicy.computeIfAbsent(newPid, k -> new ArrayList<>());
                    if (!list.contains(label)) {
                        list.add(label);
                    }
                } else {
                    amendsTargetsByNewPolicy.computeIfAbsent(newPid, k -> new LinkedHashSet<>()).add(oldP.getId());
                }
            }
        }

        for (Policy p : policyById.values()) {
            if (completelySupersededPolicyIds.contains(p.getId())) {
                // Văn bản cũ đã bị thay thế 100% điều khoản -> không tạo nút POLICY hiện hành
                continue;
            }
            List<String> activeClauses = activeClauseTitlesByPolicy.getOrDefault(p.getId(), List.of());
            List<String> supersededClauses = supersededClauseTitlesByPolicy.getOrDefault(p.getId(), List.of());
            boolean amendsAnother = amendsTargetsByNewPolicy.containsKey(p.getId());

            Map<String, Object> props = new LinkedHashMap<>();
            if (p.getCategory() != null) props.put("category", p.getCategory());
            if (p.getEffectiveFrom() != null) props.put("effectiveFrom", p.getEffectiveFrom().toString());
            if (p.getEffectiveTo() != null) props.put("effectiveTo", p.getEffectiveTo().toString());
            if (p.getVisibility() != null) props.put("visibility", p.getVisibility().name());

            String lifecycleStatus;
            if (!supersededClauses.isEmpty()) {
                lifecycleStatus = "PARTIALLY_AMENDED";
            } else if (amendsAnother) {
                lifecycleStatus = "ACTIVE_AMENDMENT";
            } else {
                lifecycleStatus = "ACTIVE_FULL";
            }
            props.put("lifecycleStatus", lifecycleStatus);

            if (!activeClauses.isEmpty()) {
                props.put("activeClauseCount", activeClauses.size());
                props.put("activeClauses", activeClauses);
            }
            if (!supersededClauses.isEmpty()) {
                props.put("supersededClauseCount", supersededClauses.size());
                props.put("supersededClauses", supersededClauses);
            }
            List<String> replacedCompletely = completelyReplacedTitlesByNewPolicy.get(p.getId());
            if (replacedCompletely != null && !replacedCompletely.isEmpty()) {
                props.put("replacesCompletely", replacedCompletely);
            }

            nodes.put(OrgGraphSnapshot.policyNodeId(p.getId()),
                    new GraphNode(OrgGraphSnapshot.policyNodeId(p.getId()), OrgGraphSnapshot.TYPE_POLICY, p.getId(), p.getTitle(), props));
        }

        // Dựng cạnh POLICY:new --[AMENDS]--> POLICY:old
        for (Map.Entry<Long, Set<Long>> entry : amendsTargetsByNewPolicy.entrySet()) {
            String fromNodeId = OrgGraphSnapshot.policyNodeId(entry.getKey());
            if (!nodes.containsKey(fromNodeId)) continue;
            for (Long oldPid : entry.getValue()) {
                String toNodeId = OrgGraphSnapshot.policyNodeId(oldPid);
                if (nodes.containsKey(toNodeId)) {
                    edges.add(new GraphEdge(fromNodeId, OrgGraphSnapshot.REL_AMENDS, toNodeId, "Sửa đổi, bổ sung điều khoản quy chế"));
                }
            }
        }
    }

    // ==================== 3-TIER SEARCH ====================

    public List<GraphNode> searchNodes(OrgGraphSnapshot snap, String type, String query) {
        String normType = normalizeType(type);
        String q = support.asString(query);

        // Tier 1: Exact Node ID O(1)
        if (q != null && q.contains(":")) {
            GraphNode exact = snap.getNode(q.toUpperCase(Locale.ROOT));
            if (exact != null && (normType == null || exact.type().equals(normType))) {
                return List.of(exact);
            }
        }

        Collection<GraphNode> pool = normType != null ? snap.getNodesByType(normType) : snap.allNodes();
        if (q == null) {
            return new ArrayList<>(pool);
        }

        // Tier 2: Ranked Vietnamese folded match
        String foldedQ = support.fold(q);
        record Scored(GraphNode node, int score) {}
        List<Scored> scored = new ArrayList<>();
        for (GraphNode node : pool) {
            int score = scoreNodeMatch(node, foldedQ);
            if (score > 0) {
                scored.add(new Scored(node, score));
            }
        }
        if (!scored.isEmpty()) {
            scored.sort(Comparator.comparingInt(Scored::score).reversed());
            int topScore = scored.get(0).score();
            return scored.stream()
                    .filter(s -> s.score() >= topScore - 20)
                    .map(Scored::node)
                    .toList();
        }

        // Tier 3: Alias fallback via EntitySchemaRegistry
        if (normType == null || OrgGraphSnapshot.TYPE_DEPARTMENT.equals(normType)) {
            var alias = support.findSchemaAlias(EntityType.DEPARTMENT, q);
            if (alias.isPresent()) {
                GraphNode n = snap.getNode(OrgGraphSnapshot.deptNodeId(alias.get().id()));
                if (n != null) return List.of(n);
            }
        }
        if (normType == null || OrgGraphSnapshot.TYPE_BRANCH.equals(normType)) {
            var alias = support.findSchemaAlias(EntityType.BRANCH, q);
            if (alias.isPresent()) {
                GraphNode n = snap.getNode(OrgGraphSnapshot.branchNodeId(alias.get().id()));
                if (n != null) return List.of(n);
            }
        }
        return List.of();
    }

    private int scoreNodeMatch(GraphNode node, String foldedQ) {
        if (foldedQ.isEmpty()) return 10;
        String label = support.fold(node.label());
        String code = support.fold(node.props().get("code") != null ? String.valueOf(node.props().get("code")) : null);
        String email = support.fold(node.props().get("email") != null ? String.valueOf(node.props().get("email")) : null);

        if (label.equals(foldedQ) || (!code.isEmpty() && code.equals(foldedQ)) || (!email.isEmpty() && email.equals(foldedQ))) {
            return 100;
        }
        if (label.contains(foldedQ) || foldedQ.contains(label) || (!email.isEmpty() && email.contains(foldedQ))) {
            return 80;
        }
        if (OrgGraphSnapshot.TYPE_DEPARTMENT.equals(node.type())) {
            String core = label.replaceAll("^(?:phong|ban|bo phan)\\s+", "").trim();
            if (core.length() >= 3 && foldedQ.contains(core)) return 75;
        }
        if (OrgGraphSnapshot.TYPE_BRANCH.equals(node.type())
                && Boolean.TRUE.equals(node.props().get("isHeadquarters"))
                && (foldedQ.contains("tru so") || foldedQ.equals("tsc"))) {
            return 80;
        }
        if (OrgGraphSnapshot.TYPE_JOB_TITLE.equals(node.type())) {
            boolean isMgr = Boolean.TRUE.equals(node.props().get("isManager"));
            boolean isDir = Boolean.TRUE.equals(node.props().get("isDirector"));
            if ((foldedQ.contains("truong phong") || foldedQ.contains("quan ly") || foldedQ.contains("lanh dao")) && isMgr) return 60;
            if ((foldedQ.contains("giam doc") || foldedQ.contains("lanh dao")) && isDir) return 60;
        }
        return 0;
    }

    // ==================== INTERSECTION FILTER ====================

    public List<GraphNode> filterNodes(OrgGraphSnapshot snap, String type, String branchName, String departmentName, String jobTitle) {
        String normType = normalizeType(type);
        Set<String> allowedIds = null;

        if (branchName != null) {
            List<GraphNode> branches = searchNodes(snap, OrgGraphSnapshot.TYPE_BRANCH, branchName);
            if (branches.isEmpty()) return List.of();
            Set<String> inBranch = new LinkedHashSet<>();
            for (GraphNode b : branches) {
                for (GraphEdge e : snap.getInEdges(b.id())) {
                    if (OrgGraphSnapshot.REL_BELONGS_TO.equals(e.relation())
                            || OrgGraphSnapshot.REL_ASSIGNED_BRANCH.equals(e.relation())
                            || OrgGraphSnapshot.REL_MANAGES.equals(e.relation())) {
                        inBranch.add(e.fromId());
                    }
                }
            }
            allowedIds = inBranch;
        }

        if (departmentName != null) {
            List<GraphNode> depts = searchNodes(snap, OrgGraphSnapshot.TYPE_DEPARTMENT, departmentName);
            if (depts.isEmpty()) return List.of();
            Set<String> inDept = new LinkedHashSet<>();
            for (GraphNode d : depts) {
                for (GraphEdge e : snap.getInEdges(d.id())) {
                    if (OrgGraphSnapshot.REL_MEMBER_OF.equals(e.relation())
                            || OrgGraphSnapshot.REL_MANAGES.equals(e.relation())) {
                        inDept.add(e.fromId());
                    }
                }
            }
            if (allowedIds == null) allowedIds = inDept;
            else allowedIds.retainAll(inDept);
        }

        if (jobTitle != null) {
            List<GraphNode> titles = searchNodes(snap, OrgGraphSnapshot.TYPE_JOB_TITLE, jobTitle);
            if (titles.isEmpty()) return List.of();
            Set<String> withTitle = new LinkedHashSet<>();
            for (GraphNode t : titles) {
                for (GraphEdge e : snap.getInEdges(t.id())) {
                    if (OrgGraphSnapshot.REL_HAS_TITLE.equals(e.relation())) {
                        withTitle.add(e.fromId());
                    }
                }
            }
            if (allowedIds == null) allowedIds = withTitle;
            else allowedIds.retainAll(withTitle);
        }

        if (allowedIds == null) {
            return normType != null ? snap.getNodesByType(normType) : new ArrayList<>(snap.allNodes());
        }

        List<GraphNode> out = new ArrayList<>();
        for (String id : allowedIds) {
            GraphNode n = snap.getNode(id);
            if (n != null && (normType == null || n.type().equals(normType))) {
                out.add(n);
            }
        }
        return out;
    }

    // ==================== INSPECT NODE + SATELLITES ====================

    public Map<String, Object> inspectNode(OrgGraphSnapshot snap, GraphNode node) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("nodeId", node.id());
        out.put("type", node.type());
        if (node.entityId() != null) out.put("entityId", node.entityId());
        out.put("name", node.label());
        out.putAll(node.props());

        if (OrgGraphSnapshot.TYPE_USER.equals(node.type())) {
            out.put("scopedRole", buildScopedRole(snap, node));
        }

        List<Map<String, Object>> outgoing = new ArrayList<>();
        for (GraphEdge e : snap.getOutEdges(node.id())) {
            GraphNode target = snap.getNode(e.toId());
            if (target == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("relation", e.relation());
            row.put("targetNodeId", target.id());
            row.put("targetType", target.type());
            row.put("targetName", target.label());
            if (target.props().get("email") != null) row.put("targetEmail", target.props().get("email"));
            if (e.note() != null) row.put("note", e.note());
            outgoing.add(row);
        }
        if (!outgoing.isEmpty()) out.put("outgoing", outgoing);

        Map<String, List<Map<String, Object>>> incomingGrouped = new LinkedHashMap<>();
        for (GraphEdge e : snap.getInEdges(node.id())) {
            GraphNode src = snap.getNode(e.fromId());
            if (src == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("nodeId", src.id());
            row.put("name", src.label());
            if (src.props().get("email") != null) row.put("email", src.props().get("email"));
            if (src.props().get("description") != null) row.put("description", src.props().get("description"));
            if (OrgGraphSnapshot.TYPE_USER.equals(src.type())) {
                row.put("scopedRole", buildScopedRole(snap, src));
            }
            if (OrgGraphSnapshot.TYPE_DEPARTMENT.equals(src.type())) {
                long memberCount = snap.getInEdges(src.id()).stream()
                        .filter(me -> OrgGraphSnapshot.REL_MEMBER_OF.equals(me.relation())).count();
                row.put("memberCount", memberCount);
            }
            incomingGrouped.computeIfAbsent(e.relation(), k -> new ArrayList<>()).add(row);
        }
        if (!incomingGrouped.isEmpty()) out.put("incoming", incomingGrouped);

        return out;
    }

    public String buildScopedRole(OrgGraphSnapshot snap, GraphNode userNode) {
        String title = userNode.props().get("jobTitle") != null ? String.valueOf(userNode.props().get("jobTitle")) : "Nhân sự";
        List<String> managedNames = new ArrayList<>();
        String deptName = null;
        String branchName = null;
        for (GraphEdge e : snap.getOutEdges(userNode.id())) {
            GraphNode t = snap.getNode(e.toId());
            if (t == null) continue;
            if (OrgGraphSnapshot.REL_MANAGES.equals(e.relation())) managedNames.add(t.label());
            if (OrgGraphSnapshot.REL_MEMBER_OF.equals(e.relation())) deptName = t.label();
            if (OrgGraphSnapshot.REL_ASSIGNED_BRANCH.equals(e.relation())) branchName = t.label();
        }
        StringBuilder sb = new StringBuilder(title);
        if (!managedNames.isEmpty()) {
            sb.append(" — phụ trách ").append(String.join(", ", managedNames));
        } else if (deptName != null) {
            sb.append(" — ").append(deptName);
        }
        if (branchName != null && !sb.toString().contains(branchName)) {
            sb.append(" (").append(branchName).append(")");
        }
        return sb.toString();
    }

    // ==================== BFS TRACE RELATION ====================

    public Map<String, Object> traceRelation(OrgGraphSnapshot snap, GraphNode from, GraphNode to) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("from", Map.of("nodeId", from.id(), "type", from.type(), "name", from.label(),
                "summary", OrgGraphSnapshot.TYPE_USER.equals(from.type()) ? buildScopedRole(snap, from) : from.label()));
        out.put("to", Map.of("nodeId", to.id(), "type", to.type(), "name", to.label(),
                "summary", OrgGraphSnapshot.TYPE_USER.equals(to.type()) ? buildScopedRole(snap, to) : to.label()));

        if (OrgGraphSnapshot.TYPE_USER.equals(from.type()) && OrgGraphSnapshot.TYPE_USER.equals(to.type())) {
            boolean isDirectLineManager = snap.getOutEdges(from.id()).stream()
                    .anyMatch(e -> OrgGraphSnapshot.REL_REPORTS_TO.equals(e.relation()) && to.id().equals(e.toId()));
            out.put("isDirectLineManager", isDirectLineManager);

            GraphNode actualMgr = snap.getOutEdges(from.id()).stream()
                    .filter(e -> OrgGraphSnapshot.REL_REPORTS_TO.equals(e.relation()))
                    .map(e -> snap.getNode(e.toId()))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);

            if (actualMgr != null) {
                Map<String, Object> mgrMap = new LinkedHashMap<>();
                mgrMap.put("nodeId", actualMgr.id());
                mgrMap.put("name", actualMgr.label());
                if (actualMgr.props().get("email") != null) mgrMap.put("email", actualMgr.props().get("email"));
                mgrMap.put("scopedRole", buildScopedRole(snap, actualMgr));
                out.put("actualLineManagerOfFrom", mgrMap);
            }

            if (isDirectLineManager) {
                out.put("approvalAuthority", String.format(
                        "%s LÀ quản lý trực tiếp của %s và có thẩm quyền tiếp nhận/duyệt đơn xin nghỉ.",
                        to.label(), from.label()));
            } else if (actualMgr != null) {
                String mgrEmail = actualMgr.props().get("email") != null ? " (" + actualMgr.props().get("email") + ")" : "";
                out.put("approvalAuthority", String.format(
                        "KHÔNG: %s KHÔNG phải quản lý trực tiếp của %s nên KHÔNG liên hệ người này để xin nghỉ/duyệt đơn. Quản lý trực tiếp thực sự là %s%s.",
                        to.label(), from.label(), actualMgr.label(), mgrEmail));
            } else {
                out.put("approvalAuthority", String.format(
                        "KHÔNG: %s KHÔNG phải quản lý trực tiếp của %s.",
                        to.label(), from.label()));
            }

            String fromDept = firstTargetId(snap, from.id(), OrgGraphSnapshot.REL_MEMBER_OF);
            String toDept = firstTargetId(snap, to.id(), OrgGraphSnapshot.REL_MEMBER_OF);
            String fromBranch = firstTargetId(snap, from.id(), OrgGraphSnapshot.REL_ASSIGNED_BRANCH);
            String toBranch = firstTargetId(snap, to.id(), OrgGraphSnapshot.REL_ASSIGNED_BRANCH);
            out.put("sameDepartment", fromDept != null && fromDept.equals(toDept));
            out.put("sameBranch", fromBranch != null && fromBranch.equals(toBranch));
        }

        List<String> pathSteps = bfsShortestPath(snap, from.id(), to.id(), 5);
        out.put("connected", !pathSteps.isEmpty() || from.id().equals(to.id()));
        out.put("path", pathSteps);
        return out;
    }

    private List<String> bfsShortestPath(OrgGraphSnapshot snap, String startId, String goalId, int maxHops) {
        if (startId.equals(goalId)) return List.of(startId);
        record Step(String prevNode, String description) {}
        Map<String, Step> visited = new HashMap<>();
        Queue<String> queue = new ArrayDeque<>();
        Map<String, Integer> depth = new HashMap<>();
        visited.put(startId, new Step(null, null));
        depth.put(startId, 0);
        queue.add(startId);

        while (!queue.isEmpty()) {
            String cur = queue.poll();
            int d = depth.get(cur);
            if (d >= maxHops) continue;

            for (GraphEdge e : snap.getOutEdges(cur)) {
                if (OrgGraphSnapshot.REL_HAS_TITLE.equals(e.relation())) continue;
                if (!visited.containsKey(e.toId())) {
                    GraphNode src = snap.getNode(cur);
                    GraphNode dst = snap.getNode(e.toId());
                    String desc = String.format("%s (%s) --[%s]--> %s (%s)",
                            cur, src != null ? src.label() : cur, e.relation(), e.toId(), dst != null ? dst.label() : e.toId());
                    visited.put(e.toId(), new Step(cur, desc));
                    depth.put(e.toId(), d + 1);
                    if (e.toId().equals(goalId)) return reconstruct(visited, goalId);
                    queue.add(e.toId());
                }
            }
            for (GraphEdge e : snap.getInEdges(cur)) {
                if (OrgGraphSnapshot.REL_HAS_TITLE.equals(e.relation())) continue;
                if (!visited.containsKey(e.fromId())) {
                    GraphNode src = snap.getNode(e.fromId());
                    GraphNode dst = snap.getNode(cur);
                    String desc = String.format("%s (%s) <--[%s]-- %s (%s)",
                            cur, dst != null ? dst.label() : cur, e.relation(), e.fromId(), src != null ? src.label() : e.fromId());
                    visited.put(e.fromId(), new Step(cur, desc));
                    depth.put(e.fromId(), d + 1);
                    if (e.fromId().equals(goalId)) return reconstruct(visited, goalId);
                    queue.add(e.fromId());
                }
            }
        }
        return List.of();
    }

    private <T> List<String> reconstruct(Map<String, ?> visited, String goalId) {
        // Reconstruct path descriptions from goal back to start
        LinkedList<String> steps = new LinkedList<>();
        String cur = goalId;
        while (cur != null) {
            Object raw = visited.get(cur);
            if (raw == null) break;
            try {
                var prevMethod = raw.getClass().getDeclaredMethod("prevNode");
                var descMethod = raw.getClass().getDeclaredMethod("description");
                prevMethod.setAccessible(true);
                descMethod.setAccessible(true);
                String desc = (String) descMethod.invoke(raw);
                String prev = (String) prevMethod.invoke(raw);
                if (desc != null) steps.addFirst(desc);
                cur = prev;
            } catch (Exception e) {
                break;
            }
        }
        return steps;
    }

    private String firstTargetId(OrgGraphSnapshot snap, String nodeId, String relation) {
        for (GraphEdge e : snap.getOutEdges(nodeId)) {
            if (relation.equals(e.relation())) return e.toId();
        }
        return null;
    }

    // ==================== EGO-SUBGRAPH FOR PROMPT ====================

    public String renderEgoSubgraphForPrompt(Long currentUserId) {
        if (currentUserId == null) return "";
        OrgGraphSnapshot snap = getSnapshot();
        GraphNode me = snap.getNode(OrgGraphSnapshot.userNodeId(currentUserId));
        if (me == null) return "";

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("- %s (%s) | %s\n", me.id(), me.label(), buildScopedRole(snap, me)));
        for (GraphEdge e : snap.getOutEdges(me.id())) {
            if (OrgGraphSnapshot.REL_HAS_TITLE.equals(e.relation())) continue;
            GraphNode t = snap.getNode(e.toId());
            if (t == null) continue;
            String extra = t.props().get("email") != null ? " <" + t.props().get("email") + ">" : "";
            sb.append(String.format("- %s --[%s]--> %s (%s%s)\n", me.id(), e.relation(), t.id(), t.label(), extra));
            if (OrgGraphSnapshot.REL_ASSIGNED_BRANCH.equals(e.relation())) {
                for (GraphEdge be : snap.getInEdges(t.id())) {
                    if (OrgGraphSnapshot.REL_MANAGES.equals(be.relation())) {
                        GraphNode bMgr = snap.getNode(be.fromId());
                        if (bMgr != null) {
                            sb.append(String.format("- %s --[MANAGES]--> %s (%s)\n", bMgr.id(), t.id(), t.label()));
                        }
                    }
                }
            }
        }
        return sb.toString().trim();
    }

    private String normalizeType(String raw) {
        String s = support.asString(raw);
        if (s == null) return null;
        return switch (s.toUpperCase(Locale.ROOT)) {
            case "BRANCH" -> OrgGraphSnapshot.TYPE_BRANCH;
            case "DEPARTMENT", "DEPT" -> OrgGraphSnapshot.TYPE_DEPARTMENT;
            case "USER", "EMPLOYEE" -> OrgGraphSnapshot.TYPE_USER;
            case "JOB_TITLE", "TITLE" -> OrgGraphSnapshot.TYPE_JOB_TITLE;
            case "SHIFT" -> OrgGraphSnapshot.TYPE_SHIFT;
            case "POLICY", "POLICIES", "QUY_CHE", "CHINH_SACH" -> OrgGraphSnapshot.TYPE_POLICY;
            default -> s.toUpperCase(Locale.ROOT);
        };
    }
}
