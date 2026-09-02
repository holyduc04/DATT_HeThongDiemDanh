package com.attendance.model;

import jakarta.persistence.*;
import lombok.Data;

import java.sql.Date;

@Entity
@Table(name = "user_shift_schedules", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "schedule_date"})
})
@Data
public class UserShiftSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne
    @JoinColumn(name = "shift_id", nullable = false)
    private Shift shift;

    @Column(name = "schedule_date", nullable = false)
    private Date scheduleDate;

    @Column(name = "note")
    private String note;
}
