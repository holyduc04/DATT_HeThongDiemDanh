package com.attendance.module.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepartmentMemberItem {
    private Long id;
    private String fullName;
    private String email;
    private String shiftName;
    private String status;
}
