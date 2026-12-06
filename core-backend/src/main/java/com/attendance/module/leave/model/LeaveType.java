package com.attendance.module.leave.model;

import com.attendance.enums.AccountStatus;
import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.sql.Timestamp;

@Entity
@Table(name = "leave_types")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@EntitySchema(
        type = EntityType.LEAVE_TYPE,
        name = "Chế độ nghỉ phép",
        aliases = {"loại phép", "loại nghỉ phép", "chế độ nghỉ", "chế độ phép", "nghỉ phép", "chế độ nghỉ việc riêng"}
)
public class LeaveType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @SchemaField(label = "Mã loại phép", aliases = {"mã", "ký hiệu"}, isPublic = true)
    @Column(name = "type_code", unique = true, nullable = false, length = 50)
    private String typeCode;

    @SchemaField(label = "Tên loại nghỉ phép", aliases = {"tên", "tên phép"}, isPublic = true)
    @Column(name = "type_name", nullable = false)
    private String typeName;

    @SchemaField(label = "Chế độ hưởng lương", aliases = {"hưởng lương", "có lương không", "có được trả lương không"}, isPublic = true)
    @Builder.Default
    @Column(name = "is_paid", nullable = false)
    private Boolean isPaid = true;

    @SchemaField(label = "Tỷ lệ lương được hưởng", aliases = {"tỷ lệ lương", "% lương", "mức hưởng"}, isPublic = true)
    @Builder.Default
    @Column(name = "salary_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal salaryRate = new BigDecimal("100.00");

    @SchemaField(label = "Trừ vào quỹ phép năm", aliases = {"trừ phép năm", "có trừ vào phép năm không"}, isPublic = true)
    @Builder.Default
    @Column(name = "deduct_annual_leave", nullable = false)
    private Boolean deductAnnualLeave = false;

    @Builder.Default
    @Column(name = "requires_attachment", nullable = false)
    private Boolean requiresAttachment = false;

    @SchemaField(label = "Số ngày nghỉ tối đa cho phép", aliases = {"được nghỉ mấy ngày", "mấy ngày", "tối đa bao nhiêu ngày", "số ngày"}, isPublic = true)
    @Column(name = "max_days_allowed")
    private Integer maxDaysAllowed;

    @Builder.Default
    @Column(name = "approval_tiers", nullable = false)
    private Integer approvalTiers = 1;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private AccountStatus status = AccountStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
