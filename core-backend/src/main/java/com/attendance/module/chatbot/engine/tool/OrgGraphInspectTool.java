package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphEdge;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphNode;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Tool MCP-style #1: Đọc & duyệt Đồ thị Tri thức Tổ chức ({@link OrgGraphSnapshot}).
 * Cho phép liệt kê theo loại, soi 1 đỉnh kèm toàn bộ vệ tinh ({@code outgoing}/{@code incoming})
 * hoặc lọc giao tập đỉnh theo chi nhánh / phòng ban / chức danh.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrgGraphInspectTool implements ChatbotTool {

    public static final String TOOL_NAME = "org_graph_inspect";

    private final OrganizationGraphService graphService;
    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Autowired(required = false)
    private PolicyKnowledgeChunkRepository policyKnowledgeChunkRepository;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("type", Map.of(
                "type", "string",
                "enum", List.of("BRANCH", "DEPARTMENT", "USER", "JOB_TITLE", "SHIFT", "POLICY"),
                "description", "Loại đỉnh trên đồ thị: BRANCH (chi nhánh), DEPARTMENT (phòng ban), USER (nhân sự), JOB_TITLE (chức danh), SHIFT (danh mục ca làm việc), POLICY (danh mục các văn bản quy chế/chính sách hiện hành của công ty — dùng khi hỏi số lượng hoặc danh sách quy chế/chính sách)."
        ));
        props.put("nodeId", Map.of(
                "type", "string",
                "description", "ID đỉnh có tiền tố loại (vd: 'BRANCH:4', 'DEPT:5', 'USER:3', 'TITLE:MANAGER'). Chỉ dùng khi ngữ cảnh/bước trước đã cung cấp đúng nodeId."
        ));
        props.put("name", Map.of(
                "type", "string",
                "description", "Tên, mã hoặc email của chi nhánh / phòng ban / nhân sự / chức danh cần tìm (ưu tiên dùng khi câu hỏi nêu rõ tên)."
        ));
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi soi đỉnh của chính người đang trò chuyện."
        ));
        props.put("branchName", Map.of(
                "type", "string",
                "description", "Lọc các đỉnh thuộc chi nhánh này (vd: 'Chi nhánh Hà Nội', 'Trụ sở chính')."
        ));
        props.put("departmentName", Map.of(
                "type", "string",
                "description", "Lọc nhân sự thuộc phòng ban này (vd: 'Phòng Nhân sự')."
        ));
        props.put("jobTitle", Map.of(
                "type", "string",
                "description", "Lọc nhân sự có chức danh này (vd: 'Trưởng phòng', 'Giám đốc Chi nhánh')."
        ));
        props.put("documentType", Map.of(
                "type", "string",
                "enum", List.of("ALL", "POLICY", "ANNOUNCEMENT"),
                "description", "Chỉ dùng khi type=POLICY: lọc theo loại văn bản (POLICY=Quy chế dài hạn, ANNOUNCEMENT=Thông báo lịch lễ/làm bù/sự kiện)."
        ));
        props.put("month", Map.of(
                "type", "integer",
                "description", "Chỉ dùng khi type=POLICY: lọc văn bản/thông báo có hiệu lực trong tháng (1..12)."
        ));
        props.put("year", Map.of(
                "type", "integer",
                "description", "Chỉ dùng khi type=POLICY: lọc văn bản/thông báo có hiệu lực trong năm (vd 2026)."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Đọc Đồ thị Hệ thống (Chi nhánh, Phòng ban, Nhân sự, Chức danh, Ca chuẩn, Danh mục Quy chế/Chính sách). Trả về số lượng thống kê (matchedNodeCount) và từng đỉnh kèm đầy đủ vệ tinh quan hệ.",
                Map.of(
                        "type", "object",
                        "properties", props
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        User currentUser = context.getCurrentUser();
        OrgGraphSnapshot snap = graphService.getSnapshot();

        String type = support.asString(args.get("type"));
        String nodeId = support.asString(args.get("nodeId"));
        String name = support.asString(args.get("name"));
        boolean self = support.asBoolean(args.get("self"));
        String branchName = support.asString(args.get("branchName"));
        String departmentName = support.asString(args.get("departmentName"));
        String jobTitle = support.asString(args.get("jobTitle"));
        String documentTypeFilter = support.asString(args.get("documentType"));
        Integer monthFilter = support.parsePositiveInt(args.get("month"));
        Integer yearFilter = support.parsePositiveInt(args.get("year"));

        log.info("[TOOL:org_graph_inspect] type={} nodeId={} name={} self={} branchName={} deptName={} jobTitle={} docType={} month={} year={}",
                type, nodeId, name, self, branchName, departmentName, jobTitle, documentTypeFilter, monthFilter, yearFilter);

        if ("POLICY".equalsIgnoreCase(type) && policyRepository != null) {
            return inspectPoliciesFromDb(context, nodeId, name, documentTypeFilter, monthFilter, yearFilter);
        }

        List<GraphNode> matched;
        if (self && currentUser != null && currentUser.getId() != null) {
            GraphNode me = snap.getNode(OrgGraphSnapshot.userNodeId(currentUser.getId()));
            matched = me != null ? List.of(me) : List.of();
        } else if (nodeId != null && name == null) {
            GraphNode byId = snap.getNode(nodeId.toUpperCase(Locale.ROOT));
            matched = byId != null ? List.of(byId) : List.of();
        } else if (branchName != null || departmentName != null || jobTitle != null) {
            List<GraphNode> filtered = graphService.filterNodes(snap, type, branchName, departmentName, jobTitle);
            if (name != null) {
                Set<String> byName = new HashSet<>();
                graphService.searchNodes(snap, type, name).forEach(n -> byName.add(n.id()));
                matched = filtered.stream().filter(n -> byName.contains(n.id())).toList();
            } else {
                matched = filtered;
            }
        } else {
            matched = graphService.searchNodes(snap, type, name);
        }

        Set<Long> authorizedPolicyIds = context.getAuthorizedPolicyIds();
        Map<Long, Policy> policyById = Collections.emptyMap();
        if ("POLICY".equalsIgnoreCase(type) && policyRepository != null) {
            policyById = new HashMap<>();
            for (Policy p : policyRepository.findAll()) {
                if (p != null && p.getId() != null) {
                    policyById.put(p.getId(), p);
                }
            }
        }
        List<Map<String, Object>> nodesOut = new ArrayList<>(matched.size());
        List<EntityRef> refs = new ArrayList<>();
        for (GraphNode node : matched) {
            if (OrgGraphSnapshot.TYPE_POLICY.equals(node.type())
                    && authorizedPolicyIds != null && !authorizedPolicyIds.isEmpty()
                    && (node.entityId() == null || !authorizedPolicyIds.contains(node.entityId()))) {
                continue;
            }
            Policy pEntity = OrgGraphSnapshot.TYPE_POLICY.equals(node.type()) && node.entityId() != null
                    ? policyById.get(node.entityId())
                    : null;
            if (pEntity != null) {
                PolicyDocumentType dt = pEntity.getDocumentType() != null ? pEntity.getDocumentType() : PolicyDocumentType.POLICY;
                if (documentTypeFilter != null && !"ALL".equalsIgnoreCase(documentTypeFilter)
                        && !dt.name().equalsIgnoreCase(documentTypeFilter)) {
                    continue;
                }
                if (monthFilter != null && yearFilter != null && pEntity.getEffectiveFrom() != null) {
                    if (pEntity.getEffectiveFrom().getMonthValue() != monthFilter
                            || pEntity.getEffectiveFrom().getYear() != yearFilter) {
                        continue;
                    }
                }
            }
            Map<String, Object> inspected = graphService.inspectNode(snap, node);
            if (pEntity != null) {
                PolicyDocumentType dt = pEntity.getDocumentType() != null ? pEntity.getDocumentType() : PolicyDocumentType.POLICY;
                inspected.put("documentType", dt.name());
                if (pEntity.getEffectiveFrom() != null) inspected.put("effectiveFrom", pEntity.getEffectiveFrom().toString());
                if (pEntity.getEffectiveTo() != null) inspected.put("effectiveTo", pEntity.getEffectiveTo().toString());
                if (pEntity.getContent() != null && !pEntity.getContent().isBlank()) {
                    String content = pEntity.getContent().trim();
                    inspected.put("content", content.length() > 600 ? content.substring(0, 600) + "..." : content);
                }
            }
            if (OrgGraphSnapshot.TYPE_USER.equals(node.type())
                    && node.entityId() != null
                    && support.canAccessPrivateUser(node.entityId(), currentUser, "user:read")
                    && userRepository != null) {
                userRepository.findById(node.entityId()).ifPresent(u -> {
                    if (u.getEmployeeCode() != null) inspected.put("employeeCode", u.getEmployeeCode());
                    if (u.getBankName() != null) inspected.put("bankName", u.getBankName());
                });
            }
            nodesOut.add(inspected);
            EntityRef ref = toEntityRef(node);
            if (ref != null) refs.add(ref);
        }

        recordGraphMemory(snap, currentUser, matched, refs);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", nodesOut.isEmpty() ? "EMPTY" : "OK");
        out.put("matchedNodeCount", nodesOut.size());
        if ("POLICY".equalsIgnoreCase(type) && !nodesOut.isEmpty()) {
            Set<String> activeCategories = new LinkedHashSet<>();
            List<String> completelyReplaced = new ArrayList<>();
            for (Map<String, Object> pNode : nodesOut) {
                Object cat = pNode.get("category");
                if (cat != null && !String.valueOf(cat).isBlank()) {
                    activeCategories.add(String.valueOf(cat).trim());
                }
                Object rep = pNode.get("replacesCompletely");
                if (rep instanceof Collection<?> c) {
                    for (Object item : c) {
                        if (item != null && !completelyReplaced.contains(String.valueOf(item))) {
                            completelyReplaced.add(String.valueOf(item));
                        }
                    }
                }
            }
            if (!activeCategories.isEmpty()) {
                out.put("activeCategoryCount", activeCategories.size());
                out.put("activeCategories", activeCategories);
            }
            if (!completelyReplaced.isEmpty()) {
                out.put("supersededHistoricalPolicies", completelyReplaced);
            }
        }
        out.put("nodes", nodesOut);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    private String inspectPoliciesFromDb(
            ToolExecutionContext context,
            String nodeId,
            String name,
            String documentTypeFilter,
            Integer monthFilter,
            Integer yearFilter) {
        Set<Long> authorizedPolicyIds = context.getAuthorizedPolicyIds();
        List<Policy> allActive = new ArrayList<>(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc());
        allActive.sort(Comparator
                .comparing(Policy::getEffectiveFrom, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Policy::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        Map<Long, Policy> policyById = new HashMap<>();
        for (Policy p : allActive) {
            if (p != null && p.getId() != null) {
                policyById.put(p.getId(), p);
            }
        }

        // Xác định văn bản nào đang bị thay thế toàn bộ (lưu trữ) từ policy_knowledge_chunks
        Map<Long, Set<String>> supersededByByPolicyId = new HashMap<>();
        Map<Long, Boolean> hasActiveChunkByPolicyId = new HashMap<>();
        if (policyKnowledgeChunkRepository != null) {
            List<PolicyKnowledgeChunk> allChunks = policyKnowledgeChunkRepository.findAll();
            Map<Long, PolicyKnowledgeChunk> chunkById = new HashMap<>();
            for (PolicyKnowledgeChunk c : allChunks) {
                if (c != null && c.getId() != null) {
                    chunkById.put(c.getId(), c);
                }
            }
            for (PolicyKnowledgeChunk c : allChunks) {
                if (c == null || c.getPolicy() == null || c.getPolicy().getId() == null) continue;
                Long pid = c.getPolicy().getId();
                if (Boolean.TRUE.equals(c.getIsActive()) && "ACTIVE".equalsIgnoreCase(c.getLifecycleStage())) {
                    hasActiveChunkByPolicyId.put(pid, true);
                } else if (c.getSupersededByChunkId() != null) {
                    PolicyKnowledgeChunk replacer = chunkById.get(c.getSupersededByChunkId());
                    if (replacer != null && replacer.getPolicy() != null && replacer.getPolicy().getId() != null) {
                        Policy repPolicy = policyById.getOrDefault(replacer.getPolicy().getId(), replacer.getPolicy());
                        String repLabel = repPolicy.getTitle() != null
                                ? repPolicy.getTitle() + " (ID=" + repPolicy.getId() + ")"
                                : "Văn bản #" + repPolicy.getId();
                        supersededByByPolicyId.computeIfAbsent(pid, k -> new LinkedHashSet<>()).add(repLabel);
                    }
                }
            }
        }

        Long targetPolicyId = null;
        if (nodeId != null && nodeId.toUpperCase(Locale.ROOT).startsWith("POLICY:")) {
            targetPolicyId = support.parsePositiveLong(nodeId.substring("POLICY:".length()));
        }
        String foldedName = name != null ? support.fold(name) : null;

        List<Map<String, Object>> nodesOut = new ArrayList<>();
        int effectiveCount = 0;
        int supersededCount = 0;
        for (Policy p : allActive) {
            if (p == null || p.getId() == null) continue;
            if (authorizedPolicyIds != null && !authorizedPolicyIds.isEmpty() && !authorizedPolicyIds.contains(p.getId())) {
                continue;
            }
            if (targetPolicyId != null && !targetPolicyId.equals(p.getId())) {
                continue;
            }
            PolicyDocumentType dt = p.getDocumentType() != null ? p.getDocumentType() : PolicyDocumentType.POLICY;
            if (documentTypeFilter != null && !"ALL".equalsIgnoreCase(documentTypeFilter)
                    && !dt.name().equalsIgnoreCase(documentTypeFilter)) {
                continue;
            }
            if (monthFilter != null && yearFilter != null && !matchesPolicyMonthYear(p, monthFilter, yearFilter)) {
                continue;
            }
            if (foldedName != null && !foldedName.isEmpty()) {
                String haystack = support.fold((p.getTitle() != null ? p.getTitle() : "") + " "
                        + (p.getContent() != null ? p.getContent() : ""));
                if (!haystack.contains(foldedName)) {
                    continue;
                }
            }

            Set<String> replacers = supersededByByPolicyId.getOrDefault(p.getId(), Set.of());
            boolean currentlyEffective = Boolean.TRUE.equals(hasActiveChunkByPolicyId.get(p.getId())) || replacers.isEmpty();
            if (currentlyEffective) {
                effectiveCount++;
            } else {
                supersededCount++;
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", "POLICY:" + p.getId());
            row.put("policyId", p.getId());
            row.put("title", p.getTitle());
            row.put("documentType", dt.name());
            if (p.getCategory() != null) row.put("category", p.getCategory());
            if (p.getEffectiveFrom() != null) row.put("effectiveFrom", p.getEffectiveFrom().toString());
            if (p.getEffectiveTo() != null) row.put("effectiveTo", p.getEffectiveTo().toString());
            row.put("currentlyEffective", currentlyEffective);
            if (!currentlyEffective && !replacers.isEmpty()) {
                row.put("supersededBy", replacers);
            }
            if (p.getContent() != null && !p.getContent().isBlank()) {
                String content = p.getContent().trim();
                row.put("content", content.length() > 800 ? content.substring(0, 800) + "..." : content);
            }
            nodesOut.add(row);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", nodesOut.isEmpty() ? "EMPTY" : "OK");
        out.put("matchedNodeCount", nodesOut.size());
        out.put("currentlyEffectiveCount", effectiveCount);
        out.put("supersededCount", supersededCount);
        out.put("nodes", nodesOut);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    private boolean matchesPolicyMonthYear(Policy p, int month, int year) {
        if (p.getEffectiveFrom() != null
                && p.getEffectiveFrom().getMonthValue() == month
                && p.getEffectiveFrom().getYear() == year) {
            return true;
        }
        String title = p.getTitle() != null ? p.getTitle().toLowerCase(Locale.ROOT) : "";
        String mmYyyy = String.format("%02d/%d", month, year);
        String mYyyy = month + "/" + year;
        return title.contains(mmYyyy) || title.contains(mYyyy);
    }

    private void recordGraphMemory(OrgGraphSnapshot snap, User currentUser, List<GraphNode> matched, List<EntityRef> refs) {
        if (refs.isEmpty()) return;
        Map<String, EntityRef> relations = new LinkedHashMap<>();
        if (matched.size() == 1) {
            GraphNode single = matched.get(0);
            for (GraphEdge e : snap.getOutEdges(single.id())) {
                GraphNode target = snap.getNode(e.toId());
                EntityRef tRef = toEntityRef(target);
                if (tRef != null) {
                    relations.put(e.relation().toLowerCase(Locale.ROOT), tRef);
                }
            }
        }
        support.recordMemory(currentUser, refs, relations);
    }

    private EntityRef toEntityRef(GraphNode node) {
        if (node == null || node.entityId() == null) return null;
        return switch (node.type()) {
            case OrgGraphSnapshot.TYPE_BRANCH -> EntityRef.branch(node.entityId(), node.label());
            case OrgGraphSnapshot.TYPE_DEPARTMENT -> EntityRef.department(node.entityId(), node.label());
            case OrgGraphSnapshot.TYPE_USER -> EntityRef.user(node.entityId(), node.label());
            default -> null;
        };
    }
}
