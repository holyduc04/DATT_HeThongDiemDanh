package com.attendance.model;

import jakarta.persistence.*;
import lombok.Data;
import java.sql.Date;
import java.sql.Timestamp;

@Entity
@Table(name = "attendances")
@Data // Lombok đã lo toàn bộ Getter/Setter, không cần viết tay!
public class Attendance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    private Date date;
    private Timestamp checkInTime;
    private String status;
    private String note;

    @Column(name = "total_hours")
    private Integer totalHours; // Lưu tổng số phút làm việc

    @Column(name = "snapshot_path")
    private String snapshotPath;

    @Column(name = "snapshot_out_path")
    private String snapshotOutPath; // Ảnh lúc ra về

    @Column(name = "check_out_time")
    private java.sql.Timestamp checkOutTime;

    // Biến ảo dùng để nhận chuỗi ảnh từ Webcam do Frontend gửi xuống
    @Transient
    private String snapshotBase64;
}