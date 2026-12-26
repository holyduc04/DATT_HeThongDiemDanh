package com.attendance.module.chatbot.engine.kg.loader;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.chatbot.engine.kg.GraphFacetLoader;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Batch Facet Loader cho miền {@code LEAVE}: nạp toàn bộ đơn nghỉ phép đã phê duyệt
 * giao với khoảng {@code [startDate..endDate]} cho mọi đỉnh nhân sự của {@link MaterializedSubgraph}
 * bằng đúng 1 query.
 */
@Component
public class LeaveFacetLoader implements GraphFacetLoader {

    public static final String FACET = "LEAVE";

    @Autowired(required = false)
    private EmployeeRequestRepository requestRepository;

    public LeaveFacetLoader() {
    }

    public LeaveFacetLoader(EmployeeRequestRepository requestRepository) {
        this.requestRepository = requestRepository;
    }

    @Override
    public String facet() {
        return FACET;
    }

    @Override
    public Set<String> dependsOn() {
        return Set.of(ScheduleFacetLoader.FACET);
    }

    @Override
    public void hydrate(MaterializedSubgraph subgraph) {
        if (requestRepository == null || subgraph == null || subgraph.isEmpty()) {
            return;
        }
        LocalDate start = subgraph.getStartDate();
        LocalDate end = subgraph.getEndDate();
        Set<Long> userIds = subgraph.userIds();

        List<EmployeeRequest> rows = requestRepository.findOverlappingPeriod(
                List.of(EmployeeRequestType.LEAVE),
                Date.valueOf(start),
                Date.valueOf(end));
        if (rows == null) return;

        for (EmployeeRequest req : rows) {
            if (req == null || req.getStatus() != ApprovalStatus.APPROVED) continue;
            if (req.getUser() == null || req.getUser().getId() == null) continue;
            if (!userIds.contains(req.getUser().getId())) continue;
            if (req.getStartDate() == null || req.getEndDate() == null) continue;

            UserNodeState node = subgraph.getNode(req.getUser().getId());
            if (node == null) continue;

            LocalDate from = req.getStartDate().toLocalDate();
            LocalDate to = req.getEndDate().toLocalDate();
            if (from.isBefore(start)) from = start;
            if (to.isAfter(end)) to = end;
            for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                node.putApprovedLeave(d, req);
            }
        }
    }
}
