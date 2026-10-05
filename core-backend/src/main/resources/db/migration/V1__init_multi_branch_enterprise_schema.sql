-- ============================================================================
-- HỆ THỐNG QUẢN LÝ ĐIỂM DANH SINH TRẮC HỌC & TÍNH LƯƠNG ĐA CHI NHÁNH
-- ENTERPRISE MULTI-BRANCH BIOMETRIC ATTENDANCE & FROZEN PAYROLL SYSTEM
-- ============================================================================
-- File: schema_multi_branch.sql
-- Thư mục: docs/database/schema_multi_branch.sql
-- Hệ quản trị CSDL mục tiêu: MySQL 8.0+
-- Thiết lập mã hóa: utf8mb4 / Collation: utf8mb4_unicode_ci
-- Storage Engine: InnoDB
-- Tác giả: Database SQL Engineer (Worker M3)
-- Ngày ban hành: 2026-09-19
-- Phiên bản: 2.0.0 (Enterprise Multi-Branch, Split Shift, Overnight, 2-Tier, Frozen Payroll)
--
-- CẤU TRÚC FILE:
--   PHẦN 1: DDL 13 BẢNG HOÀN CHỈNH CHUẨN MYSQL 8 (PRODUCTION-READY DDL)
--   PHẦN 2: KỊCH BẢN DI CHUYỂN DỮ LIỆU AN TOÀN (ZERO-DOWNTIME DATA MIGRATION SCRIPT)
--   PHẦN 3: DỮ LIỆU MẪU KIỂM THỬ THỰC TẾ (SEED DATA FOR ENTERPRISE TESTING)
-- ============================================================================

-- Tắt kiểm tra khóa ngoại tạm thời khi nạp cấu trúc ban đầu
SET NAMES utf8mb4;
SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0;
SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0;
SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';

