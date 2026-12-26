package com.attendance.module.chatbot.engine.kg.loader;

import com.attendance.module.chatbot.engine.kg.GraphFacetLoader;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.util.List;
import java.util.Set;

/**
 * Batch Facet Loader cho miền {@code SCHEDULE}: nạp toàn bộ lịch phân ca trong khoảng
 * {@code [startDate..endDate]} cho mọi đỉnh nhân sự của {@link MaterializedSubgraph} bằng đúng 1 query.
 */
@Component
public class ScheduleFacetLoader implements GraphFacetLoader {

    public static final String FACET = "SCHEDULE";

    @Autowired(required = false)
    private UserShiftScheduleRepository scheduleRepository;

    public ScheduleFacetLoader() {
    }

    public ScheduleFacetLoader(UserShiftScheduleRepository scheduleRepository) {
        this.scheduleRepository = scheduleRepository;
    }

    @Override
    public String facet() {
        return FACET;
    }

    @Override
    public void hydrate(MaterializedSubgraph subgraph) {
        if (scheduleRepository == null || subgraph == null || subgraph.isEmpty()) {
            return;
        }
        Set<Long> userIds = subgraph.userIds();
        List<UserShiftSchedule> rows = scheduleRepository.findByUserIdInAndScheduleDateBetween(
                userIds,
                Date.valueOf(subgraph.getStartDate()),
                Date.valueOf(subgraph.getEndDate()));
        if (rows == null) return;
        for (UserShiftSchedule s : rows) {
            if (s == null || s.getScheduleDate() == null || s.getUser() == null || s.getUser().getId() == null) {
                continue;
            }
            UserNodeState node = subgraph.getNode(s.getUser().getId());
            if (node != null) {
                node.addScheduledDate(s.getScheduleDate().toLocalDate());
            }
        }
    }
}
