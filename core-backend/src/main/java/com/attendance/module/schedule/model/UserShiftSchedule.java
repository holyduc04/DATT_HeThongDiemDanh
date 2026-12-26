package com.attendance.module.schedule.model;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Date;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_shift_schedules", uniqueConstraints = {
        @UniqueConstraint(name = "uk_schedule_user_date_shift", columnNames = {"user_id", "schedule_date", "shift_id"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @Column(name = "schedule_date", nullable = false)
    private Date scheduleDate;

    @Column(name = "note")
    private String note;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_by")
    private User assignedBy;

    /**
     * Mốc thời gian phân ca thủ công / đổi ca gần nhất để phân giải LIFO (Last-Write-Wins)
     * với {@code calendar_exceptions}. Ca tự động sinh mặc định giữ {@code null}.
     */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