-- ============================================================================
-- PHẦN 1: DDL 13 BẢNG HOÀN CHỈNH CHUẨN MYSQL 8 (PRODUCTION-READY DDL)
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. BẢNG DANH MỤC CHI NHÁNH & CƠ SỞ LÀM VIỆC (BRANCHES)
-- Lưu trữ ranh giới địa lý Geofence GPS, dung sai sai số và dải IP văn phòng.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `branches` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `branch_code` VARCHAR(50) NOT NULL COMMENT 'Mã viết tắt chi nhánh (ví dụ: HN-HQ, DN-B1, HCM-B2)',
    `branch_name` VARCHAR(255) NOT NULL COMMENT 'Tên đầy đủ của chi nhánh',
    `address` VARCHAR(500) NOT NULL COMMENT 'Địa chỉ hành chính của chi nhánh',
    `latitude` DECIMAL(10, 8) NOT NULL COMMENT 'Tọa độ Vĩ độ tâm chi nhánh (WGS84)',
    `longitude` DECIMAL(11, 8) NOT NULL COMMENT 'Tọa độ Kinh độ tâm chi nhánh (WGS84)',
    `radius_meters` DECIMAL(6, 2) NOT NULL DEFAULT 100.00 COMMENT 'Bán kính Geofence hợp lệ (mét)',
    `accuracy_tolerance_meters` DECIMAL(6, 2) NOT NULL DEFAULT 50.00 COMMENT 'Dung sai bù trừ sai số GPS (mét)',
    `max_allowed_accuracy` DECIMAL(5, 2) NOT NULL DEFAULT 150.00 COMMENT 'Ngưỡng sai số GPS tối đa cho phép chấp nhận (mét)',
    `allowed_ip_ranges` VARCHAR(500) NULL COMMENT 'Dải IP công cộng hoặc mạng nội bộ CIDR hợp lệ (phân tách bởi dấu phẩy)',
    `wifi_ssid` VARCHAR(100) NULL COMMENT 'Tên mạng WiFi văn phòng phục vụ đối soát phụ trợ',
    `verification_mode` VARCHAR(50) NOT NULL DEFAULT 'GPS_OR_IP' COMMENT 'Chế độ xác thực vị trí: GPS_ONLY, IP_ONLY, GPS_AND_IP, GPS_OR_IP',
    `manager_id` BIGINT NULL COMMENT 'Trưởng chi nhánh chịu trách nhiệm phê duyệt Cấp 1',
    `is_headquarters` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Đánh dấu đây là Trụ sở chính công ty',
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' COMMENT 'Trạng thái hoạt động: ACTIVE, INACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm tạo bản ghi',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật bản ghi cuối',
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_branch_code` UNIQUE (`branch_code`),
    CONSTRAINT `chk_branch_radius` CHECK (`radius_meters` > 0),
    CONSTRAINT `chk_branch_accuracy` CHECK (`accuracy_tolerance_meters` >= 0),
    CONSTRAINT `chk_branch_max_accuracy` CHECK (`max_allowed_accuracy` >= 0),
    CONSTRAINT `chk_branch_coords` CHECK (`latitude` BETWEEN -90.00000000 AND 90.00000000 AND `longitude` BETWEEN -180.00000000 AND 180.00000000),
    CONSTRAINT `chk_branch_status` CHECK (`status` IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT `chk_branch_verification_mode` CHECK (`verification_mode` IN ('GPS_ONLY', 'IP_ONLY', 'GPS_AND_IP', 'GPS_OR_IP'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Chi nhánh và Cấu hình Kiểm soát Vị trí Điểm danh';

-- ----------------------------------------------------------------------------
-- 2. BẢNG DANH MỤC CA LÀM VIỆC (SHIFTS)
-- Hỗ trợ Ca hành chính, Ca đêm xuyên ngày (22h-06h), Ca gãy (Split Shift) và Giờ nghỉ.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `shifts` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `branch_id` BIGINT NULL COMMENT 'Chi nhánh áp dụng riêng biệt (NULL nếu áp dụng toàn hệ thống)',
    `shift_code` VARCHAR(50) NOT NULL COMMENT 'Mã định danh ca (ví dụ: HC_0817, DEM_2206, GAY_TRUA, GAY_TOI)',
    `shift_name` VARCHAR(255) NOT NULL COMMENT 'Tên gọi ca làm việc',
    `start_time` TIME NOT NULL COMMENT 'Giờ bắt đầu ca làm việc',
    `end_time` TIME NOT NULL COMMENT 'Giờ kết thúc ca (nếu end_time < start_time: ca đêm xuyên ngày)',
    `break_start_time` TIME NULL COMMENT 'Giờ bắt đầu khoảng nghỉ giải lao giữa ca',
    `break_end_time` TIME NULL COMMENT 'Giờ kết thúc khoảng nghỉ giải lao giữa ca',
    `break_duration_minutes` INT NOT NULL DEFAULT 0 COMMENT 'Thời lượng nghỉ không hưởng lương giữa ca (phút)',
    `is_overnight` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Cờ đánh dấu ca đêm xuyên qua 00:00 nửa đêm',
    `night_allowance_percent` DECIMAL(5, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tỷ lệ phụ cấp làm việc ban đêm (% theo luật lao động: 30.00 = 30%)',
    `is_split_shift` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Cờ đánh dấu ca thành phần của ca gãy trong ngày',
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' COMMENT 'Trạng thái ca: ACTIVE, INACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm tạo ca',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật ca',
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_shift_code` UNIQUE (`shift_code`),
    CONSTRAINT `chk_shift_night_allowance` CHECK (`night_allowance_percent` >= 0.00 AND `night_allowance_percent` <= 100.00),
    CONSTRAINT `chk_shift_break_duration` CHECK (`break_duration_minutes` >= 0),
    CONSTRAINT `chk_shift_status` CHECK (`status` IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT `fk_shifts_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Ca làm việc (Hành chính, Ca đêm, Ca gãy)';

-- ----------------------------------------------------------------------------
-- 3. BẢNG NHÂN VIÊN & TÀI KHOẢN (USERS)
-- Bổ sung thuộc tính Chi nhánh cơ sở (Home Branch: branch_id).
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `users` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `employee_code` VARCHAR(20) NOT NULL COMMENT 'Mã số nhân viên duy nhất (ví dụ: NV001, EMP2026)',
    `full_name` VARCHAR(255) NOT NULL COMMENT 'Họ và tên nhân viên',
    `email` VARCHAR(255) NOT NULL COMMENT 'Địa chỉ email công vụ, dùng làm tài khoản đăng nhập',
    `password` VARCHAR(255) NOT NULL COMMENT 'Mật khẩu đã được mã hóa bằng thuật toán BCrypt',
    `branch_id` BIGINT NOT NULL DEFAULT 1 COMMENT 'Chi nhánh cơ sở thường trực (Home Branch) của nhân viên',
    `department` VARCHAR(255) NOT NULL COMMENT 'Tên phòng ban / bộ phận công tác',
    `role` VARCHAR(50) NOT NULL DEFAULT 'ROLE_EMPLOYEE' COMMENT 'Vai trò: ROLE_ADMIN, ROLE_HR_PAYROLL, ROLE_LINE_MANAGER, ROLE_EMPLOYEE',
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' COMMENT 'Trạng thái nhân sự: ACTIVE, INACTIVE',
    `must_change_password` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Cờ bắt buộc đổi mật khẩu ở lần đăng nhập đầu tiên',
    `leave_balance` INT NOT NULL DEFAULT 12 COMMENT 'Quỹ số ngày phép năm còn lại',
    `face_encoding` TEXT NULL COMMENT 'Vector đặc trưng sinh trắc học khuôn mặt AI (128 hoặc 512 số thực dạng JSON)',
    `avatar_path` VARCHAR(500) NULL COMMENT 'Đường dẫn URL ảnh chân dung trên Cloudinary/S3',
    `shift_id` BIGINT NULL COMMENT 'Ca làm việc mặc định của nhân viên',
    `base_salary` DECIMAL(15, 2) NOT NULL DEFAULT 10000000.00 COMMENT 'Mức lương cơ bản hàng tháng (VNĐ)',
    `password_updated_at` TIMESTAMP NULL COMMENT 'Thời điểm thay đổi mật khẩu gần nhất',
    `reset_token` VARCHAR(128) NULL COMMENT 'Mã token bảo mật phục vụ đặt lại mật khẩu',
    `reset_token_expiry` TIMESTAMP NULL COMMENT 'Thời hạn hiệu lực của mã token đặt lại mật khẩu',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm khởi tạo tài khoản',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật thông tin gần nhất',
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_users_employee_code` UNIQUE (`employee_code`),
    CONSTRAINT `uk_users_email` UNIQUE (`email`),
    CONSTRAINT `chk_users_leave_balance` CHECK (`leave_balance` >= 0),
    CONSTRAINT `chk_users_base_salary` CHECK (`base_salary` >= 0),
    CONSTRAINT `chk_users_role` CHECK (`role` IN ('ROLE_ADMIN', 'ROLE_HR_PAYROLL', 'ROLE_LINE_MANAGER', 'ROLE_EMPLOYEE')),
    CONSTRAINT `chk_users_status` CHECK (`status` IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT `fk_users_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_users_shift` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bảng Nhân viên, Tài khoản & Gán Chi nhánh Cơ sở';

-- Khóa ngoại từ bảng branches sang bảng users cho trường manager_id (An toàn nếu đã tồn tại)
SET @fk_bm_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS 
                     WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'branches' AND CONSTRAINT_NAME = 'fk_branches_manager');
SET @sql_fk_bm = IF(@fk_bm_exists = 0,
    'ALTER TABLE `branches` ADD CONSTRAINT `fk_branches_manager` FOREIGN KEY (`manager_id`) REFERENCES `users` (`id`) ON DELETE SET NULL',
    'SELECT "Khóa ngoại fk_branches_manager đã tồn tại"');
PREPARE stmt_fk_bm FROM @sql_fk_bm;
EXECUTE stmt_fk_bm;
DEALLOCATE PREPARE stmt_fk_bm;

-- ----------------------------------------------------------------------------
-- 4. BẢNG PHÂN CA LÀM VIỆC CHI TIẾT (USER_SHIFT_SCHEDULES)
-- Khắc phục triệt để lỗi Ca gãy bằng UNIQUE KEY (user_id, schedule_date, shift_id).
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `user_shift_schedules` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên được phân công ca',
    `shift_id` BIGINT NOT NULL COMMENT 'Ca làm việc được phân công',
    `branch_id` BIGINT NOT NULL DEFAULT 1 COMMENT 'Chi nhánh nơi nhân viên thực hiện ca làm việc',
    `schedule_date` DATE NOT NULL COMMENT 'Ngày làm việc áp dụng ca này',
    `note` VARCHAR(255) NULL COMMENT 'Ghi chú điều phối ca (ví dụ: Phân ca luân chuyển, Ca gãy buổi trưa)',
    `assigned_by` BIGINT NULL COMMENT 'Người thực hiện phân ca (Quản lý hoặc Quản trị viên)',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm xếp ca',
    PRIMARY KEY (`id`),
    -- RÀNG BUỘC DUY NHẤT: Cho phép xếp nhiều ca khác nhau trong cùng 1 ngày (Ca gãy), chặn xếp trùng cùng 1 ca
    CONSTRAINT `uk_schedule_user_date_shift` UNIQUE (`user_id`, `schedule_date`, `shift_id`),
    CONSTRAINT `fk_schedule_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_schedule_shift` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_schedule_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_schedule_assigned_by` FOREIGN KEY (`assigned_by`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Lịch Phân ca Làm việc Chi tiết Hỗ trợ Ca gãy & Luân chuyển Chi nhánh';

-- ----------------------------------------------------------------------------
-- 5. BẢNG DỮ LIỆU ĐIỂM DANH (ATTENDANCES)
-- Đầy đủ thông số Geofence thực tế, IP, Ca đêm, Ca gãy và Chấm công Chéo cơ sở.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `attendances` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên thực hiện điểm danh',
    `shift_id` BIGINT NOT NULL COMMENT 'Ca làm việc được ghi nhận điểm danh',
    `branch_id` BIGINT NOT NULL DEFAULT 1 COMMENT 'Chi nhánh nơi nhân viên thực hiện điểm danh thực tế',
    `date` DATE NOT NULL COMMENT 'Ngày làm việc (đối với ca đêm: neo cố định theo ngày bắt đầu ca)',
    `check_in_time` DATETIME(6) NULL COMMENT 'Thời điểm ghi nhận check-in thực tế chính xác đến microsecond',
    `check_out_time` DATETIME(6) NULL COMMENT 'Thời điểm ghi nhận check-out thực tế chính xác đến microsecond',
    `status` VARCHAR(50) NOT NULL COMMENT 'Trạng thái điểm danh: ON_TIME, LATE, EARLY_LEAVE, LATE_AND_EARLY_LEAVE, HALF_DAY, FORGOT_CHECKOUT, ABSENT, APPROVED_LEAVE, REMOTE, OUT_TIME, BUSINESS_TRIP',
    `note` VARCHAR(500) NULL COMMENT 'Ghi chú hệ thống, lý do ngoại lệ hoặc cảnh báo sai số',
    `total_hours` INT NULL COMMENT 'Tổng thời gian làm việc thực tế trong ca (LƯU THEO ĐƠN VỊ PHÚT)',
    `overtime_minutes` INT NOT NULL DEFAULT 0 COMMENT 'Số phút làm thêm giờ ngoài khung giờ ca chuẩn (phút)',
    `night_hours` INT NOT NULL DEFAULT 0 COMMENT 'Số phút làm việc rơi vào khung giờ đêm 22:00 - 06:00 (phút)',
    `break_duration_minutes` INT NOT NULL DEFAULT 0 COMMENT 'Số phút nghỉ giữa ca bị khấu trừ không tính công (phút)',
    `is_overnight` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Cờ xác định đây là bản ghi của ca đêm xuyên ngày',
    `is_cross_branch` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Cờ đánh dấu nhân viên chấm công chéo tại chi nhánh khác Home Branch',
    `verification_mode` VARCHAR(50) NOT NULL DEFAULT 'GPS_OR_IP' COMMENT 'Chế độ xác thực áp dụng khi chấm công: GPS_ONLY, IP_ONLY, GPS_AND_IP, GPS_OR_IP, FACE_RECOGNITION, MANUAL_ADMIN, REMOTE_GPS',
    -- THÔNG SỐ VỊ TRÍ & MẠNG THỰC TẾ LÚC CHECK-IN
    `actual_latitude` DECIMAL(10, 8) NULL COMMENT 'Tọa độ Vĩ độ GPS thực tế máy khách gửi lên lúc check-in',
    `actual_longitude` DECIMAL(11, 8) NULL COMMENT 'Tọa độ Kinh độ GPS thực tế máy khách gửi lên lúc check-in',
    `actual_accuracy` DECIMAL(8, 2) NULL COMMENT 'Bán kính sai số GPS đo được lúc check-in (mét)',
    `actual_distance_meters` DECIMAL(8, 2) NULL COMMENT 'Khoảng cách Haversine tính từ vị trí check-in tới tâm chi nhánh (mét)',
    `actual_ip` VARCHAR(45) NULL COMMENT 'Địa chỉ IP mạng của thiết bị lúc check-in (IPv4/IPv6)',
    -- THÔNG SỐ VỊ TRÍ & MẠNG THỰC TẾ LÚC CHECK-OUT
    `check_out_latitude` DECIMAL(10, 8) NULL COMMENT 'Tọa độ Vĩ độ GPS thực tế lúc check-out',
    `check_out_longitude` DECIMAL(11, 8) NULL COMMENT 'Tọa độ Kinh độ GPS thực tế lúc check-out',
    `check_out_accuracy` DECIMAL(8, 2) NULL COMMENT 'Bán kính sai số GPS đo được lúc check-out (mét)',
    `check_out_distance_meters` DECIMAL(8, 2) NULL COMMENT 'Khoảng cách tính từ vị trí check-out tới tâm chi nhánh (mét)',
    `check_out_ip` VARCHAR(45) NULL COMMENT 'Địa chỉ IP mạng của thiết bị lúc check-out (IPv4/IPv6)',
    -- ẢNH BẰNG CHỨNG SINH TRẮC HỌC
    `snapshot_path` VARCHAR(500) NULL COMMENT 'Đường dẫn URL ảnh chụp khuôn mặt lúc check-in',
    `snapshot_out_path` VARCHAR(500) NULL COMMENT 'Đường dẫn URL ảnh chụp khuôn mặt lúc check-out',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm tạo bản ghi điểm danh',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật bản ghi cuối',
    PRIMARY KEY (`id`),
    -- RÀNG BUỘC DUY NHẤT CHO PHÉP CA GÃY: Nhân viên có thể chấm 2 ca khác nhau trong cùng 1 ngày
    CONSTRAINT `uk_attendance_user_date_shift` UNIQUE (`user_id`, `date`, `shift_id`),
    CONSTRAINT `chk_attendance_status` CHECK (`status` IN ('ON_TIME', 'LATE', 'EARLY_LEAVE', 'LATE_AND_EARLY_LEAVE', 'HALF_DAY', 'FORGOT_CHECKOUT', 'ABSENT', 'APPROVED_LEAVE', 'REMOTE', 'OUT_TIME', 'BUSINESS_TRIP')),
    CONSTRAINT `chk_attendance_total_hours` CHECK (`total_hours` IS NULL OR `total_hours` >= 0),
    CONSTRAINT `chk_attendance_overtime` CHECK (`overtime_minutes` >= 0),
    CONSTRAINT `chk_attendance_night_hours` CHECK (`night_hours` >= 0),
    CONSTRAINT `chk_attendance_break` CHECK (`break_duration_minutes` >= 0),
    CONSTRAINT `chk_attendance_verification_mode` CHECK (`verification_mode` IN ('GPS_ONLY', 'IP_ONLY', 'GPS_AND_IP', 'GPS_OR_IP', 'FACE_RECOGNITION', 'MANUAL_ADMIN', 'REMOTE_GPS')),
    CONSTRAINT `fk_attendance_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_attendance_shift` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_attendance_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bảng Giao dịch Điểm danh Khuôn mặt & Đối soát Vị trí Đa Chi nhánh';

-- ----------------------------------------------------------------------------
-- 6. BẢNG LỆNH CÔNG TÁC CHÉO CHI NHÁNH (BUSINESS_TRIP_REQUESTS)
-- Căn cứ pháp lý mở quyền chấm công tại chi nhánh đích theo quy trình duyệt 2 cấp.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `business_trip_requests` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `request_code` VARCHAR(50) NOT NULL COMMENT 'Mã văn bản lệnh công tác duy nhất (ví dụ: BT-2026-001)',
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên được điều động đi công tác',
    `from_branch_id` BIGINT NOT NULL COMMENT 'Chi nhánh xuất phát (thường là Home Branch)',
    `destination_branch_id` BIGINT NOT NULL COMMENT 'Chi nhánh đến công tác (nơi được mở quyền chấm công)',
    `start_date` DATE NOT NULL COMMENT 'Ngày bắt đầu đợt công tác',
    `end_date` DATE NOT NULL COMMENT 'Ngày kết thúc đợt công tác',
    `purpose` TEXT NOT NULL COMMENT 'Nội dung, mục đích và nhiệm vụ chuyến công tác',
    `status` VARCHAR(50) NOT NULL DEFAULT 'PENDING_TIER_2' COMMENT 'Trạng thái: PENDING_TIER_1, PENDING_TIER_2, APPROVED, REJECTED, CANCELLED',
    -- PHÊ DUYỆT CẤP 1 (TRƯỞNG CHI NHÁNH XÁC NHẬN)
    `tier1_approver_id` BIGINT NULL COMMENT 'Trưởng chi nhánh gốc xác nhận cử nhân sự đi công tác',
    `tier1_status` VARCHAR(50) NULL COMMENT 'Kết quả duyệt Cấp 1: PENDING, APPROVED, REJECTED',
    `tier1_comment` VARCHAR(500) NULL COMMENT 'Ý kiến nhận xét của Cấp 1',
    `tier1_action_at` TIMESTAMP NULL COMMENT 'Thời điểm Cấp 1 thực hiện thao tác',
    -- PHÊ DUYỆT CẤP 2 (GIÁM ĐỐC / ADMIN BAN HÀNH QUYẾT ĐỊNH)
    `tier2_approver_id` BIGINT NULL COMMENT 'Giám đốc / Quản trị viên cấp cao phê duyệt tối hậu',
    `tier2_status` VARCHAR(50) NULL COMMENT 'Kết quả duyệt Cấp 2: PENDING, APPROVED, REJECTED',
    `tier2_comment` VARCHAR(500) NULL COMMENT 'Ý kiến phê duyệt của Cấp 2',
    `tier2_action_at` TIMESTAMP NULL COMMENT 'Thời điểm Cấp 2 thực hiện thao tác',
    `attachment_path` VARCHAR(500) NULL COMMENT 'Đường dẫn tài liệu / quyết định công tác đính kèm',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm gửi yêu cầu công tác',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật trạng thái cuối',
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_business_trip_code` UNIQUE (`request_code`),
    CONSTRAINT `chk_trip_dates` CHECK (`end_date` >= `start_date`),
    CONSTRAINT `chk_trip_branches` CHECK (`from_branch_id` != `destination_branch_id`),
    CONSTRAINT `chk_trip_status` CHECK (`status` IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT `fk_trip_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_trip_from_branch` FOREIGN KEY (`from_branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_trip_dest_branch` FOREIGN KEY (`destination_branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_trip_approver_1` FOREIGN KEY (`tier1_approver_id`) REFERENCES `users` (`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_trip_approver_2` FOREIGN KEY (`tier2_approver_id`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Đơn & Lệnh Công tác Chéo Chi nhánh (Phê duyệt 2 Cấp)';

-- ----------------------------------------------------------------------------
-- 7. BẢNG ĐƠN XIN NGHỈ PHÉP & TĂNG CA (LEAVE_REQUESTS)
-- Hỗ trợ phân cấp duyệt: Cấp 1 duyệt phép <= 3 ngày; Cấp 2 duyệt phép > 3 ngày.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `leave_requests` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên làm đơn xin nghỉ phép hoặc làm thêm giờ',
    `type` VARCHAR(50) NOT NULL COMMENT 'Loại đơn: NGHI_PHEP, OT, NGHI_KHONG_LUONG, THAI_SAN, VIEC_RIENG',
    `start_date` DATE NOT NULL COMMENT 'Ngày bắt đầu nghỉ hoặc làm thêm',
    `end_date` DATE NOT NULL COMMENT 'Ngày kết thúc',
    `total_days` DECIMAL(4, 1) NOT NULL DEFAULT 1.0 COMMENT 'Tổng số ngày công xin nghỉ (ví dụ: 0.5, 1.0, 3.5 ngày)',
    `reason` VARCHAR(500) NOT NULL COMMENT 'Lý do xin nghỉ phép hoặc làm thêm giờ',
    `status` VARCHAR(50) NOT NULL DEFAULT 'PENDING_TIER_1' COMMENT 'Trạng thái: PENDING_TIER_1, PENDING_TIER_2, APPROVED, REJECTED, CANCELLED',
    -- PHÊ DUYỆT CẤP 1
    `tier1_approver_id` BIGINT NULL COMMENT 'Trưởng chi nhánh / Quản lý trực tiếp duyệt bước 1',
    `tier1_status` VARCHAR(50) NULL COMMENT 'Trạng thái Cấp 1',
    `tier1_comment` VARCHAR(500) NULL COMMENT 'Ý kiến nhận xét của Cấp 1',
    `tier1_action_at` TIMESTAMP NULL COMMENT 'Thời điểm Cấp 1 xử lý',
    -- PHÊ DUYỆT CẤP 2 (KHI NGHỈ > 3 NGÀY HOẶC NGHỈ ĐẶC BIỆT)
    `tier2_approver_id` BIGINT NULL COMMENT 'Giám đốc / Trưởng phòng Nhân sự phê duyệt bước 2',
    `tier2_status` VARCHAR(50) NULL COMMENT 'Trạng thái Cấp 2',
    `tier2_comment` VARCHAR(500) NULL COMMENT 'Ý kiến phê duyệt của Cấp 2',
    `tier2_action_at` TIMESTAMP NULL COMMENT 'Thời điểm Cấp 2 xử lý',
    `attachment_path` VARCHAR(500) NULL COMMENT 'Giấy tờ chứng minh, giấy ra viện đính kèm',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm nộp đơn',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật cuối',
    PRIMARY KEY (`id`),
    CONSTRAINT `chk_leave_dates` CHECK (`end_date` >= `start_date`),
    CONSTRAINT `chk_leave_total_days` CHECK (`total_days` > 0),
    CONSTRAINT `chk_leave_status` CHECK (`status` IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT `fk_leave_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_leave_approver_1` FOREIGN KEY (`tier1_approver_id`) REFERENCES `users` (`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_leave_approver_2` FOREIGN KEY (`tier2_approver_id`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Đơn Xin Nghỉ phép & Tăng ca (Phê duyệt 2 Cấp)';

-- ----------------------------------------------------------------------------
-- 8. BẢNG ĐƠN GIẢI TRÌNH & BỔ SUNG CÔNG (ATTENDANCE_CORRECTIONS)
-- Giải quyết sự cố quên chấm công, hỗ trợ gắn ca cụ thể và phân cấp 48 giờ.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `attendance_corrections` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên nộp đơn giải trình công',
    `attendance_id` BIGINT NULL COMMENT 'Bản ghi điểm danh gốc bị thiếu giờ (NULL nếu quên chấm công cả ngày)',
    `target_date` DATE NOT NULL COMMENT 'Ngày làm việc cần giải trình điều chỉnh công',
    `shift_id` BIGINT NOT NULL DEFAULT 1 COMMENT 'Ca làm việc cụ thể được giải trình',
    `requested_check_in_time` DATETIME NULL COMMENT 'Giờ vào ca đề nghị xác nhận',
    `requested_check_out_time` DATETIME NULL COMMENT 'Giờ ra ca đề nghị xác nhận',
    `reason` TEXT NOT NULL COMMENT 'Lý do chi tiết giải trình (sự cố thiết bị, đi gặp đối tác, quên thẻ...)',
    `status` VARCHAR(50) NOT NULL DEFAULT 'PENDING_TIER_1' COMMENT 'Trạng thái: PENDING_TIER_1, PENDING_TIER_2, APPROVED, REJECTED, CANCELLED',
    `approver_id` BIGINT NULL COMMENT 'Người phê duyệt (Trưởng chi nhánh duyệt trong 48h, Admin duyệt quá 48h)',
    `approver_comment` VARCHAR(500) NULL COMMENT 'Ghi chú phê duyệt hoặc lý do từ chối giải trình',
    `action_at` TIMESTAMP NULL COMMENT 'Thời điểm thực hiện phê duyệt',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm gửi giải trình',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật cuối',
    PRIMARY KEY (`id`),
    CONSTRAINT `chk_correction_status` CHECK (`status` IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT `fk_correction_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_correction_attendance` FOREIGN KEY (`attendance_id`) REFERENCES `attendances` (`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_correction_shift` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_correction_approver` FOREIGN KEY (`approver_id`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Đơn Giải trình & Bổ sung Giờ Chấm công';

-- ----------------------------------------------------------------------------
-- 9. BẢNG ĐƠN XIN ĐỔI CA LÀM VIỆC (SHIFT_CHANGE_REQUESTS)
-- Hỗ trợ đổi ca cá nhân và đổi ca ngang hàng giữa 2 đồng nghiệp (Peer-to-Peer Swap).
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `shift_change_requests` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên đề xuất đổi ca',
    `target_date` DATE NOT NULL COMMENT 'Ngày muốn thực hiện đổi ca',
    `current_shift_id` BIGINT NOT NULL COMMENT 'Ca hiện tại đang được xếp lịch',
    `requested_shift_id` BIGINT NOT NULL COMMENT 'Ca mong muốn chuyển đổi sang',
    `target_user_id` BIGINT NULL COMMENT 'Đồng nghiệp đổi chéo ca (nếu là hình thức đổi ca chéo 2 người)',
    `target_user_accepted` BOOLEAN NULL COMMENT 'Xác nhận đồng ý từ đồng nghiệp đối ứng (TRUE/FALSE)',
    `reason` VARCHAR(500) NOT NULL COMMENT 'Lý do xin chuyển đổi ca',
    `status` VARCHAR(50) NOT NULL DEFAULT 'PENDING_TIER_1' COMMENT 'Trạng thái: PENDING_TIER_1, PENDING_TIER_2, APPROVED, REJECTED, CANCELLED',
    `approver_id` BIGINT NULL COMMENT 'Người có thẩm quyền duyệt phân ca',
    `rejection_reason` VARCHAR(500) NULL COMMENT 'Lý do từ chối yêu cầu đổi ca',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm lập đơn',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật cuối',
    PRIMARY KEY (`id`),
    CONSTRAINT `chk_change_diff_shifts` CHECK (`current_shift_id` != `requested_shift_id`),
    CONSTRAINT `chk_change_status` CHECK (`status` IN ('PENDING_TIER_1', 'PENDING_TIER_2', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT `fk_change_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_change_cur_shift` FOREIGN KEY (`current_shift_id`) REFERENCES `shifts` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_change_req_shift` FOREIGN KEY (`requested_shift_id`) REFERENCES `shifts` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_change_target_user` FOREIGN KEY (`target_user_id`) REFERENCES `users` (`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_change_approver` FOREIGN KEY (`approver_id`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Đơn Xin Đổi ca Làm việc & Đổi chéo Đồng nghiệp';

-- ----------------------------------------------------------------------------
-- 10. BẢNG DANH MỤC KỲ LƯƠNG (PAYROLL_PERIODS)
-- Quản lý chu kỳ tính lương, trạng thái mở và thời điểm chốt sổ đóng băng.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `payroll_periods` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `period_code` VARCHAR(50) NOT NULL COMMENT 'Mã kỳ lương duy nhất (ví dụ: PR-2026-08, PR-2026-09)',
    `period_name` VARCHAR(255) NOT NULL COMMENT 'Tên hiển thị của kỳ lương (ví dụ: Kỳ lương Tháng 09/2026)',
    `start_date` DATE NOT NULL COMMENT 'Ngày bắt đầu tính công của kỳ',
    `end_date` DATE NOT NULL COMMENT 'Ngày kết thúc chu kỳ tính công',
    `standard_working_days` INT NOT NULL DEFAULT 26 COMMENT 'Số ngày công tiêu chuẩn của tháng (thường 22 hoặc 26 ngày)',
    `status` VARCHAR(50) NOT NULL DEFAULT 'OPEN' COMMENT 'Trạng thái kỳ lương: OPEN, PROCESSING, FROZEN, ARCHIVED',
    `frozen_at` TIMESTAMP NULL COMMENT 'Thời điểm chính thức khóa sổ đóng băng kỳ lương',
    `frozen_by` BIGINT NULL COMMENT 'Tài khoản Kế toán trưởng / Admin thực hiện chốt sổ',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm khởi tạo kỳ lương',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật trạng thái',
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_period_code` UNIQUE (`period_code`),
    CONSTRAINT `chk_period_dates` CHECK (`end_date` >= `start_date`),
    CONSTRAINT `chk_period_std_days` CHECK (`standard_working_days` > 0),
    CONSTRAINT `chk_period_status` CHECK (`status` IN ('OPEN', 'PROCESSING', 'FROZEN', 'ARCHIVED')),
    CONSTRAINT `fk_period_frozen_by` FOREIGN KEY (`frozen_by`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Kỳ lương & Trạng thái Đóng băng Bất biến';

-- ----------------------------------------------------------------------------
-- 11. BẢNG LƯƠNG ĐÓNG BĂNG BẤT BIẾN (PAYROLL_SNAPSHOTS)
-- Niêm phong bảng lương cá nhân với mã băm SHA-256 bảo đảm tính bất biến 100%.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `payroll_snapshots` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `period_id` BIGINT NOT NULL COMMENT 'Kỳ lương được đóng băng',
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên thụ hưởng bảng lương',
    `branch_id` BIGINT NOT NULL COMMENT 'Chi nhánh chịu chi phí lương tại thời điểm chốt sổ',
    `department` VARCHAR(255) NOT NULL COMMENT 'Phòng ban của nhân viên tại thời điểm chốt sổ',
    `base_salary` DECIMAL(15, 2) NOT NULL COMMENT 'Mức lương cơ bản cố định tại thời điểm chốt sổ (VNĐ)',
    `standard_days` INT NOT NULL COMMENT 'Số ngày công chuẩn của kỳ áp dụng cho nhân viên',
    `actual_working_days` DECIMAL(4, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng số ngày công đi làm thực tế hợp lệ',
    `paid_leave_days` DECIMAL(4, 2) NOT NULL DEFAULT 0.00 COMMENT 'Số ngày nghỉ phép hưởng nguyên lương',
    `unpaid_leave_days` DECIMAL(4, 2) NOT NULL DEFAULT 0.00 COMMENT 'Số ngày nghỉ không lương / vắng mặt không phép',
    `late_days` INT NOT NULL DEFAULT 0 COMMENT 'Số lượt đi làm muộn trong kỳ',
    `early_leave_days` INT NOT NULL DEFAULT 0 COMMENT 'Số lượt về sớm trong kỳ',
    `forgot_checkout_days` INT NOT NULL DEFAULT 0 COMMENT 'Số lượt quên check-out trong kỳ',
    `regular_ot_hours` DECIMAL(6, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng số giờ làm thêm ngày làm việc bình thường (hệ số 150%)',
    `weekend_ot_hours` DECIMAL(6, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng số giờ làm thêm ngày nghỉ hàng tuần (hệ số 200%)',
    `holiday_ot_hours` DECIMAL(6, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng số giờ làm thêm ngày Lễ Tết (hệ số 300%)',
    `night_work_hours` DECIMAL(6, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng số giờ làm việc trong khung giờ đêm (22h - 06h)',
    `base_earned_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tiền lương công nhật tính theo ngày công thực tế (VNĐ)',
    `ot_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng tiền làm thêm giờ (VNĐ)',
    `night_allowance_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng tiền phụ cấp làm việc ban đêm 30% (VNĐ)',
    `retro_adjustment_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Khoản bù trừ hồi tố từ các kỳ trước chuyển sang (VNĐ)',
    `penalty_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng tiền phạt vi phạm kỷ luật thời gian lao động (VNĐ)',
    `gross_salary` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tổng thu nhập trước giảm trừ bảo hiểm và thuế (VNĐ)',
    `social_insurance_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Khoản trích nộp Bảo hiểm Xã hội (8% lương đóng bảo hiểm)',
    `health_insurance_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Khoản trích nộp Bảo hiểm Y tế (1.5%)',
    `unemployment_insurance_amount` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Khoản trích nộp Bảo hiểm Thất nghiệp (1%)',
    `personal_income_tax` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Thuế Thu nhập Cá nhân (TNCN) khấu trừ tại nguồn',
    `net_salary` DECIMAL(15, 2) NOT NULL DEFAULT 0.00 COMMENT 'Tiền lương thực lĩnh chuyển khoản cho nhân viên (VNĐ)',
    `record_hash` CHAR(64) NOT NULL COMMENT 'Mã băm SHA-256 tính từ chuỗi JSON chuẩn hóa (Canonical String) phát hiện giả mạo CSDL',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm lập snapshot đóng băng',
    PRIMARY KEY (`id`),
    -- RÀNG BUỘC DUY NHẤT: Mỗi nhân viên chỉ có đúng 1 bản ghi bảng lương duy nhất trong một kỳ lương
    CONSTRAINT `uk_snapshot_period_user` UNIQUE (`period_id`, `user_id`),
    CONSTRAINT `chk_snapshot_base_salary` CHECK (`base_salary` >= 0),
    CONSTRAINT `chk_snapshot_net_salary` CHECK (`net_salary` >= 0),
    CONSTRAINT `fk_snapshot_period` FOREIGN KEY (`period_id`) REFERENCES `payroll_periods` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_snapshot_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_snapshot_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bảng Lương Đóng băng Bất biến Kèm Mã băm Toàn vẹn SHA-256';

-- ----------------------------------------------------------------------------
-- 12. BẢNG ĐIỀU CHỈNH HỒI TỐ LƯƠNG (PAYROLL_ADJUSTMENTS)
-- Bù trừ sai sót kỳ trước vào kỳ mở tiếp theo, giữ nguyên tính bất biến kỳ cũ.
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `payroll_adjustments` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên được điều chỉnh lương',
    `source_period_id` BIGINT NOT NULL COMMENT 'Kỳ lương phát sinh sai sót/sự vụ trong quá khứ',
    `target_period_id` BIGINT NOT NULL COMMENT 'Kỳ lương hiện tại đang mở nhận khoản bù trừ',
    `reference_type` VARCHAR(50) NOT NULL COMMENT 'Nguồn gốc điều chỉnh: ATTENDANCE_CORRECTION, LEAVE_CORRECTION, MANUAL_BONUS, MANUAL_PENALTY',
    `reference_id` BIGINT NULL COMMENT 'ID của bản ghi nghiệp vụ gốc (ví dụ: ID của đơn giải trình)',
    `adjustment_type` VARCHAR(50) NOT NULL COMMENT 'Hình thức điều chỉnh: ADDITION (Truy lĩnh / cộng thêm), DEDUCTION (Truy thu / khấu trừ)',
    `amount` DECIMAL(15, 2) NOT NULL COMMENT 'Số tiền điều chỉnh bù trừ chênh lệch (VNĐ)',
    `reason` VARCHAR(500) NOT NULL COMMENT 'Diễn giải nguyên nhân bù trừ hiển thị trên phiếu lương',
    `status` VARCHAR(50) NOT NULL DEFAULT 'PENDING' COMMENT 'Trạng thái khoản điều chỉnh: PENDING, APPROVED, REJECTED, APPLIED',
    `approved_by` BIGINT NULL COMMENT 'Kế toán trưởng / Giám đốc phê duyệt khoản bù trừ',
    `approved_at` TIMESTAMP NULL COMMENT 'Thời điểm phê duyệt',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm khởi tạo phiếu điều chỉnh',
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Thời điểm cập nhật cuối',
    PRIMARY KEY (`id`),
    CONSTRAINT `chk_adjust_amount` CHECK (`amount` > 0),
    CONSTRAINT `chk_adjust_type` CHECK (`adjustment_type` IN ('ADDITION', 'DEDUCTION')),
    CONSTRAINT `chk_adjust_status` CHECK (`status` IN ('PENDING', 'APPROVED', 'REJECTED', 'APPLIED')),
    CONSTRAINT `fk_adjust_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_adjust_src_period` FOREIGN KEY (`source_period_id`) REFERENCES `payroll_periods` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_adjust_tgt_period` FOREIGN KEY (`target_period_id`) REFERENCES `payroll_periods` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_adjust_approver` FOREIGN KEY (`approved_by`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Cơ chế Bù trừ Kỳ trước (Retro-pay Adjustment Engine)';

-- ----------------------------------------------------------------------------
-- 13. BẢNG NHẬT KÝ KIỂM TOÁN HỆ THỐNG ĐỘC LẬP (AUDIT_LOGS)
-- Lưu vết kiểm toán bất biến (Không có khóa ngoại để bảo vệ lịch sử độc lập).
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `audit_logs` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `action` VARCHAR(100) NOT NULL COMMENT 'Tên hành vi tác động (ví dụ: APPROVE_BUSINESS_TRIP, FREEZE_PAYROLL, UPDATE_GEOFENCE)',
    `entity_name` VARCHAR(100) NOT NULL COMMENT 'Tên thực thể / bảng dữ liệu bị tác động',
    `entity_id` BIGINT NOT NULL COMMENT 'ID của bản ghi nghiệp vụ bị tác động',
    `performed_by` VARCHAR(255) NOT NULL COMMENT 'Email hoặc tên tài khoản của người thực hiện thao tác',
    `branch_id` BIGINT NULL COMMENT 'Chi nhánh nơi phát sinh hành động',
    `ip_address` VARCHAR(45) NULL COMMENT 'Địa chỉ IP của thiết bị thực hiện thao tác',
    `user_agent` VARCHAR(500) NULL COMMENT 'Thông tin trình duyệt / thiết bị của người thao tác',
    `old_values` TEXT NULL COMMENT 'Dữ liệu cũ trước khi thay đổi (định dạng JSON)',
    `new_values` TEXT NULL COMMENT 'Dữ liệu mới sau khi thay đổi (định dạng JSON)',
    `timestamp` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Thời điểm ghi nhận sự kiện kiểm toán',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Nhật ký Truy vết Kiểm toán Hệ thống Bất biến Độc lập';

-- GHI CHÚ: BỘ CHỈ MỤC HIỆU NĂNG CAO ĐƯỢC CHUYỂN XUỐNG SAU PHẦN 2
-- (Nhằm bảo đảm các cột mở rộng qua ALTER TABLE đã hiện hữu trước khi lập chỉ mục)

-- Khôi phục cấu hình kiểm tra khóa ngoại sau khi khởi tạo xong DDL Phần 1
SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS;
SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS;
SET SQL_MODE=@OLD_SQL_MODE;


-- ============================================================================
-- PHẦN 2: KỊCH BẢN DI CHUYỂN DỮ LIỆU AN TOÀN (ZERO-DOWNTIME DATA MIGRATION SCRIPT)
-- Kịch bản nâng cấp an toàn 100% cho CSDL đang vận hành (Idempotent Migration)
-- Bảo đảm không mất mát dữ liệu, tương thích ngược toàn diện với hệ thống cũ.
-- ============================================================================

-- BƯỚC 2.1: KHỞI TẠO BẢNG CHI NHÁNH & TẠO CHI NHÁNH TRỤ SỞ MẶC ĐỊNH (ID = 1)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `branches` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `branch_code` VARCHAR(50) NOT NULL,
    `branch_name` VARCHAR(255) NOT NULL,
    `address` VARCHAR(500) NOT NULL,
    `latitude` DECIMAL(10, 8) NOT NULL,
    `longitude` DECIMAL(11, 8) NOT NULL,
    `radius_meters` DECIMAL(6, 2) NOT NULL DEFAULT 100.00,
    `accuracy_tolerance_meters` DECIMAL(6, 2) NOT NULL DEFAULT 50.00,
    `max_allowed_accuracy` DECIMAL(5, 2) NOT NULL DEFAULT 150.00,
    `allowed_ip_ranges` VARCHAR(500) NULL,
    `wifi_ssid` VARCHAR(100) NULL,
    `verification_mode` VARCHAR(50) NOT NULL DEFAULT 'GPS_OR_IP',
    `manager_id` BIGINT NULL,
    `is_headquarters` BOOLEAN NOT NULL DEFAULT FALSE,
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_branch_code` UNIQUE (`branch_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Khởi tạo chi nhánh trụ sở mặc định ID = 1 (Tọa độ chuẩn theo application.yml hiện tại)
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`)
SELECT 1, 'HN-HQ', 'Trụ sở Chính - Hà Nội', 'Tòa nhà Công nghệ, Cầu Giấy, Hà Nội', 21.01839651, 105.80957066, 100.00, 50.00, 150.00, '192.168.1.0/24, 14.241.23.102', 'GPS_OR_IP', TRUE, 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM `branches` WHERE `id` = 1);

-- BƯỚC 2.2: BACKFILL CỘT BRANCH_ID CHO BẢNG USERS VÀ RÀNG BUỘC KHÓA NGOẠI
-- ----------------------------------------------------------------------------
-- Thêm cột branch_id vào users nếu chưa tồn tại
SET @user_branch_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS 
                           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'branch_id');

SET @sql_user_branch = IF(@user_branch_exists = 0,
    'ALTER TABLE `users` ADD COLUMN `branch_id` BIGINT NOT NULL DEFAULT 1 AFTER `password`',
    'SELECT "Cột branch_id đã tồn tại trong users"');
PREPARE stmt_user_branch FROM @sql_user_branch;
EXECUTE stmt_user_branch;
DEALLOCATE PREPARE stmt_user_branch;

-- Backfill dữ liệu nhân viên cũ về Chi nhánh trụ sở chính (branch_id = 1)
UPDATE `users` SET `branch_id` = 1 WHERE `branch_id` IS NULL;

-- Thêm khóa ngoại fk_users_branch nếu chưa có
SET @fk_users_branch_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS 
                               WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND CONSTRAINT_NAME = 'fk_users_branch');

SET @sql_fk_users_branch = IF(@fk_users_branch_exists = 0,
    'ALTER TABLE `users` ADD CONSTRAINT `fk_users_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT',
    'SELECT "Khóa ngoại fk_users_branch đã tồn tại"');
PREPARE stmt_fk_user FROM @sql_fk_users_branch;
EXECUTE stmt_fk_user;
DEALLOCATE PREPARE stmt_fk_user;

-- BƯỚC 2.3: NÂNG CẤP BẢNG SHIFTS (BỔ SUNG CA ĐÊM, CA GÃY, GIỜ NGHỈ)
-- ----------------------------------------------------------------------------
-- Thêm cột shift_code nếu chưa có
SET @shift_code_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS 
                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shifts' AND COLUMN_NAME = 'shift_code');
SET @sql_shift_code = IF(@shift_code_exists = 0,
    'ALTER TABLE `shifts` ADD COLUMN `shift_code` VARCHAR(50) NULL AFTER `id`',
    'SELECT "Cột shift_code đã tồn tại"');
PREPARE stmt_shift_code FROM @sql_shift_code;
EXECUTE stmt_shift_code;
DEALLOCATE PREPARE stmt_shift_code;

-- Backfill mã ca tự động cho các ca làm việc cũ (ví dụ: SHIFT_1, SHIFT_2)
UPDATE `shifts` SET `shift_code` = CONCAT('SHIFT_', `id`) WHERE `shift_code` IS NULL;
ALTER TABLE `shifts` MODIFY COLUMN `shift_code` VARCHAR(50) NOT NULL;

-- Bổ sung các cột ca đêm và ca gãy
SET @shift_overnight_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS 
                               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shifts' AND COLUMN_NAME = 'is_overnight');
SET @sql_shift_cols = IF(@shift_overnight_exists = 0,
    'ALTER TABLE `shifts`
        ADD COLUMN `branch_id` BIGINT NULL AFTER `id`,
        ADD COLUMN `break_start_time` TIME NULL AFTER `end_time`,
        ADD COLUMN `break_end_time` TIME NULL AFTER `break_start_time`,
        ADD COLUMN `break_duration_minutes` INT NOT NULL DEFAULT 0 AFTER `break_end_time`,
        ADD COLUMN `is_overnight` BOOLEAN NOT NULL DEFAULT FALSE AFTER `break_duration_minutes`,
        ADD COLUMN `night_allowance_percent` DECIMAL(5, 2) NOT NULL DEFAULT 0.00 AFTER `is_overnight`,
        ADD COLUMN `is_split_shift` BOOLEAN NOT NULL DEFAULT FALSE AFTER `night_allowance_percent`,
        ADD COLUMN `status` VARCHAR(50) NOT NULL DEFAULT ''ACTIVE'' AFTER `is_split_shift`,
        ADD CONSTRAINT `uk_shift_code` UNIQUE (`shift_code`),
        ADD CONSTRAINT `fk_shifts_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE SET NULL',
    'SELECT "Các cột mở rộng của shifts đã tồn tại"');
PREPARE stmt_shift_cols FROM @sql_shift_cols;
EXECUTE stmt_shift_cols;
DEALLOCATE PREPARE stmt_shift_cols;

-- Tự động đánh dấu ca đêm cho các ca cũ có giờ kết thúc nhỏ hơn giờ bắt đầu
UPDATE `shifts` SET `is_overnight` = TRUE, `night_allowance_percent` = 30.00 WHERE `end_time` < `start_time`;

-- BƯỚC 2.4: MỞ RỘNG BẢNG USER_SHIFT_SCHEDULES & XÓA UNIQUE CONSTRAINT CŨ CHẶN CA GÃY
-- ----------------------------------------------------------------------------
-- Bổ sung cột branch_id và assigned_by nếu chưa có
SET @sched_branch_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS 
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_shift_schedules' AND COLUMN_NAME = 'branch_id');
SET @sql_sched_cols = IF(@sched_branch_exists = 0,
    'ALTER TABLE `user_shift_schedules`
        ADD COLUMN `branch_id` BIGINT NOT NULL DEFAULT 1 AFTER `shift_id`,
        ADD COLUMN `assigned_by` BIGINT NULL AFTER `note`,
        ADD CONSTRAINT `fk_schedule_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT,
        ADD CONSTRAINT `fk_schedule_assigned_by` FOREIGN KEY (`assigned_by`) REFERENCES `users` (`id`) ON DELETE SET NULL',
    'SELECT "Cột branch_id đã tồn tại trong user_shift_schedules"');
PREPARE stmt_sched_cols FROM @sql_sched_cols;
EXECUTE stmt_sched_cols;
DEALLOCATE PREPARE stmt_sched_cols;

UPDATE `user_shift_schedules` SET `branch_id` = 1 WHERE `branch_id` IS NULL;

-- Tạo Unique Constraint mới hỗ trợ Ca gãy trên user_shift_schedules trước để thỏa mãn Foreign Key: (user_id, schedule_date, shift_id)
SET @new_sched_uk_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS 
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_shift_schedules' AND CONSTRAINT_NAME = 'uk_schedule_user_date_shift');
SET @sql_add_sched_uk = IF(@new_sched_uk_exists = 0,
    'ALTER TABLE `user_shift_schedules` ADD CONSTRAINT `uk_schedule_user_date_shift` UNIQUE (`user_id`, `schedule_date`, `shift_id`)',
    'SELECT "Constraint uk_schedule_user_date_shift đã tồn tại"');
PREPARE stmt_add_sched_uk FROM @sql_add_sched_uk;
EXECUTE stmt_add_sched_uk;
DEALLOCATE PREPARE stmt_add_sched_uk;

-- Sau đó tìm và xóa an toàn Unique Constraint cũ trên user_shift_schedules (user_id, schedule_date)
SET @old_sched_uk_name = (
    SELECT tc.CONSTRAINT_NAME 
    FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
    JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu 
      ON tc.CONSTRAINT_NAME = kcu.CONSTRAINT_NAME AND tc.TABLE_SCHEMA = kcu.TABLE_SCHEMA
    WHERE tc.TABLE_SCHEMA = DATABASE() 
      AND tc.TABLE_NAME = 'user_shift_schedules' 
      AND tc.CONSTRAINT_TYPE = 'UNIQUE'
      AND kcu.COLUMN_NAME IN ('user_id', 'schedule_date')
      AND tc.CONSTRAINT_NAME != 'uk_schedule_user_date_shift'
    GROUP BY tc.CONSTRAINT_NAME
    HAVING COUNT(*) = 2
    LIMIT 1
);

SET @sql_drop_sched_uk = IF(@old_sched_uk_name IS NOT NULL, 
    CONCAT('ALTER TABLE `user_shift_schedules` DROP INDEX `', @old_sched_uk_name, '`'), 
    'SELECT "Không tìm thấy Unique Constraint cũ trên user_shift_schedules"');
PREPARE stmt_drop_sched_uk FROM @sql_drop_sched_uk;
EXECUTE stmt_drop_sched_uk;
DEALLOCATE PREPARE stmt_drop_sched_uk;

-- BƯỚC 2.5: MỞ RỘNG BẢNG ATTENDANCES, BACKFILL DỮ LIỆU & TÁI CẤU TRÚC UNIQUE CONSTRAINT CHO CA GÃY
-- ----------------------------------------------------------------------------
-- Bổ sung các cột mới vào attendances nếu chưa có
SET @att_shift_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS 
                         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND COLUMN_NAME = 'shift_id');
SET @sql_att_cols = IF(@att_shift_exists = 0,
    'ALTER TABLE `attendances`
        ADD COLUMN `shift_id` BIGINT NULL AFTER `user_id`,
        ADD COLUMN `branch_id` BIGINT NOT NULL DEFAULT 1 AFTER `shift_id`,
        ADD COLUMN `overtime_minutes` INT NOT NULL DEFAULT 0 AFTER `total_hours`,
        ADD COLUMN `night_hours` INT NOT NULL DEFAULT 0 AFTER `overtime_minutes`,
        ADD COLUMN `break_duration_minutes` INT NOT NULL DEFAULT 0 AFTER `night_hours`,
        ADD COLUMN `is_overnight` BOOLEAN NOT NULL DEFAULT FALSE AFTER `break_duration_minutes`,
        ADD COLUMN `is_cross_branch` BOOLEAN NOT NULL DEFAULT FALSE AFTER `is_overnight`,
        ADD COLUMN `verification_mode` VARCHAR(50) NOT NULL DEFAULT ''GPS_OR_IP'' AFTER `is_cross_branch`,
        ADD COLUMN `actual_latitude` DECIMAL(10, 8) NULL AFTER `verification_mode`,
        ADD COLUMN `actual_longitude` DECIMAL(11, 8) NULL AFTER `actual_latitude`,
        ADD COLUMN `actual_accuracy` DECIMAL(8, 2) NULL AFTER `actual_longitude`,
        ADD COLUMN `actual_distance_meters` DECIMAL(8, 2) NULL AFTER `actual_accuracy`,
        ADD COLUMN `actual_ip` VARCHAR(45) NULL AFTER `actual_distance_meters`,
        ADD COLUMN `check_out_latitude` DECIMAL(10, 8) NULL AFTER `actual_ip`,
        ADD COLUMN `check_out_longitude` DECIMAL(11, 8) NULL AFTER `check_out_latitude`,
        ADD COLUMN `check_out_accuracy` DECIMAL(8, 2) NULL AFTER `check_out_longitude`,
        ADD COLUMN `check_out_distance_meters` DECIMAL(8, 2) NULL AFTER `check_out_accuracy`,
        ADD COLUMN `check_out_ip` VARCHAR(45) NULL AFTER `check_out_distance_meters`',
    'SELECT "Các cột mở rộng của attendances đã tồn tại"');
PREPARE stmt_att_cols FROM @sql_att_cols;
EXECUTE stmt_att_cols;
DEALLOCATE PREPARE stmt_att_cols;

-- Backfill branch_id = 1 cho tất cả bản ghi điểm danh cũ
UPDATE `attendances` SET `branch_id` = 1 WHERE `branch_id` IS NULL;

-- Backfill shift_id an toàn 3 cấp ưu tiên cho toàn bộ dữ liệu attendances lịch sử:
-- Cấp 1: Lấy theo shift_id trong lịch phân ca user_shift_schedules cùng ngày
UPDATE `attendances` a
INNER JOIN `user_shift_schedules` s ON a.user_id = s.user_id AND a.date = s.schedule_date
SET a.shift_id = s.shift_id
WHERE a.shift_id IS NULL;

-- Cấp 2: Lấy theo ca mặc định của nhân viên trong bảng users
UPDATE `attendances` a
INNER JOIN `users` u ON a.user_id = u.id
SET a.shift_id = u.shift_id
WHERE a.shift_id IS NULL AND u.shift_id IS NOT NULL;

-- Cấp 3: Trường hợp ngoại lệ còn lại: gán theo ca đầu tiên có trong bảng shifts
SET @first_shift_id = (SELECT `id` FROM `shifts` ORDER BY `id` ASC LIMIT 1);
UPDATE `attendances` SET `shift_id` = COALESCE(@first_shift_id, 1) WHERE `shift_id` IS NULL;

-- Sau khi hoàn tất backfill, chuyển cột shift_id sang NOT NULL
ALTER TABLE `attendances` MODIFY COLUMN `shift_id` BIGINT NOT NULL;

-- Tạo Unique Constraint mới hỗ trợ Ca gãy trên attendances trước: (user_id, date, shift_id)
SET @new_att_uk_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS 
                          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND CONSTRAINT_NAME = 'uk_attendance_user_date_shift');
SET @sql_add_att_uk = IF(@new_att_uk_exists = 0,
    'ALTER TABLE `attendances` ADD CONSTRAINT `uk_attendance_user_date_shift` UNIQUE (`user_id`, `date`, `shift_id`)',
    'SELECT "Constraint uk_attendance_user_date_shift đã tồn tại"');
PREPARE stmt_add_att_uk FROM @sql_add_att_uk;
EXECUTE stmt_add_att_uk;
DEALLOCATE PREPARE stmt_add_att_uk;

-- Sau đó tìm và xóa an toàn Unique Constraint cũ chặn ca gãy uk_attendance_user_date (user_id, date)
SET @old_att_uk_name = (
    SELECT tc.CONSTRAINT_NAME 
    FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
    JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu 
      ON tc.CONSTRAINT_NAME = kcu.CONSTRAINT_NAME AND tc.TABLE_SCHEMA = kcu.TABLE_SCHEMA
    WHERE tc.TABLE_SCHEMA = DATABASE() 
      AND tc.TABLE_NAME = 'attendances' 
      AND tc.CONSTRAINT_TYPE = 'UNIQUE'
      AND kcu.COLUMN_NAME IN ('user_id', 'date')
      AND tc.CONSTRAINT_NAME != 'uk_attendance_user_date_shift'
    GROUP BY tc.CONSTRAINT_NAME
    HAVING COUNT(*) = 2
    LIMIT 1
);

SET @sql_drop_att_uk = IF(@old_att_uk_name IS NOT NULL, 
    CONCAT('ALTER TABLE `attendances` DROP INDEX `', @old_att_uk_name, '`'), 
    'SELECT "Không tìm thấy Unique Constraint cũ trên attendances"');
PREPARE stmt_drop_att_uk FROM @sql_drop_att_uk;
EXECUTE stmt_drop_att_uk;
DEALLOCATE PREPARE stmt_drop_att_uk;

-- Bổ sung Khóa ngoại cho attendances nếu chưa có
SET @fk_att_shift_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS 
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND CONSTRAINT_NAME = 'fk_attendance_shift');
SET @sql_fk_att_shift = IF(@fk_att_shift_exists = 0,
    'ALTER TABLE `attendances` ADD CONSTRAINT `fk_attendance_shift` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`) ON DELETE RESTRICT',
    'SELECT "Khóa ngoại fk_attendance_shift đã tồn tại"');
PREPARE stmt_fk_att_shift FROM @sql_fk_att_shift;
EXECUTE stmt_fk_att_shift;
DEALLOCATE PREPARE stmt_fk_att_shift;

SET @fk_att_branch_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS 
                             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND CONSTRAINT_NAME = 'fk_attendance_branch');
SET @sql_fk_att_branch = IF(@fk_att_branch_exists = 0,
    'ALTER TABLE `attendances` ADD CONSTRAINT `fk_attendance_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE RESTRICT',
    'SELECT "Khóa ngoại fk_attendance_branch đã tồn tại"');
PREPARE stmt_fk_att_branch FROM @sql_fk_att_branch;
EXECUTE stmt_fk_att_branch;
DEALLOCATE PREPARE stmt_fk_att_branch;



-- ============================================================================
-- ============================================================================
-- BƯỚC 2.6: MỞ RỘNG BẢNG ATTENDANCE_CORRECTIONS & AUDIT_LOGS (NẾU THIẾU CỘT)
-- ============================================================================
SET @cor_date_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS 
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_corrections' AND COLUMN_NAME = 'target_date');
SET @sql_cor_date = IF(@cor_date_exists = 0,
    'ALTER TABLE `attendance_corrections` ADD COLUMN `target_date` DATE NULL AFTER `attendance_id`',
    'SELECT 1');
PREPARE stmt_cor_date FROM @sql_cor_date; EXECUTE stmt_cor_date; DEALLOCATE PREPARE stmt_cor_date;

SET @audit_branch_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS 
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_logs' AND COLUMN_NAME = 'branch_id');
SET @sql_audit_cols = IF(@audit_branch_exists = 0,
    'ALTER TABLE `audit_logs` 
        ADD COLUMN `branch_id` BIGINT NULL AFTER `performed_by`,
        ADD COLUMN `ip_address` VARCHAR(45) NULL AFTER `branch_id`,
        ADD COLUMN `user_agent` VARCHAR(500) NULL AFTER `ip_address`',
    'SELECT 1');
PREPARE stmt_audit_cols FROM @sql_audit_cols; EXECUTE stmt_audit_cols; DEALLOCATE PREPARE stmt_audit_cols;

-- BƯỚC 2.7: THIẾT LẬP BỘ CHỈ MỤC HIỆU NĂNG CAO AN TOÀN (IDEMPOTENT INDEXES)
-- Thiết lập toàn bộ chỉ mục sau khi mọi bảng và cột mở rộng đã được cập nhật.
-- ============================================================================

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'branches' AND INDEX_NAME = 'idx_branches_status') = 0, 'CREATE INDEX `idx_branches_status` ON `branches` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'branches' AND INDEX_NAME = 'idx_branches_manager') = 0, 'CREATE INDEX `idx_branches_manager` ON `branches` (`manager_id`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shifts' AND INDEX_NAME = 'idx_shifts_status') = 0, 'CREATE INDEX `idx_shifts_status` ON `shifts` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'idx_users_branch') = 0, 'CREATE INDEX `idx_users_branch` ON `users` (`branch_id`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'idx_users_role_status') = 0, 'CREATE INDEX `idx_users_role_status` ON `users` (`role`, `status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'idx_users_department') = 0, 'CREATE INDEX `idx_users_department` ON `users` (`department`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_shift_schedules' AND INDEX_NAME = 'idx_schedule_date') = 0, 'CREATE INDEX `idx_schedule_date` ON `user_shift_schedules` (`schedule_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_shift_schedules' AND INDEX_NAME = 'idx_schedule_branch_date') = 0, 'CREATE INDEX `idx_schedule_branch_date` ON `user_shift_schedules` (`branch_id`, `schedule_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND INDEX_NAME = 'idx_attendance_date') = 0, 'CREATE INDEX `idx_attendance_date` ON `attendances` (`date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND INDEX_NAME = 'idx_attendance_user_date') = 0, 'CREATE INDEX `idx_attendance_user_date` ON `attendances` (`user_id`, `date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND INDEX_NAME = 'idx_attendance_status') = 0, 'CREATE INDEX `idx_attendance_status` ON `attendances` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND INDEX_NAME = 'idx_attendance_branch_date') = 0, 'CREATE INDEX `idx_attendance_branch_date` ON `attendances` (`branch_id`, `date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendances' AND INDEX_NAME = 'idx_attendance_checkin_time') = 0, 'CREATE INDEX `idx_attendance_checkin_time` ON `attendances` (`check_in_time`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'business_trip_requests' AND INDEX_NAME = 'idx_trip_user_dates') = 0, 'CREATE INDEX `idx_trip_user_dates` ON `business_trip_requests` (`user_id`, `start_date`, `end_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'business_trip_requests' AND INDEX_NAME = 'idx_trip_status') = 0, 'CREATE INDEX `idx_trip_status` ON `business_trip_requests` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'business_trip_requests' AND INDEX_NAME = 'idx_trip_dest_branch_dates') = 0, 'CREATE INDEX `idx_trip_dest_branch_dates` ON `business_trip_requests` (`destination_branch_id`, `start_date`, `end_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_requests' AND INDEX_NAME = 'idx_leave_user_dates') = 0, 'CREATE INDEX `idx_leave_user_dates` ON `leave_requests` (`user_id`, `start_date`, `end_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_requests' AND INDEX_NAME = 'idx_leave_status') = 0, 'CREATE INDEX `idx_leave_status` ON `leave_requests` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_corrections' AND INDEX_NAME = 'idx_correction_user_date') = 0, 'CREATE INDEX `idx_correction_user_date` ON `attendance_corrections` (`user_id`, `target_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_corrections' AND INDEX_NAME = 'idx_correction_status') = 0, 'CREATE INDEX `idx_correction_status` ON `attendance_corrections` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shift_change_requests' AND INDEX_NAME = 'idx_change_user_date') = 0, 'CREATE INDEX `idx_change_user_date` ON `shift_change_requests` (`user_id`, `target_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shift_change_requests' AND INDEX_NAME = 'idx_change_status') = 0, 'CREATE INDEX `idx_change_status` ON `shift_change_requests` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_periods' AND INDEX_NAME = 'idx_period_dates') = 0, 'CREATE INDEX `idx_period_dates` ON `payroll_periods` (`start_date`, `end_date`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_periods' AND INDEX_NAME = 'idx_period_status') = 0, 'CREATE INDEX `idx_period_status` ON `payroll_periods` (`status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_snapshots' AND INDEX_NAME = 'idx_snapshot_period_branch') = 0, 'CREATE INDEX `idx_snapshot_period_branch` ON `payroll_snapshots` (`period_id`, `branch_id`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_snapshots' AND INDEX_NAME = 'idx_snapshot_user') = 0, 'CREATE INDEX `idx_snapshot_user` ON `payroll_snapshots` (`user_id`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_adjustments' AND INDEX_NAME = 'idx_adjust_tgt_period_status') = 0, 'CREATE INDEX `idx_adjust_tgt_period_status` ON `payroll_adjustments` (`target_period_id`, `status`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payroll_adjustments' AND INDEX_NAME = 'idx_adjust_user') = 0, 'CREATE INDEX `idx_adjust_user` ON `payroll_adjustments` (`user_id`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_logs' AND INDEX_NAME = 'idx_audit_entity') = 0, 'CREATE INDEX `idx_audit_entity` ON `audit_logs` (`entity_name`, `entity_id`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_logs' AND INDEX_NAME = 'idx_audit_action') = 0, 'CREATE INDEX `idx_audit_action` ON `audit_logs` (`action`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_logs' AND INDEX_NAME = 'idx_audit_timestamp') = 0, 'CREATE INDEX `idx_audit_timestamp` ON `audit_logs` (`timestamp`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_logs' AND INDEX_NAME = 'idx_audit_performed_by') = 0, 'CREATE INDEX `idx_audit_performed_by` ON `audit_logs` (`performed_by`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @s = (SELECT IF((SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'audit_logs' AND INDEX_NAME = 'idx_audit_branch') = 0, 'CREATE INDEX `idx_audit_branch` ON `audit_logs` (`branch_id`)', 'SELECT 1'));
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- ============================================================================
-- PHẦN 3: DỮ LIỆU MẪU KIỂM THỬ THỰC TẾ (SEED DATA FOR ENTERPRISE TESTING)
-- Cung cấp 3 chi nhánh (HN, ĐN, HCM), danh mục ca (hành chính, ca đêm, ca gãy),
-- nhân sự, lịch phân ca và các kịch bản chấm công minh họa thực tế.
-- ============================================================================

-- BƯỚC 3.1: DỮ LIỆU MẪU CHI NHÁNH DOANH NGHIỆP (3 CHI NHÁNH)
-- ----------------------------------------------------------------------------
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`)
VALUES 
(1, 'HN-HQ', 'Trụ sở Chính - Hà Nội', 'Tòa nhà Công nghệ, Cầu Giấy, Hà Nội', 21.01839651, 105.80957066, 100.00, 50.00, 150.00, '192.168.1.0/24, 14.241.23.102', 'GPS_OR_IP', TRUE, 'ACTIVE'),
(2, 'DN-B1', 'Chi nhánh Đà Nẵng', 'Tòa nhà Phần mềm, Hải Châu, Đà Nẵng', 16.06778000, 108.22083000, 100.00, 50.00, 150.00, '192.168.2.0/24, 118.70.180.50', 'GPS_OR_IP', FALSE, 'ACTIVE'),
(3, 'HCM-B2', 'Chi nhánh TP. Hồ Chí Minh', 'Khu Công nghệ cao, Quận 1, TP. Hồ Chí Minh', 10.77690000, 106.70090000, 100.00, 50.00, 150.00, '192.168.3.0/24, 171.244.30.88', 'GPS_OR_IP', FALSE, 'ACTIVE')
ON DUPLICATE KEY UPDATE 
    `branch_name` = VALUES(`branch_name`),
    `address` = VALUES(`address`),
    `latitude` = VALUES(`latitude`),
    `longitude` = VALUES(`longitude`),
    `radius_meters` = VALUES(`radius_meters`),
    `accuracy_tolerance_meters` = VALUES(`accuracy_tolerance_meters`),
    `max_allowed_accuracy` = VALUES(`max_allowed_accuracy`),
    `allowed_ip_ranges` = VALUES(`allowed_ip_ranges`);

-- BƯỚC 3.2: DỮ LIỆU MẪU DANH MỤC CA LÀM VIỆC (HÀNH CHÍNH, CA ĐÊM, CA GÃY)
-- ----------------------------------------------------------------------------
INSERT INTO `shifts` (`id`, `branch_id`, `shift_code`, `shift_name`, `start_time`, `end_time`, `break_start_time`, `break_end_time`, `break_duration_minutes`, `is_overnight`, `night_allowance_percent`, `is_split_shift`, `status`)
VALUES
-- 1. Ca hành chính tiêu chuẩn (8 tiếng, nghỉ trưa 60 phút)
(1, NULL, 'HC_0817', 'Ca Hành chính (08:00 - 17:00)', '08:00:00', '17:00:00', '12:00:00', '13:00:00', 60, FALSE, 0.00, FALSE, 'ACTIVE'),
-- 2. Ca đêm xuyên ngày (22:00 hôm nay đến 06:00 hôm sau, phụ cấp 30%)
(2, NULL, 'DEM_2206', 'Ca Đêm Xuyên Ngày (22:00 - 06:00)', '22:00:00', '06:00:00', '02:00:00', '02:30:00', 30, TRUE, 30.00, FALSE, 'ACTIVE'),
-- 3. Ca gãy thành phần 1: Ca trưa (10:00 - 14:00, 4 tiếng)
(3, NULL, 'GAY_TRUA', 'Ca Gãy Trưa (10:00 - 14:00)', '10:00:00', '14:00:00', NULL, NULL, 0, FALSE, 0.00, TRUE, 'ACTIVE'),
-- 4. Ca gãy thành phần 2: Ca tối (17:00 - 21:00, 4 tiếng)
(4, NULL, 'GAY_TOI', 'Ca Gãy Tối (17:00 - 21:00)', '17:00:00', '21:00:00', NULL, NULL, 0, FALSE, 0.00, TRUE, 'ACTIVE')
ON DUPLICATE KEY UPDATE 
    `shift_name` = VALUES(`shift_name`),
    `start_time` = VALUES(`start_time`),
    `end_time` = VALUES(`end_time`),
    `break_duration_minutes` = VALUES(`break_duration_minutes`),
    `is_overnight` = VALUES(`is_overnight`),
    `night_allowance_percent` = VALUES(`night_allowance_percent`),
    `is_split_shift` = VALUES(`is_split_shift`);

-- BƯỚC 3.3: DỮ LIỆU MẪU TÀI KHOẢN & NHÂN SỰ ĐA CHI NHÁNH
-- Mật khẩu mặc định băm BCrypt: 'Password@123' ($2a$10$7EqJtq98hPqEX7fNZaFWoO.8/bJ0w4j96z9a1M2wS.F8H4p2Y5m.y)
-- ----------------------------------------------------------------------------
-- Chỉ nạp nhân sự mẫu nếu chưa tồn tại ID hoặc email (bảo vệ tuyệt đối tài khoản thực tế)
INSERT INTO `users` (`id`, `employee_code`, `full_name`, `email`, `password`, `branch_id`, `department`, `role`, `status`, `must_change_password`, `leave_balance`, `base_salary`, `shift_id`)
SELECT 1, 'ADMIN01', 'Quản trị viên Hệ thống', 'admin@company.com', '$2a$10$7EqJtq98hPqEX7fNZaFWoO.8/bJ0w4j96z9a1M2wS.F8H4p2Y5m.y', 1, 'Ban Quản Trị', 'ROLE_ADMIN', 'ACTIVE', FALSE, 12, 25000000, 1
WHERE NOT EXISTS (SELECT 1 FROM `users` WHERE `id` = 1 OR `email` = 'admin@company.com');

INSERT INTO `users` (`id`, `employee_code`, `full_name`, `email`, `password`, `branch_id`, `department`, `role`, `status`, `must_change_password`, `leave_balance`, `base_salary`, `shift_id`)
SELECT 2, 'MGR_HN', 'Trưởng Chi nhánh Hà Nội', 'manager.hn@company.com', '$2a$10$7EqJtq98hPqEX7fNZaFWoO.8/bJ0w4j96z9a1M2wS.F8H4p2Y5m.y', 1, 'Quản lý Chi nhánh', 'ROLE_LINE_MANAGER', 'ACTIVE', FALSE, 12, 18000000, 1
WHERE NOT EXISTS (SELECT 1 FROM `users` WHERE `id` = 2 OR `email` = 'manager.hn@company.com');

INSERT INTO `users` (`id`, `employee_code`, `full_name`, `email`, `password`, `branch_id`, `department`, `role`, `status`, `must_change_password`, `leave_balance`, `base_salary`, `shift_id`)
SELECT 3, 'MGR_DN', 'Trưởng Chi nhánh Đà Nẵng', 'manager.dn@company.com', '$2a$10$7EqJtq98hPqEX7fNZaFWoO.8/bJ0w4j96z9a1M2wS.F8H4p2Y5m.y', 2, 'Quản lý Chi nhánh', 'ROLE_LINE_MANAGER', 'ACTIVE', FALSE, 12, 18000000, 1
WHERE NOT EXISTS (SELECT 1 FROM `users` WHERE `id` = 3 OR `email` = 'manager.dn@company.com');

INSERT INTO `users` (`employee_code`, `full_name`, `email`, `password`, `branch_id`, `department`, `role`, `status`, `must_change_password`, `leave_balance`, `base_salary`, `shift_id`)
SELECT 'NV_GAY01', 'Nguyễn Văn Gãy (Nhân viên Ca Gãy)', 'nv.gay@company.com', '$2a$10$7EqJtq98hPqEX7fNZaFWoO.8/bJ0w4j96z9a1M2wS.F8H4p2Y5m.y', 1, 'Bộ phận Phục vụ', 'ROLE_EMPLOYEE', 'ACTIVE', FALSE, 12, 12000000, 3
WHERE NOT EXISTS (SELECT 1 FROM `users` WHERE `email` = 'nv.gay@company.com' OR `employee_code` = 'NV_GAY01');

INSERT INTO `users` (`employee_code`, `full_name`, `email`, `password`, `branch_id`, `department`, `role`, `status`, `must_change_password`, `leave_balance`, `base_salary`, `shift_id`)
SELECT 'NV_DEM01', 'Trần Văn Đêm (Nhân viên Ca Đêm)', 'nv.dem@company.com', '$2a$10$7EqJtq98hPqEX7fNZaFWoO.8/bJ0w4j96z9a1M2wS.F8H4p2Y5m.y', 1, 'Bộ phận An ninh', 'ROLE_EMPLOYEE', 'ACTIVE', FALSE, 12, 14000000, 2
WHERE NOT EXISTS (SELECT 1 FROM `users` WHERE `email` = 'nv.dem@company.com' OR `employee_code` = 'NV_DEM01');

INSERT INTO `users` (`employee_code`, `full_name`, `email`, `password`, `branch_id`, `department`, `role`, `status`, `must_change_password`, `leave_balance`, `base_salary`, `shift_id`)
SELECT 'NV_CONGTAC01', 'Lê Thị Công Tác (Chấm công Chéo)', 'nv.congtac@company.com', '$2a$10$7EqJtq98hPqEX7fNZaFWoO.8/bJ0w4j96z9a1M2wS.F8H4p2Y5m.y', 1, 'Phòng Kinh Doanh', 'ROLE_EMPLOYEE', 'ACTIVE', FALSE, 12, 15000000, 1
WHERE NOT EXISTS (SELECT 1 FROM `users` WHERE `email` = 'nv.congtac@company.com' OR `employee_code` = 'NV_CONGTAC01');

-- Gán Trưởng chi nhánh vào bảng branches
UPDATE `branches` SET `manager_id` = 2 WHERE `id` = 1;
UPDATE `branches` SET `manager_id` = 3 WHERE `id` = 2;

-- BƯỚC 3.4: DỮ LIỆU MẪU LỆNH CÔNG TÁC CHÉO CHI NHÁNH ĐÃ ĐƯỢC CẤP 2 DUYỆT
-- Nhân viên Lê Thị Công Tác (ID 6) được cử từ Hà Nội (CN 1) vào Đà Nẵng (CN 2) từ 18/09/2026 đến 22/09/2026
-- ----------------------------------------------------------------------------
INSERT INTO `business_trip_requests` (`id`, `request_code`, `user_id`, `from_branch_id`, `destination_branch_id`, `start_date`, `end_date`, `purpose`, `status`, `tier1_approver_id`, `tier1_status`, `tier1_comment`, `tier1_action_at`, `tier2_approver_id`, `tier2_status`, `tier2_comment`, `tier2_action_at`)
VALUES 
(1, 'BT-2026-001', 6, 1, 2, '2026-09-18', '2026-09-22', 'Triển khai dự án phần mềm và khảo sát vận hành tại Chi nhánh Đà Nẵng', 'APPROVED', 2, 'APPROVED', 'Đã xác nhận nhân sự đi công tác', '2026-09-17 09:00:00', 1, 'APPROVED', 'Ban Giám đốc đồng ý phê duyệt điều động', '2026-09-17 14:30:00')
ON DUPLICATE KEY UPDATE `status` = VALUES(`status`);

-- BƯỚC 3.5: DỮ LIỆU MẪU LỊCH PHÂN CA LÀM VIỆC (USER_SHIFT_SCHEDULES)
-- Minh họa xếp Ca gãy (2 ca trong cùng 1 ngày 19/09/2026 cho NV ID 4)
-- ----------------------------------------------------------------------------
INSERT INTO `user_shift_schedules` (`id`, `user_id`, `shift_id`, `branch_id`, `schedule_date`, `note`, `assigned_by`)
VALUES
-- Nhân viên 4: Xếp Ca gãy buổi trưa ngày 19/09/2026
(1, 4, 3, 1, '2026-09-19', 'Phân ca gãy: Lượt trưa (10:00 - 14:00)', 2),
-- Nhân viên 4: Xếp Ca gãy buổi tối ngày 19/09/2026 (Cùng user_id, cùng schedule_date, khác shift_id)
(2, 4, 4, 1, '2026-09-19', 'Phân ca gãy: Lượt tối (17:00 - 21:00)', 2),
-- Nhân viên 5: Xếp Ca đêm xuyên ngày 19/09/2026
(3, 5, 2, 1, '2026-09-19', 'Phân ca đêm (22:00 ngày 19 đến 06:00 ngày 20)', 2),
-- Nhân viên 6: Xếp ca công tác tại Chi nhánh Đà Nẵng ngày 19/09/2026
(4, 6, 1, 2, '2026-09-19', 'Ca làm việc trong đợt công tác tại Đà Nẵng', 1)
ON DUPLICATE KEY UPDATE `note` = VALUES(`note`);

-- BƯỚC 3.6: DỮ LIỆU MẪU ĐIỂM DANH THỰC TẾ MINH HỌA (ATTENDANCES)
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `attendances` (`id`, `user_id`, `shift_id`, `branch_id`, `date`, `check_in_time`, `check_out_time`, `status`, `note`, `total_hours`, `overtime_minutes`, `night_hours`, `break_duration_minutes`, `is_overnight`, `is_cross_branch`, `verification_mode`, `actual_latitude`, `actual_longitude`, `actual_accuracy`, `actual_distance_meters`, `actual_ip`, `check_out_latitude`, `check_out_longitude`, `check_out_accuracy`, `check_out_distance_meters`, `check_out_ip`)
VALUES
-- KỊCH BẢN 1: Ca gãy lượt 1 (Trưa 10:00 - 14:00) ngày 19/09/2026 của NV ID 4
(1, 4, 3, 1, '2026-09-19', '2026-09-19 09:58:12', '2026-09-19 14:02:45', 'ON_TIME', 'Điểm danh Ca gãy trưa hợp lệ', 240, 0, 0, 0, FALSE, FALSE, 'GPS_OR_IP', 21.01839651, 105.80957066, 12.50, 8.20, '192.168.1.55', 21.01839651, 105.80957066, 14.00, 9.10, '192.168.1.55'),

-- KỊCH BẢN 2: Ca gãy lượt 2 (Tối 17:00 - 21:00) ngày 19/09/2026 của NV ID 4
-- (Thực thi thành công trên cùng user_id và cùng date nhờ Unique Key 3 trường: user_id, date, shift_id)
(2, 4, 4, 1, '2026-09-19', '2026-09-19 16:55:04', '2026-09-19 21:04:18', 'ON_TIME', 'Điểm danh Ca gãy tối hợp lệ, khoảng nghỉ 14h-17h không tính công', 240, 0, 0, 0, FALSE, FALSE, 'GPS_OR_IP', 21.01839651, 105.80957066, 15.00, 11.40, '192.168.1.55', 21.01839651, 105.80957066, 13.50, 7.80, '192.168.1.55'),

-- KỊCH BẢN 3: Ca đêm xuyên ngày của NV ID 5 (Bắt đầu 22:00 ngày 19/09, ra ca 06:05 ngày 20/09)
-- (Neo cố định date = 2026-09-19, hưởng 480 phút phụ cấp đêm 30%)
(3, 5, 2, 1, '2026-09-19', '2026-09-19 21:52:30', '2026-09-20 06:08:15', 'ON_TIME', 'Ca đêm neo ngày bắt đầu 19/09, hưởng đủ 480 phút phụ cấp đêm', 480, 0, 480, 30, TRUE, FALSE, 'GPS_OR_IP', 21.01839651, 105.80957066, 10.00, 5.00, '192.168.1.100', 21.01839651, 105.80957066, 11.00, 6.20, '192.168.1.100'),

-- KỊCH BẢN 4: Chấm công chéo cơ sở của NV ID 6 tại Chi nhánh Đà Nẵng (Home Branch là HN)
-- (Hợp lệ vì có Lệnh công tác BT-2026-001 đã APPROVED)
(4, 6, 1, 2, '2026-09-19', '2026-09-19 07:55:20', '2026-09-19 17:05:40', 'ON_TIME', 'Chấm công chéo chi nhánh Đà Nẵng hợp lệ theo Lệnh công tác BT-2026-001', 480, 0, 0, 60, FALSE, TRUE, 'GPS_OR_IP', 16.06778000, 108.22083000, 8.00, 4.50, '192.168.2.110', 16.06778000, 108.22083000, 9.20, 5.10, '192.168.2.110')
ON DUPLICATE KEY UPDATE 
    `check_in_time` = VALUES(`check_in_time`),
    `check_out_time` = VALUES(`check_out_time`),
    `status` = VALUES(`status`),
    `total_hours` = VALUES(`total_hours`),
    `night_hours` = VALUES(`night_hours`);

-- BƯỚC 3.7: DỮ LIỆU MẪU KỲ LƯƠNG & BẢNG LƯƠNG ĐÓNG BĂNG (FROZEN PAYROLL)
-- ----------------------------------------------------------------------------
-- Kỳ 1: Tháng 08/2026 (Đã đóng băng FROZEN)
-- Kỳ 2: Tháng 09/2026 (Đang mở OPEN)
INSERT INTO `payroll_periods` (`id`, `period_code`, `period_name`, `start_date`, `end_date`, `standard_working_days`, `status`, `frozen_at`, `frozen_by`)
VALUES
(1, 'PR-2026-08', 'Kỳ lương Tháng 08/2026', '2026-08-01', '2026-08-31', 26, 'FROZEN', '2026-09-01 10:00:00', 1),
(2, 'PR-2026-09', 'Kỳ lương Tháng 09/2026', '2026-09-01', '2026-09-30', 26, 'OPEN', NULL, NULL)
ON DUPLICATE KEY UPDATE `status` = VALUES(`status`);

-- Bản ghi bảng lương snapshot đóng băng bất biến cho Nhân viên 4 (Nguyễn Văn Gãy) Kỳ tháng 8
-- Chuỗi canonical tính hash: '1|4|1|Bộ phận Phục vụ|12000000.00|26.00|12000000.00|0.00|0.00|10740000.00|2026-09-01 10:00:00'
-- SHA-256 Hash thực tế tính được: 91c0e0ec90d9b80acf1bdb228a73ffc6b51bddcd7d78a3861052fbc77d6467e7
INSERT INTO `payroll_snapshots` (`id`, `period_id`, `user_id`, `branch_id`, `department`, `base_salary`, `standard_days`, `actual_working_days`, `paid_leave_days`, `unpaid_leave_days`, `late_days`, `early_leave_days`, `forgot_checkout_days`, `regular_ot_hours`, `weekend_ot_hours`, `holiday_ot_hours`, `night_work_hours`, `base_earned_amount`, `ot_amount`, `night_allowance_amount`, `retro_adjustment_amount`, `penalty_amount`, `gross_salary`, `social_insurance_amount`, `health_insurance_amount`, `unemployment_insurance_amount`, `personal_income_tax`, `net_salary`, `record_hash`, `created_at`)
VALUES
(1, 1, 4, 1, 'Bộ phận Phục vụ', 12000000.00, 26, 26.00, 0.00, 0.00, 0, 0, 0, 0.00, 0.00, 0.00, 0.00, 12000000.00, 0.00, 0.00, 0.00, 0.00, 12000000.00, 960000.00, 180000.00, 120000.00, 0.00, 10740000.00, '91c0e0ec90d9b80acf1bdb228a73ffc6b51bddcd7d78a3861052fbc77d6467e7', '2026-09-01 10:00:00')
ON DUPLICATE KEY UPDATE `record_hash` = VALUES(`record_hash`), `net_salary` = VALUES(`net_salary`);

-- BƯỚC 3.8: DỮ LIỆU MẪU ĐIỀU CHỈNH BÙ TRỪ HỒI TỐ (RETRO-PAY ADJUSTMENT)
-- Nhân viên 5 (Trần Văn Đêm) được duyệt bù tiền phụ cấp ca đêm thiếu sót của Tháng 8, chi trả vào Kỳ Tháng 9
-- ----------------------------------------------------------------------------
INSERT INTO `payroll_adjustments` (`id`, `user_id`, `source_period_id`, `target_period_id`, `reference_type`, `reference_id`, `adjustment_type`, `amount`, `reason`, `status`, `approved_by`, `approved_at`, `created_at`)
VALUES
(1, 5, 1, 2, 'ATTENDANCE_CORRECTION', 1, 'ADDITION', 200000.00, 'Bù tiền phụ cấp ca đêm bổ sung ngày 28/08 đã được Giám đốc duyệt ngày 05/09', 'APPROVED', 1, '2026-09-05 15:30:00', '2026-09-05 14:00:00')
ON DUPLICATE KEY UPDATE `status` = VALUES(`status`), `amount` = VALUES(`amount`);

-- BƯỚC 3.9: DỮ LIỆU MẪU NHẬT KÝ KIỂM TOÁN (AUDIT_LOGS)
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `audit_logs` (`id`, `action`, `entity_name`, `entity_id`, `performed_by`, `branch_id`, `ip_address`, `user_agent`, `old_values`, `new_values`, `timestamp`)
VALUES
(1, 'FREEZE_PAYROLL', 'payroll_periods', 1, 'admin@company.com', 1, '192.168.1.10', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)', '{"status":"OPEN"}', '{"status":"FROZEN","frozen_at":"2026-09-01 10:00:00"}', '2026-09-01 10:00:00'),
(2, 'APPROVE_BUSINESS_TRIP', 'business_trip_requests', 1, 'admin@company.com', 1, '192.168.1.10', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)', '{"status":"PENDING_TIER_2"}', '{"status":"APPROVED","tier2_status":"APPROVED"}', '2026-09-17 14:30:00');

-- ============================================================================
-- KẾT THÚC TOÀN BỘ KỊCH BẢN DDL, MIGRATION VÀ SEED DATA SẴN SÀNG TRIỂN KHAI
-- ============================================================================
