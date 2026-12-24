package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot;
import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphNode;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Tool MCP-style #2: Chạy BFS tìm đường quan hệ giữa 2 đỉnh bất kỳ trên {@link OrgGraphSnapshot}
 * và xác minh trực tiếp quan hệ phê duyệt ({@code isDirectLineManager}, {@code actualLineManagerOfFrom}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrgGraphTraceTool implements ChatbotTool {

    public static final String TOOL_NAME = "org_graph_trace";

    private final OrganizationGraphService graphService;
    private final ChatbotQuerySupport support;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public boolean exposeToChatAgent() {
        return false;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("fromSelf", Map.of(
                "type", "boolean",
                "description", "Đặt true khi đỉnh xuất phát là chính người đang trò chuyện ('tôi')."
        ));
        props.put("fromNodeId", Map.of(
                "type", "string",
                "description", "ID đỉnh xuất phát (vd: 'USER:1', 'DEPT:5')."
        ));
        props.put("fromName", Map.of(
                "type", "string",
                "description", "Tên đỉnh xuất phát nếu không dùng fromSelf/fromNodeId."
        ));
        props.put("toNodeId", Map.of(
                "type", "string",
                "description", "ID đỉnh đích (vd: 'USER:3', 'BRANCH:4')."
        ));
        props.put("toName", Map.of(
                "type", "string",
                "description", "Tên đỉnh đích (vd: 'Trần Quốc Bảo', 'Phòng Nhân sự')."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tìm đường quan hệ trên Đồ thị Tổ chức giữa 2 thực thể (vd: kiểm tra người X có phải quản lý trực tiếp để duyệt nghỉ phép cho tôi không, hoặc 2 người có cùng phòng/chi nhánh không).",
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

        boolean fromSelf = support.asBoolean(args.get("fromSelf"));
        String fromNodeId = support.asString(args.get("fromNodeId"));
        String fromName = support.asString(args.get("fromName"));
        String toNodeId = support.asString(args.get("toNodeId"));
        String toName = support.asString(args.get("toName"));

        GraphNode fromNode = resolveNode(snap, fromSelf, fromNodeId, fromName, currentUser);
        GraphNode toNode = resolveNode(snap, false, toNodeId, toName, currentUser);

        log.info("[TOOL:org_graph_trace] from={} to={}",
                fromNode != null ? fromNode.id() : null,
                toNode != null ? toNode.id() : null);

        if (fromNode == null || toNode == null) {
            return support.toJson(Map.of(
                    "status", "EMPTY",
                    "message", "Không tìm thấy đủ 2 thực thể trên đồ thị để kiểm tra quan hệ."
            ));
        }

        Map<String, Object> trace = graphService.traceRelation(snap, fromNode, toNode);
        String json = support.toJson(trace);
        context.addDatabaseFact(json);
        return json;
    }

    private GraphNode resolveNode(OrgGraphSnapshot snap, boolean self, String nodeId, String name, User currentUser) {
        if (self && currentUser != null && currentUser.getId() != null) {
            return snap.getNode(OrgGraphSnapshot.userNodeId(currentUser.getId()));
        }
        if (nodeId != null) {
            GraphNode byId = snap.getNode(nodeId.toUpperCase(Locale.ROOT));
            if (byId != null) return byId;
        }
        if (name != null) {
            List<GraphNode> found = graphService.searchNodes(snap, null, name);
            if (found.size() == 1) return found.get(0);
        }
        return null;
    }
}
