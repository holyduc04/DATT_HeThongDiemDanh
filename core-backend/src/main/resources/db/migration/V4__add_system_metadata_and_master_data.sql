-- ============================================================================
-- V4: BỔ SUNG QUẢN TRỊ DANH MỤC METADATA, THAM SỐ HỆ THỐNG & MASTER DATA
-- ============================================================================

SET NAMES utf8mb4;
SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0;
SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0;

-- ----------------------------------------------------------------------------
-- 1. BẢNG THAM SỐ CẤU HÌNH HỆ THỐNG TẬP TRUNG (SYSTEM_METADATA)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `system_metadata` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `config_group` VARCHAR(50) NOT NULL COMMENT 'Nhóm cấu hình: AI_BIOMETRICS, ATTENDANCE_RULES, PAYROLL_POLICIES, GEOFENCE_GPS, GENERAL',
    `config_key` VARCHAR(100) NOT NULL COMMENT 'Mã định danh tham số (unique key)',
    `config_name` VARCHAR(255) NOT NULL COMMENT 'Tên hiển thị tiếng Việt của tham số',
    `config_value` TEXT NOT NULL COMMENT 'Giá trị cấu hình hiện hành',
    `data_type` VARCHAR(30) NOT NULL DEFAULT 'STRING' COMMENT 'Kiểu dữ liệu: NUMBER, STRING, BOOLEAN, JSON',
    `description` VARCHAR(500) NULL COMMENT 'Mô tả ý nghĩa và tác động của tham số',
    `is_system` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Cờ tham số hệ thống cốt lõi (không cho phép xóa)',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_metadata_config_key` UNIQUE (`config_key`),
    CONSTRAINT `chk_metadata_datatype` CHECK (`data_type` IN ('NUMBER', 'STRING', 'BOOLEAN', 'JSON'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bảng Tham số Cấu hình & Metadata Hệ thống Tập trung';

-- ----------------------------------------------------------------------------
-- 2. BẢNG DANH MỤC CHỨC DANH & VỊ TRÍ CÔNG VIỆC (JOB_TITLES)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `job_titles` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `title_code` VARCHAR(50) NOT NULL COMMENT 'Mã định danh chức danh (ví dụ: CEO, DEPT_HEAD, DEV_LEAD, STAFF)',
    `title_name` VARCHAR(255) NOT NULL COMMENT 'Tên gọi chức vụ / vị trí công việc',
    `level` INT NOT NULL DEFAULT 1 COMMENT 'Cấp bậc quản lý / thâm niên (1: Thấp nhất đến 10: Ban Giám Đốc)',
    `default_role` VARCHAR(50) NOT NULL DEFAULT 'ROLE_EMPLOYEE' COMMENT 'Vai trò hệ thống mặc định gắn với chức danh: ROLE_ADMIN, ROLE_MANAGER, ROLE_EMPLOYEE',
    `description` VARCHAR(500) NULL COMMENT 'Mô tả trách nhiệm vị trí công việc',
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, INACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_job_title_code` UNIQUE (`title_code`),
    CONSTRAINT `chk_job_title_status` CHECK (`status` IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT `chk_job_title_level` CHECK (`level` >= 1 AND `level` <= 10),
    CONSTRAINT `chk_job_title_role` CHECK (`default_role` IN ('ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL', 'ROLE_EMPLOYEE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Chức danh & Vị trí Công việc Doanh nghiệp';

-- Bổ sung cột job_title_id và job_title vào bảng users
SET @dbname = DATABASE();
SET @tablename = "users";
SET @col_jtitle = "job_title_id";
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @col_jtitle
  ) > 0,
  "SELECT 1",
  "ALTER TABLE `users` ADD COLUMN `job_title_id` BIGINT NULL AFTER `role`, ADD COLUMN `job_title` VARCHAR(255) NULL AFTER `job_title_id`"
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- ----------------------------------------------------------------------------
-- 3. BẢNG DANH MỤC LỊCH NGHỈ LỄ & TẾT (PUBLIC_HOLIDAYS)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `public_holidays` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `holiday_name` VARCHAR(255) NOT NULL COMMENT 'Tên ngày lễ (ví dụ: Tết Nguyên Đán, Ngày Quốc Khánh 2/9)',
    `start_date` DATE NOT NULL COMMENT 'Ngày bắt đầu kỳ nghỉ lễ',
    `end_date` DATE NOT NULL COMMENT 'Ngày kết thúc kỳ nghỉ lễ',
    `total_days` INT NOT NULL DEFAULT 1 COMMENT 'Tổng số ngày nghỉ lễ',
    `pay_multiplier` DECIMAL(4, 2) NOT NULL DEFAULT 3.00 COMMENT 'Hệ số tính lương khi đi làm ngày lễ (3.00 = 300%)',
    `is_recurring_yearly` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Lặp lại định kỳ hàng năm',
    `description` VARCHAR(500) NULL COMMENT 'Ghi chú quyết định nghỉ lễ của Nhà nước / Công ty',
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, INACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `chk_holiday_dates` CHECK (`end_date` >= `start_date`),
    CONSTRAINT `chk_holiday_status` CHECK (`status` IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT `chk_holiday_multiplier` CHECK (`pay_multiplier` >= 1.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Lịch Ngày Nghỉ Lễ / Tết Hưởng Nguyên Lương Toàn Quốc';

-- ----------------------------------------------------------------------------
-- 4. BẢNG DANH MỤC CHÍNH SÁCH LOẠI NGHỈ PHÉP (LEAVE_TYPES)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `leave_types` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `type_code` VARCHAR(50) NOT NULL COMMENT 'Mã loại nghỉ phép (ví dụ: ANNUAL, SICK, MATERNITY, UNPAID)',
    `type_name` VARCHAR(255) NOT NULL COMMENT 'Tên gọi chế độ nghỉ phép',
    `is_paid` BOOLEAN NOT NULL DEFAULT TRUE COMMENT 'Hưởng lương: TRUE = Có lương, FALSE = Nghỉ không lương',
    `salary_rate` DECIMAL(5, 2) NOT NULL DEFAULT 100.00 COMMENT 'Tỷ lệ hưởng lương (%: 100.00 = 100%, 75.00 = 75%)',
    `deduct_annual_leave` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Có bị trừ vào quỹ phép năm (leave_balance) hay không',
    `requires_attachment` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Bắt buộc đính kèm giấy chứng nhận y tế / minh chứng',
    `max_days_allowed` INT NULL COMMENT 'Số ngày tối đa cho phép nghỉ theo quy định (NULL nếu không giới hạn)',
    `approval_tiers` INT NOT NULL DEFAULT 1 COMMENT 'Số cấp phê duyệt bắt buộc (1: Quản lý trực tiếp, 2: Giám đốc/HR)',
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, INACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_leave_type_code` UNIQUE (`type_code`),
    CONSTRAINT `chk_leave_type_status` CHECK (`status` IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT `chk_leave_type_salary_rate` CHECK (`salary_rate` >= 0.00 AND `salary_rate` <= 100.00),
    CONSTRAINT `chk_leave_type_approval_tiers` CHECK (`approval_tiers` IN (1, 2))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Chính sách & Quy chế Các Loại Nghỉ Phép';

-- ----------------------------------------------------------------------------
-- 5. SEED DỮ LIỆU METADATA CẤU HÌNH HỆ THỐNG
-- ----------------------------------------------------------------------------
INSERT INTO `system_metadata` (`config_group`, `config_key`, `config_name`, `config_value`, `data_type`, `description`, `is_system`)
VALUES
    -- Nhóm AI & Sinh trắc học
    ('AI_BIOMETRICS', 'ai_face_match_tolerance', 'Ngưỡng sai số nhận diện khuôn mặt (Tolerance)', '0.50', 'NUMBER', 'Khoảng cách Euclidean tối đa giữa vector khuôn mặt để coi là khớp (Càng nhỏ càng nghiêm ngặt, mặc định 0.50)', TRUE),
    ('AI_BIOMETRICS', 'ai_anti_spoof_threshold', 'Ngưỡng xác thực mặt thật MiniFASNetV2', '0.85', 'NUMBER', 'Điểm tin cậy chống giả mạo ảnh/video/màn hình tối thiểu để vượt qua (0.0 - 1.0)', TRUE),
    ('AI_BIOMETRICS', 'ai_liveness_challenge_timeout', 'Thời gian chờ thử thách chuyển động (giây)', '15', 'NUMBER', 'Thời hạn tối đa nhân viên hoàn thành động tác chớp mắt hoặc quay đầu', TRUE),
    
    -- Nhóm Chấm công & Điểm danh
    ('ATTENDANCE_RULES', 'attendance_grace_period_late_minutes', 'Thời gian ân hạn đi muộn cho phép (phút)', '15', 'NUMBER', 'Số phút nhân viên vào ca trễ mà chưa bị tính là Đi muộn (Mặc định 15 phút)', TRUE),
    ('ATTENDANCE_RULES', 'attendance_grace_period_early_minutes', 'Thời gian ân hạn về sớm cho phép (phút)', '5', 'NUMBER', 'Số phút nhân viên rời ca trước giờ mà chưa bị tính là Về sớm (Mặc định 5 phút)', TRUE),
    ('ATTENDANCE_RULES', 'attendance_half_day_late_minutes', 'Ngưỡng đi trễ tính nửa công (phút)', '120', 'NUMBER', 'Nếu vào trễ vượt quá số phút này thì ca làm việc chỉ được tính nửa công (0.5 công)', TRUE),
    ('ATTENDANCE_RULES', 'attendance_correction_sla_hours', 'Hạn gửi đơn giải trình công (giờ)', '48', 'NUMBER', 'Thời hạn nhân viên được quyền nộp đơn bổ sung công sau sự cố quên điểm danh (Cấp 1 duyệt)', TRUE),

    -- Nhóm Tính lương & Phúc lợi
    ('PAYROLL_POLICIES', 'payroll_ot_rate_normal', 'Hệ số tăng ca ngày làm việc bình thường', '1.5', 'NUMBER', 'Hệ số nhân lương khi làm thêm giờ vào ngày thường (150% lương giờ)', TRUE),
    ('PAYROLL_POLICIES', 'payroll_ot_rate_weekend', 'Hệ số tăng ca ngày nghỉ hàng tuần', '2.0', 'NUMBER', 'Hệ số nhân lương khi làm thêm giờ vào Thứ 7/Chủ nhật (200% lương giờ)', TRUE),
    ('PAYROLL_POLICIES', 'payroll_ot_rate_holiday', 'Hệ số tăng ca ngày Lễ / Tết', '3.0', 'NUMBER', 'Hệ số nhân lương khi làm thêm giờ vào ngày nghỉ Lễ Tết (300% lương giờ)', TRUE),
    ('PAYROLL_POLICIES', 'payroll_night_allowance_rate', 'Tỷ lệ phụ cấp làm việc ban đêm (%)', '30.0', 'NUMBER', 'Tỷ lệ phụ cấp lương ban đêm (từ 22:00 đến 06:00 sáng hôm sau theo Bộ luật Lao động)', TRUE),
    ('PAYROLL_POLICIES', 'default_annual_leave_days', 'Quỹ phép năm mặc định nhân sự mới', '12', 'NUMBER', 'Số ngày nghỉ phép năm hưởng nguyên lương cấp mặc định khi nhân viên onboard', TRUE),

    -- Nhóm Geofence GPS & Vị trí
    ('GEOFENCE_GPS', 'gps_default_radius_meters', 'Bán kính Geofence mặc định (mét)', '100.0', 'NUMBER', 'Bán kính kiểm soát hợp lệ tính từ tâm tọa độ văn phòng chi nhánh', TRUE),
    ('GEOFENCE_GPS', 'gps_accuracy_tolerance_meters', 'Dung sai sai số GPS thiết bị di động (mét)', '50.0', 'NUMBER', 'Biên độ bù trừ khi thiết bị đo sai số bán kính định vị', TRUE)
ON DUPLICATE KEY UPDATE
    `config_name` = VALUES(`config_name`),
    `config_value` = VALUES(`config_value`),
    `data_type` = VALUES(`data_type`),
    `description` = VALUES(`description`);

-- ----------------------------------------------------------------------------
-- 6. SEED DỮ LIỆU CHỨC DANH TIÊU CHUẨN DOANH NGHIỆP
-- ----------------------------------------------------------------------------
INSERT INTO `job_titles` (`id`, `title_code`, `title_name`, `level`, `default_role`, `description`, `status`)
VALUES
    (1, 'CEO', 'Tổng Giám Đốc / Giám Đốc Điều Hành', 10, 'ROLE_ADMIN', 'Lãnh đạo cao nhất điều hành toàn bộ hoạt động tập đoàn', 'ACTIVE'),
    (2, 'DIR_TECH', 'Giám Đốc Khối Công Nghệ (CTO)', 9, 'ROLE_ADMIN', 'Phụ trách chiến lược công nghệ và chuyển đổi số', 'ACTIVE'),
    (3, 'BRANCH_MGR', 'Giám Đốc Chi Nhánh / Trưởng Chi Nhánh', 8, 'ROLE_MANAGER', 'Chịu trách nhiệm toàn diện kết quả vận hành tại chi nhánh', 'ACTIVE'),
    (4, 'DEPT_HEAD', 'Trưởng Phòng Chuyên Môn', 7, 'ROLE_MANAGER', 'Quản lý, điều hành chuyên môn và nhân sự của phòng ban', 'ACTIVE'),
    (5, 'DEPT_DEPUTY', 'Phó Trưởng Phòng Chuyên Môn', 6, 'ROLE_MANAGER', 'Hỗ trợ trưởng phòng điều hành công việc chuyên trách', 'ACTIVE'),
    (6, 'TEAM_LEAD', 'Trưởng Nhóm Dự Án / Kỹ Thuật (Team Lead)', 5, 'ROLE_MANAGER', 'Phụ trách nhóm nghiệp vụ hoặc đội dự án triển khai', 'ACTIVE'),
    (7, 'SENIOR_STAFF', 'Chuyên Viên Cao Cấp / Kỹ Sư Cao Cấp', 4, 'ROLE_EMPLOYEE', 'Nhân sự nòng cốt có chuyên môn cao và thâm niên', 'ACTIVE'),
    (8, 'OFFICIAL_STAFF', 'Nhân Viên Chính Thức', 3, 'ROLE_EMPLOYEE', 'Nhân sự đã ký hợp đồng lao động chính thức', 'ACTIVE'),
    (9, 'PROBATION_STAFF', 'Nhân Viên Thử Việc', 2, 'ROLE_EMPLOYEE', 'Nhân sự trong thời gian thử việc đánh giá năng lực', 'ACTIVE'),
    (10, 'INTERN', 'Thực Tập Sinh', 1, 'ROLE_EMPLOYEE', 'Sinh viên hoặc nhân sự thực tập học việc', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    `title_name` = VALUES(`title_name`),
    `level` = VALUES(`level`),
    `default_role` = VALUES(`default_role`),
    `description` = VALUES(`description`),
    `status` = VALUES(`status`);

-- ----------------------------------------------------------------------------
-- 7. SEED DỮ LIỆU LỊCH NGHỈ LỄ NĂM 2026
-- ----------------------------------------------------------------------------
INSERT INTO `public_holidays` (`id`, `holiday_name`, `start_date`, `end_date`, `total_days`, `pay_multiplier`, `is_recurring_yearly`, `description`, `status`)
VALUES
    (1, 'Tết Dương Lịch 2026', '2026-01-01', '2026-01-01', 1, 3.00, TRUE, 'Nghỉ Tết Dương Lịch theo Bộ luật Lao động', 'ACTIVE'),
    (2, 'Tết Nguyên Đán Bính Ngọ 2026', '2026-02-14', '2026-02-22', 9, 3.00, FALSE, 'Kỳ nghỉ Tết Âm Lịch Bính Ngọ (9 ngày bao gồm cuối tuần)', 'ACTIVE'),
    (3, 'Giỗ Tổ Hùng Vương 2026', '2026-04-26', '2026-04-26', 1, 3.00, TRUE, 'Nghỉ lễ Giỗ Tổ Hùng Vương (mùng 10 tháng 3 Âm lịch)', 'ACTIVE'),
    (4, 'Ngày Chiến Thắng & Quốc Tế Lao Động', '2026-04-30', '2026-05-01', 2, 3.00, TRUE, 'Nghỉ lễ Giải phóng Miền Nam 30/4 và Quốc tế Lao động 1/5', 'ACTIVE'),
    (5, 'Quốc Khánh Nước CHXHCN Việt Nam', '2026-09-01', '2026-09-02', 2, 3.00, TRUE, 'Nghỉ lễ Quốc khánh 2 ngày theo quy định Chính phủ', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    `holiday_name` = VALUES(`holiday_name`),
    `start_date` = VALUES(`start_date`),
    `end_date` = VALUES(`end_date`),
    `total_days` = VALUES(`total_days`),
    `pay_multiplier` = VALUES(`pay_multiplier`),
    `is_recurring_yearly` = VALUES(`is_recurring_yearly`),
    `description` = VALUES(`description`),
    `status` = VALUES(`status`);

-- ----------------------------------------------------------------------------
-- 8. SEED DỮ LIỆU CHÍNH SÁCH LOẠI NGHỈ PHÉP
-- ----------------------------------------------------------------------------
INSERT INTO `leave_types` (`id`, `type_code`, `type_name`, `is_paid`, `salary_rate`, `deduct_annual_leave`, `requires_attachment`, `max_days_allowed`, `approval_tiers`, `status`)
VALUES
    (1, 'ANNUAL_LEAVE', 'Nghỉ phép năm hưởng nguyên lương', TRUE, 100.00, TRUE, FALSE, 12, 1, 'ACTIVE'),
    (2, 'SICK_LEAVE', 'Nghỉ ốm đau / điều trị y tế', TRUE, 75.00, FALSE, TRUE, 30, 1, 'ACTIVE'),
    (3, 'MATERNITY_LEAVE', 'Nghỉ thai sản theo chế độ BHXH', TRUE, 100.00, FALSE, TRUE, 180, 2, 'ACTIVE'),
    (4, 'WEDDING_LEAVE', 'Nghỉ việc riêng hưởng nguyên lương (Kết hôn)', TRUE, 100.00, FALSE, FALSE, 3, 1, 'ACTIVE'),
    (5, 'COMPASSIONATE_LEAVE', 'Nghỉ việc riêng hưởng nguyên lương (Tang chế)', TRUE, 100.00, FALSE, FALSE, 3, 1, 'ACTIVE'),
    (6, 'UNPAID_LEAVE', 'Nghỉ việc riêng không hưởng lương', FALSE, 0.00, FALSE, FALSE, 15, 2, 'ACTIVE'),
    (7, 'BUSINESS_TRIP', 'Nghỉ công tác điều động chi nhánh', TRUE, 100.00, FALSE, TRUE, 60, 2, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    `type_name` = VALUES(`type_name`),
    `is_paid` = VALUES(`is_paid`),
    `salary_rate` = VALUES(`salary_rate`),
    `deduct_annual_leave` = VALUES(`deduct_annual_leave`),
    `requires_attachment` = VALUES(`requires_attachment`),
    `max_days_allowed` = VALUES(`max_days_allowed`),
    `approval_tiers` = VALUES(`approval_tiers`),
    `status` = VALUES(`status`);

SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS;
SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS;
