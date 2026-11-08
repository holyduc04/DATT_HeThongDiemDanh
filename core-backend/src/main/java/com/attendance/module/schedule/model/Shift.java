package com.attendance.module.schedule.model;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;

import com.attendance.enums.AccountStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalTime;

@Entity
@Table(name = "shifts")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntitySchema(
        type = EntityType.SHIFT,
        name = "Ca làm việc",
        aliases = {"ca", "ca làm việc", "ca làm", "shift", "lịch ca", "thời gian làm việc"}
)
public class Shift {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @SchemaField(label = "Chi nhánh áp dụng", aliases = {"chi nhánh", "áp dụng ở đâu"}, isPublic = true)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @SchemaField(label = "Mã ca làm việc", aliases = {"mã", "mã ca", "ký hiệu"}, isPublic = true)
    @Column(name = "shift_code", length = 50)
    private String shiftCode;

    @SchemaField(label = "Tên ca làm việc", aliases = {"tên ca", "tên ca làm việc"}, isPublic = true)
    @Column(name = "shift_name", nullable = false)
    private String shiftName;

    @SchemaField(label = "Giờ bắt đầu làm việc", aliases = {"giờ bắt đầu", "bắt đầu", "giờ vào ca", "vào lúc mấy giờ", "bắt đầu lúc mấy giờ", "từ mấy giờ"}, isPublic = true)
    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @SchemaField(label = "Giờ kết thúc làm việc", aliases = {"giờ kết thúc", "kết thúc", "giờ tan ca", "tan ca lúc mấy giờ", "đến mấy giờ", "tan làm"}, isPublic = true)
    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @SchemaField(label = "Bắt đầu nghỉ giữa ca", aliases = {"nghỉ trưa từ mấy giờ", "bắt đầu nghỉ trưa", "giờ nghỉ trưa"}, isPublic = true)
    @Column(name = "break_start_time")
    private LocalTime breakStartTime;

    @SchemaField(label = "Kết thúc nghỉ giữa ca", aliases = {"hết giờ nghỉ trưa", "kết thúc nghỉ trưa", "nghỉ trưa đến mấy giờ"}, isPublic = true)
    @Column(name = "break_end_time")
    private LocalTime breakEndTime;

    @Builder.Default
    @Column(name = "break_duration_minutes")
    private Integer breakDurationMinutes = 0;

    @Builder.Default
    @Column(name = "is_overnight")
    private Boolean isOvernight = false;

    @Builder.Default
    @Column(name = "night_allowance_percent")
    private Double nightAllowancePercent = 0.0;

    @Builder.Default
    @Column(name = "is_split_shift")
    private Boolean isSplitShift = false;

    @Builder.Default
    @Column(name = "status", length = 50)
    @Enumerated(EnumType.STRING)
    private AccountStatus status = AccountStatus.ACTIVE;
}
