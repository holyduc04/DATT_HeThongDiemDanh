package com.attendance.module.leave.dto;

import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.model.LeaveType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveRequestDTO {
    private Long id;
    private Long userId;
    private String userName;
    private String department;
    private String type;
    private String requestKind;
    private String payPolicy;
    private Boolean acceptUnpaidExcess;
    private Boolean acceptUnpaidLeave;
    private Date startDate;
    private Date endDate;
    private String reason;
    private String status;
    private Timestamp createdAt;
    private String attachmentPath;
    private String employeeCode;
    private List<Day> days;
    private Long paidAnnualDays;
    private Long unpaidDays;
    private Long paidPersonalDays;
    private Long socialInsuranceDays;
    private Long leaveTypeId;
    private String leaveTypeCode;
    private String leaveTypeName;
    private Boolean isPaid;
    private BigDecimal salaryRate;
    private Boolean deductAnnualLeave;
    private Boolean requiresAttachment;
    private Integer approvalTiers;
    private Integer currentApprovalTier;
    private String rejectionReason;
    private Long otShiftId;
    private LocalDateTime otStartAt;
    private LocalDateTime otEndAt;

    public record Day(LocalDate date, String payType, Integer leaveYear) {
        public static Day fromEntity(LeaveRequestDay entity) {
            return new Day(entity.getLeaveDate(), entity.getPayType(), entity.getLeaveYear());
        }
    }

    public static LeaveRequestDTO fromEntity(EmployeeRequest entity) {
        if (entity == null) {
            return null;
        }
        EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(entity.getPayloadJson());
        List<LeaveRequestDay> days = entity.getDays() != null ? entity.getDays() : List.of();
        String kind = entity.getRequestType() == EmployeeRequestType.OVERTIME ? "OVERTIME" : "LEAVE";
        LeaveType lt = entity.getLeaveType();

        return LeaveRequestDTO.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getId() : null)
                .userName(entity.getUser() != null ? entity.getUser().getFullName() : null)
                .department(entity.getUser() != null ? entity.getUser().getDepartment() : null)
                .employeeCode(entity.getUser() != null ? entity.getUser().getEmployeeCode() : null)
                .type(payload.type() != null ? payload.type() : ("OVERTIME".equals(kind) ? "OT" : "LEAVE"))
                .requestKind(kind)
                .payPolicy(payload.payPolicy())
                .acceptUnpaidExcess(Boolean.TRUE.equals(payload.acceptUnpaidExcess()))
                .acceptUnpaidLeave(Boolean.TRUE.equals(payload.acceptUnpaidLeave()))
                .startDate(entity.getStartDate())
                .endDate(entity.getEndDate())
                .reason(entity.getReason())
                .status(entity.getStatus() != null ? entity.getStatus().value() : null)
                .createdAt(entity.getCreatedAt())
                .attachmentPath(entity.getAttachmentPath())
                .days(days.stream().map(Day::fromEntity).toList())
                .paidAnnualDays(days.stream().filter(d -> "PAID_ANNUAL".equals(d.getPayType())).count())
                .unpaidDays(days.stream().filter(d -> "UNPAID".equals(d.getPayType())).count())
                .paidPersonalDays(days.stream().filter(d -> "PAID_PERSONAL".equals(d.getPayType())).count())
                .socialInsuranceDays(days.stream().filter(d -> "SOCIAL_INSURANCE".equals(d.getPayType())).count())
                .leaveTypeId(payload.leaveTypeId() != null ? payload.leaveTypeId() : (lt != null ? lt.getId() : null))
                .leaveTypeCode(payload.leaveTypeCode() != null ? payload.leaveTypeCode() : (lt != null ? lt.getTypeCode() : null))
                .leaveTypeName(payload.leaveTypeName() != null ? payload.leaveTypeName() : (lt != null ? lt.getTypeName() : null))
                .isPaid(payload.isPaid() != null ? payload.isPaid() : (lt != null ? lt.getIsPaid() : null))
                .salaryRate(payload.salaryRate() != null ? payload.salaryRate() : (lt != null ? lt.getSalaryRate() : null))
                .deductAnnualLeave(payload.deductAnnualLeave() != null ? payload.deductAnnualLeave() : (lt != null ? lt.getDeductAnnualLeave() : null))
                .requiresAttachment(lt != null ? lt.getRequiresAttachment() : null)
                .approvalTiers(payload.approvalTiers() != null ? payload.approvalTiers() : (lt != null && lt.getApprovalTiers() != null ? lt.getApprovalTiers() : 1))
                .currentApprovalTier(payload.currentApprovalTier() != null ? payload.currentApprovalTier() : 1)
                .rejectionReason(payload.rejectionReason())
                .otShiftId(payload.otShiftId())
                .otStartAt(payload.otStartLocalDateTime())
                .otEndAt(payload.otEndLocalDateTime())
                .build();
    }
}
