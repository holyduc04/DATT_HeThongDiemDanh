-- ============================================================================
-- V12: BẢNG MAPPING QUYỀN HẠT NHÂN THEO CHỨC DANH (JOB_TITLE_PERMISSIONS)
-- VÀ SEED MA TRẬN PHÂN QUYỀN CHUẨN DOANH NGHIỆP
-- ============================================================================

SET NAMES utf8mb4;

-- 1. TẠO BẢNG LIÊN KẾT CHỨC DANH VÀ QUYỀN HẠT NHÂN (N - N)
CREATE TABLE IF NOT EXISTS `job_title_permissions` (
    `job_title_id` BIGINT NOT NULL COMMENT 'ID chức danh trong bảng job_titles',
    `permission_id` BIGINT NOT NULL COMMENT 'ID quyền trong bảng permissions',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`job_title_id`, `permission_id`),
    CONSTRAINT `fk_jtp_job_title` FOREIGN KEY (`job_title_id`) REFERENCES `job_titles` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_jtp_permission` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bảng Mapping Quyền hạn Mặc định theo Chức danh (Job Title Permissions)';

-- 2. BỔ SUNG CÁC CHỨC DANH CHUYÊN TRÁCH TIỀN LƯƠNG & NHÂN SỰ CÒN THIẾU
INSERT INTO `job_titles` (`title_code`, `title_name`, `level`, `default_role`, `description`, `status`)
VALUES
    ('CHIEF_ACCOUNTANT', 'Kế Toán Trưởng', 8, 'ROLE_EXECUTIVE', 'Chịu trách nhiệm kiểm soát tài chính, đối soát, phê duyệt và ký khóa sổ kỳ lương', 'ACTIVE'),
    ('PAYROLL_SPECIALIST', 'Chuyên Viên Tiền Lương & Phúc Lợi (C&B)', 4, 'ROLE_HR_PAYROLL', 'Chuyên trách tính toán bảng lương, lập đối soát công và xuất dữ liệu chuyển khoản', 'ACTIVE'),
    ('HR_OFFICER', 'Chuyên Viên Nhân Sự & Phân Ca', 4, 'ROLE_EMPLOYEE', 'Quản lý hồ sơ nhân sự, xếp ca làm việc và theo dõi đơn từ toàn doanh nghiệp', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    `title_name` = VALUES(`title_name`),
    `level` = VALUES(`level`),
    `default_role` = VALUES(`default_role`),
    `description` = VALUES(`description`);

-- ----------------------------------------------------------------------------
-- 3. SEED MA TRẬN PHÂN QUYỀN CHI TIẾT THEO CHỨC DANH DOANH NGHIỆP
-- ----------------------------------------------------------------------------

-- 3.1. CEO / TỔNG GIÁM ĐỐC / GIÁM ĐỐC ĐIỀU HÀNH
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code IN ('CEO', 'DIRECTOR')
AND p.code IN (
    'user:read', 'attendance:read_all', 'leave:read_all', 'schedule:read', 'org:read',
    'payroll:read_all', 'payroll:approve', 'payroll:lock', 'payroll:export',
    'audit:read'
);

-- 3.2. GIÁM ĐỐC CÔNG NGHỆ (DIR_TECH / CTO)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code = 'DIR_TECH'
AND p.code IN (
    'user:read', 'attendance:read_all', 'attendance:approve_remote', 'attendance:manual_checkout',
    'leave:approve', 'leave:read_all', 'shift:read', 'shift:write', 'schedule:read', 'schedule:assign',
    'org:read', 'system:config', 'audit:read', 'payroll:read_own'
);

-- 3.3. QUẢN TRỊ VIÊN HỆ THỐNG (SYS_ADMIN / IT ADMIN)
-- Chú ý: SYS_ADMIN quản trị kỹ thuật, tuyệt đối KHÔNG có quyền xem tiền lương cá nhân người khác
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code = 'SYS_ADMIN'
AND p.code IN (
    'user:read', 'user:create', 'user:update', 'user:delete',
    'shift:read', 'shift:write', 'schedule:read', 'schedule:assign',
    'org:read', 'org:write',
    'audit:read', 'role:manage', 'system:config'
);

-- 3.4. KẾ TOÁN TRƯỞNG (CHIEF_ACCOUNTANT) - CHECKER / APPROVER
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code = 'CHIEF_ACCOUNTANT'
AND p.code IN (
    'user:read', 'attendance:read_all', 'org:read',
    'payroll:read_all', 'payroll:calculate', 'payroll:approve', 'payroll:lock', 'payroll:export'
);

-- 3.5. CHUYÊN VIÊN C&B / TIỀN LƯƠNG (PAYROLL_SPECIALIST) - MAKER
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code = 'PAYROLL_SPECIALIST'
AND p.code IN (
    'user:read', 'attendance:read_all', 'org:read',
    'payroll:read_own', 'payroll:read_all', 'payroll:calculate', 'payroll:export'
);

-- 3.6. CHUYÊN VIÊN NHÂN SỰ (HR_OFFICER)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code = 'HR_OFFICER'
AND p.code IN (
    'user:read', 'user:create', 'user:update',
    'shift:read', 'schedule:read', 'schedule:assign',
    'leave:read_all', 'attendance:read_all', 'org:read',
    'payroll:read_own'
);

-- 3.7. GIÁM ĐỐC CHI NHÁNH (BRANCH_MGR)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code = 'BRANCH_MGR'
AND p.code IN (
    'user:read', 'attendance:checkin', 'attendance:read_own', 'attendance:read_dept',
    'attendance:manual_checkout', 'attendance:approve_remote',
    'leave:submit', 'leave:read_own', 'leave:approve',
    'correction:submit', 'correction:approve',
    'shift:read', 'schedule:read', 'schedule:assign', 'org:read',
    'payroll:read_own'
);

-- 3.8. TRƯỞNG PHÒNG & PHÓ TRƯỞNG PHÒNG (DEPT_HEAD, DEPT_DEPUTY)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code IN ('DEPT_HEAD', 'DEPT_DEPUTY')
AND p.code IN (
    'user:read', 'attendance:checkin', 'attendance:read_own', 'attendance:read_dept',
    'attendance:manual_checkout', 'attendance:approve_remote',
    'leave:submit', 'leave:read_own', 'leave:approve',
    'correction:submit', 'correction:approve',
    'shift:read', 'schedule:read', 'schedule:assign', 'org:read',
    'payroll:read_own'
);

-- 3.9. TRƯỞNG NHÓM (TEAM_LEAD)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code = 'TEAM_LEAD'
AND p.code IN (
    'user:read', 'attendance:checkin', 'attendance:read_own', 'attendance:read_dept',
    'leave:submit', 'leave:read_own', 'leave:approve',
    'correction:submit', 'correction:approve',
    'shift:read', 'schedule:read', 'schedule:assign',
    'payroll:read_own'
);

-- 3.10. NHÂN VIÊN THỰC THI (SENIOR_STAFF, OFFICIAL_STAFF, PROBATION_STAFF, INTERN)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id FROM `job_titles` jt CROSS JOIN `permissions` p
WHERE jt.title_code IN ('SENIOR_STAFF', 'OFFICIAL_STAFF', 'PROBATION_STAFF', 'INTERN')
AND p.code IN (
    'attendance:checkin', 'attendance:read_own',
    'leave:submit', 'leave:read_own',
    'correction:submit',
    'shift:read', 'schedule:read',
    'payroll:read_own'
);
