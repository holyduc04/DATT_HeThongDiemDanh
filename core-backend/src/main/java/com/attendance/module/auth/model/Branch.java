package com.attendance.module.auth.model;

import com.attendance.enums.AccountStatus;
import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

@Entity
@Table(name = "branches")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@EntitySchema(
        type = EntityType.BRANCH,
        name = "Chi nhánh / Trụ sở",
        aliases = {"chi nhánh", "chi nhanh", "trụ sở", "tru so", "trụ sở chính", "tru so chinh", "tsc", "cơ sở", "co so", "văn phòng", "van phong"}
)
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @SchemaField(label = "Mã chi nhánh", aliases = {"mã", "ký hiệu", "code", "mã chi nhánh"}, isPublic = true)
    @Column(name = "branch_code", unique = true, nullable = false, length = 50)
    private String branchCode;

    @SchemaField(label = "Tên chi nhánh", aliases = {"tên", "tên chi nhánh", "tên cơ sở", "tên trụ sở"}, isPublic = true)
    @Column(name = "branch_name", nullable = false)
    private String branchName;

    @SchemaField(label = "Địa chỉ", aliases = {"địa chỉ", "dia chi", "ở đâu", "o dau", "vị trí", "vi tri", "nơi làm việc", "tọa lạc", "chỗ nào"}, isPublic = true)
    @Column(name = "address", nullable = false, length = 500)
    private String address;

    @Column(name = "latitude", nullable = false)
    private Double latitude;

    @Column(name = "longitude", nullable = false)
    private Double longitude;

    @SchemaField(label = "Bán kính chấm công cho phép", aliases = {"bán kính", "khoảng cách"}, isPublic = true)
    @Builder.Default
    @Column(name = "radius_meters", nullable = false)
    private Double radiusMeters = 100.0;

    @Builder.Default
    @Column(name = "accuracy_tolerance_meters", nullable = false)
    private Double accuracyToleranceMeters = 50.0;

    @Builder.Default
    @Column(name = "max_allowed_accuracy", nullable = false)
    private Double maxAllowedAccuracy = 150.0;

    @Column(name = "allowed_ip_ranges", length = 500)
    private String allowedIpRanges;

    @Column(name = "wifi_ssid", length = 100)
    private String wifiSsid;

    @Builder.Default
    @Column(name = "verification_mode", nullable = false, length = 50)
    private String verificationMode = "GPS_OR_IP";

    @SchemaField(label = "Người phụ trách", aliases = {"người phụ trách", "nguoi phu trach", "giám đốc", "giam doc", "lãnh đạo", "sếp"}, isPublic = true)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private User manager;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Branch parent;

    @Builder.Default
    @Column(name = "is_headquarters", nullable = false)
    private Boolean isHeadquarters = false;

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
