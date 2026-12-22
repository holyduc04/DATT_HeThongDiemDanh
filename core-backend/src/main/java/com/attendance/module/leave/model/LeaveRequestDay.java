package com.attendance.module.leave.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;

@Entity
@Table(name = "leave_request_days")
@Getter
@Setter
public class LeaveRequestDay {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_id", nullable = false)
    private EmployeeRequest leaveRequest;
    @Column(name = "leave_date", nullable = false)
    private LocalDate leaveDate;
    @Column(name = "pay_type", nullable = false)
    private String payType;
    @Column(name = "leave_year", nullable = false)
    private Integer leaveYear;
    @Column(name = "counts_against_period", nullable = false)
    private Boolean countsAgainstPeriod = true;
    @Column(name = "exempted_by_exception_id")
    private Long exemptedByExceptionId;
}
