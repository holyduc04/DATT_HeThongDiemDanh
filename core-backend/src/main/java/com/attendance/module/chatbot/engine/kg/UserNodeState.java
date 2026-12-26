package com.attendance.module.chatbot.engine.kg;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.EmployeeRequest;

import java.time.LocalDate;
import java.util.*;

/**
 * Trạng thái hợp nhất của 1 đỉnh nhân sự ({@code USER}) bên trong {@link MaterializedSubgraph}:
 * kết hợp thuộc tính cấu trúc từ Base Graph ({@code ORG}) với các lớp cạnh động
 * ({@code SCHEDULE}, {@code LEAVE}, {@code ATTENDANCE}) trong cùng lát cắt thời gian.
 */
public class UserNodeState {

    public static final String STATUS_ON_TIME = "ON_TIME";
    public static final String STATUS_LATE = "LATE";
    public static final String STATUS_EARLY_LEAVE = "EARLY_LEAVE";
    public static final String STATUS_LATE_AND_EARLY_LEAVE = "LATE_AND_EARLY_LEAVE";
    public static final String STATUS_APPROVED_LEAVE = "APPROVED_LEAVE";
    public static final String STATUS_PENDING_REMOTE = "PENDING_REMOTE";
    public static final String STATUS_NOT_CHECKED_IN = "NOT_CHECKED_IN";
    public static final String STATUS_ABSENT = "ABSENT";
    public static final String STATUS_NO_SHIFT = "NO_SHIFT";

    // Base Graph (ORG)
    private final Long userId;
    private final User user;
    private final String fullName;
    private final String email;
    private final String jobTitle;
    private final Long departmentId;
    private final String departmentName;
    private final Long branchId;
    private final String branchName;
    private final String managerName;

    // Overlay SCHEDULE
    private final Set<LocalDate> scheduledDates = new LinkedHashSet<>();

    // Overlay LEAVE (đơn nghỉ đã duyệt theo ngày)
    private final Map<LocalDate, EmployeeRequest> approvedLeaveByDate = new LinkedHashMap<>();

    // Overlay ATTENDANCE (bản ghi chấm công theo ngày)
    private final Map<LocalDate, List<Attendance>> attendancesByDate = new LinkedHashMap<>();

    // Schema-Driven & Computed Dynamic Facets (vd: compensation, employmentProfile, insuranceEnrollment, salaryAdvances...)
    private final Map<String, Object> dynamicFacets = new LinkedHashMap<>();

    // Trạng thái tổng hợp cho ngày tiêu điểm (endDate / singleDay) hoặc khoảng ngày
    private int workingDays;
    private int onTimeDays;
    private int lateCount;
    private int earlyLeaveCount;
    private int absentCount;
    private int approvedLeaveDays;
    private int notCheckedInDays;

    // Chi tiết ngày tiêu điểm (khi tra cứu 1 ngày hoặc ngày cuối của khoảng ngày)
    private String focusDayStatus = STATUS_NOT_CHECKED_IN;
    private String focusDayStatusLabel = "Chưa điểm danh";
    private String focusDayCheckIn;
    private String focusDayCheckOut;
    private Long focusDayAttendanceId;
    private boolean focusDayNotCheckedOut;
    private boolean focusDayPendingRemote;
    private String focusDayDetail;
    private String focusDayLeaveReason;

    public UserNodeState(
            User user,
            String jobTitle,
            Long departmentId,
            String departmentName,
            Long branchId,
            String branchName,
            String managerName) {
        this.user = user;
        this.userId = user != null ? user.getId() : null;
        this.fullName = user != null ? user.getFullName() : null;
        this.email = user != null ? user.getEmail() : null;
        this.jobTitle = jobTitle;
        this.departmentId = departmentId;
        this.departmentName = departmentName;
        this.branchId = branchId;
        this.branchName = branchName;
        this.managerName = managerName;
    }

