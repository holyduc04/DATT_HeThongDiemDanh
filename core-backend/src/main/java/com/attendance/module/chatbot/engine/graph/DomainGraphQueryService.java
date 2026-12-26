package com.attendance.module.chatbot.engine.graph;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphNode;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry;
import com.attendance.module.chatbot.engine.kg.SubgraphAnchor;
import com.attendance.module.chatbot.engine.kg.gate.GateDecision;
import com.attendance.module.chatbot.engine.kg.gate.GraphPreQueryGatePipeline;
import com.attendance.module.chatbot.engine.kg.gate.PreQueryContext;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.system.dto.DashboardOverviewDTO;
import com.attendance.module.system.service.DashboardOverviewService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Trục truy vấn Đồ thị Nghiệp vụ thống nhất ({@code Base Graph Tĩnh + Overlay DAG Động}):
 * <ol>
 *   <li>Neo thực thể (Anchor) trên Base Graph ({@link OrganizationGraphService}).</li>
 *   <li>Thực thi chi tiết cho từng miền trọng tâm trong {@code focus} (tái sử dụng nguyên các resolver chuyên biệt).</li>
 *   <li>Tự động kéo ngữ cảnh liên kết xuyên miền qua {@link DomainContextCoordinator}
 *       (bao gồm cạnh quyền động {@code PERMISSION} từ {@code permission_grants} và chính sách {@code POLICY}).</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DomainGraphQueryService {

    public static final Set<String> SUPPORTED_DOMAINS = Set.of(
            "ORG", "PERMISSION", "POLICY", "SCHEDULE", "ATTENDANCE", "LEAVE", "PAYROLL", "OVERVIEW"
    );

    private final OrganizationGraphService organizationGraphService;
    private final ChatbotQuerySupport support;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private DomainContextCoordinator domainContextCoordinator;

    @Autowired(required = false)
    private OrgGraphInspectTool orgGraphInspectTool;

    @Autowired(required = false)
    private OrgGraphTraceTool orgGraphTraceTool;

    @Autowired(required = false)
    private PermissionDomainContributor permissionDomainContributor;

    @Autowired(required = false)
    private PolicySearchTool policySearchTool;

    @Autowired(required = false)
    private ScheduleQueryTool scheduleQueryTool;

    @Autowired(required = false)
    private AttendanceQueryTool attendanceQueryTool;

    @Autowired(required = false)
    private LeaveQueryTool leaveQueryTool;

    @Autowired(required = false)
    private PayrollQueryTool payrollQueryTool;

    @Autowired(required = false)
    private DashboardOverviewService dashboardOverviewService;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private GlobalFactsRegistry globalFactsRegistry;

    @Autowired(required = false)
    private GraphPreQueryGatePipeline preQueryGatePipeline;

    /** Thứ tự thực thi ưu tiên của Query Planner (rẻ/RAM trước -> hẹp -> chi tiết). */
    private static final Map<String, Integer> DOMAIN_EXECUTION_ORDER = Map.of(
            "ORG", 1,
            "PERMISSION", 2,
            "POLICY", 3,
            "SCHEDULE", 4,
            "LEAVE", 5,
            "ATTENDANCE", 6,
            "PAYROLL", 7,
            "OVERVIEW", 8
    );

    @Transactional(readOnly = true)
    public Map<String, Object> query(ToolExecutionContext context, Map<String, Object> rawArgs) {
        Map<String, Object> args = rawArgs != null ? rawArgs : Map.of();
        User currentUser = context != null ? context.getCurrentUser() : null;
        LocalDate today = (context != null && context.getToday() != null) ? context.getToday() : LocalDate.now();

        List<String> focus = parseFocusDomains(args);
        String traceTo = support.asString(args.get("traceTo"));
        if (focus.isEmpty() && traceTo != null) {
            focus = List.of("ORG");
        }
        if (focus.isEmpty()) {
            return Map.of(
                    "status", "EMPTY",
                    "message", "Cần chỉ rõ ít nhất một miền trong 'focus' (ORG, PERMISSION, POLICY, SCHEDULE, ATTENDANCE, LEAVE, PAYROLL, OVERVIEW)."
            );
        }

        // Bước 1: Chuẩn hóa ngữ cảnh thời gian & đối tượng neo trên Base Graph
        boolean self = support.asBoolean(args.get("self"));
        String scope = support.asString(args.get("scope"));
        String name = support.asString(args.get("name"));
        String nodeType = support.asString(args.get("nodeType"));
        String nodeId = support.asString(args.get("nodeId"));
        String departmentName = support.asString(args.get("departmentName"));
        String branchName = support.asString(args.get("branchName"));
        String jobTitle = support.asString(args.get("jobTitle"));
        String queryText = support.asString(args.get("query"));
        String permissionModule = support.asString(args.get("permissionModule"));
        String documentType = support.asString(args.get("documentType"));
        boolean onlySuperseded = support.asBoolean(args.get("onlySuperseded"));
        String detail = support.asString(args.get("detail"));
        if (detail == null) detail = "summary";

        Integer month = support.parsePositiveInt(args.get("month"));
        Integer year = support.parsePositiveInt(args.get("year"));
        LocalDate date = support.parseDate(args.get("date"), null);
        LocalDate startDate = support.parseDate(args.get("startDate"), date);
        LocalDate endDate = support.parseDate(args.get("endDate"), date != null ? date : startDate);
        if (startDate == null && month != null && year != null && month >= 1 && month <= 12) {
            YearMonth ym = YearMonth.of(year, month);
            startDate = ym.atDay(1);
            endDate = ym.equals(YearMonth.from(today)) ? today : ym.atEndOfMonth();
        }
        if (month == null && startDate != null) {
            month = startDate.getMonthValue();
            year = startDate.getYear();
        }

        // Kế thừa SubgraphAnchor tập thể gần nhất trong cùng phiên hội thoại cho câu hỏi nối tiếp
        // (vd: sau khi hỏi "toàn công ty có ai đi muộn", user hỏi tiếp "thông tin những người vắng mặt như nào")
        boolean noExplicitTarget = !self
                && scope == null
                && name == null
                && nodeId == null
                && departmentName == null
                && branchName == null;
        boolean needsOperationalTarget = focus.stream().anyMatch(d ->
                "ATTENDANCE".equals(d) || "LEAVE".equals(d) || "SCHEDULE".equals(d) || "PAYROLL".equals(d));
        if (noExplicitTarget && needsOperationalTarget
                && conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            Optional<SubgraphAnchor> lastAnchorOpt = conversationEntityMemory.getLastQueryAnchor(currentUser.getId());
            if (lastAnchorOpt.isPresent() && lastAnchorOpt.get().isCollective()) {
                SubgraphAnchor last = lastAnchorOpt.get();
                scope = last.scope();
                departmentName = last.departmentName();
                branchName = last.branchName();
                if (startDate == null && last.startDate() != null) {
                    startDate = last.parsedStartDate(null);
                    endDate = last.parsedEndDate(startDate);
                    if (month == null && startDate != null) {
                        month = startDate.getMonthValue();
                        year = startDate.getYear();
                    }
                }
                log.info("[KG_SESSION] Kế thừa SubgraphAnchor phiên trước: scope={}, dept={}, branch={}, range={}..{}",
                        scope, departmentName, branchName, startDate, endDate);
            }
        }

        // Neo thực thể (Anchor) trên Base Graph để chia sẻ cho cả focus lẫn DAG liên kết
        Long anchorUserId = resolveAnchorUserId(currentUser, self, scope, name, nodeId, nodeType);
        Long anchorDeptId = resolveAnchorDepartmentId(currentUser, self, departmentName, name, nodeId, nodeType);

        // Bước 2: Query Planner + Cổng Chốt Chặn Biên Lõi Hexagon (GraphPreQueryGatePipeline)
        GraphPreQueryGatePipeline gatePipeline = preQueryGatePipeline != null
                ? preQueryGatePipeline
                : GraphPreQueryGatePipeline.defaultPipeline();
        List<String> plannedFocus = focus.stream()
                .sorted(Comparator.comparingInt(d -> DOMAIN_EXECUTION_ORDER.getOrDefault(d, 50)))
                .toList();
        Map<String, Object> results = new LinkedHashMap<>();
        Set<String> blockedDomains = new LinkedHashSet<>();
        String firstBlockedStatus = null;
        boolean anyPermissionDenied = false;

        if (traceTo != null) {
            results.put("TRACE", executeTrace(context, self, name, nodeId, traceTo));
        }

        for (String domain : plannedFocus) {
            GateDecision gateDecision = gatePipeline.evaluate(new PreQueryContext(
                    domain, currentUser, today, args, startDate, endDate, month, year));
            if (!gateDecision.allowed()) {
                results.put(domain, gateDecision.toBlockedPayload(domain));
                blockedDomains.add(domain);
                if (firstBlockedStatus == null) {
                    firstBlockedStatus = gateDecision.statusCode();
                }
                continue;
            }
            LocalDate effStart = gateDecision.adjustedStartDate() != null ? gateDecision.adjustedStartDate() : startDate;
            LocalDate effEnd = gateDecision.adjustedEndDate() != null ? gateDecision.adjustedEndDate() : endDate;

            Object domainResult = switch (domain) {
                case "ORG" -> executeOrg(context, nodeType, nodeId, name, self, branchName, departmentName, jobTitle);
                case "PERMISSION" -> executePermission(context, anchorDeptId, permissionModule, queryText, plannedFocus);
                case "POLICY" -> executePolicy(context, queryText, documentType, month, year, onlySuperseded);
                case "SCHEDULE" -> executeSchedule(context, self, scope, name, departmentName, branchName, effStart, effEnd, queryText);
                case "ATTENDANCE" -> executeAttendance(context, self, scope, name, departmentName, branchName, effStart, effEnd, detail);
                case "LEAVE" -> executeLeave(context, self, scope, name, departmentName, branchName, effStart, effEnd, year, detail);
                case "PAYROLL" -> executePayroll(context, self, scope, name, departmentName, branchName, month, year);
                case "OVERVIEW" -> executeOverview(context, effStart != null ? effStart : today, departmentName);
                default -> null;
            };
            if (domainResult != null) {
                results.put(domain, domainResult);
                if (isPermissionDenied(domainResult)) {
                    anyPermissionDenied = true;
                }
            }
        }

        List<String> allowedDomains = plannedFocus.stream()
                .filter(d -> !blockedDomains.contains(d))
                .toList();

        // Bước 3: Query Planner Pruning — Chỉ kéo ngữ cảnh phụ thuộc thực sự cần cho các miền KHÔNG bị chặn tại cổng
        Map<String, Object> linkedContext = new LinkedHashMap<>();
        boolean isCollectiveQuery = "COMPANY".equalsIgnoreCase(scope)
                || "DEPARTMENT".equalsIgnoreCase(scope)
                || "BRANCH".equalsIgnoreCase(scope)
                || allowedDomains.contains("OVERVIEW");
        boolean asksPermissionOrPolicy = allowedDomains.contains("PERMISSION")
                || allowedDomains.contains("POLICY")
                || permissionModule != null
                || queryText != null
                || onlySuperseded;
        boolean skipHeavyLinkedContext = allowedDomains.isEmpty()
                || (isCollectiveQuery && !asksPermissionOrPolicy
                && allowedDomains.stream().allMatch(d -> "ATTENDANCE".equals(d) || "OVERVIEW".equals(d) || "PAYROLL".equals(d)));

        if (domainContextCoordinator != null && !anyPermissionDenied && !skipHeavyLinkedContext) {
            Map<String, Object> boardAttrs = new LinkedHashMap<>();
            if (anchorUserId != null) boardAttrs.put(DomainContextRequest.KEY_USER_ID, anchorUserId);
            if (anchorDeptId != null) boardAttrs.put(DomainContextRequest.KEY_DEPARTMENT_ID, anchorDeptId);
            if (startDate != null) boardAttrs.put(DomainContextRequest.KEY_START_DATE, startDate);
            if (endDate != null) boardAttrs.put(DomainContextRequest.KEY_END_DATE, endDate);
            if (month != null) boardAttrs.put(DomainContextRequest.KEY_MONTH, month);
            if (year != null) boardAttrs.put(DomainContextRequest.KEY_YEAR, year);
            if (queryText != null) boardAttrs.put(DomainContextRequest.KEY_QUERY, queryText);
            if (permissionModule != null) boardAttrs.put(DomainContextRequest.KEY_PERMISSION_MODULE, permissionModule);
            if (documentType != null) boardAttrs.put(DomainContextRequest.KEY_DOCUMENT_TYPE, documentType);
            if (onlySuperseded) boardAttrs.put(DomainContextRequest.KEY_ONLY_SUPERSEDED, true);
            boardAttrs.put(DomainContextRequest.KEY_FOCUS_DOMAIN, allowedDomains.get(0));

            boolean payslipAlreadyIssued = isPayslipOfficiallyIssued(results.get("PAYROLL"));
            for (String domain : allowedDomains) {
                // Cắt tỉa các domain nặng TRƯỚC khi chạy DB trên Turn Blackboard
                Set<String> excluded = new HashSet<>(results.keySet());
                if ("PAYROLL".equals(domain) && !asksPermissionOrPolicy) {
                    excluded.add("POLICY");
                    if (payslipAlreadyIssued) {
                        // Phiếu lương đã chốt -> không cần chạy thêm truy vấn nặng SCHEDULE/LEAVE (tiết kiệm ~270ms)
                        excluded.add("SCHEDULE");
                        excluded.add("LEAVE");
                    }
                }
                Map<String, Object> preconditions = domainContextCoordinator.resolveCausalPreconditions(
                        context, domain, boardAttrs, excluded);
                for (Map.Entry<String, Object> e : preconditions.entrySet()) {
                    if (results.containsKey(e.getKey()) || linkedContext.containsKey(e.getKey())) continue;
                    linkedContext.put(e.getKey(), e.getValue());
                }
            }
        }

        // Lưu mốc SubgraphAnchor tập thể vào phiên hội thoại khi truy vấn thành công
        if (!anyPermissionDenied && !allowedDomains.isEmpty() && conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            recordCollectiveAnchorIfApplicable(currentUser.getId(), allowedDomains, scope, anchorDeptId, departmentName, branchName, startDate, endDate, today, results);
        }

        // Bước 4: Đính kèm Global System Facts dùng chung CHỈ cho các miền vượt qua cổng chặn
        Map<String, Object> systemFacts = Map.of();
        if (globalFactsRegistry != null && !anyPermissionDenied && !allowedDomains.isEmpty()) {
            LocalDate factsDate = endDate != null ? endDate : (startDate != null ? startDate : today);
            Long anchorBranchId = resolveAnchorBranchId(anchorUserId, currentUser);
            systemFacts = globalFactsRegistry.toDomainFacts(factsDate, allowedDomains, anchorBranchId);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        String topStatus = "OK";
        if (anyPermissionDenied && results.size() == 1) {
            topStatus = "PERMISSION_DENIED";
        } else if (allowedDomains.isEmpty() && traceTo == null && firstBlockedStatus != null) {
            topStatus = firstBlockedStatus;
        }
        response.put("status", topStatus);
        response.put("focus", plannedFocus);
        response.put("results", results);
        if (!linkedContext.isEmpty()) {
            response.put("linkedContext", linkedContext);
        }
        if (!systemFacts.isEmpty()) {
            response.put("systemFacts", systemFacts);
        }
        return response;
    }

    private List<String> parseFocusDomains(Map<String, Object> args) {
        Object raw = args.get("focus");
        if (raw == null) raw = args.get("domains");
        if (raw == null) return List.of();
        List<String> out = new ArrayList<>();
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                addNormalizedDomain(out, item);
            }
        } else {
            String s = String.valueOf(raw);
            for (String part : s.split("[,;|\\s]+")) {
                addNormalizedDomain(out, part);
            }
        }
        return out;
    }

    private void addNormalizedDomain(List<String> out, Object raw) {
        if (raw == null) return;
        String norm = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        if (SUPPORTED_DOMAINS.contains(norm) && !out.contains(norm)) {
            out.add(norm);
        }
    }

    private Long resolveAnchorUserId(User currentUser, boolean self, String scope, String name, String nodeId, String nodeType) {
        if ("COMPANY".equalsIgnoreCase(scope) || "DEPARTMENT".equalsIgnoreCase(scope) || "BRANCH".equalsIgnoreCase(scope)) {
            return null;
        }
        if (self || (name == null && nodeId == null && (nodeType == null || "USER".equalsIgnoreCase(nodeType)))) {
            return currentUser != null ? currentUser.getId() : null;
        }
        OrgGraphSnapshot snap = organizationGraphService.getSnapshot();
        if (nodeId != null && nodeId.toUpperCase(Locale.ROOT).startsWith("USER:")) {
            GraphNode n = snap.getNode(nodeId.toUpperCase(Locale.ROOT));
            if (n != null) return n.entityId();
        }
        if (name != null && (nodeType == null || "USER".equalsIgnoreCase(nodeType))) {
            List<GraphNode> found = organizationGraphService.searchNodes(snap, OrgGraphSnapshot.TYPE_USER, name);
            if (found.size() == 1) {
                return found.get(0).entityId();
            }
        }
        return null;
    }

    private Long resolveAnchorBranchId(Long anchorUserId, User currentUser) {
        if (anchorUserId != null && organizationGraphService != null) {
            OrgGraphSnapshot snap = organizationGraphService.getSnapshot();
            if (snap != null) {
                for (OrgGraphSnapshot.GraphEdge edge : snap.getOutEdges(OrgGraphSnapshot.userNodeId(anchorUserId))) {
                    if (OrgGraphSnapshot.REL_ASSIGNED_BRANCH.equals(edge.relation())) {
                        GraphNode bNode = snap.getNode(edge.toId());
                        if (bNode != null && bNode.entityId() != null) return bNode.entityId();
                    }
                }
            }
        }
        return (currentUser != null && currentUser.getBranch() != null) ? currentUser.getBranch().getId() : null;
    }

    private boolean isPayslipOfficiallyIssued(Object payrollResult) {
        if (!(payrollResult instanceof Map<?, ?> map)) return false;
        Object payslipObj = map.get("payslip");
        if (!(payslipObj instanceof Map<?, ?> pm)) return false;
        return Boolean.TRUE.equals(pm.get("issued"));
    }

    private Long resolveAnchorDepartmentId(User currentUser, boolean self, String departmentName, String name, String nodeId, String nodeType) {
        OrgGraphSnapshot snap = organizationGraphService.getSnapshot();
        if (nodeId != null && nodeId.toUpperCase(Locale.ROOT).startsWith("DEPT:")) {
            GraphNode n = snap.getNode(nodeId.toUpperCase(Locale.ROOT));
            if (n != null) return n.entityId();
        }
        String deptQuery = departmentName != null ? departmentName
                : ("DEPARTMENT".equalsIgnoreCase(nodeType) ? name : null);
        if (deptQuery != null) {
            List<GraphNode> found = organizationGraphService.searchNodes(snap, OrgGraphSnapshot.TYPE_DEPARTMENT, deptQuery);
            if (found.size() == 1) {
                return found.get(0).entityId();
            }
        }
        if (self && currentUser != null && currentUser.getDepartmentEntity() != null) {
            return currentUser.getDepartmentEntity().getId();
        }
        return null;
    }

    private Object executeOrg(ToolExecutionContext ctx, String nodeType, String nodeId, String name,
                              boolean self, String branchName, String departmentName, String jobTitle) {
        if (orgGraphInspectTool == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> a = new LinkedHashMap<>();
        if (nodeType != null) a.put("type", nodeType);
        if (nodeId != null) a.put("nodeId", nodeId);
        // Nếu người dùng soi trực tiếp nút DEPARTMENT / BRANCH mà truyền tên qua departmentName / branchName
        String effectiveName = name;
        String effectiveDeptFilter = departmentName;
        String effectiveBranchFilter = branchName;
        if (effectiveName == null && "DEPARTMENT".equalsIgnoreCase(nodeType) && departmentName != null) {
            effectiveName = departmentName;
            effectiveDeptFilter = null;
        } else if (effectiveName == null && "BRANCH".equalsIgnoreCase(nodeType) && branchName != null) {
            effectiveName = branchName;
            effectiveBranchFilter = null;
        }
        if (effectiveName != null) a.put("name", effectiveName);
        if (self) a.put("self", true);
        if (effectiveBranchFilter != null) a.put("branchName", effectiveBranchFilter);
        if (effectiveDeptFilter != null) a.put("departmentName", effectiveDeptFilter);
        if (jobTitle != null) a.put("jobTitle", jobTitle);
        return parseJsonOrWrap(orgGraphInspectTool.execute(ctx, a));
    }

    private Object executeTrace(ToolExecutionContext ctx, boolean self, String name, String nodeId, String traceTo) {
        if (orgGraphTraceTool == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> a = new LinkedHashMap<>();
        if (self || (name == null && nodeId == null)) {
            a.put("fromSelf", true);
        } else if (nodeId != null) {
            a.put("fromNodeId", nodeId);
        } else {
            a.put("fromName", name);
        }
        if (traceTo.contains(":")) {
            a.put("toNodeId", traceTo);
        } else {
            a.put("toName", traceTo);
        }
        return parseJsonOrWrap(orgGraphTraceTool.execute(ctx, a));
    }

    private Object executePermission(ToolExecutionContext ctx, Long deptId, String permissionModule, String queryText, List<String> focus) {
        if (permissionDomainContributor == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> attrs = new LinkedHashMap<>();
        if (deptId != null) attrs.put(DomainContextRequest.KEY_DEPARTMENT_ID, deptId);
        if (permissionModule != null) attrs.put(DomainContextRequest.KEY_PERMISSION_MODULE, permissionModule);
        if (queryText != null) attrs.put(DomainContextRequest.KEY_QUERY, queryText);
        // Nếu hỏi kết hợp PERMISSION + 1 miền nghiệp vụ (vd SCHEDULE), ưu tiên lọc theo miền đó khi không có query/module
        String secondaryDomain = focus.stream()
                .filter(d -> !"PERMISSION".equals(d) && !"ORG".equals(d))
                .findFirst().orElse(null);
        if (secondaryDomain != null) {
            attrs.put(DomainContextRequest.KEY_FOCUS_DOMAIN, secondaryDomain);
        }
        return permissionDomainContributor.contribute(new DomainContextRequest(ctx, attrs))
                .orElse(Map.of("activePermissionCount", 0, "activePermissions", List.of()));
    }

    private Object executePolicy(ToolExecutionContext ctx, String queryText, String documentType,
                                 Integer month, Integer year, boolean onlySuperseded) {
        if (policySearchTool == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> a = new LinkedHashMap<>();
        if (queryText != null) a.put("query", queryText);
        if (documentType != null) a.put("documentType", documentType);
        if (month != null) a.put("month", month);
        if (year != null) a.put("year", year);
        if (onlySuperseded) a.put("onlySuperseded", true);
        return parseJsonOrWrap(policySearchTool.execute(ctx, a));
    }

    private Object executeSchedule(ToolExecutionContext ctx, boolean self, String scope, String name,
                                   String departmentName, String branchName, LocalDate startDate, LocalDate endDate, String queryText) {
        if (scheduleQueryTool == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> a = buildTargetArgs(self, scope, name, departmentName, branchName);
        if (startDate != null) a.put("startDate", startDate.toString());
        if (endDate != null) a.put("endDate", endDate.toString());
        if (queryText != null && queryText.toLowerCase(Locale.ROOT).contains("ca") && startDate == null) {
            a.put("catalogOnly", true);
        }
        return parseJsonOrWrap(scheduleQueryTool.execute(ctx, a));
    }

    private Object executeAttendance(ToolExecutionContext ctx, boolean self, String scope, String name,
                                     String departmentName, String branchName, LocalDate startDate, LocalDate endDate, String detail) {
        if (attendanceQueryTool == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> a = buildTargetArgs(self, scope, name, departmentName, branchName);
        if (startDate != null) a.put("startDate", startDate.toString());
        if (endDate != null) a.put("endDate", endDate.toString());
        a.put("mode", "records".equalsIgnoreCase(detail) ? "records" : "summary");
        return parseJsonOrWrap(attendanceQueryTool.execute(ctx, a));
    }

    private Object executeLeave(ToolExecutionContext ctx, boolean self, String scope, String name,
                                String departmentName, String branchName, LocalDate startDate, LocalDate endDate, Integer year, String detail) {
        if (leaveQueryTool == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> a = buildTargetArgs(self, scope, name, departmentName, branchName);
        if (startDate != null) a.put("startDate", startDate.toString());
        if (endDate != null) a.put("endDate", endDate.toString());
        if (year != null) a.put("year", year);
        a.put("mode", "records".equalsIgnoreCase(detail) ? "requests" : "all");
        return parseJsonOrWrap(leaveQueryTool.execute(ctx, a));
    }

    private Object executePayroll(ToolExecutionContext ctx, boolean self, String scope, String name,
                                  String departmentName, String branchName, Integer month, Integer year) {
        if (payrollQueryTool == null) return Map.of("status", "UNAVAILABLE");
        Map<String, Object> a = buildTargetArgs(self, scope, name, departmentName, branchName);
        if (month != null) a.put("month", month);
        if (year != null) a.put("year", year);
        return parseJsonOrWrap(payrollQueryTool.execute(ctx, a));
    }

    private Object executeOverview(ToolExecutionContext ctx, LocalDate targetDate, String departmentName) {
        if (dashboardOverviewService == null) {
            return Map.of("status", "UNAVAILABLE");
        }
        User currentUser = ctx != null ? ctx.getCurrentUser() : null;
        if (!dashboardOverviewService.canAccessOverview(currentUser)) {
            String msg = "Bạn chưa được cấp quyền xem báo cáo tổng quan điều hành (chức năng này dành cho cấp quản lý, nhân sự hoặc Ban Giám đốc).";
            if (ctx != null) {
                ctx.markPermissionDenied(msg);
            }
            return Map.of("status", "PERMISSION_DENIED", "message", msg);
        }
        DashboardOverviewDTO dto = dashboardOverviewService.getOverview(currentUser, targetDate, departmentName);
        Map<String, Object> out = objectMapper.convertValue(dto, new TypeReference<>() {});
        out.put("status", "OK");
        if (ctx != null) {
            try {
                ctx.addDatabaseFact(objectMapper.writeValueAsString(out));
            } catch (Exception ignored) { }
        }
        return out;
    }

    private Map<String, Object> buildTargetArgs(boolean self, String scope, String name, String departmentName, String branchName) {
        Map<String, Object> a = new LinkedHashMap<>();
        if (self) a.put("self", true);
        if (scope != null) a.put("scope", scope);
        if (name != null && departmentName == null && branchName == null
                && !"COMPANY".equalsIgnoreCase(scope) && !"DEPARTMENT".equalsIgnoreCase(scope) && !"BRANCH".equalsIgnoreCase(scope)) {
            a.put("userName", name);
        }
        if (departmentName != null) a.put("departmentName", departmentName);
        else if ("DEPARTMENT".equalsIgnoreCase(scope) && name != null) a.put("departmentName", name);
        if (branchName != null) a.put("branchName", branchName);
        else if ("BRANCH".equalsIgnoreCase(scope) && name != null) a.put("branchName", name);
        return a;
    }

    private Object parseJsonOrWrap(String raw) {
        if (raw == null || raw.isBlank()) return Map.of("status", "EMPTY");
        String trimmed = raw.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                return objectMapper.readValue(trimmed, new TypeReference<Object>() {});
            } catch (Exception ignored) { }
        }
        return Map.of("text", raw);
    }

    private void recordCollectiveAnchorIfApplicable(
            Long requesterId,
            List<String> focus,
            String scope,
            Long deptId,
            String deptName,
            String branchName,
            LocalDate startDate,
            LocalDate endDate,
            LocalDate today,
            Map<String, Object> results) {
        String effectiveScope = scope;
        if (effectiveScope == null && focus.contains("OVERVIEW")) {
            effectiveScope = (deptName != null && !deptName.isBlank()) ? "DEPARTMENT" : "COMPANY";
        }
        if (effectiveScope == null) return;
        String normScope = effectiveScope.trim().toUpperCase(Locale.ROOT);
        if (!"COMPANY".equals(normScope) && !"DEPARTMENT".equals(normScope) && !"BRANCH".equals(normScope)) {
            return;
        }
        // Chỉ lưu khi ít nhất 1 kết quả miền thực sự trả status=OK
        boolean hasOk = results.values().stream().anyMatch(v ->
                v instanceof Map<?, ?> m && "OK".equalsIgnoreCase(String.valueOf(m.get("status"))));
        if (!hasOk) return;
        LocalDate effStart = startDate != null ? startDate : today;
        LocalDate effEnd = endDate != null ? endDate : effStart;
        conversationEntityMemory.recordQueryAnchor(requesterId, new SubgraphAnchor(
                normScope,
                null,
                deptId,
                deptName,
                null,
                branchName,
                effStart.toString(),
                effEnd.toString()
        ));
    }

    private boolean isPermissionDenied(Object domainResult) {
        if (domainResult instanceof Map<?, ?> map) {
            Object st = map.get("status");
            if (st != null && "PERMISSION_DENIED".equalsIgnoreCase(String.valueOf(st))) {
                return true;
            }
            Object txt = map.get("text");
            if (txt != null && String.valueOf(txt).contains("PERMISSION_DENIED")) {
                return true;
            }
        }
        return false;
    }
}
