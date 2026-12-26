package com.attendance.module.system.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO tổng hợp Single Source of Truth cho cả Dashboard điều hành (Web) và Trợ lý ảo (Chatbot OVERVIEW).
 * Mọi trường đều đã lọc quyền MDO-RBAC phía server theo phạm vi của người gọi.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardOverviewDTO {

    private String date;
    private String scopeLabel;
    private String selectedDepartment;
    private List<String> availableDepartments;

    private KpiSummary kpis;
    private List<DailyTrendPoint> trend7Days;
    private List<DepartmentAttendanceRow> departmentBreakdown;
    private List<ActionQueueItem> actionQueue;
    private int totalPendingActions;
    private TimesheetPeriodSummary timesheetPeriod;
    private PayrollPeriodSummary payrollPeriod;
    private List<AttendanceAlertItem> alerts;
    private AttendanceGroups attendanceGroups;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class KpiSummary {
        private int totalEmployees;
        private int scheduledCount;
        private int checkedInCount;
        private int onTimeCount;
        private int lateCount;
        private int approvedLeaveCount;
        private int remotePendingCount;
        private int notCheckedOutCount;
        private int absentOrPendingCount;
        private double attendanceRate;
        private double onTimeRate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyTrendPoint {
        private String date;
        private String label;
        private int scheduled;
        private int onTime;
        private int late;
        private int approvedLeave;
        private int absent;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentAttendanceRow {
        private Long departmentId;
        private String departmentName;
        private int totalEmployees;
        private int scheduled;
        private int checkedIn;
        private int onTime;
        private int late;
        private int approvedLeave;
        private int absent;
        private double attendanceRate;
        private String timesheetConfirmationStatus;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ActionQueueItem {
        private String key;
        private String label;
        private int count;
        private String route;
        private String severity; // info | warning | danger
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TimesheetPeriodSummary {
        private int month;
        private int year;
        private String status; // OPEN | LOCKED | ARCHIVED | NOT_CREATED
        private String startDate;
        private String endDate;
        private int confirmedDepartments;
        private int totalDepartments;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PayrollPeriodSummary {
        private int month;
        private int year;
        private String periodStatus;
        private String latestRevisionState;
        private int totalEmployees;
        private long totalFund;
        private int pendingDisbursementOrders;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AttendanceAlertItem {
        private Long attendanceId;
        private Long userId;
        private String fullName;
        private String department;
        private String type; // LATE | NOT_CHECKED_OUT | PENDING_REMOTE
        private String checkInTime;
        private String status;
        private String detail;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AttendanceGroups {
        private List<PersonStatusItem> lateEmployees;
        private List<PersonStatusItem> approvedLeaveEmployees;
        private List<PersonStatusItem> notCheckedInEmployees;
        private List<PersonStatusItem> onTimeEmployees;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PersonStatusItem {
        private Long userId;
        private String fullName;
        private String jobTitle;
        private String departmentName;
        private String branchName;
        private String managerName;
        private String status;
        private String checkIn;
        private String checkOut;
        private String leaveReason;
        private String detail;
    }
}