    public Long getUserId() { return userId; }
    public User getUser() { return user; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getJobTitle() { return jobTitle; }
    public Long getDepartmentId() { return departmentId; }
    public String getDepartmentName() { return departmentName; }
    public Long getBranchId() { return branchId; }
    public String getBranchName() { return branchName; }
    public String getManagerName() { return managerName; }

    public Set<LocalDate> getScheduledDates() { return scheduledDates; }
    public Map<LocalDate, EmployeeRequest> getApprovedLeaveByDate() { return approvedLeaveByDate; }
    public Map<LocalDate, List<Attendance>> getAttendancesByDate() { return attendancesByDate; }
    public Map<String, Object> getDynamicFacets() { return dynamicFacets; }

    public void putDynamicFacet(String key, Object value) {
        if (key != null && !key.isBlank() && value != null) {
            dynamicFacets.put(key, value);
        }
    }

    public Object getDynamicFacet(String key) {
        return dynamicFacets.get(key);
    }

    public void addScheduledDate(LocalDate date) {
        if (date != null) scheduledDates.add(date);
    }

    public void putApprovedLeave(LocalDate date, EmployeeRequest req) {
        if (date != null && req != null) {
            approvedLeaveByDate.putIfAbsent(date, req);
        }
    }

    public void addAttendance(LocalDate date, Attendance att) {
        if (date != null && att != null) {
            attendancesByDate.computeIfAbsent(date, k -> new ArrayList<>()).add(att);
        }
    }

    public int getWorkingDays() { return workingDays; }
    public void setWorkingDays(int workingDays) { this.workingDays = workingDays; }
    public int getOnTimeDays() { return onTimeDays; }
    public void setOnTimeDays(int onTimeDays) { this.onTimeDays = onTimeDays; }
    public int getLateCount() { return lateCount; }
    public void setLateCount(int lateCount) { this.lateCount = lateCount; }
    public int getEarlyLeaveCount() { return earlyLeaveCount; }
    public void setEarlyLeaveCount(int earlyLeaveCount) { this.earlyLeaveCount = earlyLeaveCount; }
    public int getAbsentCount() { return absentCount; }
    public void setAbsentCount(int absentCount) { this.absentCount = absentCount; }
    public int getApprovedLeaveDays() { return approvedLeaveDays; }
    public void setApprovedLeaveDays(int approvedLeaveDays) { this.approvedLeaveDays = approvedLeaveDays; }
    public int getNotCheckedInDays() { return notCheckedInDays; }
    public void setNotCheckedInDays(int notCheckedInDays) { this.notCheckedInDays = notCheckedInDays; }

    public String getFocusDayStatus() { return focusDayStatus; }
    public void setFocusDayStatus(String focusDayStatus) { this.focusDayStatus = focusDayStatus; }
    public String getFocusDayStatusLabel() { return focusDayStatusLabel; }
    public void setFocusDayStatusLabel(String focusDayStatusLabel) { this.focusDayStatusLabel = focusDayStatusLabel; }
    public String getFocusDayCheckIn() { return focusDayCheckIn; }
    public void setFocusDayCheckIn(String focusDayCheckIn) { this.focusDayCheckIn = focusDayCheckIn; }
    public String getFocusDayCheckOut() { return focusDayCheckOut; }
    public void setFocusDayCheckOut(String focusDayCheckOut) { this.focusDayCheckOut = focusDayCheckOut; }
    public Long getFocusDayAttendanceId() { return focusDayAttendanceId; }
    public void setFocusDayAttendanceId(Long focusDayAttendanceId) { this.focusDayAttendanceId = focusDayAttendanceId; }
    public boolean isFocusDayNotCheckedOut() { return focusDayNotCheckedOut; }
    public void setFocusDayNotCheckedOut(boolean focusDayNotCheckedOut) { this.focusDayNotCheckedOut = focusDayNotCheckedOut; }
    public boolean isFocusDayPendingRemote() { return focusDayPendingRemote; }
    public void setFocusDayPendingRemote(boolean focusDayPendingRemote) { this.focusDayPendingRemote = focusDayPendingRemote; }
    public String getFocusDayDetail() { return focusDayDetail; }
    public void setFocusDayDetail(String focusDayDetail) { this.focusDayDetail = focusDayDetail; }
    public String getFocusDayLeaveReason() { return focusDayLeaveReason; }
    public void setFocusDayLeaveReason(String focusDayLeaveReason) { this.focusDayLeaveReason = focusDayLeaveReason; }

    public boolean isPresentOnFocusDay() {
        return STATUS_ON_TIME.equals(focusDayStatus)
                || STATUS_LATE.equals(focusDayStatus)
                || STATUS_EARLY_LEAVE.equals(focusDayStatus)
                || STATUS_LATE_AND_EARLY_LEAVE.equals(focusDayStatus);
    }

    public boolean isLateOrEarlyOnFocusDay() {
        return STATUS_LATE.equals(focusDayStatus)
                || STATUS_EARLY_LEAVE.equals(focusDayStatus)
                || STATUS_LATE_AND_EARLY_LEAVE.equals(focusDayStatus);
    }

    /** Xuất thẻ thực thể giàu ngữ cảnh đồ thị (ORG + Trạng thái động) dùng chung cho Chatbot & Overview. */
    public Map<String, Object> toEnrichedPersonMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userId", userId);
        m.put("fullName", fullName);
        if (email != null && !email.isBlank()) m.put("email", email);
        if (jobTitle != null && !jobTitle.isBlank()) m.put("jobTitle", jobTitle);
        if (departmentName != null && !departmentName.isBlank()) m.put("departmentName", departmentName);
        if (branchName != null && !branchName.isBlank()) m.put("branchName", branchName);
        if (managerName != null && !managerName.isBlank()) m.put("managerName", managerName);
        m.put("status", focusDayStatusLabel);
        if (focusDayCheckIn != null) m.put("checkIn", focusDayCheckIn);
        if (focusDayCheckOut != null) m.put("checkOut", focusDayCheckOut);
        if (focusDayLeaveReason != null && !focusDayLeaveReason.isBlank()) m.put("leaveReason", focusDayLeaveReason);
        if (focusDayDetail != null && !focusDayDetail.isBlank()) m.put("detail", focusDayDetail);
        return m;
    }
}
