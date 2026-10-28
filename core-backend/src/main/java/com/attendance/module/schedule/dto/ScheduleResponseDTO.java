package com.attendance.module.schedule.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.sql.Date;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleResponseDTO {
    private Long id;
    private Long userId;
    private String employeeCode;
    private String fullName;
    private Long shiftId;
    private String shiftName;
    private Date scheduleDate;
    private String note;
}
