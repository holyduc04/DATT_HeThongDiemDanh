-- ============================================================================
-- V11: TRIỂN KHAI MULTI-TENANT RBAC VÀ FINE-GRAINED PERMISSIONS NÂNG CAO
-- ============================================================================

SET NAMES utf8mb4;

-- 1. BẢNG DANH MỤC QUYỀN HẠT NHÂN (PERMISSIONS)
CREATE TABLE IF NOT EXISTS `permissions` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `code` VARCHAR(100) NOT NULL COMMENT 'Mã quyền chuẩn dạng module:action (ví dụ: payroll:approve)',
    `name` VARCHAR(255) NOT NULL COMMENT 'Tên hiển thị của quyền',
    `module` VARCHAR(50) NOT NULL COMMENT 'Nhóm chức năng (USER, ATTENDANCE, LEAVE, PAYROLL, SYSTEM,...)',
    `description` VARCHAR(500) NULL COMMENT 'Mô tả chi tiết tác vụ được phép',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_permissions_code` UNIQUE (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục Quyền Hạt nhân Toàn Hệ thống';

-- 2. BẢNG NHÓM VAI TRÒ CHỨC NĂNG (SYSTEM_ROLES) THEO TENANT
CREATE TABLE IF NOT EXISTS `system_roles` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `tenant_id` BIGINT NOT NULL COMMENT 'Tenant sở hữu vai trò',
    `role_code` VARCHAR(50) NOT NULL COMMENT 'Mã vai trò (ROLE_ADMIN, ROLE_EXECUTIVE, ROLE_LINE_MANAGER, ROLE_PAYROLL_OFFICER, ROLE_EMPLOYEE,...)',
    `role_name` VARCHAR(255) NOT NULL COMMENT 'Tên hiển thị của vai trò',
    `description` VARCHAR(500) NULL COMMENT 'Mô tả trách nhiệm của vai trò',
    `is_system_default` BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Đánh dấu vai trò hệ thống mặc định (không được xóa)',
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_tenant_role_code` UNIQUE (`tenant_id`, `role_code`),
    CONSTRAINT `fk_system_roles_tenant` FOREIGN KEY (`tenant_id`) REFERENCES `tenants` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Nhóm Vai trò Phân quyền Đa Doanh nghiệp';

