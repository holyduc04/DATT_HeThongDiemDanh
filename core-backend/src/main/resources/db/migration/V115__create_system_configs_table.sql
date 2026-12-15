-- V115: Tách bảng cấu hình động hệ thống (system_configs) độc lập khỏi system_metadata
CREATE TABLE IF NOT EXISTS `system_configs` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `config_group` VARCHAR(50) NOT NULL COMMENT 'Nhóm cấu hình động (ví dụ: GEOFENCE_GPS)',
    `config_key` VARCHAR(100) NOT NULL COMMENT 'Khóa định danh duy nhất của cấu hình',
    `config_name` VARCHAR(255) NOT NULL COMMENT 'Tên hiển thị tiếng Việt',
    `config_value` VARCHAR(500) NOT NULL COMMENT 'Giá trị cấu hình hiện hành',
    `data_type` VARCHAR(20) NOT NULL DEFAULT 'STRING' COMMENT 'Kiểu dữ liệu: BOOLEAN, NUMBER, STRING',
    `description` TEXT NULL COMMENT 'Mô tả tác dụng của cấu hình',
    `updated_by` BIGINT NULL COMMENT 'ID người cập nhật gần nhất',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_system_configs_key` (`config_key`),
    KEY `idx_system_configs_group` (`config_group`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO `system_configs` (`config_group`, `config_key`, `config_name`, `config_value`, `data_type`, `description`)
VALUES
    ('GEOFENCE_GPS', 'gps_check_required', 'Bắt buộc kiểm tra GPS khi điểm danh', 'true', 'BOOLEAN',
     'Bật để yêu cầu kiểm tra vị trí GPS/IP chi nhánh khi check-in/check-out; tắt để cho phép điểm danh không cần kiểm tra GPS.'),
    ('GEOFENCE_GPS', 'gps_default_radius_meters', 'Bán kính Geofence mặc định (mét)', '100.0', 'NUMBER',
     'Bán kính kiểm soát hợp lệ mặc định khi chi nhánh chưa thiết lập bán kính riêng.'),
    ('GEOFENCE_GPS', 'gps_accuracy_tolerance_meters', 'Dung sai sai số GPS mặc định (mét)', '50.0', 'NUMBER',
     'Biên độ bù trừ mặc định khi thiết bị di động có sai số định vị GPS.')
ON DUPLICATE KEY UPDATE
    `config_name` = VALUES(`config_name`),
    `description` = VALUES(`description`);
