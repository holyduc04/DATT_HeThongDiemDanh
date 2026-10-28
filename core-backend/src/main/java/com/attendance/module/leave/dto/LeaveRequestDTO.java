package com.attendance.module.leave.dto;

import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.leave.model.LeaveRequestDay;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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
    private String insuranceClaimStatus;
    private String personalLeaveEvent;
    private String rejectionReason;
    private String insuranceClaimReference;
    private String insuranceClaimNote;
    private Long insuranceBenefitAmount;
    private Long otShiftId;
    private LocalDateTime otStartAt;
    private LocalDateTime otEndAt;

    public record Day(LocalDate date, String payType, Integer leaveYear) {
        public static Day fromEntity(LeaveRequestDay entity) {
            return new Day(entity.getLeaveDate(), entity.getPayType(), entity.getLeaveYear());
        }
    }

    // Hàm chuyển đổi từ Entity sang DTO sử dụng Builder
    public static LeaveRequestDTO fromEntity(LeaveRequest entity) {
        if (entity == null) {
            return null;
        }

        return LeaveRequestDTO.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getId() : null)
                .userName(entity.getUser() != null ? entity.getUser().getFullName() : null)
                .department(entity.getUser() != null ? entity.getUser().getDepartment() : null)
                .employeeCode(entity.getUser() != null ? entity.getUser().getEmployeeCode() : null)
                .type(entity.getType())
                .requestKind(entity.getRequestKind())
                .payPolicy(entity.getPayPolicy())
                .acceptUnpaidExcess(entity.getAcceptUnpaidExcess())
                .acceptUnpaidLeave(entity.getAcceptUnpaidLeave())
                .startDate(entity.getStartDate())
                .endDate(entity.getEndDate())
                .reason(entity.getReason())
                .status(entity.getStatus().value())
                .createdAt(entity.getCreatedAt())
                .attachmentPath(entity.getAttachmentPath())
                .days(entity.getDays().stream().map(Day::fromEntity).toList())
                .paidAnnualDays(entity.getDays().stream().filter(d -> "PAID_ANNUAL".equals(d.getPayType())).count())
                .unpaidDays(entity.getDays().stream().filter(d -> "UNPAID".equals(d.getPayType())).count())
                .insuranceClaimStatus(entity.getInsuranceClaimStatus())
                .personalLeaveEvent(entity.getPersonalLeaveEvent())
                .rejectionReason(entity.getRejectionReason())
                .insuranceClaimReference(entity.getInsuranceClaimReference())
                .insuranceClaimNote(entity.getInsuranceClaimNote())
                .insuranceBenefitAmount(entity.getInsuranceBenefitAmount())
                .otShiftId(entity.getOtShiftId())
                .otStartAt(entity.getOtStartAt())
                .otEndAt(entity.getOtEndAt())
                .build();
    }
}
