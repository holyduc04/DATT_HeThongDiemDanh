package com.attendance.dto;

import lombok.Data;
import java.sql.Date;

@Data
public class ScheduleRequestDTO {
    private Long userId;
    private Long shiftId;
    private Date scheduleDate;
    private String note;
}
