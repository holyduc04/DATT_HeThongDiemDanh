-- ============================================================================
-- V13: TẠO BẢNG QUẢN LÝ KỲ LƯƠNG (PAYROLL_PERIODS) VÀ SNAPSHOT BẤT BIẾN (PAYROLL_SNAPSHOTS)
-- ============================================================================

SET NAMES utf8mb4;

-- 1. BẢNG QUẢN LÝ KỲ LƯƠNG (PAYROLL_PERIODS)
CREATE TABLE IF NOT EXISTS `payroll_periods` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `tenant_id` BIGINT NOT NULL COMMENT 'Tenant sở hữu kỳ lương',
    `month` INT NOT NULL COMMENT 'Tháng kỳ lương (1 - 12)',
    `year` INT NOT NULL COMMENT 'Năm kỳ lương',
    `status` VARCHAR(30) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT (Đang tính toán) hoặc LOCKED (Đã khóa sổ bất biến)',
    `total_employees` INT NOT NULL DEFAULT 0 COMMENT 'Tổng số nhân viên trong kỳ lương',
    `total_fund` BIGINT NOT NULL DEFAULT 0 COMMENT 'Tổng quỹ lương thực chi (VND)',
    `total_penalty` BIGINT NOT NULL DEFAULT 0 COMMENT 'Tổng tiền phạt đi muộn/về sớm (VND)',
    `locked_by_user_id` BIGINT NULL COMMENT 'ID Kế toán trưởng thực hiện khóa sổ',
    `locked_by_name` VARCHAR(255) NULL COMMENT 'Họ tên người khóa sổ',
    `locked_at` TIMESTAMP NULL COMMENT 'Thời điểm khóa sổ bất biến',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_tenant_payroll_period` UNIQUE (`tenant_id`, `month`, `year`),
    CONSTRAINT `fk_payroll_periods_tenant` FOREIGN KEY (`tenant_id`) REFERENCES `tenants` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_payroll_periods_locked_by` FOREIGN KEY (`locked_by_user_id`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Quản lý Vòng đời Kỳ lương Hàng tháng';

-- 2. BẢNG LƯU TRỮ SNAPSHOT BẢNG LƯƠNG BẤT BIẾN (PAYROLL_SNAPSHOTS)
CREATE TABLE IF NOT EXISTS `payroll_snapshots` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `period_id` BIGINT NOT NULL COMMENT 'Liên kết tới kỳ lương',
    `tenant_id` BIGINT NOT NULL COMMENT 'Tenant sở hữu bản ghi',
    `user_id` BIGINT NOT NULL COMMENT 'Nhân viên nhận lương',
    `employee_code` VARCHAR(50) NOT NULL COMMENT 'Mã nhân viên tại thời điểm khóa sổ',
    `full_name` VARCHAR(255) NOT NULL COMMENT 'Họ tên nhân viên tại thời điểm khóa sổ',
    `department` VARCHAR(255) NULL COMMENT 'Phòng ban tại thời điểm khóa sổ',
    `base_salary` BIGINT NOT NULL DEFAULT 0 COMMENT 'Mức lương cơ bản',
    `standard_days` INT NOT NULL DEFAULT 22 COMMENT 'Số ngày công chuẩn trong tháng',
    `paid_days` DOUBLE NOT NULL DEFAULT 0.0 COMMENT 'Số ngày công tính lương thực tế',
    `late_days` INT NOT NULL DEFAULT 0 COMMENT 'Số lần đi muộn',
    `early_leave_days` INT NOT NULL DEFAULT 0 COMMENT 'Số lần về sớm',
    `absent_days` INT NOT NULL DEFAULT 0 COMMENT 'Số ngày vắng mặt không phép',
    `total_ot_hours` DOUBLE NOT NULL DEFAULT 0.0 COMMENT 'Tổng số giờ tăng ca (OT)',
    `ot_salary` BIGINT NOT NULL DEFAULT 0 COMMENT 'Tiền lương tăng ca',
    `daily_rate` BIGINT NOT NULL DEFAULT 0 COMMENT 'Đơn giá một ngày công',
    `penalty_amount` BIGINT NOT NULL DEFAULT 0 COMMENT 'Tổng tiền phạt vi phạm',
    `actual_salary` BIGINT NOT NULL DEFAULT 0 COMMENT 'Lương thực tế trước phạt',
    `final_salary` BIGINT NOT NULL DEFAULT 0 COMMENT 'Lương thực nhận cuối cùng (Net)',
    `snapshot_metadata` JSON NULL COMMENT 'Dữ liệu snapshot mở rộng dạng JSON (chi tiết ngày công)',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_payroll_period_user` UNIQUE (`period_id`, `user_id`),
    CONSTRAINT `fk_payroll_snapshots_period` FOREIGN KEY (`period_id`) REFERENCES `payroll_periods` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_payroll_snapshots_tenant` FOREIGN KEY (`tenant_id`) REFERENCES `tenants` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_payroll_snapshots_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bản sao Bất biến Chi tiết Lương Từng Nhân viên';
