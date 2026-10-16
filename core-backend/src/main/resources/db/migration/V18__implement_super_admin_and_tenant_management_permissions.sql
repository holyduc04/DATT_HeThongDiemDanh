-- ============================================================================
-- V18: PHÂN QUYỀN MULTI-TENANT: TÁCH BIỆT ADMIN TỔNG (ROLE_SUPER_ADMIN)
--      VÀ ADMIN TỪNG TENANT (ROLE_ADMIN)
-- ============================================================================

SET NAMES utf8mb4;

-- 1. Cho phép users.tenant_id nhận giá trị NULL cho Platform Super Admin
ALTER TABLE `users` MODIFY `tenant_id` BIGINT NULL COMMENT 'ID Doanh nghiệp (NULL đối với Super Admin nền tảng)';

-- 2. Cho phép system_roles.tenant_id và audit_logs.tenant_id nhận giá trị NULL cho cấp platform
ALTER TABLE `system_roles` MODIFY `tenant_id` BIGINT NULL COMMENT 'Tenant sở hữu vai trò (NULL với Global System Role)';
ALTER TABLE `audit_logs` MODIFY `tenant_id` BIGINT NULL COMMENT 'Tenant ID (NULL với Platform Audit Log)';

-- 3. Thêm các quyền hạt nhân quản lý Tenant vào danh mục permissions
INSERT INTO `permissions` (`code`, `name`, `module`, `description`) VALUES
    ('tenant:create', 'Tạo doanh nghiệp', 'SYSTEM', 'Tạo doanh nghiệp (Tenant) mới trên nền tảng'),
    ('tenant:read_all', 'Xem danh sách doanh nghiệp', 'SYSTEM', 'Xem danh sách tất cả các doanh nghiệp'),
    ('tenant:update', 'Cập nhật doanh nghiệp', 'SYSTEM', 'Cập nhật thông tin doanh nghiệp'),
    ('tenant:update_status', 'Khóa/kích hoạt doanh nghiệp', 'SYSTEM', 'Khóa hoặc kích hoạt tài khoản doanh nghiệp'),
    ('tenant:assign_admin', 'Khởi tạo tài khoản quản trị doanh nghiệp', 'SYSTEM', 'Khởi tạo và bàn giao tài khoản Admin đầu tiên cho doanh nghiệp')
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `module` = VALUES(`module`),
    `description` = VALUES(`description`);

-- 4. Thêm vai trò hệ thống toàn cục ROLE_SUPER_ADMIN
INSERT INTO `system_roles` (`tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`)
SELECT NULL, 'ROLE_SUPER_ADMIN', 'Quản trị viên Nền tảng (Platform Super Admin)', 'Quản trị hạ tầng platform, khởi tạo tenant và cấp phát tài khoản Admin doanh nghiệp', TRUE
WHERE NOT EXISTS (
    SELECT 1 FROM `system_roles` WHERE `role_code` = 'ROLE_SUPER_ADMIN' AND `tenant_id` IS NULL
);

-- 5. Gán quyền hạt nhân cho ROLE_SUPER_ADMIN:
--    tenant:create, tenant:read_all, tenant:update, tenant:update_status, tenant:assign_admin, audit:read, system:config
--    (KHÔNG có quyền nghiệp vụ nội bộ của tenant: payroll, attendance, leave)
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_SUPER_ADMIN'
AND p.code IN (
    'tenant:create', 'tenant:read_all', 'tenant:update', 'tenant:update_status', 'tenant:assign_admin',
    'audit:read', 'system:config'
);

-- 6. Seed tài khoản mẫu Super Admin:
--    email: superadmin@platform.local, role: ROLE_SUPER_ADMIN, tenant_id: NULL
INSERT INTO `users` (
    `employee_code`, `full_name`, `email`, `password`, `role`, `status`, `tenant_id`, `must_change_password`, `leave_balance`, `base_salary`
) VALUES (
    'SUPERADMIN', 'Hạ Tầng Super Admin', 'superadmin@platform.local', '$2a$10$2x52U4LRFLl.M7m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 'ROLE_SUPER_ADMIN', 'ACTIVE', NULL, FALSE, 0, 0
)
ON DUPLICATE KEY UPDATE
    `full_name` = VALUES(`full_name`),
    `role` = VALUES(`role`),
    `status` = VALUES(`status`),
    `tenant_id` = VALUES(`tenant_id`);

-- 7. Gán vai trò ROLE_SUPER_ADMIN cho tài khoản Super Admin trong user_roles
INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id, r.id FROM `users` u
CROSS JOIN `system_roles` r
WHERE u.email = 'superadmin@platform.local' AND r.role_code = 'ROLE_SUPER_ADMIN';
