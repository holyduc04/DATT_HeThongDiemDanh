package com.attendance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.sql.Date;

@Data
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
