-- ============================================================================
-- V15: BỔ SUNG CẤU HÌNH LƯƠNG ĐÓNG BHXH, PHỤ CẤP, TẠM ỨNG THEO MẪU BẢNG LƯƠNG DOANH NGHIỆP
-- ============================================================================

SET NAMES utf8mb4;

-- 1. Bổ sung trường vào bảng users
ALTER TABLE `users`
ADD COLUMN `insurance_salary` BIGINT NULL DEFAULT 0 COMMENT 'Mức lương làm căn cứ đóng BHXH (VND)',
ADD COLUMN `responsibility_allowance` BIGINT NULL DEFAULT 0 COMMENT 'Phụ cấp trách nhiệm chức vụ (VND)',
ADD COLUMN `other_allowance` BIGINT NULL DEFAULT 0 COMMENT 'Phụ cấp khác: xăng xe, đốt lò, điện thoại... (VND)';

-- Cập nhật mặc định insurance_salary = base_salary cho các nhân sự hiện hữu nếu chưa có
UPDATE `users` SET `insurance_salary` = `base_salary` WHERE `insurance_salary` IS NULL OR `insurance_salary` = 0;

-- 2. Bổ sung các cột mở rộng vào bảng payroll_snapshots để lưu trữ bất biến khi khóa sổ
ALTER TABLE `payroll_snapshots`
ADD COLUMN `insurance_salary` BIGINT NOT NULL DEFAULT 0 COMMENT 'Lương đóng BHXH',
ADD COLUMN `responsibility_allowance` BIGINT NOT NULL DEFAULT 0 COMMENT 'Phụ cấp trách nhiệm',
ADD COLUMN `other_allowance` BIGINT NOT NULL DEFAULT 0 COMMENT 'Phụ cấp khác',
ADD COLUMN `sunday_salary` BIGINT NOT NULL DEFAULT 0 COMMENT 'Lương làm việc ngày Chủ nhật',
ADD COLUMN `total_income` BIGINT NOT NULL DEFAULT 0 COMMENT 'Tổng thu nhập định mức (Lương CB + PC Trách nhiệm)',
ADD COLUMN `advance_amount` BIGINT NOT NULL DEFAULT 0 COMMENT 'Số tiền tạm ứng trong tháng',
ADD COLUMN `insurance_deduction` BIGINT NOT NULL DEFAULT 0 COMMENT 'Khấu trừ BHXH (10.5% lương đóng BHXH)';