-- 3. BẢNG LIÊN KẾT VAI TRÒ VÀ QUYỀN HẠT NHÂN (ROLE_PERMISSIONS) - Quan hệ N-N
CREATE TABLE IF NOT EXISTS `role_permissions` (
    `role_id` BIGINT NOT NULL,
    `permission_id` BIGINT NOT NULL,
    PRIMARY KEY (`role_id`, `permission_id`),
    CONSTRAINT `fk_rp_role` FOREIGN KEY (`role_id`) REFERENCES `system_roles` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_rp_permission` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bảng Phân quyền cho Vai trò (N-N)';

-- 4. BẢNG LIÊN KẾT NGƯỜI DÙNG VÀ VAI TRÒ (USER_ROLES) - Quan hệ N-N
CREATE TABLE IF NOT EXISTS `user_roles` (
    `user_id` BIGINT NOT NULL,
    `role_id` BIGINT NOT NULL,
    PRIMARY KEY (`user_id`, `role_id`),
    CONSTRAINT `fk_ur_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_ur_role` FOREIGN KEY (`role_id`) REFERENCES `system_roles` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Bảng Gán Vai trò cho Người dùng (N-N, hỗ trợ kiêm nhiệm)';

-- ----------------------------------------------------------------------------
-- 5. SEED DANH MỤC QUYỀN HẠT NHÂN TIÊU CHUẨN (PERMISSIONS)
-- ----------------------------------------------------------------------------
INSERT INTO `permissions` (`code`, `name`, `module`, `description`) VALUES
    -- Module Quản lý nhân sự & tài khoản
    ('user:read', 'Xem danh sách nhân viên', 'USER', 'Được phép xem hồ sơ nhân sự trong phạm vi quản lý'),
    ('user:create', 'Tạo tài khoản nhân viên', 'USER', 'Thêm mới nhân sự vào hệ thống'),
    ('user:update', 'Cập nhật tài khoản nhân viên', 'USER', 'Chỉnh sửa thông tin hồ sơ và ca làm việc'),
    ('user:delete', 'Khóa/xóa tài khoản nhân viên', 'USER', 'Khóa hoặc ngừng hoạt động tài khoản nhân sự'),

    -- Module Điểm danh & Chấm công
    ('attendance:checkin', 'Điểm danh cá nhân', 'ATTENDANCE', 'Thực hiện check-in và check-out'),
    ('attendance:read_own', 'Xem chấm công cá nhân', 'ATTENDANCE', 'Xem lịch sử điểm danh của chính mình'),
    ('attendance:read_dept', 'Xem chấm công đơn vị', 'ATTENDANCE', 'Xem lịch sử điểm danh phòng ban phụ trách'),
    ('attendance:read_all', 'Xem chấm công toàn công ty', 'ATTENDANCE', 'Xem toàn bộ dữ liệu chấm công doanh nghiệp'),
    ('attendance:manual_checkout', 'Chấm công ra thủ công', 'ATTENDANCE', 'Ghi nhận giờ ra thủ công cho nhân viên'),
    ('attendance:approve_remote', 'Duyệt chấm công từ xa', 'ATTENDANCE', 'Phê duyệt hoặc từ chối chấm công remote'),

    -- Module Nghỉ phép & Tăng ca
    ('leave:submit', 'Tạo đơn xin nghỉ/OT', 'LEAVE', 'Gửi đơn nghỉ phép hoặc làm thêm giờ'),
    ('leave:read_own', 'Xem đơn cá nhân', 'LEAVE', 'Xem trạng thái đơn cá nhân'),
    ('leave:approve', 'Phê duyệt đơn nghỉ/OT', 'LEAVE', 'Duyệt hoặc từ chối đơn thuộc phạm vi quản lý'),
    ('leave:read_all', 'Xem toàn bộ đơn', 'LEAVE', 'Xem toàn bộ đơn xin nghỉ/OT trong doanh nghiệp'),

    -- Module Giải trình chấm công
    ('correction:submit', 'Tạo giải trình chấm công', 'CORRECTION', 'Gửi yêu cầu điều chỉnh công cá nhân'),
    ('correction:approve', 'Duyệt giải trình chấm công', 'CORRECTION', 'Phê duyệt hoặc từ chối giải trình chấm công'),

    -- Module Ca làm việc & Lịch phân ca
    ('shift:read', 'Xem danh mục ca làm việc', 'SHIFT', 'Xem danh sách ca làm việc của doanh nghiệp'),
    ('shift:write', 'Quản lý ca làm việc', 'SHIFT', 'Thêm, sửa, xóa cấu hình ca làm việc'),
    ('schedule:read', 'Xem lịch phân ca', 'SCHEDULE', 'Xem lịch phân ca trong phạm vi phụ trách'),
    ('schedule:assign', 'Phân ca làm việc', 'SCHEDULE', 'Xếp ca và điều chỉnh ca cho nhân sự'),

    -- Module Cơ cấu tổ chức
    ('org:read', 'Xem cơ cấu chi nhánh/phòng ban', 'ORGANIZATION', 'Xem sơ đồ tổ chức doanh nghiệp'),
    ('org:write', 'Quản lý chi nhánh/phòng ban', 'ORGANIZATION', 'Thêm mới hoặc cập nhật phòng ban, chi nhánh'),

    -- Module Tính lương (Payroll) - Phân tách bảo mật cao
    ('payroll:read_own', 'Xem phiếu lương cá nhân', 'PAYROLL', 'Xem chi tiết phiếu lương hàng tháng của chính mình'),
    ('payroll:read_all', 'Xem bảng lương toàn công ty', 'PAYROLL', 'Xem tổng hợp bảng lương của toàn doanh nghiệp'),
    ('payroll:calculate', 'Tính toán & lập bảng lương', 'PAYROLL', 'Khởi tạo và tính toán công thức lương (Maker)'),
    ('payroll:approve', 'Phê duyệt bảng lương', 'PAYROLL', 'Phê duyệt bảng lương sau khi đối soát (Checker)'),
    ('payroll:lock', 'Khóa sổ kỳ lương', 'PAYROLL', 'Khóa sổ bất biến kỳ lương, cấm chỉnh sửa (Approver)'),
    ('payroll:export', 'Xuất file Excel bảng lương', 'PAYROLL', 'Xuất báo cáo lương phục vụ chuyển khoản ngân hàng'),

    -- Module Quản trị hệ thống & Kiểm toán
    ('audit:read', 'Xem nhật ký kiểm toán', 'SYSTEM', 'Xem vết các thao tác nhạy cảm trên hệ thống'),
    ('role:manage', 'Quản trị vai trò & phân quyền', 'SYSTEM', 'Tạo nhóm vai trò và gán quyền hạt nhân'),
    ('system:config', 'Cấu hình tham số & Face AI', 'SYSTEM', 'Thiết lập độ nhạy nhận diện khuôn mặt và geofence')
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `module` = VALUES(`module`),
    `description` = VALUES(`description`);

-- ----------------------------------------------------------------------------
-- 6. KHỞI TẠO CÁC SYSTEM ROLES MẶC ĐỊNH CHO MỖI TENANT ĐANG TỒN TẠI
-- ----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS seed_default_roles_for_tenants;

DELIMITER //
CREATE PROCEDURE seed_default_roles_for_tenants()
BEGIN
    DECLARE done INT DEFAULT FALSE;
    DECLARE t_id BIGINT;
    DECLARE cur_tenant CURSOR FOR SELECT id FROM tenants;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = TRUE;

    OPEN cur_tenant;
    tenant_loop: LOOP
        FETCH cur_tenant INTO t_id;
        IF done THEN
            LEAVE tenant_loop;
        END IF;

        -- Role 1: Quản trị viên Kỹ thuật (ROLE_ADMIN)
        INSERT INTO `system_roles` (`tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`)
        VALUES (t_id, 'ROLE_ADMIN', 'Quản trị viên Hệ thống (IT Admin)', 'Vận hành tài khoản, cấu hình phần mềm, phân quyền và kiểm toán', TRUE)
        ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

        -- Role 2: Ban Lãnh Đạo (ROLE_EXECUTIVE)
        INSERT INTO `system_roles` (`tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`)
        VALUES (t_id, 'ROLE_EXECUTIVE', 'Ban Lãnh Đạo (Executive/Director)', 'Xem toàn bộ báo cáo, giám sát vĩ mô, duyệt tối hậu và ký khóa sổ lương', TRUE)
        ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

        -- Role 3: Quản lý Đơn vị / Trưởng phòng (ROLE_LINE_MANAGER)
        INSERT INTO `system_roles` (`tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`)
        VALUES (t_id, 'ROLE_LINE_MANAGER', 'Quản lý Đơn vị (Line Manager)', 'Phụ trách duyệt công, duyệt phép, xếp ca trong phạm vi phòng ban/chi nhánh', TRUE)
        ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

        -- Role 4: Kế toán Tiền lương & Phúc lợi (ROLE_PAYROLL_OFFICER)
        INSERT INTO `system_roles` (`tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`)
        VALUES (t_id, 'ROLE_PAYROLL_OFFICER', 'Chuyên viên Tiền lương (C&B/Payroll)', 'Tính toán bảng lương, kiểm tra đối soát số liệu công và xuất báo cáo', TRUE)
        ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

        -- Role 5: Nhân viên Tiêu chuẩn (ROLE_EMPLOYEE)
        INSERT INTO `system_roles` (`tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`)
        VALUES (t_id, 'ROLE_EMPLOYEE', 'Nhân viên Tiêu chuẩn (Employee)', 'Chấm công cá nhân, theo dõi công, tạo đơn nghỉ phép/OT và xem phiếu lương', TRUE)
        ON DUPLICATE KEY UPDATE `role_name` = VALUES(`role_name`);

    END LOOP;
    CLOSE cur_tenant;
END //
DELIMITER ;

CALL seed_default_roles_for_tenants();
DROP PROCEDURE IF EXISTS seed_default_roles_for_tenants;

-- ----------------------------------------------------------------------------
-- 7. GÁN QUYỀN HẠT NHÂN CHO CÁC ROLE MẶC ĐỊNH
-- ----------------------------------------------------------------------------
-- Helper gán quyền bằng truy vấn SQL an toàn:
-- 7.1. ROLE_ADMIN: Quyền quản trị kỹ thuật, tài khoản, ca, phân quyền, cấu hình, audit
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_ADMIN'
AND p.code IN (
    'user:read', 'user:create', 'user:update', 'user:delete',
    'attendance:checkin', 'attendance:read_all', 'attendance:manual_checkout', 'attendance:approve_remote',
    'leave:read_all', 'leave:approve',
    'shift:read', 'shift:write', 'schedule:read', 'schedule:assign',
    'org:read', 'org:write',
    'audit:read', 'role:manage', 'system:config'
);

-- 7.2. ROLE_EXECUTIVE: Quyền theo dõi toàn diện, duyệt lương, khóa sổ lương
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_EXECUTIVE'
AND p.code IN (
    'user:read', 'attendance:read_all', 'leave:read_all', 'schedule:read', 'org:read',
    'payroll:read_all', 'payroll:approve', 'payroll:lock', 'payroll:export',
    'audit:read'
);

-- 7.3. ROLE_LINE_MANAGER: Quyền duyệt công, duyệt phép, xếp ca đơn vị
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_LINE_MANAGER'
AND p.code IN (
    'user:read', 'attendance:checkin', 'attendance:read_own', 'attendance:read_dept',
    'attendance:manual_checkout', 'attendance:approve_remote',
    'leave:submit', 'leave:read_own', 'leave:approve',
    'correction:submit', 'correction:approve',
    'shift:read', 'schedule:read', 'schedule:assign', 'org:read',
    'payroll:read_own'
);

-- 7.4. ROLE_PAYROLL_OFFICER: Lập bảng lương, tính toán, xuất báo cáo
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_PAYROLL_OFFICER'
AND p.code IN (
    'user:read', 'attendance:read_all',
    'payroll:read_own', 'payroll:read_all', 'payroll:calculate', 'payroll:export'
);

-- 7.5. ROLE_EMPLOYEE: Chấm công, đơn cá nhân, phiếu lương cá nhân
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_EMPLOYEE'
AND p.code IN (
    'attendance:checkin', 'attendance:read_own',
    'leave:submit', 'leave:read_own',
    'correction:submit',
    'shift:read', 'schedule:read',
    'payroll:read_own'
);

-- ----------------------------------------------------------------------------
-- 8. MIGRATE TOÀN BỘ USERS HIỆN TẠI VÀO BẢNG USER_ROLES (TƯƠNG THÍCH 100%)
-- ----------------------------------------------------------------------------
-- Migrate Admin
INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id, r.id FROM `users` u
JOIN `system_roles` r ON u.tenant_id = r.tenant_id AND r.role_code = 'ROLE_ADMIN'
WHERE u.role = 'ROLE_ADMIN';

-- Migrate Executive
INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id, r.id FROM `users` u
JOIN `system_roles` r ON u.tenant_id = r.tenant_id AND r.role_code = 'ROLE_EXECUTIVE'
WHERE u.role = 'ROLE_EXECUTIVE';

-- Migrate Manager -> ROLE_LINE_MANAGER
INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id, r.id FROM `users` u
JOIN `system_roles` r ON u.tenant_id = r.tenant_id AND r.role_code = 'ROLE_LINE_MANAGER'
WHERE u.role = 'ROLE_MANAGER';

-- Migrate Employee -> ROLE_EMPLOYEE
INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id, r.id FROM `users` u
JOIN `system_roles` r ON u.tenant_id = r.tenant_id AND r.role_code = 'ROLE_EMPLOYEE'
WHERE u.role = 'ROLE_EMPLOYEE' OR u.role IS NULL OR u.role = '';
