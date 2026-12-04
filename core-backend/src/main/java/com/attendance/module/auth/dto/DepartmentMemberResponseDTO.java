package com.attendance.module.auth.dto;

import com.attendance.module.auth.model.User;

/** Public organization directory fields within an authorized department scope. */
public record DepartmentMemberResponseDTO(Long id, String fullName, String email,
                                          String shiftName, String status) {
    public static DepartmentMemberResponseDTO fromEntity(User user) {
        return new DepartmentMemberResponseDTO(
                user.getId(), user.getFullName(), user.getEmail(),
                user.getShift() == null ? null : user.getShift().getShiftName(),
                user.getStatus() == null ? null : user.getStatus().value());
    }
}
