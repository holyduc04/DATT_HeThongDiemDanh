# TÀI LIỆU THIẾT KẾ MÔ HÌNH DỮ LIỆU QUAN HỆ & TỪ ĐIỂN DỮ LIỆU 13 BẢNG
## HỆ THỐNG ĐIỂM DANH SINH TRẮC HỌC, QUẢN TRỊ CA KÍP & TÍNH LƯƠNG ĐA CHI NHÁNH
### (Relational Data Model, Mermaid ERD, Data Dictionary, Integrity Constraints & Indexes Strategy)

> **Mã tài liệu:** SPEC-DB-R2-01  
> **Dự án:** Hệ thống Chấm công Khuôn mặt & Quản trị Nhân sự Đa Chi nhánh (`DATT_HeThongDiemDanh`)  
> **Module chịu trách nhiệm:** Enterprise Relational Database Layer (MySQL 8.0+ / InnoDB Engine)  
> **Chuyên trách soạn thảo:** Data Modeler (Worker M2)  
> **Tài liệu căn cứ:** `ORIGINAL_REQUEST.md`, `AGENTS.md`, `PROJECT.md`, `docs/PTTK.md`, `docs/attendance-edge-cases.md`, `docs/Architecture.md`  
> **Bộ mã ký tự & Sắp chiếu:** `utf8mb4` / `utf8mb4_unicode_ci`  
> **Ngày phê chuẩn:** 19/09/2026  
> **Trạng thái:** Production-Ready Specification (Chuẩn hóa chính thức cho Milestone M2 & làm căn cứ cho DDL Migration M3)

---

## MỤC LỤC TỔNG THỂ

