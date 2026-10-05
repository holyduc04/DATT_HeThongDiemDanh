-- ============================================================================
-- V2: BỔ SUNG QUẢN TRỊ DANH MỤC PHÒNG BAN & CƠ CẤU TỔ CHỨC ĐA CHI NHÁNH
-- ============================================================================

SET NAMES utf8mb4;
SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0;
SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0;

-- ----------------------------------------------------------------------------
-- 1. BẢNG DANH MỤC PHÒNG BAN (DEPARTMENTS)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `departments` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `department_code` VARCHAR(50) NOT NULL COMMENT 'Mã phòng ban (ví dụ: HN-IT, HN-HR, DN-TECH)',
    `department_name` VARCHAR(255) NOT NULL COMMENT 'Tên đầy đủ của phòng ban',
    `description` VARCHAR(500) NULL COMMENT 'Mô tả chức năng nhiệm vụ của phòng ban',
    `branch_id` BIGINT NULL COMMENT 'Chi nhánh trực thuộc (NULL nếu là phòng ban cấp tập đoàn)',
    `manager_id` BIGINT NULL COMMENT 'Trưởng phòng ban phụ trách',
    `parent_id` BIGINT NULL COMMENT 'Phòng ban cấp trên (nếu có cây phòng ban con)',
    `status` VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, INACTIVE',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_department_code` UNIQUE (`department_code`),
    CONSTRAINT `fk_dept_branch` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_dept_manager` FOREIGN KEY (`manager_id`) REFERENCES `users` (`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_dept_parent` FOREIGN KEY (`parent_id`) REFERENCES `departments` (`id`) ON DELETE SET NULL,
    CONSTRAINT `chk_dept_status` CHECK (`status` IN ('ACTIVE', 'INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Phòng ban chuyên môn doanh nghiệp';

-- ----------------------------------------------------------------------------
-- 2. BỔ SUNG CỘT department_id VÀO BẢNG users
-- ----------------------------------------------------------------------------
SET @dbname = DATABASE();
SET @tablename = "users";
SET @columnname = "department_id";
SET @preparedStatement = (SELECT IF(
  (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE
      TABLE_SCHEMA = @dbname
      AND TABLE_NAME = @tablename
      AND COLUMN_NAME = @columnname
  ) > 0,
  "SELECT 1",
  "ALTER TABLE `users` ADD COLUMN `department_id` BIGINT NULL AFTER `department`, ADD CONSTRAINT `fk_user_dept` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`) ON DELETE SET NULL;"
));
PREPARE alterIfNotExists FROM @preparedStatement;
EXECUTE alterIfNotExists;
DEALLOCATE PREPARE alterIfNotExists;

-- Index hỗ trợ tìm kiếm nhanh theo Chi nhánh x Phòng ban
SET @s = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'idx_user_branch_dept') = 0,
    'CREATE INDEX `idx_user_branch_dept` ON `users` (`branch_id`, `department_id`)',
    'SELECT 1'
));
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ----------------------------------------------------------------------------
-- 3. SEED DỮ LIỆU PHÒNG BAN TIÊU CHUẨN
-- ----------------------------------------------------------------------------
INSERT INTO `departments` (`id`, `department_code`, `department_name`, `description`, `branch_id`, `status`)
VALUES 
    (1, 'HN-BGD', 'Ban Giám Đốc', 'Cơ quan điều hành cao nhất toàn công ty', 1, 'ACTIVE'),
    (2, 'HN-IT', 'Phòng Công Nghệ Thông Tin', 'Nghiên cứu, phát triển và vận hành hệ thống phần mềm', 1, 'ACTIVE'),
    (3, 'HN-HR', 'Phòng Nhân Sự', 'Quản trị nhân lực, chấm công và chế độ phúc lợi', 1, 'ACTIVE'),
    (4, 'HN-ACC', 'Phòng Kế Toán - Tài Chính', 'Quản trị dòng tiền, hạch toán và tính toán bảng lương', 1, 'ACTIVE'),
    (5, 'HN-SALES', 'Phòng Kinh Doanh Hà Nội', 'Khai thác thị trường và chăm sóc khách hàng khu vực Miền Bắc', 1, 'ACTIVE'),
    (6, 'DN-TECH', 'Phòng Kỹ Thuật Đà Nẵng', 'Hỗ trợ kỹ thuật và vận hành hạ tầng khu vực Miền Trung', 2, 'ACTIVE'),
    (7, 'DN-SALES', 'Phòng Kinh Doanh Đà Nẵng', 'Kinh doanh và phát triển thị trường Miền Trung', 2, 'ACTIVE'),
    (8, 'HCM-TECH', 'Phòng Kỹ Thuật Phía Nam', 'Hỗ trợ kỹ thuật và triển khai giải pháp khu vực Miền Nam', 3, 'ACTIVE'),
    (9, 'HCM-SALES', 'Phòng Kinh Doanh Miền Nam', 'Kinh doanh và phát triển thị trường Miền Nam', 3, 'ACTIVE')
ON DUPLICATE KEY UPDATE 
    `department_name` = VALUES(`department_name`),
    `description` = VALUES(`description`),
    `branch_id` = VALUES(`branch_id`),
    `status` = VALUES(`status`);

-- ----------------------------------------------------------------------------
-- 4. ĐỒNG BỘ DỮ LIỆU TÀI KHOẢN ADMIN HIỆN TẠI VÀO PHÒNG BAN BAN GIÁM ĐỐC
-- ----------------------------------------------------------------------------
UPDATE `users` 
SET 
    `department_id` = 1,
    `department` = 'Ban Giám Đốc',
    `branch_id` = 1
WHERE `email` = 'admin@congty.com';

SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS;
SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS;
