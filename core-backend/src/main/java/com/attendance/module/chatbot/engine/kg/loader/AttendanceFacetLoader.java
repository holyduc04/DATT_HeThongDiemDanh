package com.attendance.module.chatbot.engine.kg.loader;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.chatbot.engine.kg.GraphFacetLoader;
import com.attendance.module.chatbot.engine.kg.MaterializedSubgraph;
import com.attendance.module.chatbot.engine.kg.UserNodeState;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.leave.model.EmployeeRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/**
 * Batch Facet Loader cho miền {@code ATTENDANCE} (phụ thuộc {@code SCHEDULE} và {@code LEAVE}):
 * <ol>
 *   <li>Nạp toàn bộ bản ghi chấm công trong {@code [startDate..endDate]} bằng 1 batch query duy nhất.</li>
 *   <li>Hợp nhất chéo {@code SCHEDULE + LEAVE + ATTENDANCE} lên từng {@link UserNodeState} để xác định
 *       chính xác trạng thái của mỗi nhân sự (Đúng giờ, Đi muộn, Về sớm, Nghỉ có phép, Chưa điểm danh, Không có ca).</li>
 * </ol>
 */
@Component
public class AttendanceFacetLoader implements GraphFacetLoader {

    public static final String FACET = "ATTENDANCE";

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    public AttendanceFacetLoader() {
    }

    public AttendanceFacetLoader(AttendanceRepository attendanceRepository) {
        this.attendanceRepository = attendanceRepository;
    }

    @Override
    public String facet() {
        return FACET;
    }

    @Override
    public Set<String> dependsOn() {
        return Set.of(ScheduleFacetLoader.FACET, LeaveFacetLoader.FACET);
    }

    @Override
    public void hydrate(MaterializedSubgraph subgraph) {
        if (subgraph == null || subgraph.isEmpty()) {
            return;
        }
        if (attendanceRepository != null) {
            List<Attendance> rows = attendanceRepository.findByDateBetweenAndUserIdIn(
                    Date.valueOf(subgraph.getStartDate()),
                    Date.valueOf(subgraph.getEndDate()),
                    subgraph.userIds());
            if (rows != null) {
                for (Attendance a : rows) {
                    if (a == null || a.getDate() == null || a.getUser() == null || a.getUser().getId() == null) {
                        continue;
                    }
                    UserNodeState node = subgraph.getNode(a.getUser().getId());
                    if (node != null) {
                        node.addAttendance(a.getDate().toLocalDate(), a);
                    }
                }
            }
        }

        // Hợp nhất chéo ORG + SCHEDULE + LEAVE + ATTENDANCE cho từng node nhân sự
        LocalDate focusDate = subgraph.getFocusDate();
        boolean anyScheduleOnFocusDay = subgraph.hasAnyScheduleOn(focusDate);

        for (UserNodeState node : subgraph.allNodes()) {
            aggregateRangeCounters(node, subgraph.getStartDate(), subgraph.getEndDate());
            resolveFocusDayState(node, focusDate, anyScheduleOnFocusDay);
        }
    }

