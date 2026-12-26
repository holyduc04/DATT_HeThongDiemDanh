package com.attendance.module.chatbot.engine.kg.projector;

import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.SubgraphAnchor;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

/**
 * Bộ chiếu (Projector) thống nhất trên {@link MaterializedSubgraph} cho thống kê chấm công tập thể:
 * luôn trả đồng thời số liệu tổng hợp ({@code unitSummary}), phân rã phòng ban ({@code departmentBreakdown}),
 * và các nhóm đối tượng đã gắn đầy đủ ngữ cảnh Đồ thị ({@code ORG + SCHEDULE + LEAVE + ATTENDANCE}).
 */
@Component
public class UnitAttendanceProjector {

    public Map<String, Object> project(MaterializedSubgraph subgraph) {
        SubgraphAnchor anchor = subgraph.getAnchor();
        LocalDate start = subgraph.getStartDate();
        LocalDate end = subgraph.getEndDate();
        LocalDate focusDate = subgraph.getFocusDate();
        boolean singleDay = subgraph.isSingleDay();

        List<Map<String, Object>> lateEmployees = new ArrayList<>();
        List<Map<String, Object>> approvedLeaveEmployees = new ArrayList<>();
        List<Map<String, Object>> notCheckedInEmployees = new ArrayList<>();
        List<Map<String, Object>> noShiftEmployees = new ArrayList<>();
        List<Map<String, Object>> onTimeEmployees = new ArrayList<>();
        List<Map<String, Object>> pendingRemoteEmployees = new ArrayList<>();
        List<Map<String, Object>> employees = new ArrayList<>(subgraph.size());

        int totalWorkingDays = 0;
        int totalLateCount = 0;
        int totalEarlyLeaveCount = 0;
        int totalAbsentCount = 0;
        int totalApprovedLeaveDays = 0;
        int scheduledTodayCount = 0;

        // Gom theo phòng ban
        Map<String, DeptBucket> deptBuckets = new LinkedHashMap<>();

        for (UserNodeState node : subgraph.allNodes()) {
            totalWorkingDays += node.getWorkingDays();
            totalLateCount += node.getLateCount();
            totalEarlyLeaveCount += node.getEarlyLeaveCount();
            totalAbsentCount += node.getAbsentCount();
            totalApprovedLeaveDays += node.getApprovedLeaveDays();
            boolean schedToday = node.getScheduledDates().contains(focusDate);
            if (schedToday) scheduledTodayCount++;

            String deptKey = node.getDepartmentName() != null ? node.getDepartmentName() : "Chưa xếp phòng";
            DeptBucket bucket = deptBuckets.computeIfAbsent(deptKey, k -> new DeptBucket(node.getDepartmentId(), k));
            bucket.totalEmployees++;
            if (schedToday) bucket.scheduled++;

            Map<String, Object> personCard = node.toEnrichedPersonMap();
            if (!singleDay) {
                personCard.put("workingDays", node.getWorkingDays());
                personCard.put("lateCount", node.getLateCount());
                personCard.put("earlyLeaveCount", node.getEarlyLeaveCount());
                personCard.put("approvedLeaveDays", node.getApprovedLeaveDays());
                personCard.put("absentCount", node.getAbsentCount() + Math.max(0, node.getNotCheckedInDays() - node.getAbsentCount()));
            }

            if (singleDay) {
                switch (node.getFocusDayStatus()) {
                    case UserNodeState.STATUS_LATE,
                         UserNodeState.STATUS_EARLY_LEAVE,
                         UserNodeState.STATUS_LATE_AND_EARLY_LEAVE -> {
                        lateEmployees.add(personCard);
                        bucket.present++;
                        bucket.late++;
                    }
                    case UserNodeState.STATUS_ON_TIME -> {
                        onTimeEmployees.add(personCard);
                        bucket.present++;
                        bucket.onTime++;
                    }
                    case UserNodeState.STATUS_APPROVED_LEAVE -> {
                        approvedLeaveEmployees.add(personCard);
                        bucket.approvedLeave++;
                    }
                    case UserNodeState.STATUS_PENDING_REMOTE -> {
                        pendingRemoteEmployees.add(personCard);
                    }
                    case UserNodeState.STATUS_NO_SHIFT -> {
                        noShiftEmployees.add(personCard);
                    }
                    default -> {
                        notCheckedInEmployees.add(personCard);
                        bucket.notCheckedIn++;
                    }
                }
            } else {
                if (node.getLateCount() > 0 || node.getEarlyLeaveCount() > 0) {
                    lateEmployees.add(personCard);
                    bucket.late++;
                }
                if (node.getWorkingDays() > 0) {
                    bucket.present++;
                    if (node.getLateCount() == 0 && node.getEarlyLeaveCount() == 0) {
                        onTimeEmployees.add(personCard);
                        bucket.onTime++;
                    }
                }
                if (node.getApprovedLeaveDays() > 0) {
                    approvedLeaveEmployees.add(personCard);
                    bucket.approvedLeave++;
                }
                if (node.getNotCheckedInDays() > 0 || (node.getWorkingDays() == 0 && node.getApprovedLeaveDays() == 0)) {
                    notCheckedInEmployees.add(personCard);
                    bucket.notCheckedIn++;
                }
            }

            // Bản ghi tương thích ngược đầy đủ + bổ sung ngữ cảnh ORG
            Map<String, Object> empRow = new LinkedHashMap<>();
            empRow.put("userId", node.getUserId());
            empRow.put("fullName", node.getFullName());
            if (node.getJobTitle() != null) empRow.put("jobTitle", node.getJobTitle());
            empRow.put("departmentName", deptKey);
            if (node.getBranchName() != null) empRow.put("branchName", node.getBranchName());
            if (node.getManagerName() != null) empRow.put("managerName", node.getManagerName());
            empRow.put("workingDays", node.getWorkingDays());
            empRow.put("lateCount", node.getLateCount());
            empRow.put("earlyLeaveCount", node.getEarlyLeaveCount());
            empRow.put("approvedLeaveDays", node.getApprovedLeaveDays());
            empRow.put("absentCount", singleDay
                    ? (UserNodeState.STATUS_NOT_CHECKED_IN.equals(node.getFocusDayStatus())
                        || UserNodeState.STATUS_ABSENT.equals(node.getFocusDayStatus()) ? 1 : 0)
                    : node.getAbsentCount());
            if (singleDay) {
                empRow.put("status", node.getFocusDayStatusLabel());
                if (node.getFocusDayCheckIn() != null) empRow.put("checkIn", node.getFocusDayCheckIn());
                if (node.getFocusDayCheckOut() != null) empRow.put("checkOut", node.getFocusDayCheckOut());
                if (node.getFocusDayLeaveReason() != null) empRow.put("leaveReason", node.getFocusDayLeaveReason());
            }
            employees.add(empRow);
        }

        int presentCount = onTimeEmployees.size() + lateEmployees.size();
        int effectiveBase = (singleDay && scheduledTodayCount > 0) ? scheduledTodayCount : subgraph.size();
        double attendanceRate = effectiveBase > 0 ? round1((presentCount * 100.0) / effectiveBase) : 0.0;
        double onTimeRate = presentCount > 0 ? round1((onTimeEmployees.size() * 100.0) / presentCount) : 0.0;

        Map<String, Object> unitSummary = new LinkedHashMap<>();
        unitSummary.put("totalEmployees", subgraph.size());
        unitSummary.put("scheduledCount", scheduledTodayCount);
        unitSummary.put("presentCount", presentCount);
        unitSummary.put("onTimeCount", onTimeEmployees.size());
        unitSummary.put("lateCount", lateEmployees.size());
        unitSummary.put("approvedLeaveCount", approvedLeaveEmployees.size());
        unitSummary.put("notCheckedInCount", notCheckedInEmployees.size());
        unitSummary.put("noShiftCount", noShiftEmployees.size());
        unitSummary.put("pendingRemoteCount", pendingRemoteEmployees.size());
        unitSummary.put("attendanceRate", attendanceRate);
        unitSummary.put("onTimeRate", onTimeRate);
        // Giữ khóa tương thích ngược cho khoảng nhiều ngày
        unitSummary.put("totalWorkingDays", totalWorkingDays);
        unitSummary.put("totalLateCount", totalLateCount);
        unitSummary.put("totalEarlyLeaveCount", totalEarlyLeaveCount);
        unitSummary.put("totalApprovedLeaveDays", totalApprovedLeaveDays);
        unitSummary.put("totalAbsentCount", singleDay ? notCheckedInEmployees.size() : totalAbsentCount);

        Map<String, Object> groups = new LinkedHashMap<>();
        groups.put("lateEmployees", lateEmployees);
        groups.put("approvedLeaveEmployees", approvedLeaveEmployees);
        groups.put("notCheckedInEmployees", notCheckedInEmployees);
        if (!pendingRemoteEmployees.isEmpty()) groups.put("pendingRemoteEmployees", pendingRemoteEmployees);
        if (!noShiftEmployees.isEmpty()) groups.put("noShiftEmployees", noShiftEmployees);
        groups.put("onTimeEmployees", onTimeEmployees);

        List<Map<String, Object>> departmentBreakdown = deptBuckets.values().stream()
                .sorted(Comparator.comparingInt((DeptBucket b) -> b.totalEmployees).reversed())
                .map(DeptBucket::toMap)
                .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        if (anchor != null) {
            out.put("scope", anchor.scope());
            out.put("scopeLabel", anchor.scopeLabel());
            if (anchor.departmentId() != null) out.put("departmentId", anchor.departmentId());
            if (anchor.branchId() != null) out.put("branchId", anchor.branchId());
        }
        out.put("period", Map.of(
                "startDate", start.toString(),
                "endDate", end.toString(),
                "singleDay", singleDay
        ));
        out.put("unitSummary", unitSummary);
        out.put("groups", groups);
        if (departmentBreakdown.size() > 1) {
            out.put("departmentBreakdown", departmentBreakdown);
        }
        // Khi tra cứu 1 ngày, groups đã chứa đầy đủ 100% nhân sự theo nhóm -> không nhân đôi mảng employees để giảm ~45% token LLM
        if (!singleDay) {
            out.put("employees", employees);
        }
        return out;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static class DeptBucket {
        final Long departmentId;
        final String departmentName;
        int totalEmployees;
        int scheduled;
        int present;
        int onTime;
        int late;
        int approvedLeave;
        int notCheckedIn;

        DeptBucket(Long departmentId, String departmentName) {
            this.departmentId = departmentId;
            this.departmentName = departmentName;
        }

        Map<String, Object> toMap() {
            int base = scheduled > 0 ? scheduled : totalEmployees;
            Map<String, Object> m = new LinkedHashMap<>();
            if (departmentId != null) m.put("departmentId", departmentId);
            m.put("departmentName", departmentName);
            m.put("totalEmployees", totalEmployees);
            m.put("scheduled", scheduled);
            m.put("present", present);
            m.put("onTime", onTime);
            m.put("late", late);
            m.put("approvedLeave", approvedLeave);
            m.put("notCheckedIn", notCheckedIn);
            m.put("attendanceRate", base > 0 ? round1((present * 100.0) / base) : 0.0);
            return m;
        }
    }
}
