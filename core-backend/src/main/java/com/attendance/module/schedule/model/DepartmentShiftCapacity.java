package com.attendance.module.schedule.model;

import com.attendance.module.auth.model.Department;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "department_shift_capacities", uniqueConstraints =
        @UniqueConstraint(name = "uq_department_shift_capacity", columnNames = {"department_id", "shift_id"}))
@Getter
@Setter
public class DepartmentShiftCapacity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shift_id", nullable = false)
    private Shift shift;

    @Column(name = "max_slots", nullable = false)
    private Integer maxSlots = 0;
}