    private void aggregateRangeCounters(UserNodeState node, LocalDate start, LocalDate end) {
        int workingDays = 0;
        int onTimeDays = 0;
        int lateCount = 0;
        int earlyLeaveCount = 0;
        int absentCount = 0;
        int approvedLeaveDays = 0;
        int notCheckedInDays = 0;

        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            List<Attendance> dayRows = node.getAttendancesByDate().getOrDefault(d, List.of());
            boolean hasPresent = false;
            boolean hasOnTime = false;
            boolean hasLate = false;
            boolean hasEarly = false;
            boolean hasExplicitAbsent = false;
            boolean hasApprovedLeaveRow = false;

            for (Attendance a : dayRows) {
                AttendanceStatus st = a.getStatus();
                if (st == AttendanceStatus.APPROVED_LEAVE) {
                    hasApprovedLeaveRow = true;
                } else if (st == AttendanceStatus.ABSENT) {
                    hasExplicitAbsent = true;
                } else if (isPresentAttendance(a)) {
                    hasPresent = true;
                    if (st == AttendanceStatus.ON_TIME) hasOnTime = true;
                    if (st == AttendanceStatus.LATE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) hasLate = true;
                    if (st == AttendanceStatus.EARLY_LEAVE || st == AttendanceStatus.LATE_AND_EARLY_LEAVE) hasEarly = true;
                }
            }

            if (hasPresent) {
                workingDays++;
                if (hasOnTime && !hasLate && !hasEarly) onTimeDays++;
                if (hasLate) lateCount++;
                if (hasEarly) earlyLeaveCount++;
            } else if (hasApprovedLeaveRow || node.getApprovedLeaveByDate().containsKey(d)) {
                approvedLeaveDays++;
            } else if (hasExplicitAbsent) {
                absentCount++;
                notCheckedInDays++;
            } else if (node.getScheduledDates().contains(d)) {
                notCheckedInDays++;
            }
        }

