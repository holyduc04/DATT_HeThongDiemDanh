-- ============================================================================
-- V3: BỔ SUNG CẤU TRÚC PHÂN CẤP CÂY TỔ CHỨC CHO CHI NHÁNH & ĐƠN VỊ TRỰC THUỘC
-- ============================================================================

SET NAMES utf8mb4;
SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0;
SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0;

-- ----------------------------------------------------------------------------
-- 1. BỔ SUNG CỘT parent_id VÀO BẢNG branches
-- ----------------------------------------------------------------------------
SET @dbname = DATABASE();
SET @tablename = "branches";
SET @columnname = "parent_id";
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE
      TABLE_SCHEMA = @dbname
      AND TABLE_NAME = @tablename
      AND COLUMN_NAME = @columnname
  ) > 0,
  "SELECT 1",
  "ALTER TABLE `branches` ADD COLUMN `parent_id` BIGINT NULL AFTER `manager_id`, ADD CONSTRAINT `fk_branch_parent` FOREIGN KEY (`parent_id`) REFERENCES `branches` (`id`) ON DELETE SET NULL;"
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- Index hỗ trợ truy vấn nhanh cây phân cấp chi nhánh
SET @s = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'branches' AND INDEX_NAME = 'idx_branches_parent') = 0,
    'CREATE INDEX `idx_branches_parent` ON `branches` (`parent_id`)',
    'SELECT 1'
));
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ----------------------------------------------------------------------------
-- 2. CẬP NHẬT & SEED DỮ LIỆU CÂY CƠ CẤU TỔ CHỨC CHUẨN DOANH NGHIỆP
-- Cấu trúc cây:
-- TSC — Trụ sở chính
--  ├── CNHCM — Chi nhánh Hồ Chí Minh
--  └── CNHN — Chi nhánh Hà Nội
--       ├── CNHK — Chi nhánh cấp 2 Hoàn Kiếm
--       │    └── PGDHB — Phòng Giao dịch Hàng Bài
--       └── PGDDD — Phòng Giao dịch Đống Đa
-- ----------------------------------------------------------------------------

-- Đảm bảo TSC (Trụ sở chính) tồn tại với id = 1
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`, `parent_id`)
VALUES 
(1, 'TSC', 'Trụ sở chính', 'Tòa nhà Công nghệ, Cầu Giấy, Hà Nội', 21.01839651, 105.80957066, 100.00, 50.00, 150.00, '192.168.1.0/24, 14.241.23.102', 'GPS_OR_IP', TRUE, 'ACTIVE', NULL)
ON DUPLICATE KEY UPDATE 
    `branch_code` = 'TSC',
    `branch_name` = 'Trụ sở chính',
    `is_headquarters` = TRUE,
    `parent_id` = NULL;

-- CNHCM (Chi nhánh Hồ Chí Minh) trực thuộc TSC (id = 1)
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`, `parent_id`)
VALUES 
(3, 'CNHCM', 'Chi nhánh Hồ Chí Minh', 'Khu Công nghệ cao, Quận 1, TP. Hồ Chí Minh', 10.77690000, 106.70090000, 100.00, 50.00, 150.00, '192.168.3.0/24, 171.244.30.88', 'GPS_OR_IP', FALSE, 'ACTIVE', 1)
ON DUPLICATE KEY UPDATE 
    `branch_code` = 'CNHCM',
    `branch_name` = 'Chi nhánh Hồ Chí Minh',
    `parent_id` = 1;

-- CNHN (Chi nhánh Hà Nội) trực thuộc TSC (id = 1)
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`, `parent_id`)
VALUES 
(4, 'CNHN', 'Chi nhánh Hà Nội', '109 Trần Duy Hưng, Cầu Giấy, Hà Nội', 21.00760000, 105.79850000, 100.00, 50.00, 150.00, '192.168.4.0/24', 'GPS_OR_IP', FALSE, 'ACTIVE', 1)
ON DUPLICATE KEY UPDATE 
    `branch_code` = 'CNHN',
    `branch_name` = 'Chi nhánh Hà Nội',
    `parent_id` = 1;

-- CNHK (Chi nhánh cấp 2 Hoàn Kiếm) trực thuộc CNHN (id = 4)
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`, `parent_id`)
VALUES 
(5, 'CNHK', 'Chi nhánh cấp 2 Hoàn Kiếm', '25 Tràng Tiền, Hoàn Kiếm, Hà Nội', 21.02530000, 105.85580000, 80.00, 40.00, 120.00, '192.168.5.0/24', 'GPS_OR_IP', FALSE, 'ACTIVE', 4)
ON DUPLICATE KEY UPDATE 
    `branch_code` = 'CNHK',
    `branch_name` = 'Chi nhánh cấp 2 Hoàn Kiếm',
    `parent_id` = 4;

-- PGDHB (Phòng Giao dịch Hàng Bài) trực thuộc CNHK (id = 5)
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`, `parent_id`)
VALUES 
(6, 'PGDHB', 'Phòng Giao dịch Hàng Bài', '45 Hàng Bài, Hoàn Kiếm, Hà Nội', 21.02050000, 105.85240000, 60.00, 30.00, 100.00, '192.168.6.0/24', 'GPS_OR_IP', FALSE, 'ACTIVE', 5)
ON DUPLICATE KEY UPDATE 
    `branch_code` = 'PGDHB',
    `branch_name` = 'Phòng Giao dịch Hàng Bài',
    `parent_id` = 5;

-- PGDDD (Phòng Giao dịch Đống Đa) trực thuộc CNHN (id = 4)
INSERT INTO `branches` (`id`, `branch_code`, `branch_name`, `address`, `latitude`, `longitude`, `radius_meters`, `accuracy_tolerance_meters`, `max_allowed_accuracy`, `allowed_ip_ranges`, `verification_mode`, `is_headquarters`, `status`, `parent_id`)
VALUES 
(7, 'PGDDD', 'Phòng Giao dịch Đống Đa', '180 Xã Đàn, Đống Đa, Hà Nội', 21.01520000, 105.83400000, 80.00, 40.00, 120.00, '192.168.7.0/24', 'GPS_OR_IP', FALSE, 'ACTIVE', 4)
ON DUPLICATE KEY UPDATE 
    `branch_code` = 'PGDDD',
    `branch_name` = 'Phòng Giao dịch Đống Đa',
    `parent_id` = 4;

SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS;
SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS;
