package com.attendance.module.chatbot.engine.graph;

import com.attendance.module.chatbot.engine.graph.OrgGraphSnapshot.GraphNode;
import com.attendance.module.chatbot.engine.tool.DomainContextContributor;
import com.attendance.module.chatbot.engine.tool.DomainContextRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Đóng góp ngữ cảnh Tổ chức ({@code ORG}) trên Đồ thị Nhân-Quả bằng cách tận dụng trực tiếp
 * Base Graph ({@link OrganizationGraphService} / {@link OrgGraphSnapshot}).
 */
@Component
@RequiredArgsConstructor
public class OrgDomainContributor implements DomainContextContributor {

    public static final String DOMAIN = "ORG";

    private final OrganizationGraphService graphService;

    @Override
    public String domain() {
        return DOMAIN;
    }

    @Override
    public Set<String> requiredInputKeys() {
        return Set.of(DomainContextRequest.KEY_USER_ID);
    }

    @Override
    public Set<String> enrichesDomains() {
        return Set.of("PERMISSION", "SCHEDULE", "LEAVE", "ATTENDANCE", "PAYROLL");
    }

    @Override
    public int causalOrder() {
        return 5;
    }

    @Override
    public Optional<Map<String, Object>> contribute(DomainContextRequest request) {
        Long userId = request.getLong(DomainContextRequest.KEY_USER_ID);
        if (userId == null) {
            return Optional.empty();
        }
        OrgGraphSnapshot snap = graphService.getSnapshot();
        GraphNode node = snap.getNode(OrgGraphSnapshot.userNodeId(userId));
        if (node == null) {
            return Optional.empty();
        }
        Map<String, Object> inspected = graphService.inspectNode(snap, node);
        return inspected.isEmpty() ? Optional.empty() : Optional.of(inspected);
    }
}