        node.setWorkingDays(workingDays);
        node.setOnTimeDays(onTimeDays);
        node.setLateCount(lateCount);
        node.setEarlyLeaveCount(earlyLeaveCount);
        node.setAbsentCount(absentCount);
        node.setApprovedLeaveDays(approvedLeaveDays);
        node.setNotCheckedInDays(notCheckedInDays);
    }

    private void resolveFocusDayState(UserNodeState node, LocalDate focusDate, boolean anyScheduleOnFocusDay) {
        List<Attendance> dayRows = node.getAttendancesByDate().getOrDefault(focusDate, List.of());
        EmployeeRequest approvedLeave = node.getApprovedLeaveByDate().get(focusDate);
        boolean scheduledToday = node.getScheduledDates().contains(focusDate);

        Attendance presentRow = null;
        Attendance pendingRemoteRow = null;
        Attendance approvedLeaveRow = null;
        Attendance absentRow = null;

        for (Attendance a : dayRows) {
            AttendanceStatus st = a.getStatus();
            if (isPresentAttendance(a)) {
                if (presentRow == null || isLateOrEarly(st)) {
                    presentRow = a;
                }
            } else if (st == AttendanceStatus.PENDING_REMOTE) {
                pendingRemoteRow = a;
            } else if (st == AttendanceStatus.APPROVED_LEAVE) {
                approvedLeaveRow = a;
            } else if (st == AttendanceStatus.ABSENT) {
                absentRow = a;
            }
        }

        if (presentRow != null) {
            AttendanceStatus st = presentRow.getStatus();
            node.setFocusDayAttendanceId(presentRow.getId());
            if (presentRow.getCheckInTime() != null) {
                node.setFocusDayCheckIn(presentRow.getCheckInTime().toLocalDateTime().toLocalTime().format(ChatbotQuerySupport.TIME_FMT));
            }
            if (presentRow.getCheckOutTime() != null) {
                node.setFocusDayCheckOut(presentRow.getCheckOutTime().toLocalDateTime().toLocalTime().format(ChatbotQuerySupport.TIME_FMT));
            }
            boolean notCheckedOut = presentRow.getCheckInTime() != null && presentRow.getCheckOutTime() == null;
            node.setFocusDayNotCheckedOut(notCheckedOut);

            if (st == AttendanceStatus.LATE_AND_EARLY_LEAVE) {
                node.setFocusDayStatus(UserNodeState.STATUS_LATE_AND_EARLY_LEAVE);
                node.setFocusDayStatusLabel("Đi muộn và về sớm");
                node.setFocusDayDetail("Điểm danh muộn giờ vào ca và về sớm");
            } else if (st == AttendanceStatus.LATE) {
                node.setFocusDayStatus(UserNodeState.STATUS_LATE);
                node.setFocusDayStatusLabel("Đi muộn");
                node.setFocusDayDetail("Điểm danh muộn giờ vào ca");
            } else if (st == AttendanceStatus.EARLY_LEAVE) {
                node.setFocusDayStatus(UserNodeState.STATUS_EARLY_LEAVE);
                node.setFocusDayStatusLabel("Về sớm");
                node.setFocusDayDetail("Về sớm so với giờ ca");
            } else {
                node.setFocusDayStatus(UserNodeState.STATUS_ON_TIME);
                node.setFocusDayStatusLabel(st == AttendanceStatus.REMOTE ? "Làm từ xa" : "Đúng giờ");
                node.setFocusDayDetail(notCheckedOut ? "Đã vào ca nhưng chưa ghi nhận tan ca" : null);
            }
            return;
        }

        if (pendingRemoteRow != null) {
            node.setFocusDayAttendanceId(pendingRemoteRow.getId());
            node.setFocusDayPendingRemote(true);
            if (pendingRemoteRow.getCheckInTime() != null) {
                node.setFocusDayCheckIn(pendingRemoteRow.getCheckInTime().toLocalDateTime().toLocalTime().format(ChatbotQuerySupport.TIME_FMT));
            }
            node.setFocusDayStatus(UserNodeState.STATUS_PENDING_REMOTE);
            node.setFocusDayStatusLabel("Chờ duyệt từ xa");
            node.setFocusDayDetail("Đang chờ phê duyệt chấm công từ xa");
            return;
        }

        if (approvedLeave != null || approvedLeaveRow != null) {
            node.setFocusDayStatus(UserNodeState.STATUS_APPROVED_LEAVE);
            node.setFocusDayStatusLabel("Nghỉ có phép");
            String reason = approvedLeave != null ? approvedLeave.getReason() : null;
            node.setFocusDayLeaveReason(reason);
            node.setFocusDayDetail(reason != null && !reason.isBlank()
                    ? "Đã có đơn nghỉ phép được duyệt (" + reason + ")"
                    : "Đã có đơn nghỉ phép được duyệt");
            return;
        }

        if (absentRow != null) {
            node.setFocusDayAttendanceId(absentRow.getId());
            node.setFocusDayStatus(UserNodeState.STATUS_ABSENT);
            node.setFocusDayStatusLabel("Vắng mặt");
            node.setFocusDayDetail("Ghi nhận vắng mặt");
            return;
        }

        if (scheduledToday || !anyScheduleOnFocusDay) {
            node.setFocusDayStatus(UserNodeState.STATUS_NOT_CHECKED_IN);
            node.setFocusDayStatusLabel("Chưa điểm danh");
            node.setFocusDayDetail(scheduledToday
                    ? "Có lịch làm việc nhưng chưa ghi nhận điểm danh và không có đơn nghỉ phép"
                    : "Chưa ghi nhận điểm danh và không có đơn nghỉ phép");
        } else {
            node.setFocusDayStatus(UserNodeState.STATUS_NO_SHIFT);
            node.setFocusDayStatusLabel("Không có ca làm việc");
            node.setFocusDayDetail("Không được phân ca trong ngày");
        }
    }

    public static boolean isPresentAttendance(Attendance a) {
        if (a == null) return false;
        AttendanceStatus st = a.getStatus();
        if (st == AttendanceStatus.ABSENT
                || st == AttendanceStatus.APPROVED_LEAVE
                || st == AttendanceStatus.PENDING_REMOTE
                || st == AttendanceStatus.REJECTED) {
            return false;
        }
        return a.getCheckInTime() != null
                || st == AttendanceStatus.ON_TIME
                || st == AttendanceStatus.LATE
                || st == AttendanceStatus.EARLY_LEAVE
                || st == AttendanceStatus.LATE_AND_EARLY_LEAVE
                || st == AttendanceStatus.HALF_DAY
                || st == AttendanceStatus.REMOTE;
    }

    public static boolean isLateOrEarly(AttendanceStatus st) {
        return st == AttendanceStatus.LATE
                || st == AttendanceStatus.EARLY_LEAVE
                || st == AttendanceStatus.LATE_AND_EARLY_LEAVE;
    }
}
