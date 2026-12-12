package com.attendance.module.attendance.dto;

import com.attendance.enums.TimesheetDeptConfirmationStatus;
import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TimesheetDeptConfirmationDTO {
    private Long id;
    private Long periodId;
    private Integer revisionNumber;
    private Long departmentId;
    private String departmentName;
    private Long branchId;
    private String branchName;
    private Long managerId;
    private String managerName;
    private TimesheetDeptConfirmationStatus status;
    private Long confirmedBy;
    private String confirmedByName;
    private LocalDateTime confirmedAt;
    private String note;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static TimesheetDeptConfirmationDTO fromEntity(
            TimesheetDeptConfirmation entity,
            Department department,
            String confirmedByName) {
        if (entity == null) {
            return null;
        }
        Branch branch = department != null ? department.getBranch() : null;
        User manager = department != null ? department.getManager() : null;
        return TimesheetDeptConfirmationDTO.builder()
                .id(entity.getId())
                .periodId(entity.getPeriodId())
                .revisionNumber(entity.getRevisionNumber())
                .departmentId(entity.getDepartmentId())
                .departmentName(department != null ? department.getDepartmentName() : null)
                .branchId(branch != null ? branch.getId() : null)
                .branchName(branch != null ? branch.getBranchName() : null)
                .managerId(manager != null ? manager.getId() : null)
                .managerName(manager != null ? manager.getFullName() : null)
                .status(entity.getStatus())
                .confirmedBy(entity.getConfirmedBy())
                .confirmedByName(confirmedByName)
                .confirmedAt(entity.getConfirmedAt())
                .note(entity.getNote())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