1. [TỔNG QUAN VÀ MỤC TIÊU KIẾN TRÚC DỮ LIỆU](#1-tổng-quan-và-mục-tiêu-kiến-trúc-dữ-liệu)
2. [PHẦN 1: SƠ ĐỒ THỰC THỂ QUAN HỆ CHI TIẾT (MERMAID ERD 13 BẢNG)](#phần-1-sơ-đồ-thực-thể-quan-hệ-chi-tiết-mermaid-erd-13-bảng)
   - 2.1. Sơ đồ Thực thể Quan hệ Toàn diện (Mermaid ERD)
   - 2.2. Phân tích Lực số Quan hệ (Cardinality Analysis) & Các Cầu nối N:N
   - 2.3. Ma trận Tham chiếu Quan hệ Liên Bảng (Cross-Entity Relationship Matrix)
3. [PHẦN 2: TỪ ĐIỂN DỮ LIỆU CHI TIẾT (DATA DICTIONARY 13 BẢNG)](#phần-2-từ-điển-dữ-liệu-chi-tiết-data-dictionary-13-bảng)
   - Bảng 1: `branches` — Danh mục Chi nhánh & Vị trí Hàng rào Địa lý
   - Bảng 2: `users` — Danh mục Nhân viên, Tài khoản & Chi nhánh Cơ sở
   - Bảng 3: `shifts` — Danh mục Ca làm việc (Hành chính, Ca đêm, Ca gãy)
   - Bảng 4: `user_shift_schedules` — Lịch Phân ca Làm việc Nhân sự
   - Bảng 5: `attendances` — Dữ liệu Điểm danh, Giờ công & Tọa độ Sinh trắc
   - Bảng 6: `business_trip_requests` — Lệnh & Đơn Công tác Chéo Cơ sở
   - Bảng 7: `leave_requests` — Đơn Xin Nghỉ phép & Đăng ký Làm thêm giờ (OT)
   - Bảng 8: `attendance_corrections` — Đơn Giải trình & Bổ sung Giờ công
   - Bảng 9: `shift_change_requests` — Đơn Xin Đổi ca Làm việc
   - Bảng 10: `payroll_periods` — Danh mục Kỳ lương & Trạng thái Đóng sổ
   - Bảng 11: `payroll_snapshots` — Bảng lương Đóng băng Bất biến (SHA-256 Hash)
   - Bảng 12: `payroll_adjustments` — Điều chỉnh Bù trừ Kỳ trước (Retro-pay)
   - Bảng 13: `audit_logs` — Nhật ký Truy vết Kiểm toán An ninh Độc lập
4. [PHẦN 3: TOÀN BỘ CÁC RÀNG BUỘC TOÀN VẸN (INTEGRITY CONSTRAINTS ARCHITECTURE)](#phần-3-toàn-bộ-các-ràng-buộc-toàn-vẹn-integrity-constraints-architecture)
   - 3.1. Kiến trúc Khóa chính (Primary Keys Architecture)
   - 3.2. Ma trận Khóa ngoại (Foreign Keys) & Hành vi Tham chiếu Chi tiết
   - 3.3. Ràng buộc Duy nhất (Unique Constraints - UK) & Giải pháp Ca Gãy Triệt Để
   - 3.4. Ràng buộc Kiểm tra Miền Giá trị (Domain CHECK Constraints in MySQL 8)
5. [PHẦN 4: CHIẾN LƯỢC CHỈ MỤC HIỆU NĂNG (PERFORMANCE INDEXES STRATEGY)](#phần-4-chiến-lược-chỉ-mục-hiệu-năng-performance-indexes-strategy)
   - 4.1. Nguyên tắc Thiết kế Chỉ mục B-Tree & Composite Index
   - 4.2. Danh mục Chỉ mục Tối ưu hóa theo 6 Phân hệ Nghiệp vụ
   - 4.3. Bảng Đánh giá Tác động Truy vấn & Tối ưu hóa Đọc/Ghi (Read/Write Trade-offs)
6. [HƯỚNG DẪN CHUYỂN GIAO & TÍCH HỢP CHO MILESTONE TIẾP THEO](#6-hướng-dẫn-chuyển-giao--tích-hợp-cho-milestone-tiếp-theo)

---

## 1. TỔNG QUAN VÀ MỤC TIÊU KIẾN TRÚC DỮ LIỆU

### 1.1. Bối cảnh Nâng cấp
Hệ thống chấm công nguyên bản của dự án (`as-built`) được xây dựng trên 8 thực thể JPA với cơ chế tự sinh bảng `ddl-auto: update` của Hibernate. Khi doanh nghiệp mở rộng quy mô lên mô hình Tập đoàn / Chuỗi đa cơ sở với ca kíp phức tạp và yêu cầu kiểm toán bảng lương chặt chẽ, mô hình dữ liệu cũ bộc lộ 4 điểm nghẽn nghiêm trọng:
1. **Lỗi Xung đột Ca Gãy (Split Shift Bottleneck):** Ràng buộc duy nhất `uk_attendance_user_date (user_id, date)` trên bảng `attendances` và `(user_id, schedule_date)` trên bảng `user_shift_schedules` ngăn chặn hoàn toàn việc một nhân viên làm 2 ca tách biệt trong 1 ngày (phát sinh lỗi `DuplicateKeyException` tại lượt check-in thứ hai). Đồng thời, bảng `attendances` thiếu hoàn toàn trường `shift_id`.
2. **Thiếu Hạ tầng Đa Chi nhánh (Multi-Branch Deficiency):** Không có bảng `branches`, tọa độ Geofence bị hardcode đơn điểm trong cấu hình, bảng `users` không có `branch_id` (Home Branch), không có cơ chế quản lý điều động hoặc công tác chéo cơ sở (`business_trip_requests`).
3. **Thiếu vắng Mô hình Đóng băng Bảng lương Bất biến (Frozen Payroll Absence):** Hệ thống cũ tính lương hoàn toàn động (on-the-fly) tại thời điểm truy vấn từ dữ liệu chấm công thô. Điều này dẫn tới việc dữ liệu quá khứ bị biến dạng khi nhân viên được tăng lương cơ bản hoặc khi có giải trình công muộn; không có bảng lưu snapshot bảng lương và không có cơ chế bù trừ kỳ trước (Retro-pay Adjustment).
4. **Thiếu Phân cấp Phê duyệt 2 Tầng (2-Tier Approval Workflow):** Thiếu cấu trúc lưu vết trạng thái duyệt 2 cấp giữa Trưởng chi nhánh (Cấp 1) và Ban Giám đốc / Trưởng phòng Nhân sự (Cấp 2).

### 1.2. Mục tiêu Thiết kế Chuẩn mực (Design Objectives)
Tài liệu này xác lập mô hình 13 bảng quan hệ chuẩn hóa cao theo dạng chuẩn 3NF (Third Normal Form), đảm bảo:
- **Tính Toàn vẹn Tham chiếu (Referential Integrity):** Khóa ngoại chặt chẽ, quy định rõ hành vi `ON DELETE RESTRICT` cho dữ liệu tài chính/danh mục cốt lõi và `ON DELETE CASCADE` cho các bảng phụ thuộc trực tiếp.
- **Tính Bất biến Kiểm toán (Audit Immutability & Financial Non-repudiation):** Bảng lương đóng băng với mã băm toàn vẹn SHA-256 (`record_hash`), độc lập với các thay đổi thông tin nhân sự trong tương lai.
- **Khắc phục Triệt để Lỗi Ca Gãy:** Chuyển đổi thành công sang bộ khóa duy nhất 3 thành phần `(user_id, date, shift_id)` và `(user_id, schedule_date, shift_id)`.
- **Hiệu năng Truy vấn Cao (High Concurrency Performance):** Xây dựng bộ chỉ mục (Indexes) Composite chuyên sâu phục vụ Scheduler quét tự động cuối ngày, đối soát chấm công theo chi nhánh và nạp dữ liệu tính lương tức thời.

---

## PHẦN 1: SƠ ĐỒ THỰC THỂ QUAN HỆ CHI TIẾT (MERMAID ERD 13 BẢNG)

### 2.1. Sơ đồ Thực thể Quan hệ Toàn diện (Mermaid ERD)

```mermaid
erDiagram
    %% ------------------------------------------------------------------------
    %% QUAN HỆ TỪ CHI NHÁNH (BRANCHES) ĐẾN CÁC THỰC THỂ
    %% ------------------------------------------------------------------------
    BRANCHES ||--o{ USERS : "thuộc chi nhánh cơ sở (home_branch_id)"
    BRANCHES ||--o{ SHIFTS : "áp dụng ca làm việc cục bộ (branch_id)"
    BRANCHES ||--o{ USER_SHIFT_SCHEDULES : "chi nhánh làm việc thực tế"
    BRANCHES ||--o{ ATTENDANCES : "địa điểm thực hiện chấm công"
    BRANCHES ||--o{ BUSINESS_TRIP_REQUESTS : "chi nhánh xuất phát (from_branch_id)"
    BRANCHES ||--o{ BUSINESS_TRIP_REQUESTS : "chi nhánh đến công tác (destination_branch_id)"
    BRANCHES ||--o{ PAYROLL_SNAPSHOTS : "ghi nhận hạch toán chi phí lương"

    %% ------------------------------------------------------------------------
    %% QUAN HỆ TỪ NGƯỜI DÙNG (USERS) ĐẾN CÁC THỰC THỂ
    %% ------------------------------------------------------------------------
    USERS ||--o{ USER_SHIFT_SCHEDULES : "được phân công ca làm việc"
    USERS ||--o{ ATTENDANCES : "thực hiện chấm công"
    USERS ||--o{ BUSINESS_TRIP_REQUESTS : "lập đơn xin công tác"
    USERS ||--o{ LEAVE_REQUESTS : "nộp đơn nghỉ phép hoặc OT"
    USERS ||--o{ ATTENDANCE_CORRECTIONS : "nộp đơn giải trình giờ công"
    USERS ||--o{ SHIFT_CHANGE_REQUESTS : "tạo yêu cầu đổi ca"
    USERS ||--o{ PAYROLL_SNAPSHOTS : "nhận phiếu lương kỳ đóng băng"
    USERS ||--o{ PAYROLL_ADJUSTMENTS : "bị truy thu hoặc hưởng truy lĩnh"
    USERS }o--o| SHIFTS : "gán ca làm việc mặc định"
    USERS ||--o{ BRANCHES : "bổ nhiệm làm trưởng chi nhánh (manager_id)"
    USERS ||--o{ SHIFT_CHANGE_REQUESTS : "đối tác đổi chéo ca (target_user_id)"
    USERS ||--o{ USER_SHIFT_SCHEDULES : "quản lý phân ca (assigned_by)"
    USERS ||--o{ PAYROLL_PERIODS : "kế toán trưởng khóa sổ kỳ lương (frozen_by)"
    USERS ||--o{ PAYROLL_ADJUSTMENTS : "kế toán trưởng duyệt khoản bù trừ (approved_by)"

    %% ------------------------------------------------------------------------
    %% QUAN HỆ TỪ CA LÀM VIỆC (SHIFTS) ĐẾN CÁC THỰC THỂ
    %% ------------------------------------------------------------------------
    SHIFTS ||--o{ USER_SHIFT_SCHEDULES : "được xếp vào lịch phân ca"
    SHIFTS ||--o{ ATTENDANCES : "áp dụng cho lượt chấm công"
    SHIFTS ||--o{ SHIFT_CHANGE_REQUESTS : "ca làm việc hiện tại (current_shift_id)"
    SHIFTS ||--o{ SHIFT_CHANGE_REQUESTS : "ca làm việc mong muốn (requested_shift_id)"
    SHIFTS ||--o{ ATTENDANCE_CORRECTIONS : "ca làm việc được yêu cầu giải trình"

    %% ------------------------------------------------------------------------
    %% QUAN HỆ TỪ ĐIỂM DANH (ATTENDANCES) ĐẾN GIẢI TRÌNH CÔNG
    %% ------------------------------------------------------------------------
    ATTENDANCES ||--o{ ATTENDANCE_CORRECTIONS : "bản ghi điểm danh gốc cần sửa (attendance_id)"

    %% ------------------------------------------------------------------------
    %% QUAN HỆ TỪ KỲ LƯƠNG (PAYROLL_PERIODS) ĐẾN BẢNG LƯƠNG & BÙ TRỪ
    %% ------------------------------------------------------------------------
    PAYROLL_PERIODS ||--o{ PAYROLL_SNAPSHOTS : "chứa bảng lương chi tiết từng nhân sự"
    PAYROLL_PERIODS ||--o{ PAYROLL_ADJUSTMENTS : "kỳ phát sinh sai lệch gốc (source_period_id)"
    PAYROLL_PERIODS ||--o{ PAYROLL_ADJUSTMENTS : "kỳ áp dụng khoản bù trừ tiền (target_period_id)"

    %% ------------------------------------------------------------------------
    %% ĐẶC TẢ THUỘC TÍNH CHI TIẾT TỪNG THỰC THỂ (13 BẢNG)
    %% ------------------------------------------------------------------------
    BRANCHES {
        BIGINT id PK "Mã định danh chi nhánh"
        VARCHAR branch_code UK "Mã viết tắt duy nhất (HQ-HN, BR-HCM)"
        VARCHAR branch_name "Tên đầy đủ của chi nhánh"
        VARCHAR address "Địa chỉ cơ sở văn phòng"
        DECIMAL latitude "Vĩ độ Geofence WGS84"
        DECIMAL longitude "Kinh độ Geofence WGS84"
        DECIMAL radius_meters "Bán kính vòng địa lý hợp lệ (mét)"
        DECIMAL accuracy_tolerance_meters "Dung sai bù trừ sai số GPS (mét)"
        DECIMAL max_allowed_accuracy "Ngưỡng sai số GPS tối đa cho phép (mét)"
        TEXT allowed_ip_ranges "Dải IP mạng văn phòng hợp lệ (CIDR/IPs)"
        VARCHAR wifi_ssid "Tên WiFi văn phòng phục vụ đối soát"
        VARCHAR verification_mode "Chế độ kiểm tra: GPS_ONLY, IP_ONLY, GPS_OR_IP..."
        BIGINT manager_id FK "Trưởng chi nhánh duyệt Cấp 1"
        BOOLEAN is_headquarters "Cờ đánh dấu trụ sở chính"
        VARCHAR status "Trạng thái: ACTIVE, INACTIVE"
        TIMESTAMP created_at "Thời điểm tạo bản ghi"
        TIMESTAMP updated_at "Thời điểm cập nhật cuối"
    }

    USERS {
        BIGINT id PK "Mã định danh nhân viên"
        VARCHAR employee_code UK "Mã số nhân viên duy nhất (NV001)"
        VARCHAR full_name "Họ và tên nhân viên"
        VARCHAR email UK "Email đăng nhập hệ thống"
        VARCHAR password "Mật khẩu mã hóa BCrypt"
        BIGINT branch_id FK "Chi nhánh cơ sở (Home Branch)"
        VARCHAR department "Phòng ban công tác"
        VARCHAR role "Vai trò: ADMIN, HR_PAYROLL, LINE_MANAGER, EMPLOYEE"
        VARCHAR status "Trạng thái: ACTIVE, INACTIVE"
        BOOLEAN must_change_password "Bắt buộc đổi mật khẩu lần đầu"
        INT leave_balance "Quỹ ngày phép năm còn lại"
        TEXT face_encoding "Vector sinh trắc học khuôn mặt 128D/512D"
        VARCHAR avatar_path "URL ảnh chân dung Cloudinary"
        BIGINT shift_id FK "Ca làm việc mặc định"
        DECIMAL base_salary "Lương cơ bản tháng (VNĐ)"
        TIMESTAMP password_updated_at "Thời điểm đổi mật khẩu gần nhất"
        VARCHAR reset_token "Token đặt lại mật khẩu"
        TIMESTAMP reset_token_expiry "Hạn hiệu lực reset token"
        TIMESTAMP created_at "Thời điểm khởi tạo tài khoản"
        TIMESTAMP updated_at "Thời điểm cập nhật hồ sơ"
    }

    SHIFTS {
        BIGINT id PK "Mã định danh ca làm việc"
        BIGINT branch_id FK "Chi nhánh áp dụng ca (NULL nếu toàn công ty)"
        VARCHAR shift_code UK "Mã ca duy nhất (HC_0817, DEM_2206, GAY_01)"
        VARCHAR shift_name "Tên gọi ca làm việc"
        TIME start_time "Giờ bắt đầu ca"
        TIME end_time "Giờ kết thúc ca"
        TIME break_start_time "Giờ bắt đầu nghỉ giữa ca"
        TIME break_end_time "Giờ kết thúc nghỉ giữa ca"
        INT break_duration_minutes "Số phút nghỉ không hưởng lương"
        BOOLEAN is_overnight "Cờ xác định ca đêm xuyên ngày"
        DECIMAL night_allowance_percent "Tỷ lệ phụ cấp ca đêm (30.00%)"
        BOOLEAN is_split_shift "Cờ đánh dấu ca thành phần của ca gãy"
        VARCHAR status "Trạng thái ca: ACTIVE, INACTIVE"
        TIMESTAMP created_at "Thời điểm tạo ca"
        TIMESTAMP updated_at "Thời điểm cập nhật ca"
    }

    USER_SHIFT_SCHEDULES {
        BIGINT id PK "Mã định danh bản ghi phân ca"
        BIGINT user_id FK "Nhân viên được xếp ca"
        BIGINT shift_id FK "Ca làm việc được phân công"
        BIGINT branch_id FK "Chi nhánh làm việc thực tế"
        DATE schedule_date "Ngày làm việc áp dụng ca"
        VARCHAR note "Ghi chú điều động / phân công"
        BIGINT assigned_by FK "Người thực hiện phân ca"
        TIMESTAMP created_at "Thời điểm phân ca"
    }

    ATTENDANCES {
        BIGINT id PK "Mã định danh bản ghi điểm danh"
        BIGINT user_id FK "Nhân viên thực hiện điểm danh"
        BIGINT shift_id FK "Ca làm việc được ghi nhận"
        BIGINT branch_id FK "Chi nhánh nơi check-in thực tế"
        DATE date "Ngày bắt đầu ca làm việc (neo ca đêm)"
        DATETIME check_in_time "Thời điểm check-in chính xác"
        DATETIME check_out_time "Thời điểm check-out chính xác"
        VARCHAR status "Trạng thái: ON_TIME, LATE, EARLY_LEAVE..."
        VARCHAR note "Ghi chú bất thường / lý do vi phạm"
        INT total_hours "Tổng thời gian làm việc (tính theo PHÚT)"
        INT overtime_minutes "Số phút làm thêm giờ ngoài ca"
        INT night_hours "Số phút làm việc trong khung giờ đêm"
        INT break_duration_minutes "Số phút nghỉ giữa ca bị khấu trừ"
        BOOLEAN is_overnight "Cờ xác định ca đêm xuyên ngày"
        BOOLEAN is_cross_branch "Cờ chấm công chéo chi nhánh"
        VARCHAR verification_mode "Chế độ xác thực: GPS_ONLY, IP_ONLY, GPS_OR_IP..."
        DECIMAL actual_latitude "Tọa độ Vĩ độ GPS thực tế lúc check-in"
        DECIMAL actual_longitude "Tọa độ Kinh độ GPS thực tế lúc check-in"
        DECIMAL actual_accuracy "Bán kính sai số GPS đo được lúc check-in (mét)"
        DECIMAL actual_distance_meters "Khoảng cách tính từ vị trí check-in tới tâm chi nhánh (mét)"
        VARCHAR actual_ip "Địa chỉ IP client lúc check-in"
        DECIMAL check_out_latitude "Tọa độ Vĩ độ GPS thực tế lúc check-out"
        DECIMAL check_out_longitude "Tọa độ Kinh độ GPS thực tế lúc check-out"
        DECIMAL check_out_accuracy "Bán kính sai số GPS đo được lúc check-out (mét)"
        DECIMAL check_out_distance_meters "Khoảng cách tính từ vị trí check-out tới tâm chi nhánh (mét)"
        VARCHAR check_out_ip "Địa chỉ IP client lúc check-out"
        VARCHAR snapshot_path "URL ảnh chụp lúc check-in"
        VARCHAR snapshot_out_path "URL ảnh chụp lúc check-out"
        TIMESTAMP created_at "Thời điểm tạo bản ghi điểm danh"
        TIMESTAMP updated_at "Thời điểm cập nhật bản ghi cuối"
    }

    BUSINESS_TRIP_REQUESTS {
        BIGINT id PK "Mã định danh đơn công tác"
        VARCHAR request_code UK "Mã công tác duy nhất (BT-2026-001)"
        BIGINT user_id FK "Nhân viên được cử đi công tác"
        BIGINT from_branch_id FK "Chi nhánh xuất phát"
        BIGINT destination_branch_id FK "Chi nhánh đến (mở quyền chấm công)"
        DATE start_date "Ngày bắt đầu công tác"
        DATE end_date "Ngày kết thúc công tác"
        TEXT purpose "Mục đích, nhiệm vụ chuyến công tác"
        VARCHAR status "Trạng thái: PENDING_TIER_1, APPROVED..."
        BIGINT tier1_approver_id FK "Trưởng chi nhánh xuất phát duyệt Cấp 1"
        VARCHAR tier1_status "Kết quả duyệt Cấp 1"
        VARCHAR tier1_comment "Ý kiến duyệt Cấp 1"
        TIMESTAMP tier1_action_at "Thời điểm duyệt Cấp 1"
        BIGINT tier2_approver_id FK "Ban Giám đốc / HR duyệt Cấp 2"
        VARCHAR tier2_status "Kết quả duyệt Cấp 2"
        VARCHAR tier2_comment "Ý kiến duyệt Cấp 2"
        TIMESTAMP tier2_action_at "Thời điểm duyệt Cấp 2"
        VARCHAR attachment_path "Đường dẫn văn bản cử đi công tác"
        TIMESTAMP created_at "Thời điểm tạo đơn"
        TIMESTAMP updated_at "Thời điểm cập nhật cuối"
    }

    LEAVE_REQUESTS {
        BIGINT id PK "Mã định danh đơn nghỉ phép/OT"
        BIGINT user_id FK "Nhân viên làm đơn"
        VARCHAR type "Loại đơn: NGHI_PHEP, OT, NGHI_KHONG_LUONG..."
        DATE start_date "Ngày bắt đầu nghỉ / làm OT"
        DATE end_date "Ngày kết thúc"
        DECIMAL total_days "Tổng số ngày công xin nghỉ (0.5, 1.0...)"
        VARCHAR reason "Lý do xin nghỉ phép hoặc làm thêm"
        VARCHAR status "Trạng thái: PENDING_TIER_1, APPROVED..."
        BIGINT tier1_approver_id FK "Trưởng chi nhánh duyệt Cấp 1"
        VARCHAR tier1_status "Kết quả duyệt Cấp 1"
        VARCHAR tier1_comment "Ý kiến duyệt Cấp 1"
        TIMESTAMP tier1_action_at "Thời điểm duyệt Cấp 1"
        BIGINT tier2_approver_id FK "Ban Giám đốc duyệt Cấp 2 (nghỉ > 3 ngày)"
        VARCHAR tier2_status "Kết quả duyệt Cấp 2"
        VARCHAR tier2_comment "Ý kiến duyệt Cấp 2"
        TIMESTAMP tier2_action_at "Thời điểm duyệt Cấp 2"
        VARCHAR attachment_path "Giấy ra viện / chứng từ kèm theo"
        TIMESTAMP created_at "Thời điểm nộp đơn"
        TIMESTAMP updated_at "Thời điểm cập nhật cuối"
    }

    ATTENDANCE_CORRECTIONS {
        BIGINT id PK "Mã định danh đơn giải trình công"
        BIGINT user_id FK "Nhân viên giải trình"
        BIGINT attendance_id FK "Bản ghi điểm danh gốc bị sai (nếu có)"
        DATE target_date "Ngày cần bổ sung / sửa giờ công"
        BIGINT shift_id FK "Ca làm việc cần giải trình"
        DATETIME requested_check_in_time "Giờ vào ca đề nghị điều chỉnh"
        DATETIME requested_check_out_time "Giờ ra ca đề nghị điều chỉnh"
        TEXT reason "Lý do giải trình (quên quét, sự cố camera...)"
        VARCHAR status "Trạng thái: PENDING_TIER_1, APPROVED..."
        BIGINT approver_id FK "Trưởng chi nhánh / Quản lý phê duyệt"
        VARCHAR approver_comment "Ghi chú phê duyệt / lý do từ chối"
        TIMESTAMP action_at "Thời điểm phê duyệt"
        TIMESTAMP created_at "Thời điểm gửi giải trình"
        TIMESTAMP updated_at "Thời điểm cập nhật cuối"
    }

    SHIFT_CHANGE_REQUESTS {
        BIGINT id PK "Mã định danh đơn đổi ca"
        BIGINT user_id FK "Nhân viên đề nghị đổi ca"
        DATE target_date "Ngày cần đổi ca làm việc"
        BIGINT current_shift_id FK "Ca làm việc đang được phân công"
        BIGINT requested_shift_id FK "Ca làm việc mong muốn chuyển sang"
        BIGINT target_user_id FK "Đồng nghiệp đổi ca chéo (Peer swap)"
        BOOLEAN target_user_accepted "Đồng nghiệp đã xác nhận đồng ý"
        VARCHAR reason "Lý do xin đổi ca"
        VARCHAR status "Trạng thái: PENDING_TIER_1, APPROVED..."
        BIGINT approver_id FK "Quản lý có thẩm quyền phê duyệt"
        VARCHAR rejection_reason "Lý do từ chối nếu không duyệt"
        TIMESTAMP created_at "Thời điểm nộp đơn"
        TIMESTAMP updated_at "Thời điểm cập nhật cuối"
    }

    PAYROLL_PERIODS {
        BIGINT id PK "Mã định danh kỳ lương"
        VARCHAR period_code UK "Mã kỳ lương duy nhất (PR-2026-09)"
        VARCHAR period_name "Tên hiển thị (Kỳ lương Tháng 09/2026)"
        DATE start_date "Ngày bắt đầu tính công của kỳ"
        DATE end_date "Ngày kết thúc tính công của kỳ"
        INT standard_working_days "Số ngày công chuẩn của kỳ (vd: 26)"
        VARCHAR status "Trạng thái: OPEN, PROCESSING, FROZEN, ARCHIVED"
        TIMESTAMP frozen_at "Thời điểm chính thức khóa sổ bảng lương"
        BIGINT frozen_by FK "Kế toán trưởng / Admin thực hiện khóa sổ"
        TIMESTAMP created_at "Thời điểm khởi tạo kỳ lương"
        TIMESTAMP updated_at "Thời điểm cập nhật trạng thái"
    }

    PAYROLL_SNAPSHOTS {
        BIGINT id PK "Mã định danh bản ghi lương chi tiết"
        BIGINT period_id FK "Kỳ lương đóng băng tương ứng"
        BIGINT user_id FK "Nhân viên thụ hưởng"
        BIGINT branch_id FK "Chi nhánh hạch toán chi phí lương"
        VARCHAR department "Phòng ban tại thời điểm chốt lương"
        DECIMAL base_salary "Lương cơ bản đóng băng (VNĐ)"
        INT standard_days "Số ngày công chuẩn của kỳ"
        DECIMAL actual_working_days "Số ngày công thực tế đi làm"
        DECIMAL paid_leave_days "Số ngày nghỉ phép hưởng nguyên lương"
        DECIMAL unpaid_leave_days "Số ngày nghỉ không lương / vắng mặt"
        INT late_days "Số lượt đi muộn trong kỳ"
        INT early_leave_days "Số lượt về sớm trong kỳ"
        INT forgot_checkout_days "Số lượt quên check-out trong kỳ"
        DECIMAL regular_ot_hours "Tổng giờ làm thêm ngày thường (150%)"
        DECIMAL weekend_ot_hours "Tổng giờ làm thêm cuối tuần (200%)"
        DECIMAL holiday_ot_hours "Tổng giờ làm thêm ngày Lễ Tết (300%)"
        DECIMAL night_work_hours "Tổng giờ làm việc trong ca đêm"
        DECIMAL base_earned_amount "Tiền lương công nhật theo ngày công"
        DECIMAL ot_amount "Tổng tiền làm thêm giờ"
        DECIMAL night_allowance_amount "Tiền phụ cấp làm việc ca đêm (30%)"
        DECIMAL retro_adjustment_amount "Tiền bù trừ kỳ trước chuyển sang"
        DECIMAL penalty_amount "Tổng tiền phạt vi phạm kỷ luật thời gian"
        DECIMAL gross_salary "Tổng thu nhập trước thuế & bảo hiểm"
        DECIMAL social_insurance_amount "Tiền đóng BHXH bắt buộc (8%)"
        DECIMAL health_insurance_amount "Tiền đóng BHYT bắt buộc (1.5%)"
        DECIMAL unemployment_insurance_amount "Tiền đóng BHTN bắt buộc (1%)"
        DECIMAL personal_income_tax "Thuế Thu nhập Cá nhân (TNCN) khấu trừ"
        DECIMAL net_salary "Lương thực lĩnh chuyển khoản (VNĐ)"
        CHAR record_hash "Mã băm SHA-256 niêm phong toàn vẹn bản ghi"
        TIMESTAMP created_at "Thời điểm tạo snapshot đóng băng"
    }

    PAYROLL_ADJUSTMENTS {
        BIGINT id PK "Mã định danh khoản điều chỉnh bù trừ"
        BIGINT user_id FK "Nhân viên được bù trừ lương"
        BIGINT source_period_id FK "Kỳ lương gốc phát sinh sai sót quá khứ"
        BIGINT target_period_id FK "Kỳ lương mở áp dụng chi trả bù trừ"
        VARCHAR reference_type "Nguồn gốc: ATTENDANCE_CORRECTION, LEAVE..."
        BIGINT reference_id "ID của bản ghi đơn từ gốc"
        VARCHAR adjustment_type "Loại điều chỉnh: ADDITION (+), DEDUCTION (-)"
        DECIMAL amount "Số tiền bù trừ thực tế (VNĐ)"
        VARCHAR reason "Diễn giải nguyên nhân phát sinh bù trừ"
        VARCHAR status "Trạng thái: PENDING, APPROVED, REJECTED, APPLIED"
        BIGINT approved_by FK "Kế toán trưởng duyệt khoản bù trừ"
        TIMESTAMP approved_at "Thời điểm phê duyệt bù trừ"
        TIMESTAMP created_at "Thời điểm tạo phiếu bù trừ"
        TIMESTAMP updated_at "Thời điểm cập nhật cuối"
    }

    AUDIT_LOGS {
        BIGINT id PK "Mã định danh bản ghi kiểm toán"
        VARCHAR action "Tên hành vi: FREEZE_PAYROLL, UPDATE_GEOFENCE..."
        VARCHAR entity_name "Tên bảng dữ liệu bị tác động"
        BIGINT entity_id "ID bản ghi nghiệp vụ bị tác động"
        VARCHAR performed_by "Email hoặc định danh người thực hiện"
        BIGINT branch_id "Chi nhánh nơi phát sinh hành động"
        VARCHAR ip_address "Địa chỉ IP client của người thao tác"
        VARCHAR user_agent "Thông tin trình duyệt / thiết bị thao tác"
        TEXT old_values "Trạng thái dữ liệu JSON trước khi đổi"
        TEXT new_values "Trạng thái dữ liệu JSON sau khi đổi"
        TIMESTAMP timestamp "Thời điểm xảy ra hành động (bất biến)"
    }
```

---

### 2.2. Phân tích Lực số Quan hệ (Cardinality Analysis) & Các Cầu nối N:N

Mô hình dữ liệu thiết kế tuân thủ các quy tắc lực số toán học và phản ánh trung thực bản chất vận hành doanh nghiệp:

1. **Quan hệ Chi nhánh & Nhân sự (`BRANCHES` $\leftrightarrow$ `USERS`):**  
   - **Lực số:** $1 : N$ (Một chi nhánh có nhiều nhân viên lấy làm cơ sở thường trực; mỗi nhân viên bắt buộc thuộc về đúng một `home_branch_id`).  
   - **Tham chiếu ngược Quản lý ($1 : 1$ hoặc $1 : N$ tùy chọn):** Một nhân viên có thể được bổ nhiệm làm Giám đốc/Trưởng chi nhánh thông qua `branches.manager_id`.

2. **Quan hệ Lịch Phân ca Nhân sự (`USERS` $\leftrightarrow$ `SHIFTS` thông qua `USER_SHIFT_SCHEDULES`):**  
   - **Bản chất:** Quan hệ Nhiều - Nhiều ($N : N$).  
   - **Giải pháp:** Bảng trung gian `user_shift_schedules`.  
   - **Lực số:** Một nhân viên có thể được phân nhiều ca làm việc theo các ngày khác nhau (thậm chí 2 ca khác nhau trong cùng 1 ngày đối với Ca gãy); Một ca làm việc có thể gán cho hàng trăm nhân viên.

3. **Quan hệ Chấm công Nhân sự (`USERS` $\leftrightarrow$ `ATTENDANCES` $\leftrightarrow$ `SHIFTS`):**  
   - **Lực số:** $1 : N$ từ `USERS` tới `ATTENDANCES` và $1 : N$ từ `SHIFTS` tới `ATTENDANCES`.  
   - **Đặc trưng:** Một nhân viên có thể có nhiều lượt chấm công trong lịch sử. Mỗi lượt chấm công gắn chặt với một ca xác định (`shift_id`) và địa điểm xác định (`branch_id`).

4. **Quan hệ Công tác Chéo Cơ sở (`BUSINESS_TRIP_REQUESTS` với `BRANCHES`):**  
   - **Lực số:** $1 : N$ kép. Một đơn công tác liên kết với 2 chi nhánh độc lập:
     - `from_branch_id`: Chi nhánh xuất phát (nơi nhân viên đang làm việc thường trực).
     - `destination_branch_id`: Chi nhánh đến (nơi nhân viên được cấp quyền chấm công hợp lệ trong khoảng ngày `start_date` đến `end_date`).

5. **Quan hệ Bảng lương & Bù trừ Hồi tố (`PAYROLL_PERIODS` $\leftrightarrow$ `PAYROLL_SNAPSHOTS` & `PAYROLL_ADJUSTMENTS`):**  
   - **Snapshot Bảng lương ($1 : N$):** Một kỳ lương (`payroll_periods`) khi đóng băng sẽ chụp lại $N$ bản ghi lương chi tiết (`payroll_snapshots`) cho $N$ nhân viên. Mỗi cặp `(period_id, user_id)` là duy nhất tuyệt đối ($1:1$ cục bộ trong kỳ).
   - **Điều chỉnh Bù trừ Hồi tố ($1 : N$ kép):** Mỗi bản ghi `payroll_adjustments` liên kết với 2 kỳ lương:
     - `source_period_id`: Kỳ lương trong quá khứ phát sinh sự vụ điều chỉnh (kỳ bị sai sót do giải trình muộn).
     - `target_period_id`: Kỳ lương hiện tại đang mở mà khoản tiền bù trừ được cộng (+) hoặc trừ (-) vào thực lĩnh.

6. **Tính Độc lập của Nhật ký Kiểm toán (`AUDIT_LOGS`):**  
   - Bảng `audit_logs` **hoàn toàn không thiết lập Foreign Key** tới `users` hay bất kỳ bảng nào khác.  
   - **Lý do kỹ thuật:** Đảm bảo tính toàn vẹn và độc lập tuyệt đối của chứng cứ kiểm toán (Non-repudiation). Ngay cả khi một nhân viên hoặc một chi nhánh bị xóa khỏi hệ thống, toàn bộ lịch sử thao tác của họ vẫn được bảo toàn nguyên vẹn phục vụ công tác thanh tra/kiểm toán bảo mật.

---

### 2.3. Ma trận Tham chiếu Quan hệ Liên Bảng (Cross-Entity Relationship Matrix)

| Bảng Nguồn (Child / Dependent) | Bảng Đích (Parent / Referenced) | Cột Khóa Ngoại (FK Column) | Cột Khóa Chính (PK Column) | Hành vi `ON DELETE` | Hành vi `ON UPDATE` | Mục đích Nghiệp vụ |
|---|---|---|---|:---:|:---:|---|
| `branches` | `users` | `manager_id` | `id` | `SET NULL` | `CASCADE` | Trưởng chi nhánh phụ trách phê duyệt Cấp 1 |
| `users` | `branches` | `branch_id` | `id` | **`RESTRICT`** | `CASCADE` | Chi nhánh cơ sở (Home Branch) của nhân viên |
| `users` | `shifts` | `shift_id` | `id` | `SET NULL` | `CASCADE` | Ca làm việc mặc định khi chưa có lịch phân ca |
| `user_shift_schedules` | `users` | `user_id` | `id` | `CASCADE` | `CASCADE` | Nhân viên được xếp ca |
| `user_shift_schedules` | `shifts` | `shift_id` | `id` | **`RESTRICT`** | `CASCADE` | Ca làm việc được gán trong ngày |
| `user_shift_schedules` | `branches` | `branch_id` | `id` | **`RESTRICT`** | `CASCADE` | Chi nhánh thực hiện ca làm việc |
| `user_shift_schedules` | `users` | `assigned_by` | `id` | `SET NULL` | `CASCADE` | Quản lý / Điều phối viên phân ca |
| `attendances` | `users` | `user_id` | `id` | **`RESTRICT`** | `CASCADE` | Nhân viên thực hiện chấm công |
| `attendances` | `shifts` | `shift_id` | `id` | **`RESTRICT`** | `CASCADE` | Ca làm việc gắn với lượt chấm công |
| `attendances` | `branches` | `branch_id` | `id` | **`RESTRICT`** | `CASCADE` | Chi nhánh nơi diễn ra lượt check-in |
| `business_trip_requests` | `users` | `user_id` | `id` | `CASCADE` | `CASCADE` | Nhân viên được cử đi công tác |
| `business_trip_requests` | `branches` | `from_branch_id` | `id` | **`RESTRICT`** | `CASCADE` | Chi nhánh xuất phát |
| `business_trip_requests` | `branches` | `destination_branch_id` | `id` | **`RESTRICT`** | `CASCADE` | Chi nhánh đến (mở quyền điểm danh chéo) |
| `business_trip_requests` | `users` | `tier1_approver_id` | `id` | `SET NULL` | `CASCADE` | Trưởng chi nhánh xuất phát duyệt Cấp 1 |
| `business_trip_requests` | `users` | `tier2_approver_id` | `id` | `SET NULL` | `CASCADE` | Ban Giám đốc / HR duyệt Cấp 2 |
| `leave_requests` | `users` | `user_id` | `id` | `CASCADE` | `CASCADE` | Nhân viên nộp đơn xin nghỉ phép/OT |
| `leave_requests` | `users` | `tier1_approver_id` | `id` | `SET NULL` | `CASCADE` | Quản lý trực tiếp duyệt Cấp 1 |
| `leave_requests` | `users` | `tier2_approver_id` | `id` | `SET NULL` | `CASCADE` | Giám đốc / HR duyệt Cấp 2 (nghỉ $> 3$ ngày) |
| `attendance_corrections` | `users` | `user_id` | `id` | `CASCADE` | `CASCADE` | Nhân viên nộp đơn giải trình giờ công |
| `attendance_corrections` | `attendances` | `attendance_id` | `id` | `SET NULL` | `CASCADE` | Bản ghi điểm danh gốc cần sửa (nếu có) |
| `attendance_corrections` | `shifts` | `shift_id` | `id` | **`RESTRICT`** | `CASCADE` | Ca làm việc đề nghị giải trình |
| `attendance_corrections` | `users` | `approver_id` | `id` | `SET NULL` | `CASCADE` | Quản lý có thẩm quyền duyệt giải trình |
| `shift_change_requests` | `users` | `user_id` | `id` | `CASCADE` | `CASCADE` | Nhân viên yêu cầu đổi ca |
| `shift_change_requests` | `shifts` | `current_shift_id` | `id` | **`RESTRICT`** | `CASCADE` | Ca làm việc hiện tại |
| `shift_change_requests` | `shifts` | `requested_shift_id` | `id` | **`RESTRICT`** | `CASCADE` | Ca làm việc mong muốn |
| `shift_change_requests` | `users` | `target_user_id` | `id` | `SET NULL` | `CASCADE` | Đồng nghiệp đổi chéo ca (nếu có) |
| `shift_change_requests` | `users` | `approver_id` | `id` | `SET NULL` | `CASCADE` | Quản lý duyệt đổi ca |
| `payroll_periods` | `users` | `frozen_by` | `id` | `SET NULL` | `CASCADE` | Kế toán trưởng thực hiện chốt khóa sổ |
| `payroll_snapshots` | `payroll_periods` | `period_id` | `id` | **`RESTRICT`** | `CASCADE` | Kỳ lương tương ứng |
| `payroll_snapshots` | `users` | `user_id` | `id` | **`RESTRICT`** | `CASCADE` | Nhân viên thụ hưởng lương |
| `payroll_snapshots` | `branches` | `branch_id` | `id` | **`RESTRICT`** | `CASCADE` | Chi nhánh hạch toán chi phí lương |
| `payroll_adjustments` | `users` | `user_id` | `id` | **`RESTRICT`** | `CASCADE` | Nhân viên được bù trừ lương |
| `payroll_adjustments` | `payroll_periods` | `source_period_id` | `id` | **`RESTRICT`** | `CASCADE` | Kỳ lương quá khứ phát sinh sai lệch |
| `payroll_adjustments` | `payroll_periods` | `target_period_id` | `id` | **`RESTRICT`** | `CASCADE` | Kỳ lương áp dụng chi trả bù trừ |
| `payroll_adjustments` | `users` | `approved_by` | `id` | `SET NULL` | `CASCADE` | Kế toán trưởng phê duyệt khoản bù trừ |

---

## PHẦN 2: TỪ ĐIỂN DỮ LIỆU CHI TIẾT (DATA DICTIONARY 13 BẢNG)

Quy chuẩn chung cho toàn bộ 13 bảng:
- **Storage Engine:** `InnoDB` (Hỗ trợ ACID Transactions, Row-level Locking, Foreign Key Constraints).
- **Default Character Set:** `utf8mb4` (Hỗ trợ đầy đủ tiếng Việt có dấu và các ký tự sinh trắc/emoji).
- **Default Collation:** `utf8mb4_unicode_ci` (Chuẩn sắp chiếu Unicode tiếng Việt chính xác, không phân biệt hoa thường khi tìm kiếm văn bản).

---

### Bảng 1: `branches` — Danh Mục Chi Nhánh & Cơ Sở Làm Việc
- **Tên logic:** Chi nhánh / Cơ sở làm việc của Doanh nghiệp.
- **Mục đích:** Quản lý cơ cấu tổ chức đa chi nhánh, lưu trữ tọa độ địa lý trung tâm (GPS WGS84), bán kính vòng hàng rào Geofence, dải IP mạng văn phòng hợp lệ, chế độ xác thực vị trí và người đứng đầu chi nhánh phục vụ luồng phê duyệt Cấp 1.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh duy nhất của chi nhánh. Trụ sở chính mặc định khởi tạo có `id = 1`. |
| 2 | `branch_code` | `VARCHAR(50)` | NOT NULL | | **UK** | Mã định danh viết tắt của chi nhánh (ví dụ: `HQ-HN`, `BR-HCM`, `BR-DN`). Không chứa dấu cách. |
| 3 | `branch_name` | `VARCHAR(255)` | NOT NULL | | | Tên gọi hành chính đầy đủ của chi nhánh (ví dụ: `Trụ sở chính Hà Nội`, `Chi nhánh Đà Nẵng`). |
| 4 | `address` | `VARCHAR(500)` | NOT NULL | | | Địa chỉ thực tế nơi đặt văn phòng/cơ sở chi nhánh. |
| 5 | `latitude` | `DECIMAL(10, 8)` | NOT NULL | | CHECK | Tọa độ Vĩ độ tâm chi nhánh theo chuẩn WGS84. Miền hợp lệ: $[-90.00000000, 90.00000000]$. |
| 6 | `longitude` | `DECIMAL(11, 8)` | NOT NULL | | CHECK | Tọa độ Kinh độ tâm chi nhánh theo chuẩn WGS84. Miền hợp lệ: $[-180.00000000, 180.00000000]$. |
| 7 | `radius_meters` | `DECIMAL(6, 2)` | NOT NULL | `100.00` | CHECK | Bán kính Geofence hợp lệ tính từ tâm chi nhánh (mét). Điều kiện: `radius_meters > 0`. |
| 8 | `accuracy_tolerance_meters` | `DECIMAL(6, 2)` | NOT NULL | `50.00` | CHECK | Dung sai bù trừ sai số GPS (mét). Điều kiện: `accuracy_tolerance_meters >= 0`. |
| 9 | `max_allowed_accuracy`| `DECIMAL(5, 2)`| NOT NULL | `150.00` | CHECK | Ngưỡng sai số GPS tối đa cho phép chấp nhận (mét). Điều kiện: `max_allowed_accuracy >= 0`. Nếu sai số GPS vượt ngưỡng này, hệ thống từ chối vị trí. |
| 10 | `allowed_ip_ranges` | `VARCHAR(500)` | NULL | NULL | | Danh sách IP Public tĩnh hoặc dải Subnet CIDR mạng văn phòng (phân cách bằng dấu phẩy). Ví dụ: `118.70.180.22, 14.241.23.0/24`. |
| 11 | `wifi_ssid` | `VARCHAR(100)` | NULL | NULL | | Tên WiFi văn phòng (SSID) hỗ trợ đối soát bổ sung. |
| 12 | `verification_mode`| `VARCHAR(50)` | NOT NULL | `'GPS_OR_IP'` | CHECK | Chế độ xác thực vị trí chi nhánh. Giá trị hợp lệ: `'GPS_ONLY'`, `'IP_ONLY'`, `'GPS_AND_IP'`, `'GPS_OR_IP'`. |
| 13 | `manager_id` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Trưởng chi nhánh phụ trách. FK $\to$ `users(id)` `ON DELETE SET NULL`. Là người duyệt Cấp 1. |
| 14 | `is_headquarters` | `BOOLEAN` | NOT NULL | `FALSE` | | Đánh dấu chi nhánh này có phải là Trụ sở chính của công ty hay không (`TRUE` / `FALSE`). |
| 15 | `status` | `VARCHAR(50)` | NOT NULL | `'ACTIVE'` | CHECK | Trạng thái hoạt động của cơ sở: `'ACTIVE'`, `'INACTIVE'`. |
| 16 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm khởi tạo bản ghi chi nhánh. |
| 17 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật thông tin chi nhánh gần nhất. |

---

### Bảng 2: `users` — Danh Mục Nhân Viên & Tài Khoản Người Dùng
- **Tên logic:** Nhân viên / Người dùng trong Hệ thống.
- **Mục đích:** Lưu trữ hồ sơ nhân sự, thông tin đăng nhập, phân quyền, dữ liệu sinh trắc học khuôn mặt và liên kết nhân viên với Chi nhánh cơ sở thường trực (`home_branch_id`).

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh duy nhất nhân viên. |
| 2 | `employee_code` | `VARCHAR(20)` | NOT NULL | | **UK** | Mã số nhân viên duy nhất trong toàn doanh nghiệp (ví dụ: `NV001`, `EMP2026`). |
| 3 | `full_name` | `VARCHAR(255)` | NOT NULL | | | Họ và tên đầy đủ của nhân viên. |
| 4 | `email` | `VARCHAR(255)` | NOT NULL | | **UK** | Địa chỉ email công việc, dùng làm định danh đăng nhập hệ thống. |
| 5 | `password` | `VARCHAR(255)` | NOT NULL | | | Mật khẩu tài khoản đã mã hóa một chiều bằng giải thuật BCrypt. |
| 6 | `branch_id` | `BIGINT UNSIGNED` | NOT NULL | `1` | **FK** | Chi nhánh cơ sở thường trực (Home Branch). FK $\to$ `branches(id)` `ON DELETE RESTRICT`. Mặc định gán `1` (Trụ sở chính) khi khởi tạo. |
| 7 | `department` | `VARCHAR(255)` | NOT NULL | | | Tên phòng ban / bộ phận công tác (ví dụ: `Phòng Kỹ thuật`, `Bộ phận Kinh doanh`). |
| 8 | `role` | `VARCHAR(50)` | NOT NULL | `'ROLE_EMPLOYEE'` | CHECK | Vai trò phân quyền trong hệ thống: `'ROLE_ADMIN'`, `'ROLE_HR_PAYROLL'`, `'ROLE_LINE_MANAGER'`, `'ROLE_EMPLOYEE'`. |
| 9 | `status` | `VARCHAR(50)` | NOT NULL | `'ACTIVE'` | CHECK | Trạng thái tài khoản nhân sự: `'ACTIVE'`, `'INACTIVE'`. |
| 10 | `must_change_password`| `BOOLEAN` | NOT NULL | `FALSE` | | Cờ bắt buộc nhân viên đổi mật khẩu ở lần đăng nhập đầu tiên. |
| 11 | `leave_balance` | `INT` | NOT NULL | `12` | CHECK | Số ngày phép năm có lương còn lại của nhân viên. Điều kiện: `leave_balance >= 0`. |
| 12 | `face_encoding` | `TEXT` | NULL | NULL | | Vector đặc trưng sinh trắc học khuôn mặt (mảng số thực 128D hoặc 512D lưu dưới dạng chuỗi JSON). |
| 13 | `avatar_path` | `VARCHAR(500)` | NULL | NULL | | Đường dẫn URL ảnh đại diện lưu trên kho lưu trữ đám mây Cloudinary. |
| 14 | `shift_id` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Ca làm việc mặc định của nhân viên. FK $\to$ `shifts(id)` `ON DELETE SET NULL`. Sử dụng khi không có lịch phân ca cụ thể. |
| 15 | `base_salary` | `DECIMAL(15, 2)` | NOT NULL | `10000000.00` | CHECK | Mức lương cơ bản tháng tính theo VNĐ. Điều kiện: `base_salary >= 0`. |
| 16 | `password_updated_at`| `TIMESTAMP` | NULL | NULL | | Thời điểm nhân viên thay đổi mật khẩu gần nhất. |
| 17 | `reset_token` | `VARCHAR(128)` | NULL | NULL | | Mã bảo mật một lần (OTP/Token) dùng để đặt lại mật khẩu khi quên. |
| 18 | `reset_token_expiry` | `TIMESTAMP` | NULL | NULL | | Thời điểm hết hạn hiệu lực của reset token. |
| 19 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm khởi tạo hồ sơ nhân viên. |
| 20 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật hồ sơ gần nhất. |

---

### Bảng 3: `shifts` — Danh Mục Ca Làm Việc
- **Tên logic:** Ca làm việc trong Doanh nghiệp.
- **Mục đích:** Khai báo các khung giờ làm việc: Ca hành chính, Ca đêm xuyên ngày (22:00 - 06:00 hôm sau có phụ cấp 30%), Ca gãy (Split Shift) và khoảng nghỉ giữa ca không tính công.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh duy nhất của ca làm việc. |
| 2 | `branch_id` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Chi nhánh áp dụng riêng biệt. FK $\to$ `branches(id)` `ON DELETE SET NULL`. Giá trị `NULL` biểu thị ca làm việc chung toàn hệ thống. |
| 3 | `shift_code` | `VARCHAR(50)` | NOT NULL | | **UK** | Mã ca duy nhất (ví dụ: `HC_0817`, `DEM_2206`, `GAY_SANG`, `GAY_TOI`). |
| 4 | `shift_name` | `VARCHAR(255)` | NOT NULL | | | Tên gọi mô tả ca làm việc (ví dụ: `Ca Hành chính Tiêu chuẩn`, `Ca Đêm Xuyên Ngày`). |
| 5 | `start_time` | `TIME` | NOT NULL | | | Mốc thời gian bắt đầu ca làm việc (ví dụ: `08:00:00`, `22:00:00`). |
| 6 | `end_time` | `TIME` | NOT NULL | | | Mốc thời gian kết thúc ca làm việc (ví dụ: `17:00:00`, `06:00:00`). Nếu `end_time < start_time` $\implies$ Ca đêm xuyên ngày. |
| 7 | `break_start_time` | `TIME` | NULL | NULL | | Mốc thời gian bắt đầu khoảng nghỉ giữa ca (ví dụ: `12:00:00`). |
| 8 | `break_end_time` | `TIME` | NULL | NULL | | Mốc thời gian kết thúc khoảng nghỉ giữa ca (ví dụ: `13:00:00`). |
| 9 | `break_duration_minutes`| `INT` | NOT NULL | `0` | CHECK | Tổng số phút nghỉ giữa ca không tính công. Điều kiện: `break_duration_minutes >= 0`. Thay thế cơ chế trừ cứng 60 phút cũ. |
| 10 | `is_overnight` | `BOOLEAN` | NOT NULL | `FALSE` | | Cờ xác định ca làm việc xuyên ngày qua 00:00 đêm (`TRUE` / `FALSE`). |
| 11 | `night_allowance_percent`| `DECIMAL(5, 2)`| NOT NULL | `0.00` | CHECK | Tỷ lệ phụ cấp làm việc ca đêm (%: ví dụ `30.00` tương ứng 30% lương giờ theo BLLĐ 2019). Điều kiện: `night_allowance_percent BETWEEN 0.00 AND 100.00`. |
| 12 | `is_split_shift` | `BOOLEAN` | NOT NULL | `FALSE` | | Cờ đánh dấu ca làm việc này là một ca thành phần của mô hình Ca gãy. |
| 13 | `status` | `VARCHAR(50)` | NOT NULL | `'ACTIVE'` | CHECK | Trạng thái sử dụng của ca: `'ACTIVE'`, `'INACTIVE'`. |
| 14 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm tạo định nghĩa ca làm việc. |
| 15 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật cấu hình ca gần nhất. |

---

### Bảng 4: `user_shift_schedules` — Lịch Phân Ca Làm Việc Chi Tiết

> **Bổ sung V34 (2026-10-24):** `department_id BIGINT NULL` lưu phòng ban tại lúc phân công, FK tới `departments(id)` với `ON DELETE SET NULL` và index `(department_id, shift_id, schedule_date)`. Lịch có trước V34 được backfill từ phòng ban hiện tại của nhân viên; không có dữ liệu để khôi phục phòng ban lịch sử. Định biên mới nằm ở `department_shift_capacities(department_id, shift_id, max_slots)`; không còn giới hạn số người toàn hệ thống trên `shifts`.
- **Tên logic:** Lịch phân ca nhân sự theo ngày và chi nhánh.
- **Mục đích:** Quản lý kế hoạch làm việc thực tế của nhân viên theo từng ngày. Hỗ trợ phân nhiều ca trong cùng 1 ngày (Ca gãy) và phân công nhân viên làm việc tại chi nhánh khác (Luân chuyển cơ sở).

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh bản ghi phân ca. |
| 2 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK**, **UK** | Nhân viên được phân ca. FK $\to$ `users(id)` `ON DELETE CASCADE`. Thành phần của UK ca gãy. |
| 3 | `shift_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK**, **UK** | Ca làm việc được gán. FK $\to$ `shifts(id)` `ON DELETE RESTRICT`. Thành phần của UK ca gãy. |
| 4 | `branch_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Chi nhánh nơi nhân viên thực hiện ca làm việc này. FK $\to$ `branches(id)` `ON DELETE RESTRICT`. |
| 5 | `schedule_date` | `DATE` | NOT NULL | | **UK** | Ngày áp dụng ca làm việc. Thành phần của UK ca gãy. |
| 6 | `note` | `VARCHAR(255)` | NULL | NULL | | Ghi chú điều động / phân công (ví dụ: `Tăng cường chi nhánh Đống Đa`). |
| 7 | `assigned_by` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Quản lý / Điều phối viên thực hiện xếp ca. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 8 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm lập lịch phân ca. |

> **RÀNG BUỘC DUY NHẤT CA GÃY:**  
> `CONSTRAINT uk_schedule_user_date_shift UNIQUE (user_id, schedule_date, shift_id)`  
> *Ý nghĩa:* Cho phép phân nhiều ca khác nhau trong cùng 1 ngày cho 1 nhân viên (ví dụ: Ca sáng `shift_id=3` và Ca tối `shift_id=4` vào ngày `2026-09-20`), nhưng tuyệt đối ngăn chặn việc phân trùng cùng 1 ca 2 lần cho cùng 1 người trong ngày.

---

### Bảng 5: `attendances` — Dữ Liệu Điểm Danh & Kiểm Soát Vào/Ra
- **Tên logic:** Nhật ký chấm công và dữ liệu giờ công thực tế.
- **Mục đích:** Ghi nhận toàn bộ thông tin chi tiết từng lượt check-in/out: Thời gian, tọa độ GPS, bán kính sai số accuracy, khoảng cách tới chi nhánh, địa chỉ IP mạng văn phòng, ảnh snapshot sinh trắc và số phút công làm việc.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh duy nhất bản ghi điểm danh. |
| 2 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK**, **UK** | Nhân viên thực hiện điểm danh. FK $\to$ `users(id)` `ON DELETE RESTRICT`. Thành phần của UK ca gãy. |
| 3 | `shift_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK**, **UK** | Ca làm việc được chấm công. FK $\to$ `shifts(id)` `ON DELETE RESTRICT`. Thành phần của UK ca gãy. |
| 4 | `branch_id` | `BIGINT UNSIGNED` | NOT NULL | `1` | **FK** | Chi nhánh nơi diễn ra lượt chấm công thực tế. FK $\to$ `branches(id)` `ON DELETE RESTRICT`. Mặc định `1` (Trụ sở chính). |
| 5 | `date` | `DATE` | NOT NULL | | **UK** | Ngày bắt đầu ca làm việc. Đối với Ca đêm xuyên ngày, `date` neo cố định vào ngày bắt đầu ca. Thành phần UK ca gãy. |
| 6 | `check_in_time` | `DATETIME(6)` | NULL | NULL | | Thời điểm quét mặt check-in thành công (chính xác tới microsecond). |
| 7 | `check_out_time`| `DATETIME(6)` | NULL | NULL | | Thời điểm quét mặt check-out thành công (chính xác tới microsecond). |
| 8 | `status` | `VARCHAR(50)` | NOT NULL | | CHECK | Trạng thái chấm công chuẩn hóa: `'ON_TIME'`, `'LATE'`, `'EARLY_LEAVE'`, `'LATE_AND_EARLY_LEAVE'`, `'HALF_DAY'`, `'FORGOT_CHECKOUT'`, `'ABSENT'`, `'APPROVED_LEAVE'`, `'REMOTE'`, `'OUT_TIME'`, `'BUSINESS_TRIP'`. |
| 9 | `note` | `VARCHAR(500)` | NULL | NULL | | Ghi chú hệ thống hoặc lý do vi phạm (ví dụ: `Đi muộn 15 phút`). |
| 10 | `total_hours` | `INT` | NULL | NULL | CHECK | Tổng thời gian làm việc thực tế (**LƯU SỐ PHÚT LÀM VIỆC**, giữ nguyên quy ước tên cột của hệ thống). Điều kiện: `total_hours >= 0`. |
| 11 | `overtime_minutes`| `INT` | NOT NULL | `0` | CHECK | Số phút làm thêm ngoài giờ tiêu chuẩn của ca (đã duyệt). Điều kiện: `overtime_minutes >= 0`. |
| 12 | `night_hours` | `INT` | NOT NULL | `0` | CHECK | Số phút làm việc thực tế rơi vào khung giờ đêm (22:00 - 06:00 hôm sau) để tính phụ cấp 30%. Điều kiện: `night_hours >= 0`. |
| 13 | `break_duration_minutes`| `INT` | NOT NULL | `0` | CHECK | Số phút nghỉ giữa ca bị khấu trừ không tính công (phút). Điều kiện: `break_duration_minutes >= 0`. |
| 14 | `is_overnight` | `BOOLEAN` | NOT NULL | `FALSE` | | Cờ xác định đây là bản ghi của ca đêm xuyên ngày (`TRUE` / `FALSE`). |
| 15 | `is_cross_branch`| `BOOLEAN` | NOT NULL | `FALSE` | | Cờ đánh dấu nhân viên chấm công chéo tại chi nhánh khác Home Branch (`TRUE` / `FALSE`). |
| 16 | `verification_mode`| `VARCHAR(50)`| NOT NULL | `'GPS_OR_IP'` | CHECK | Chế độ xác thực áp dụng: `'GPS_ONLY'`, `'IP_ONLY'`, `'GPS_AND_IP'`, `'GPS_OR_IP'`, `'FACE_RECOGNITION'`, `'MANUAL_ADMIN'`, `'REMOTE_GPS'`. |
| 17 | `actual_latitude`| `DECIMAL(10, 8)`| NULL | NULL | CHECK | Tọa độ Vĩ độ GPS thực tế máy khách gửi lên lúc check-in (WGS84). Miền hợp lệ: $[-90.00000000, 90.00000000]$. |
| 18 | `actual_longitude`| `DECIMAL(11, 8)`| NULL | NULL | CHECK | Tọa độ Kinh độ GPS thực tế máy khách gửi lên lúc check-in (WGS84). Miền hợp lệ: $[-180.00000000, 180.00000000]$. |
| 19 | `actual_accuracy`| `DECIMAL(8, 2)`| NULL | NULL | CHECK | Bán kính sai số GPS đo được lúc check-in (mét). Điều kiện: `actual_accuracy >= 0`. |
| 20 | `actual_distance_meters`| `DECIMAL(8, 2)`| NULL | NULL | CHECK | Khoảng cách Haversine tính từ vị trí check-in tới tâm chi nhánh (mét). Điều kiện: `actual_distance_meters >= 0`. |
| 21 | `actual_ip` | `VARCHAR(45)` | NULL | NULL | | Địa chỉ IP mạng của thiết bị lúc check-in (IPv4/IPv6). |
| 22 | `check_out_latitude`| `DECIMAL(10, 8)`| NULL | NULL | CHECK | Tọa độ Vĩ độ GPS thực tế lúc check-out (WGS84). Miền hợp lệ: $[-90.00000000, 90.00000000]$. |
| 23 | `check_out_longitude`| `DECIMAL(11, 8)`| NULL | NULL | CHECK | Tọa độ Kinh độ GPS thực tế lúc check-out (WGS84). Miền hợp lệ: $[-180.00000000, 180.00000000]$. |
| 24 | `check_out_accuracy`| `DECIMAL(8, 2)`| NULL | NULL | CHECK | Bán kính sai số GPS đo được lúc check-out (mét). Điều kiện: `check_out_accuracy >= 0`. |
| 25 | `check_out_distance_meters`| `DECIMAL(8, 2)`| NULL | NULL | CHECK | Khoảng cách tính từ vị trí check-out tới tâm chi nhánh (mét). Điều kiện: `check_out_distance_meters >= 0`. |
| 26 | `check_out_ip` | `VARCHAR(45)` | NULL | NULL | | Địa chỉ IP mạng của thiết bị lúc check-out (IPv4/IPv6). |
| 27 | `snapshot_path` | `VARCHAR(500)` | NULL | NULL | | URL Cloudinary ảnh chụp chân dung lúc check-in. |
| 28 | `snapshot_out_path`| `VARCHAR(500)`| NULL | NULL | | URL Cloudinary ảnh chụp chân dung lúc check-out. |
| 29 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm khởi tạo bản ghi điểm danh (lượt vào). |
| 30 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật bản ghi điểm danh (lượt ra). |

> **RÀNG BUỘC DUY NHẤT KHẮC PHỤC TRIỆT ĐỂ LỖI CA GÃY:**  
> `CONSTRAINT uk_attendance_user_date_shift UNIQUE (user_id, date, shift_id)`  
> *Giải pháp:* Thay thế hoàn toàn ràng buộc cũ `uk_attendance_user_date (user_id, date)`. Cho phép nhân viên lưu thành công 2 bản ghi điểm danh độc lập trong cùng 1 ngày (Ca 1 sáng và Ca 2 chiều), đồng thời ngăn ngừa triệt để lỗi ghi đè dữ liệu hoặc ném `DuplicateKeyException`.

---

### Bảng 6: `business_trip_requests` — Lệnh & Đơn Công Tác Chéo Chi Nhánh
- **Tên logic:** Lệnh / Đơn công tác chéo cơ sở.
- **Mục đích:** Cấp quyền cho nhân viên được phép chấm công tại chi nhánh khác với Home Branch trong dải ngày công tác. Áp dụng quy trình phê duyệt 2 cấp: Trưởng chi nhánh xuất phát (Cấp 1) xác nhận và Ban Giám đốc / Trưởng phòng Nhân sự (Cấp 2) phê duyệt tối hậu.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh đơn công tác. |
| 2 | `request_code` | `VARCHAR(50)` | NOT NULL | | **UK** | Mã định danh đơn duy nhất (ví dụ: `BT-2026-001`, `BT-2026-002`). |
| 3 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Nhân viên được cử đi công tác. FK $\to$ `users(id)` `ON DELETE CASCADE`. |
| 4 | `from_branch_id`| `BIGINT UNSIGNED` | NOT NULL | | **FK**, CHECK | Chi nhánh xuất phát. FK $\to$ `branches(id)` `ON DELETE RESTRICT`. |
| 5 | `destination_branch_id`| `BIGINT UNSIGNED` | NOT NULL | | **FK**, CHECK | Chi nhánh đến công tác. FK $\to$ `branches(id)` `ON DELETE RESTRICT`. Điều kiện: `destination_branch_id <> from_branch_id`. |
| 6 | `start_date` | `DATE` | NOT NULL | | CHECK | Ngày bắt đầu thời hạn công tác. |
| 7 | `end_date` | `DATE` | NOT NULL | | CHECK | Ngày kết thúc thời hạn công tác. Điều kiện: `end_date >= start_date`. |
| 8 | `purpose` | `TEXT` | NOT NULL | | | Mục đích, nội dung công việc và nhiệm vụ của chuyến công tác. |
| 9 | `status` | `VARCHAR(50)` | NOT NULL | `'PENDING_TIER_1'`| CHECK | Trạng thái tổng thể: `'PENDING_TIER_1'`, `'PENDING_TIER_2'`, `'APPROVED'`, `'REJECTED'`, `'CANCELLED'`. Chỉ khi `APPROVED` thì nhân viên mới được chấm công tại chi nhánh đích. |
| 10 | `tier1_approver_id`| `BIGINT UNSIGNED`| NULL | NULL | **FK** | Trưởng chi nhánh xuất phát duyệt Cấp 1. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 11 | `tier1_status` | `VARCHAR(50)` | NULL | NULL | CHECK | Kết quả duyệt Cấp 1: `'APPROVED'`, `'REJECTED'`. |
| 12 | `tier1_comment`| `VARCHAR(500)`| NULL | NULL | | Ý kiến nhận xét của người duyệt Cấp 1. |
| 13 | `tier1_action_at`| `TIMESTAMP` | NULL | NULL | | Thời điểm xử lý duyệt Cấp 1. |
| 14 | `tier2_approver_id`| `BIGINT UNSIGNED`| NULL | NULL | **FK** | Ban Giám đốc / HR duyệt Cấp 2. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 15 | `tier2_status` | `VARCHAR(50)` | NULL | NULL | CHECK | Kết quả duyệt Cấp 2: `'APPROVED'`, `'REJECTED'`. |
| 16 | `tier2_comment`| `VARCHAR(500)`| NULL | NULL | | Ý kiến nhận xét của người duyệt Cấp 2. |
| 17 | `tier2_action_at`| `TIMESTAMP` | NULL | NULL | | Thời điểm xử lý duyệt Cấp 2. |
| 18 | `attachment_path`| `VARCHAR(500)`| NULL | NULL | | URL file quyết định cử đi công tác hoặc giấy đi đường đính kèm. |
| 19 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm lập đơn công tác. |
| 20 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật trạng thái đơn gần nhất. |

---

### Bảng 7: `leave_requests` — Đơn Xin Nghỉ Phép & Đăng Ký Làm Thêm Giờ (OT)
- **Tên logic:** Đơn xin nghỉ phép và đăng ký OT.
- **Mục đích:** Quản lý các loại nghỉ phép và làm thêm giờ. Áp dụng quy trình phê duyệt 2 cấp: Đơn $\le 3$ ngày do Trưởng chi nhánh duyệt Cấp 1; Đơn $> 3$ ngày hoặc nghỉ thai sản / không lương bắt buộc chuyển lên Cấp 2 phê duyệt.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh duy nhất của đơn nghỉ/OT. |
| 2 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Nhân viên nộp đơn. FK $\to$ `users(id)` `ON DELETE CASCADE`. |
| 3 | `type` | `VARCHAR(50)` | NOT NULL | | CHECK | Loại đơn: `'NGHI_PHEP'`, `'OT'`, `'NGHI_KHONG_LUONG'`, `'THAI_SAN'`, `'NGHI_OM'`. |
| 4 | `start_date` | `DATE` | NOT NULL | | CHECK | Ngày bắt đầu nghỉ / làm thêm giờ. |
| 5 | `end_date` | `DATE` | NOT NULL | | CHECK | Ngày kết thúc nghỉ / làm thêm giờ. Điều kiện: `end_date >= start_date`. |
| 6 | `total_days` | `DECIMAL(4, 1)`| NOT NULL | `1.0` | CHECK | Tổng số ngày công xin nghỉ (ví dụ: `0.5`, `1.0`, `2.5`). Điều kiện: `total_days > 0`. |
| 7 | `reason` | `VARCHAR(500)` | NOT NULL | | | Lý do xin nghỉ hoặc lý do làm thêm giờ. |
| 8 | `status` | `VARCHAR(50)` | NOT NULL | `'PENDING_TIER_1'`| CHECK | Trạng thái: `'PENDING_TIER_1'`, `'PENDING_TIER_2'`, `'APPROVED'`, `'REJECTED'`, `'CANCELLED'`. |
| 9 | `tier1_approver_id`| `BIGINT UNSIGNED`| NULL | NULL | **FK** | Quản lý trực tiếp / Trưởng chi nhánh duyệt Cấp 1. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 10 | `tier1_status` | `VARCHAR(50)` | NULL | NULL | CHECK | Kết quả duyệt Cấp 1. |
| 11 | `tier1_comment`| `VARCHAR(500)`| NULL | NULL | | Nhận xét Cấp 1. |
| 12 | `tier1_action_at`| `TIMESTAMP` | NULL | NULL | | Thời điểm xử lý duyệt Cấp 1. |
| 13 | `tier2_approver_id`| `BIGINT UNSIGNED`| NULL | NULL | **FK** | Ban Giám đốc / HR duyệt Cấp 2 (áp dụng khi `total_days > 3.0`). FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 14 | `tier2_status` | `VARCHAR(50)` | NULL | NULL | CHECK | Kết quả duyệt Cấp 2. |
| 15 | `tier2_comment`| `VARCHAR(500)`| NULL | NULL | | Nhận xét Cấp 2. |
| 16 | `tier2_action_at`| `TIMESTAMP` | NULL | NULL | | Thời điểm xử lý duyệt Cấp 2. |
| 17 | `attachment_path`| `VARCHAR(500)`| NULL | NULL | | Giấy ra viện / Giấy chứng nhận sức khỏe đính kèm. |
| 18 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm nộp đơn. |
| 19 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật đơn gần nhất. |

---

### Bảng 8: `attendance_corrections` — Đơn Giải Trình & Bổ Sung Giờ Công
- **Tên logic:** Đơn giải trình sai sót và bổ sung giờ chấm công.
- **Mục đích:** Xử lý các trường hợp quên check-in/out, sự cố thiết bị hoặc công tác đột xuất ngoài văn phòng. Liên kết trực tiếp tới bản ghi `attendances(id)` (nếu có) và ca làm việc `shift_id`.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh đơn giải trình. |
| 2 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Nhân viên nộp đơn giải trình. FK $\to$ `users(id)` `ON DELETE CASCADE`. |
| 3 | `attendance_id` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Bản ghi điểm danh gốc cần sửa. FK $\to$ `attendances(id)` `ON DELETE SET NULL`. Có giá trị `NULL` nếu quên chấm công cả 2 lượt. |
| 4 | `target_date` | `DATE` | NOT NULL | | | Ngày công cần điều chỉnh / bổ sung. |
| 5 | `shift_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Ca làm việc đề nghị giải trình. FK $\to$ `shifts(id)` `ON DELETE RESTRICT`. |
| 6 | `requested_check_in_time`| `DATETIME` | NULL | NULL | | Mốc giờ vào ca đề nghị hệ thống ghi nhận. |
| 7 | `requested_check_out_time`| `DATETIME`| NULL | NULL | | Mốc giờ ra ca đề nghị hệ thống ghi nhận. |
| 8 | `reason` | `TEXT` | NOT NULL | | | Diễn giải chi tiết lý do giải trình (quên chấm, sự cố camera, họp khách hàng...). |
| 9 | `status` | `VARCHAR(50)` | NOT NULL | `'PENDING_TIER_1'`| CHECK | Trạng thái: `'PENDING_TIER_1'`, `'PENDING_TIER_2'`, `'APPROVED'`, `'REJECTED'`, `'CANCELLED'`. Gửi trong 48h do Cấp 1 duyệt; quá 48h chuyển Cấp 2. |
| 10 | `approver_id` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Quản lý / Trưởng chi nhánh phê duyệt. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 11 | `approver_comment`| `VARCHAR(500)`| NULL | NULL | | Ghi chú duyệt hoặc lý do từ chối. |
| 12 | `action_at` | `TIMESTAMP` | NULL | NULL | | Thời điểm xử lý duyệt đơn. |
| 13 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm lập đơn giải trình. |
| 14 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật cuối cùng. |

---

### Bảng 9: `shift_change_requests` — Đơn Xin Đổi Ca Làm Việc
- **Tên logic:** Đơn xin đổi ca làm việc cá nhân hoặc đổi ca chéo đồng nghiệp.
- **Mục đích:** Quản lý nhu cầu đổi ca làm việc trong ngày. Hỗ trợ đổi ca độc lập hoặc đổi ca ngang hàng giữa 2 nhân viên (Peer-to-Peer Shift Swap) có sự xác nhận của đối tác.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh đơn đổi ca. |
| 2 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Nhân viên đề nghị đổi ca. FK $\to$ `users(id)` `ON DELETE CASCADE`. |
| 3 | `target_date` | `DATE` | NOT NULL | | | Ngày làm việc áp dụng đổi ca. |
| 4 | `current_shift_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK**, CHECK | Ca làm việc đang được phân công hiện tại. FK $\to$ `shifts(id)` `ON DELETE RESTRICT`. |
| 5 | `requested_shift_id`| `BIGINT UNSIGNED` | NOT NULL | | **FK**, CHECK | Ca làm việc mong muốn chuyển sang. FK $\to$ `shifts(id)` `ON DELETE RESTRICT`. Điều kiện: `requested_shift_id <> current_shift_id`. |
| 6 | `target_user_id` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Đồng nghiệp đổi chéo ca (nếu có). FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 7 | `target_user_accepted`| `BOOLEAN` | NULL | NULL | | Trạng thái đồng ý của đồng nghiệp: `TRUE`, `FALSE`, `NULL` (chờ xác nhận). |
| 8 | `reason` | `VARCHAR(500)` | NOT NULL | | | Lý do đề nghị đổi ca làm việc. |
| 9 | `status` | `VARCHAR(50)` | NOT NULL | `'PENDING_TIER_1'`| CHECK | Trạng thái: `'PENDING_TIER_1'`, `'PENDING_TIER_2'`, `'APPROVED'`, `'REJECTED'`, `'CANCELLED'`. Đổi sang ca đêm bắt buộc Cấp 2 duyệt. |
| 10 | `approver_id` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Quản lý có thẩm quyền phê duyệt. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 11 | `rejection_reason`| `VARCHAR(500)` | NULL | NULL | | Lý do từ chối nếu không được chấp thuận. |
| 12 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm gửi yêu cầu đổi ca. |
| 13 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật trạng thái đơn gần nhất. |

---

### Bảng 10: `payroll_periods` — Danh Mục Kỳ Lương & Trạng Thái Đóng Sổ
- **Tên logic:** Kỳ tính lương và trạng thái khóa sổ kế toán.
- **Mục đích:** Khai báo dải thời gian tính lương hàng tháng (ví dụ từ ngày 01 đến ngày 30/31). Đóng vai trò là hạt nhân kiểm soát trạng thái đóng băng (`FROZEN`) chống can thiệp bảng lương quá khứ.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh duy nhất của kỳ lương. |
| 2 | `period_code` | `VARCHAR(50)` | NOT NULL | | **UK** | Mã kỳ lương duy nhất (ví dụ: `PR-2026-08`, `PR-2026-09`). Định dạng `PR-YYYY-MM`. |
| 3 | `period_name` | `VARCHAR(255)` | NOT NULL | | | Tên hiển thị của kỳ lương (ví dụ: `Kỳ lương Tháng 09/2026`). |
| 4 | `start_date` | `DATE` | NOT NULL | | CHECK | Ngày bắt đầu chu kỳ tính công. |
| 5 | `end_date` | `DATE` | NOT NULL | | CHECK | Ngày kết thúc chu kỳ tính công. Điều kiện: `end_date >= start_date`. |
| 6 | `standard_working_days`| `INT` | NOT NULL | `26` | CHECK | Số ngày công chuẩn trong kỳ dùng để tính đơn giá lương ngày. Điều kiện: `standard_working_days > 0`. |
| 7 | `status` | `VARCHAR(50)` | NOT NULL | `'OPEN'` | CHECK | Trạng thái kỳ lương: `'OPEN'` (Đang mở nhận dữ liệu công), `'PROCESSING'` (Đang chốt số liệu), `'FROZEN'` (Đã đóng băng bất biến), `'ARCHIVED'` (Đã lưu trữ). |
| 8 | `frozen_at` | `TIMESTAMP` | NULL | NULL | | Thời điểm chính thức kích hoạt khóa sổ kỳ lương. |
| 9 | `frozen_by` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Kế toán trưởng / Admin thực hiện chốt khóa sổ. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 10 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm khởi tạo kỳ lương mới. |
| 11 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật trạng thái kỳ lương. |

---

### Bảng 11: `payroll_snapshots` — Bảng Lương Đóng Băng Bất Biến (Immutable Payroll Snapshot)
- **Tên logic:** Snapshot phiếu lương chi tiết từng nhân sự đã đóng sổ.
- **Mục đích:** Lưu trữ bản chụp bất biến của bảng lương tại thời điểm khóa sổ kỳ lương. Tách rời hoàn toàn khỏi biến động lương tương lai của nhân viên. Niêm phong bằng mã băm SHA-256 (`record_hash`) để phát hiện mọi hành vi can thiệp trái phép vào cơ sở dữ liệu.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh bản ghi snapshot lương. |
| 2 | `period_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK**, **UK** | Kỳ lương đóng băng. FK $\to$ `payroll_periods(id)` `ON DELETE RESTRICT`. Thành phần UK. |
| 3 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK**, **UK** | Nhân viên thụ hưởng. FK $\to$ `users(id)` `ON DELETE RESTRICT`. Thành phần UK. |
| 4 | `branch_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Chi nhánh hạch toán chi phí lương. FK $\to$ `branches(id)` `ON DELETE RESTRICT`. |
| 5 | `department` | `VARCHAR(255)` | NOT NULL | | | Phòng ban của nhân viên tại thời điểm chốt sổ. |
| 6 | `base_salary` | `DECIMAL(15, 2)`| NOT NULL | | CHECK | Mức lương cơ bản tại thời điểm chốt sổ (VNĐ). Điều kiện: `base_salary >= 0`. |
| 7 | `standard_days`| `INT` | NOT NULL | | CHECK | Số ngày công chuẩn của kỳ lương. Điều kiện: `standard_days > 0`. |
| 8 | `actual_working_days`| `DECIMAL(4, 2)`| NOT NULL | `0.00` | CHECK | Số ngày công đi làm thực tế trong kỳ. Điều kiện: `actual_working_days >= 0`. |
| 9 | `paid_leave_days`| `DECIMAL(4, 2)`| NOT NULL | `0.00` | CHECK | Số ngày nghỉ phép hưởng nguyên lương (nghỉ phép năm, nghỉ lễ tết). Điều kiện: `paid_leave_days >= 0`. |
| 10 | `unpaid_leave_days`| `DECIMAL(4, 2)`| NOT NULL | `0.00` | CHECK | Số ngày nghỉ không lương / vắng mặt không lý do. Điều kiện: `unpaid_leave_days >= 0`. |
| 11 | `late_days` | `INT` | NOT NULL | `0` | CHECK | Số lượt đi muộn trong kỳ. Điều kiện: `late_days >= 0`. |
| 12 | `early_leave_days`| `INT` | NOT NULL | `0` | CHECK | Số lượt về sớm trong kỳ. Điều kiện: `early_leave_days >= 0`. |
| 13 | `forgot_checkout_days`| `INT`| NOT NULL | `0` | CHECK | Số lượt quên check-out trong kỳ. Điều kiện: `forgot_checkout_days >= 0`. |
| 14 | `regular_ot_hours`| `DECIMAL(6, 2)`| NOT NULL | `0.00` | CHECK | Tổng số giờ làm thêm ngày thường (hưởng hệ số 150%). Điều kiện: `regular_ot_hours >= 0`. |
| 15 | `weekend_ot_hours`| `DECIMAL(6, 2)`| NOT NULL | `0.00` | CHECK | Tổng số giờ làm thêm ngày nghỉ cuối tuần (hưởng hệ số 200%). Điều kiện: `weekend_ot_hours >= 0`. |
| 16 | `holiday_ot_hours`| `DECIMAL(6, 2)`| NOT NULL | `0.00` | CHECK | Tổng số giờ làm thêm ngày Lễ Tết (hưởng hệ số 300%). Điều kiện: `holiday_ot_hours >= 0`. |
| 17 | `night_work_hours`| `DECIMAL(6, 2)`| NOT NULL | `0.00` | CHECK | Tổng số giờ làm việc trong ca đêm (hưởng phụ cấp ca đêm 30%). Điều kiện: `night_work_hours >= 0`. |
| 18 | `base_earned_amount`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tiền lương công nhật theo ngày công thực tế $= \frac{\text{base\_salary}}{\text{standard\_days}} \times (\text{actual} + \text{paid\_leave})$. Điều kiện: `base_earned_amount >= 0`. |
| 19 | `ot_amount` | `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tổng tiền làm thêm giờ (OT) được nhận. Điều kiện: `ot_amount >= 0`. |
| 20 | `night_allowance_amount`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tiền phụ cấp làm việc ca đêm (30%). Điều kiện: `night_allowance_amount >= 0`. |
| 21 | `retro_adjustment_amount`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | | Tiền bù trừ chuyển từ kỳ trước sang (có thể âm nếu truy thu, dương nếu truy lĩnh). |
| 22 | `penalty_amount`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tổng tiền phạt vi phạm kỷ luật thời gian (đi muộn, về sớm, quên check-out). Điều kiện: `penalty_amount >= 0`. |
| 23 | `gross_salary` | `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tổng thu nhập trước thuế & bảo hiểm $= \text{base\_earned} + \text{ot} + \text{night} + \text{retro} - \text{penalty}$. Điều kiện: `gross_salary >= 0`. |
| 24 | `social_insurance_amount`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tiền đóng BHXH bắt buộc (8% lương đóng bảo hiểm). Điều kiện: `social_insurance_amount >= 0`. |
| 25 | `health_insurance_amount`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tiền đóng BHYT bắt buộc (1.5% lương đóng bảo hiểm). Điều kiện: `health_insurance_amount >= 0`. |
| 26 | `unemployment_insurance_amount`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tiền đóng BHTN bắt buộc (1.0% lương đóng bảo hiểm). Điều kiện: `unemployment_insurance_amount >= 0`. |
| 27 | `personal_income_tax`| `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Thuế Thu nhập Cá nhân (TNCN) khấu trừ tại nguồn. Điều kiện: `personal_income_tax >= 0`. |
| 28 | `net_salary` | `DECIMAL(15, 2)`| NOT NULL | `0.00` | CHECK | Tiền lương thực lĩnh chuyển khoản cho nhân viên $= \text{gross} - (\text{BHXH} + \text{BHYT} + \text{BHTN}) - \text{TNCN}$. Điều kiện: `net_salary >= 0`. |
| 29 | `record_hash` | `CHAR(64)` | NOT NULL | | | **Mã băm mật mã SHA-256 niêm phong toàn vẹn bản ghi**. Tính từ chuỗi JSON chuẩn hóa (canonical JSON string) các trường tài chính. |
| 30 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm kết xuất và đóng băng bản ghi phiếu lương. |

> **RÀNG BUỘC DUY NHẤT:**  
> `CONSTRAINT uk_snapshot_period_user UNIQUE (period_id, user_id)`  
> *Ý nghĩa:* Mỗi nhân viên chỉ có đúng 1 bản ghi phiếu lương duy nhất trong 1 kỳ lương đã đóng sổ.

---

### Bảng 12: `payroll_adjustments` — Điều Chỉnh Hồi Tố Lương (Retro-Pay Adjustment)
- **Tên logic:** Khoản bù trừ hồi tố lương kỳ trước.
- **Mục đích:** Xử lý các khoản tiền phát sinh muộn (ví dụ: đơn giải trình công hoặc nghỉ phép của tháng trước được duyệt sau ngày chốt sổ) bằng cách kết chuyển sang kỳ lương mở kế tiếp, bảo đảm nguyên tắc tuyệt đối không mở khóa sửa đổi kỳ lương cũ.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh khoản điều chỉnh bù trừ. |
| 2 | `user_id` | `BIGINT UNSIGNED` | NOT NULL | | **FK** | Nhân viên thụ hưởng hoặc bị truy thu. FK $\to$ `users(id)` `ON DELETE RESTRICT`. |
| 3 | `source_period_id`| `BIGINT UNSIGNED`| NOT NULL | | **FK** | Kỳ lương trong quá khứ phát sinh sai sót/sự vụ. FK $\to$ `payroll_periods(id)` `ON DELETE RESTRICT`. |
| 4 | `target_period_id`| `BIGINT UNSIGNED`| NOT NULL | | **FK** | Kỳ lương mở tiếp theo áp dụng khoản bù trừ này vào thực lĩnh. FK $\to$ `payroll_periods(id)` `ON DELETE RESTRICT`. |
| 5 | `reference_type`| `VARCHAR(50)` | NOT NULL | | CHECK | Nguồn gốc nghiệp vụ phát sinh: `'ATTENDANCE_CORRECTION'`, `'LEAVE_CORRECTION'`, `'MANUAL_BONUS'`, `'MANUAL_PENALTY'`, `'RETRO_CLAWBACK'`. |
| 6 | `reference_id` | `BIGINT UNSIGNED` | NULL | NULL | | ID của bản ghi nghiệp vụ gốc (ví dụ: `attendance_corrections.id`). |
| 7 | `adjustment_type`| `VARCHAR(50)` | NOT NULL | | CHECK | Hướng tác động tài chính: `'ADDITION'` (Truy lĩnh / Cộng tiền vào lương), `'DEDUCTION'` (Truy thu / Khấu trừ tiền lương). |
| 8 | `amount` | `DECIMAL(15, 2)`| NOT NULL | | CHECK | Số tiền bù trừ danh nghĩa (VNĐ). Điều kiện: `amount > 0`. Hướng cộng/trừ do `adjustment_type` quyết định. |
| 9 | `reason` | `VARCHAR(500)` | NOT NULL | | | Diễn giải chi tiết lý do bù trừ hiển thị trên phiếu lương nhân viên. |
| 10 | `status` | `VARCHAR(50)` | NOT NULL | `'PENDING'` | CHECK | Trạng thái khoản bù trừ: `'PENDING'`, `'APPROVED'`, `'REJECTED'`, `'APPLIED'`. Chỉ khi `APPROVED` mới được nạp vào engine tính lương kỳ `target_period_id`. |
| 11 | `approved_by` | `BIGINT UNSIGNED` | NULL | NULL | **FK** | Kế toán trưởng / Giám đốc phê duyệt. FK $\to$ `users(id)` `ON DELETE SET NULL`. |
| 12 | `approved_at` | `TIMESTAMP` | NULL | NULL | | Thời điểm phê duyệt khoản bù trừ. |
| 13 | `created_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm lập phiếu điều chỉnh. |
| 14 | `updated_at` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | | Thời điểm cập nhật trạng thái phiếu bù trừ. |

---

### Bảng 13: `audit_logs` — Nhật Ký Truy Vết Kiểm Toán Bất Biến (Immutable Audit Trail)
- **Tên logic:** Nhật ký kiểm toán an ninh hệ thống.
- **Mục đích:** Ghi nhận toàn bộ các thao tác nhạy cảm: Chốt sổ bảng lương, override GPS/IP, phê duyệt đơn từ, sửa đổi Geofence chi nhánh, thêm bớt quyền quản trị. Cố ý **không tạo Foreign Key** để bảo đảm lịch sử tồn tại độc lập vĩnh viễn.

| STT | Tên cột | Kiểu dữ liệu MySQL 8 | Nullable | Giá trị mặc định | Khóa / Ràng buộc | Diễn giải nghiệp vụ & Quy tắc giá trị |
|:---:|---|---|:---:|---|:---:|---|
| 1 | `id` | `BIGINT UNSIGNED` | NOT NULL | AUTO_INCREMENT | **PK** | Định danh duy nhất bản ghi kiểm toán. |
| 2 | `action` | `VARCHAR(100)` | NOT NULL | | | Mã hành vi kiểm toán (ví dụ: `FREEZE_PAYROLL`, `APPROVE_TRIP`, `UPDATE_GEOFENCE`, `MANUAL_ATTENDANCE_OVERRIDE`). |
| 3 | `entity_name` | `VARCHAR(100)` | NOT NULL | | | Tên bảng / thực thể dữ liệu bị tác động (ví dụ: `payroll_periods`, `branches`, `attendances`). |
| 4 | `entity_id` | `BIGINT UNSIGNED` | NOT NULL | | | Khóa chính ID của bản ghi nghiệp vụ bị tác động. |
| 5 | `performed_by` | `VARCHAR(255)` | NOT NULL | | | Email hoặc mã định danh của người thực hiện thao tác. |
| 6 | `branch_id` | `BIGINT UNSIGNED` | NULL | NULL | | Chi nhánh nơi phát sinh hành vi thao tác (phục vụ lọc log theo vùng). |
| 7 | `ip_address` | `VARCHAR(45)` | NULL | NULL | | Địa chỉ IP mạng của thiết bị thực hiện request (IPv4 / IPv6). |
| 8 | `user_agent` | `VARCHAR(500)` | NULL | NULL | | Chuỗi User-Agent nhận diện trình duyệt / thiết bị của người dùng. |
| 9 | `old_values` | `TEXT` | NULL | NULL | | Trạng thái dữ liệu dạng JSON trước khi thực hiện thao tác (phục vụ đối soát). |
| 10 | `new_values` | `TEXT` | NULL | NULL | | Trạng thái dữ liệu dạng JSON sau khi thực hiện thao tác. |
| 11 | `timestamp` | `TIMESTAMP` | NOT NULL | `CURRENT_TIMESTAMP` | | Thời điểm chính xác xảy ra hành động (bất biến, không thể sửa đổi). |

---

## PHẦN 3: TOÀN BỘ CÁC RÀNG BUỘC TOÀN VẸN (INTEGRITY CONSTRAINTS ARCHITECTURE)

### 3.1. Kiến trúc Khóa chính (Primary Keys Architecture)
- **Chuẩn hóa kiểu dữ liệu:** Toàn bộ 13 bảng đều sử dụng kiểu dữ liệu `BIGINT UNSIGNED AUTO_INCREMENT` cho trường `id` làm Khóa chính (PK).
- **Cơ sở kỹ thuật:**
  - Hỗ trợ dải giá trị từ $0$ đến $18.446.744.073.709.551.615$ ($2^{64}-1$), loại bỏ hoàn toàn nguy cơ tràn số nguyên (Integer Overflow) trên các bảng phát sinh dữ liệu liên tục như `attendances` và `audit_logs` trong chu kỳ vận hành 10 - 20 năm của doanh nghiệp.
  - Tối ưu hóa tổ chức lưu trữ Clustered Index của InnoDB: Khóa chính tăng tuần tự đơn điệu giúp giảm thiểu tối đa hiện tượng phân mảnh trang dữ liệu (Page Splitting) và tối ưu hóa bộ nhớ đệm Buffer Pool.

---

### 3.2. Ma trận Khóa ngoại (Foreign Keys) & Hành vi Tham chiếu Chi tiết

Hành vi tham chiếu khóa ngoại được phân loại chặt chẽ theo 3 cấp độ:
1. **`ON DELETE RESTRICT` (Bảo vệ dữ liệu nghiêm ngặt):** Áp dụng cho các thực thể hạt nhân, danh mục tổ chức và bảng chứng từ kế toán. Ngăn chặn tuyệt đối việc xóa nhầm một Chi nhánh, một Ca làm việc, một Nhân viên hoặc một Kỳ lương khi dữ liệu điểm danh và phiếu lương liên quan đã tồn tại.
2. **`ON DELETE CASCADE` (Dọn dẹp phụ thuộc cá nhân):** Áp dụng cho các bảng đơn từ đề xuất gắn liền với nhân viên (`user_shift_schedules`, `leave_requests`, `shift_change_requests`, `attendance_corrections`, `business_trip_requests`). Khi một hồ sơ nhân viên thử nghiệm bị xóa hoàn toàn khỏi hệ thống, các đơn từ cá nhân phụ thuộc sẽ được dọn dẹp đồng thời.
3. **`ON DELETE SET NULL` (Bảo toàn lịch sử phê duyệt):** Áp dụng cho các trường người phê duyệt (`approver_id`, `manager_id`, `frozen_by`, `assigned_by`, `target_user_id`). Nếu tài khoản của người quản lý/kế toán bị gỡ bỏ, bản ghi nghiệp vụ (đơn từ, kỳ lương đã chốt) vẫn tồn tại nguyên vẹn, chỉ chuyển người duyệt về `NULL`.

---

### 3.3. Ràng buộc Duy nhất (Unique Constraints - UK) & Giải Pháp Ca Gãy Triệt Để

#### 3.3.1. Bản chất Kỹ thuật của Sự cố Ca Gãy Cũ
- Trong cấu trúc cũ:
  - Bảng `attendances` có ràng buộc: `UNIQUE KEY uk_attendance_user_date (user_id, date)`.
  - Bảng `user_shift_schedules` có ràng buộc: `UNIQUE KEY (user_id, schedule_date)`.
- Khi nhân viên làm Ca gãy (ví dụ: Ca sáng 09:00 - 13:00 và Ca chiều 17:00 - 21:00 trong ngày `2026-09-20`):
  - Lượt 1 check-in/out thành công và lưu với `(user_id=10, date='2026-09-20')`.
  - Lượt 2 vào ca chiều, câu lệnh INSERT hoặc xếp ca ném lỗi `MySQLIntegrityConstraintViolationException: Duplicate entry '10-2026-09-20' for key 'uk_attendance_user_date'`.

#### 3.3.2. Thiết kế Ràng buộc Duy nhất Mới
Hệ thống loại bỏ hoàn toàn 2 ràng buộc cũ và thay thế bằng bộ ba thuộc tính duy nhất trên cả 2 bảng:
1. **Trên bảng `attendances`:**
   ```sql
   CONSTRAINT uk_attendance_user_date_shift UNIQUE (user_id, date, shift_id)
   ```
2. **Trên bảng `user_shift_schedules`:**
   ```sql
   CONSTRAINT uk_schedule_user_date_shift UNIQUE (user_id, schedule_date, shift_id)
   ```
- **Kết quả đạt được:**
  - Nhân viên có thể có bản ghi ca sáng `(user_id=10, date='2026-09-20', shift_id=3)` VÀ bản ghi ca chiều `(user_id=10, date='2026-09-20', shift_id=4)` hoàn toàn hợp lệ trong cùng một ngày.
  - Vẫn bảo đảm tính toàn vẹn nghiệp vụ: Ngăn chặn tuyệt đối việc nhân viên hoặc hệ thống vô tình tạo 2 bản ghi cho cùng một ca trong cùng một ngày.

#### 3.3.3. Toàn bộ Danh mục Ràng buộc Duy nhất (Unique Constraints)
- `branches`: `uk_branch_code (branch_code)`
- `users`: `uk_user_employee_code (employee_code)`, `uk_user_email (email)`
- `shifts`: `uk_shift_code (shift_code)`
- `user_shift_schedules`: `uk_schedule_user_date_shift (user_id, schedule_date, shift_id)`
- `attendances`: `uk_attendance_user_date_shift (user_id, date, shift_id)`
- `business_trip_requests`: `uk_business_trip_request_code (request_code)`
- `payroll_periods`: `uk_payroll_period_code (period_code)`
- `payroll_snapshots`: `uk_snapshot_period_user (period_id, user_id)`

---

### 3.4. Ràng buộc Kiểm tra Miền Giá Trị (Domain CHECK Constraints in MySQL 8)

Từ phiên bản MySQL 8.0.16 trở đi, mệnh đề `CHECK` đã được thực thi thực sự (enforced). Toàn bộ các quy tắc toàn vẹn miền giá trị được đóng gói trực tiếp vào Schema DDL:

#### 1. Nhóm Ràng buộc Địa lý & Định vị (Branches & Attendances):
- Tọa độ chi nhánh:  
  `chk_branch_latitude CHECK (latitude BETWEEN -90.00000000 AND 90.00000000)`  
  `chk_branch_longitude CHECK (longitude BETWEEN -180.00000000 AND 180.00000000)`
- Bán kính Geofence:  
  `chk_branch_radius CHECK (radius_meters > 0)`
- Dung sai và Ngưỡng sai số GPS:  
  `chk_branch_accuracy CHECK (accuracy_tolerance_meters >= 0)`  
  `chk_branch_max_accuracy CHECK (max_allowed_accuracy >= 0)`
- Tọa độ check-in/out thực tế (nếu có giá trị):  
  `chk_att_in_lat CHECK (actual_latitude IS NULL OR actual_latitude BETWEEN -90.00000000 AND 90.00000000)`  
  `chk_att_in_lng CHECK (actual_longitude IS NULL OR actual_longitude BETWEEN -180.00000000 AND 180.00000000)`  
  `chk_att_out_lat CHECK (check_out_latitude IS NULL OR check_out_latitude BETWEEN -90.00000000 AND 90.00000000)`  
  `chk_att_out_lng CHECK (check_out_longitude IS NULL OR check_out_longitude BETWEEN -180.00000000 AND 180.00000000)`
- Bán kính sai số và khoảng cách không âm:  
  `chk_att_in_acc CHECK (actual_accuracy IS NULL OR actual_accuracy >= 0)`  
  `chk_att_in_dist CHECK (actual_distance_meters IS NULL OR actual_distance_meters >= 0)`  
  `chk_att_out_acc CHECK (check_out_accuracy IS NULL OR check_out_accuracy >= 0)`  
  `chk_att_out_dist CHECK (check_out_distance_meters IS NULL OR check_out_distance_meters >= 0)`

#### 2. Nhóm Ràng buộc Thời gian Logic:
- Đơn công tác:  
  `chk_trip_dates CHECK (end_date >= start_date)`  
  `chk_trip_diff_branch CHECK (destination_branch_id <> from_branch_id)`
- Đơn nghỉ phép / OT:  
  `chk_leave_dates CHECK (end_date >= start_date)`  
  `chk_leave_total_days CHECK (total_days > 0)`
- Đơn đổi ca:  
  `chk_shift_change_diff CHECK (requested_shift_id <> current_shift_id)`
- Kỳ lương:  
  `chk_period_dates CHECK (end_date >= start_date)`  
  `chk_period_standard_days CHECK (standard_working_days > 0)`

#### 3. Nhóm Ràng buộc Tài chính & Giờ công:
- Lương cơ bản nhân viên:  
  `chk_user_base_salary CHECK (base_salary >= 0)`
- Quỹ phép năm:  
  `chk_user_leave_balance CHECK (leave_balance >= 0)`
- Phụ cấp ca đêm:  
  `chk_shift_night_allowance CHECK (night_allowance_percent BETWEEN 0.00 AND 100.00)`
- Thời gian nghỉ giữa ca:  
  `chk_shift_break_duration CHECK (break_duration_minutes >= 0)`
- Số phút công điểm danh:  
  `chk_att_total_hours CHECK (total_hours IS NULL OR total_hours >= 0)`  
  `chk_att_ot_minutes CHECK (overtime_minutes >= 0)`  
  `chk_att_night_hours CHECK (night_hours >= 0)`  
  `chk_att_break CHECK (break_duration_minutes >= 0)`
- Khoản bù trừ lương:  
  `chk_adjustment_amount CHECK (amount > 0)`
- Snapshot lương đóng băng:  
  `chk_snap_base_salary CHECK (base_salary >= 0)`  
  `chk_snap_net_salary CHECK (net_salary >= 0)`  
  `chk_snap_gross_salary CHECK (gross_salary >= 0)`  
  `chk_snap_earned CHECK (base_earned_amount >= 0)`

#### 4. Nhóm Ràng buộc Miền Giá Trị Tập Hợp (ENUM / Domain Validation):
- `branches.verification_mode`: `IN ('GPS_ONLY', 'IP_ONLY', 'GPS_AND_IP', 'GPS_OR_IP')`
- `branches.status`: `IN ('ACTIVE', 'INACTIVE')`
- `users.role`: `IN ('ROLE_ADMIN', 'ROLE_HR_PAYROLL', 'ROLE_LINE_MANAGER', 'ROLE_EMPLOYEE')`
- `users.status`: `IN ('ACTIVE', 'INACTIVE')`
- `shifts.status`: `IN ('ACTIVE', 'INACTIVE')`
- `attendances.status`: `IN ('ON_TIME', 'LATE', 'EARLY_LEAVE', 'LATE_AND_EARLY_LEAVE', 'HALF_DAY', 'FORGOT_CHECKOUT', 'ABSENT', 'APPROVED_LEAVE', 'REMOTE', 'OUT_TIME', 'BUSINESS_TRIP')`
- `attendances.verification_mode`: `IN ('GPS_ONLY', 'IP_ONLY', 'GPS_AND_IP', 'GPS_OR_IP', 'FACE_RECOGNITION', 'MANUAL_ADMIN', 'REMOTE_GPS')`
- `attendances.status`: `IN ('ON_TIME', 'LATE', 'EARLY_LEAVE', 'LATE_AND_EARLY_LEAVE', 'HALF_DAY', 'FORGOT_CHECKOUT', 'ABSENT', 'APPROVED_LEAVE', 'REMOTE', 'OUT_TIME', 'BUSINESS_TRIP')`
- `business_trip_requests.status`: `IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')`
- `leave_requests.status`: `IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')`
- `attendance_corrections.status`: `IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')`
- `shift_change_requests.status`: `IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')`
- `payroll_periods.status`: `IN ('OPEN', 'PROCESSING', 'FROZEN', 'ARCHIVED')`
- `payroll_adjustments.adjustment_type`: `IN ('ADDITION', 'DEDUCTION')`
- `payroll_adjustments.status`: `IN ('PENDING', 'APPROVED', 'REJECTED', 'APPLIED')`

---

## PHẦN 4: CHIẾN LƯỢC CHỈ MỤC HIỆU NĂNG (PERFORMANCE INDEXES STRATEGY)

### 4.1. Nguyên tắc Thiết kế Chỉ mục B-Tree & Composite Index
Để đảm bảo hệ thống phản hồi dưới $50\text{ms}$ cho các thao tác check-in thời gian thực và dưới $1\text{s}$ cho việc kết xuất bảng lương toàn công ty, chiến lược lập chỉ mục tuân thủ các nguyên tắc vàng:
1. **Nguyên tắc Tiền tố Cực tả (Leftmost Prefix Rule):** Các cột trong Composite Index được sắp xếp theo mức độ chọn lọc (selectivity) giảm dần hoặc theo điều kiện lọc `=` trước, điều kiện dải `BETWEEN / < / >` sau.
2. **Chỉ mục Phủ (Covering Index):** Tối ưu hóa các câu truy vấn thống kê báo cáo để đọc trực tiếp từ lá của cây B-Tree Index mà không cần Lookup lại vào Clustered Index (tránh Disk I/O).
3. **Cân bằng Tải Đọc/Ghi (Read/Write Trade-off):** Giới hạn tối đa không quá 5 chỉ mục trên mỗi bảng để tránh làm suy giảm hiệu năng của các lệnh `INSERT / UPDATE` tần suất cao lúc vào/ra ca.

---

### 4.2. Danh mục Chỉ mục Tối ưu hóa theo 6 Phân hệ Nghiệp vụ

#### 1. Phân hệ Điểm danh & Bộ Hẹn Giờ Quét Tự Động 2 Pha (Attendance & Scheduler)
| Bảng | Tên Chỉ mục | Cột Chỉ mục | Kiểu Index | Mục đích Tối ưu hóa & Mẫu Truy vấn Điển hình |
|---|---|---|:---:|---|
| `attendances` | `idx_attendance_date` | `(date)` | B-Tree | Phục vụ Bộ quét tự động 2 pha (23:00 và 12:00 hôm sau) quét toàn bộ bản ghi theo ngày: `WHERE date = :today`. |
| `attendances` | `idx_attendance_user_date` | `(user_id, date)` | Composite | Phục vụ trang tra cứu lịch sử chấm công cá nhân của nhân viên theo tháng và tổng hợp ngày công tính lương. |
| `attendances` | `idx_attendance_branch_date`| `(branch_id, date)` | Composite | Phục vụ Dashboard của Trưởng chi nhánh xem tình hình đi làm theo thời gian thực tại cơ sở của mình. |
| `attendances` | `idx_attendance_status` | `(status)` | B-Tree | Phục vụ lọc các bản ghi bất thường (`FORGOT_CHECKOUT`, `ABSENT`, `LATE`) để gửi cảnh báo email/thông báo. |
| `attendances` | `idx_attendance_checkin_time`| `(check_in_time)` | B-Tree | Phục vụ báo cáo phân bổ lưu lượng quét mặt theo khung giờ cao điểm tại cổng vào chi nhánh. |

#### 2. Phân hệ Lập Kế Hoạch & Phân Ca (Shift Scheduling Engine)
| Bảng | Tên Chỉ mục | Cột Chỉ mục | Kiểu Index | Mục đích Tối ưu hóa & Mẫu Truy vấn Điển hình |
|---|---|---|:---:|---|
| `user_shift_schedules` | `idx_schedule_date` | `(schedule_date)` | B-Tree | Tìm kiếm nhanh toàn bộ nhân viên có lịch làm việc trong ngày để nạp vào bộ nhớ đệm (Cache). |
| `user_shift_schedules` | `idx_schedule_user_date` | `(user_id, schedule_date)` | Composite | Xác định ca làm việc hợp lệ khi nhân viên đứng trước camera: `WHERE user_id = :uid AND schedule_date = :today`. |
| `user_shift_schedules` | `idx_schedule_branch_date`| `(branch_id, schedule_date)`| Composite | Lấy danh sách nhân sự được điều động đến làm việc tại một chi nhánh trong ngày cụ thể. |

#### 3. Phân hệ Quản Trị Đa Chi Nhánh & Định Vị Kép (Multi-Branch & Location)
| Bảng | Tên Chỉ mục | Cột Chỉ mục | Kiểu Index | Mục đích Tối ưu hóa & Mẫu Truy vấn Điển hình |
|---|---|---|:---:|---|
| `branches` | `idx_branch_status` | `(status)` | B-Tree | Lọc danh sách chi nhánh đang kích hoạt để đồng bộ xuống giao diện người dùng. |
| `branches` | `idx_branch_manager` | `(manager_id)` | B-Tree | Kiểm tra nhân viên hiện tại đang quản lý những chi nhánh nào để phân quyền duyệt Cấp 1. |
| `users` | `idx_users_branch` | `(branch_id)` | B-Tree | Lọc danh sách toàn bộ nhân sự trực thuộc một Chi nhánh cơ sở (Home Branch). |
| `users` | `idx_users_role_status` | `(role, status)` | Composite | Phục vụ Spring Security xác thực phân quyền và nạp danh sách tài khoản Admin/Manager/HR. |
| `users` | `idx_users_department` | `(department)` | B-Tree | Thống kê nhân sự và phân bổ chi phí lương theo từng phòng ban chức năng. |

#### 4. Phân hệ Đơn Từ & Quy Trình Phê Duyệt 2 Cấp (2-Tier Approval Workflow)
| Bảng | Tên Chỉ mục | Cột Chỉ mục | Kiểu Index | Mục đích Tối ưu hóa & Mẫu Truy vấn Điển hình |
|---|---|---|:---:|---|
| `business_trip_requests`| `idx_trip_user_dates` | `(user_id, start_date, end_date)` | Composite | **Cực kỳ quan trọng:** Kiểm tra quyền chấm công chéo cơ sở: `WHERE user_id = :uid AND :today BETWEEN start_date AND end_date AND status = 'APPROVED'`. |
| `business_trip_requests`| `idx_trip_dest_branch_dates`| `(destination_branch_id, start_date, end_date)`| Composite | Tra cứu danh sách nhân sự từ cơ sở khác đến công tác tại chi nhánh trong tuần/tháng. |
| `business_trip_requests`| `idx_trip_status` | `(status)` | B-Tree | Phục vụ màn hình hàng đợi phê duyệt đơn của Trưởng chi nhánh và Giám đốc. |
| `leave_requests` | `idx_leave_user_dates` | `(user_id, start_date, end_date)` | Composite | Kiểm tra xung đột lịch nghỉ và tự động điền trạng thái `APPROVED_LEAVE` vào ngày công. |
| `leave_requests` | `idx_leave_status` | `(status)` | B-Tree | Lọc danh sách đơn nghỉ phép đang chờ duyệt Cấp 1 hoặc Cấp 2. |
| `attendance_corrections` | `idx_correction_user_date` | `(user_id, target_date)` | Composite | Kiểm tra xem nhân viên đã gửi đơn giải trình cho ngày này chưa để tránh gửi trùng lặp. |
| `attendance_corrections` | `idx_correction_status` | `(status)` | B-Tree | Lọc danh sách đơn giải trình công chờ phê duyệt. |
| `shift_change_requests` | `idx_shift_change_user_date`| `(user_id, target_date)` | Composite | Tra cứu lịch sử đổi ca của nhân viên trong ngày. |
| `shift_change_requests` | `idx_shift_change_status` | `(status)` | B-Tree | Lọc danh sách yêu cầu đổi ca đang chờ duyệt. |

#### 5. Phân hệ Bảng Lương Đóng Băng & Bù Trừ Hồi Tố (Frozen Payroll & Retro-Pay)
| Bảng | Tên Chỉ mục | Cột Chỉ mục | Kiểu Index | Mục đích Tối ưu hóa & Mẫu Truy vấn Điển hình |
|---|---|---|:---:|---|
| `payroll_snapshots` | `idx_snapshot_period_branch`| `(period_id, branch_id)` | Composite | **Covering Index:** Xuất báo cáo chi phí lương đóng băng chi tiết theo từng chi nhánh. |
| `payroll_snapshots` | `idx_snapshot_period_user` | `(period_id, user_id)` | Composite | Truy vấn phiếu lương cá nhân của nhân viên trong một kỳ cụ thể (kết hợp với UK). |
| `payroll_adjustments` | `idx_adjustment_target_status`| `(target_period_id, status)`| Composite | **Cực kỳ quan trọng:** Động cơ tính lương quét toàn bộ các khoản bù trừ được duyệt để nạp vào kỳ lương mới: `WHERE target_period_id = :periodId AND status = 'APPROVED'`. |
| `payroll_adjustments` | `idx_adjustment_user` | `(user_id)` | B-Tree | Tra cứu toàn bộ lịch sử truy thu / truy lĩnh tiền lương của một nhân viên. |
| `payroll_periods` | `idx_period_status` | `(status)` | B-Tree | Xác định nhanh kỳ lương hiện tại đang mở (`status = 'OPEN'`) để ghi nhận đơn từ và chấm công. |

#### 6. Phân hệ Kiểm Toán An Ninh & Giám Sát Tuân Thủ (Audit & Compliance)
| Bảng | Tên Chỉ mục | Cột Chỉ mục | Kiểu Index | Mục đích Tối ưu hóa & Mẫu Truy vấn Điển hình |
|---|---|---|:---:|---|
| `audit_logs` | `idx_audit_timestamp` | `(timestamp)` | B-Tree | Truy vấn lịch sử kiểm toán theo khoảng thời gian hoặc dọn dẹp log cũ theo chính sách lưu trữ. |
| `audit_logs` | `idx_audit_entity` | `(entity_name, entity_id)` | Composite | Truy vết toàn bộ lịch sử biến động dữ liệu của một đối tượng cụ thể (ví dụ: Ai đã sửa bảng lương `id=50`). |
| `audit_logs` | `idx_audit_performed_by` | `(performed_by)` | B-Tree | Điều tra toàn bộ các hành vi của một tài khoản quản trị viên / người dùng trong hệ thống. |
| `audit_logs` | `idx_audit_branch` | `(branch_id)` | B-Tree | Lọc nhật ký thao tác phát sinh tại một chi nhánh cụ thể. |

---

### 4.3. Bảng Đánh Giá Tác Động Truy Vấn & Tối Ưu Hóa Đọc/Ghi (Read/Write Trade-offs)

| Phân hệ Nghiệp vụ | Tần suất Ghi (Write Frequency) | Tần suất Đọc (Read Frequency) | Đánh giá Tác động Chỉ mục (Index Overhead) | Giải pháp Kiến trúc Cân bằng Tải |
|---|---|---|---|---|
| **Chấm công (`attendances`)** | Rất cao (Hàng nghìn lượt check-in/out trong khung 07:30 - 08:30) | Trung bình (Dashboard xem công, Scheduler chốt) | 5 Indexes tạo ra overhead ghi khoảng 8 - 12% I/O trên SSD | Đặt kích thước `innodb_buffer_pool_size` đủ lớn ($\ge 60\%$ RAM server). Khóa chính tuần tự giảm thiểu phân mảnh Clustered Index. |
| **Phân ca (`user_shift_schedules`)** | Thấp (Chỉ ghi khi quản lý xếp lịch đầu tuần/tháng) | Rất cao (Đọc liên tục mỗi lần nhân viên quét mặt xác thực) | Không đáng kể | Tận dụng Composite Index `(user_id, schedule_date)` để đạt độ trễ đọc dưới $2\text{ms}$. Có thể cache trên Redis. |
| **Đơn công tác & Phép** | Rất thấp (Vài chục đơn mỗi ngày) | Cao (Đọc khi kiểm tra điều kiện chấm công chéo cơ sở) | Không đáng kể | Composite Index `(user_id, start_date, end_date)` giúp query whitelist chạy tức thì trong bộ nhớ. |
| **Bảng lương đóng băng (`payroll_snapshots`)** | Đột biến 1 lần cuối tháng (Batch Insert toàn bộ nhân sự) | Rất cao (Xuất Excel, kế toán đối soát, nhân viên xem phiếu lương) | Đóng băng vĩnh viễn (Không có lệnh UPDATE) | Sau khi kết xuất xong, dữ liệu hoàn toàn là Read-only. Số lượng chỉ mục không ảnh hưởng đến vận hành thường nhật. |
| **Kiểm toán (`audit_logs`)** | Cao (Ghi nhận liên tục theo từng hành vi nhạy cảm) | Thấp (Chỉ đọc khi có yêu cầu điều tra an ninh) | 4 Indexes | Ghi bất đồng bộ `@Async` từ tầng Backend Service để không làm nghẽn luồng xử lý chính của người dùng. |

---

## 6. HƯỚNG DẪN CHUYỂN GIAO & TÍCH HỢP CHO MILESTONE TIẾP THEO

Tài liệu thiết kế mô hình dữ liệu này là căn cứ kỹ thuật chính thức và duy nhất để triển khai các bước tiếp theo:
1. **Chuyển giao cho Worker M3 (DDL Script & Migration):**
   - Viết file DDL hoàn chỉnh `docs/database/schema_multi_branch.sql` với 13 bảng, đầy đủ PK, FK, UK, CHECK và INDEXES chuẩn cú pháp MySQL 8.
   - Xây dựng kịch bản Migration backfill dữ liệu an toàn 100%: Tạo Chi nhánh Trụ sở chính (`id=1`), gán `branch_id = 1` cho các users và attendances hiện hành, backfill `shift_id` cho dữ liệu cũ trước khi áp dụng `NOT NULL`, và chuyển đổi an toàn `uk_attendance_user_date` sang `uk_attendance_user_date_shift`.
2. **Chuyển giao cho Worker M4 (Verification & Audit):**
   - Kiểm thử tính đúng đắn của toàn bộ cú pháp DDL trên hệ quản trị MySQL 8.x.
   - Thử nghiệm các ca kiểm thử vi phạm ràng buộc toàn vẹn (CHECK constraint violations, Foreign Key RESTRICT violations, Unique Split Shift validations) để khẳng định cơ sở dữ liệu ngăn chặn hoàn toàn dữ liệu rác.
   - Lập hồ sơ thuyết minh Milestone 5 phần chuẩn mực tại `milestone/milestone-3.md` theo quy định tại `AGENTS.md`.

---
*Tài liệu này được soạn thảo và kiểm soát phiên bản bởi Data Modeler (Worker M2) — Dự án DATT_HeThongDiemDanh.*
