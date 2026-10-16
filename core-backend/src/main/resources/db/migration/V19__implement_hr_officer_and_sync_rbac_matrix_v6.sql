-- ============================================================================
-- V19: IMPLEMENT ROLE_HR_OFFICER AND SYNC RBAC PERMISSION MATRIX V6.0
--      CHUẨN HÓA PHÂN QUYỀN CHUYÊN MÔN HÓA HR, IT ADMIN VÀ C&B PAYROLL
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. BỔ SUNG CÁC QUYỀN HẠT NHÂN MỚI THEO MA TRẬN PHÂN QUYỀN V6.0
-- ----------------------------------------------------------------------------
INSERT INTO `permissions` (`code`, `name`, `module`, `description`) VALUES
    -- Phân hệ Nhân sự & Hồ sơ
    ('user:lock', 'Khóa/mở khóa tài khoản', 'USER', 'Tạm khóa hoặc mở khóa tài khoản nhân viên'),
    ('user:reset_password', 'Reset mật khẩu nhân sự', 'USER', 'Reset mật khẩu đăng nhập ban đầu cho nhân viên'),
    ('user:import', 'Import nhân viên từ Excel', 'USER', 'Import danh sách hồ sơ nhân viên hàng loạt từ file Excel'),
    ('face:manage', 'Quản lý Face ID nhân sự', 'USER', 'Đăng ký và chụp quét dữ liệu khuôn mặt Face ID ban đầu cho nhân viên'),

    -- Phân hệ Điểm danh & Chấm công
    ('attendance:read', 'Xem dữ liệu chấm công', 'ATTENDANCE', 'Xem dữ liệu chấm công theo phạm vi quản lý'),
    ('attendance:export', 'Xuất bảng chấm công Excel', 'ATTENDANCE', 'Xuất dữ liệu chấm công ra file Excel'),
    ('timesheet:confirm_dept', 'Xác nhận chốt công phòng ban', 'ATTENDANCE', 'Trưởng phòng xác nhận chốt bảng công cấp phòng ban'),
    ('timesheet:lock_company', 'Khóa bảng công toàn công ty', 'ATTENDANCE', 'Khóa bảng công tháng toàn công ty phục vụ đối soát và tính lương'),
    ('timesheet:unlock', 'Mở lại bảng công toàn công ty', 'ATTENDANCE', 'Mở lại bảng công công ty khi kỳ lương chưa ký số PKI'),

    -- Phân hệ Nghỉ phép & Đơn từ
    ('leave:read', 'Xem danh sách đơn từ', 'LEAVE', 'Xem danh sách đơn nghỉ phép, OT, giải trình theo phạm vi quản lý'),
    ('leave:approve_ot', 'Phê duyệt làm thêm giờ (OT)', 'LEAVE', 'Phê duyệt hoặc từ chối đơn đăng ký làm thêm giờ'),
    ('approval:delegate', 'Ủy quyền phê duyệt', 'LEAVE', 'Thiết lập người ủy quyền phê duyệt đơn từ khi vắng mặt'),
    ('holiday:manage', 'Quản lý ngày lễ & loại phép', 'LEAVE', 'Cấu hình lịch nghỉ lễ, danh mục loại phép và SLA xử lý đơn'),

    -- Phân hệ Tiền lương & Lệnh chi
    ('payroll:reject', 'Trả về bảng lương', 'PAYROLL', 'Trả về bảng lương yêu cầu tính toán lại'),
    ('payroll:sign_lock', 'Ký số PKI & Khóa sổ lệnh chi', 'PAYROLL', 'Ký số điện tử PKI RSA 2048 và khóa niêm phong bảng lương (Approver)'),
    ('payroll:reopen', 'Mở lại kỳ lương đã ký số', 'PAYROLL', 'Mở lại kỳ lương đã ký số kèm lý do và xác nhận hủy lệnh chi'),
    ('payroll:export_unc', 'Xuất Lệnh chi / UNC Ngân hàng', 'PAYROLL', 'Kết xuất file Lệnh chi / UNC Ngân hàng kèm chữ ký số và SHA-256'),
    ('payroll:confirm_paid', 'Xác nhận giải ngân hoàn tất', 'PAYROLL', 'Xác nhận ngân hàng đã giải ngân hoàn tất kỳ lương'),
    ('payroll:dispute_handle', 'Xử lý phản ánh/khiếu nại lương', 'PAYROLL', 'Tiếp nhận và xử lý phản ánh lương của nhân sự'),

    -- Phân hệ Báo cáo & Thống kê
    ('report:executive', 'Báo cáo điều hành nhân sự', 'SYSTEM', 'Dashboard báo cáo giám sát nhân sự, chuyên cần và biến động'),
    ('report:payroll_summary', 'Báo cáo tổng hợp quỹ lương', 'SYSTEM', 'Báo cáo tổng hợp quỹ lương và chi phí nhân sự toàn công ty'),
    ('report:department', 'Báo cáo chuyên cần đơn vị', 'SYSTEM', 'Báo cáo chuyên cần và vi phạm cấp phòng ban'),
    ('report:export', 'Xuất báo cáo tổng hợp', 'SYSTEM', 'Xuất các biểu mẫu báo cáo quản trị ra file Excel/PDF'),

    -- Phân hệ Hệ thống & Cấu hình Ngân hàng
    ('bank:config', 'Cấu hình kết nối ngân hàng', 'SYSTEM', 'Cấu hình tài khoản trích nợ và cổng ngân hàng công ty'),

    -- Phân hệ Nền tảng SaaS
    ('platform:monitoring', 'Giám sát hạ tầng SaaS', 'SYSTEM', 'Giám sát sức khỏe JVM, Face AI, Database và Telemetry sàn SaaS'),
    ('platform:break_glass', 'Can thiệp khẩn cấp SaaS', 'SYSTEM', 'Cơ chế kích hoạt can thiệp sự cố khẩn cấp cấp nền tảng SaaS')
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `module` = VALUES(`module`),
    `description` = VALUES(`description`);

-- ----------------------------------------------------------------------------
-- 2. TẠO VAI TRÒ MẶC ĐỊNH ROLE_HR_OFFICER CHO TẤT CẢ CÁC TENANT
-- ----------------------------------------------------------------------------
INSERT INTO `system_roles` (`tenant_id`, `role_code`, `role_name`, `description`, `is_system_default`)
SELECT t.id,
       'ROLE_HR_OFFICER',
       'Chuyên viên Nhân sự (HR Officer)',
       'Quản lý toàn bộ hồ sơ nhân sự, tuyển dụng, Face ID, ca kíp và duyệt đơn',
       TRUE
FROM `tenants` t
WHERE NOT EXISTS (
    SELECT 1 FROM `system_roles` sr WHERE sr.tenant_id = t.id AND sr.role_code = 'ROLE_HR_OFFICER'
);

-- Cập nhật mô tả chuẩn nếu vai trò đã tồn tại
UPDATE `system_roles`
SET `role_name` = 'Chuyên viên Nhân sự (HR Officer)',
    `description` = 'Quản lý toàn bộ hồ sơ nhân sự, tuyển dụng, Face ID, ca kíp và duyệt đơn',
    `is_system_default` = TRUE
WHERE `role_code` = 'ROLE_HR_OFFICER';

-- ----------------------------------------------------------------------------
-- 3. GÁN QUYỀN CHO ROLE_HR_OFFICER THEO MA TRẬN V6.0
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_HR_OFFICER'
AND p.code IN (
    'user:read', 'user:create', 'user:update', 'user:lock', 'user:delete', 'user:reset_password', 'user:import', 'face:manage',
    'org:read', 'org:write', 'shift:read', 'shift:write', 'schedule:read', 'schedule:assign',
    'attendance:read', 'attendance:read_all', 'attendance:approve_remote', 'attendance:export', 'timesheet:lock_company', 'timesheet:unlock',
    'leave:read', 'leave:read_all', 'leave:approve', 'leave:approve_ot', 'correction:approve', 'approval:delegate', 'holiday:manage',
    'report:executive', 'report:export',
    'attendance:checkin', 'attendance:read_own', 'leave:submit', 'leave:read_own', 'correction:submit', 'payroll:read_own'
);

-- ----------------------------------------------------------------------------
-- 4. ĐIỀU CHỈNH QUYỀN CỦA ROLE_ADMIN:
--    Loại bỏ triệt để payroll:*, user:create, schedule:assign, attendance:approve_remote,
--    leave:* và correction:* khỏi ROLE_ADMIN (chuyển sang cho HR Officer;
--    Admin chỉ giữ vai trò quản trị kỹ thuật, bảo mật, tham số).
-- ----------------------------------------------------------------------------
DELETE rp FROM `role_permissions` rp
JOIN `system_roles` r ON rp.role_id = r.id
JOIN `permissions` p ON rp.permission_id = p.id
WHERE r.role_code = 'ROLE_ADMIN'
AND (
    p.code LIKE 'payroll:%'
    OR p.code = 'user:create'
    OR p.code = 'schedule:assign'
    OR p.code = 'attendance:approve_remote'
    OR p.code LIKE 'leave:%'
    OR p.code LIKE 'correction:%'
);

-- Bổ sung các quyền quản trị kỹ thuật và báo cáo cho ROLE_ADMIN nếu chưa có
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_ADMIN'
AND p.code IN (
    'user:lock', 'user:reset_password', 'attendance:export', 'bank:config', 'report:executive', 'report:export'
);

-- ----------------------------------------------------------------------------
-- 5. CHUẨN HÓA QUYỀN CỦA ROLE_PAYROLL_OFFICER THEO MA TRẬN V6.0
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_PAYROLL_OFFICER'
AND p.code IN (
    'payroll:read_all', 'payroll:calculate', 'payroll:export', 'payroll:export_unc',
    'payroll:confirm_paid', 'payroll:dispute_handle', 'timesheet:lock_company',
    'user:read', 'attendance:read_all', 'leave:read_all', 'schedule:read', 'org:read',
    'report:payroll_summary',
    'attendance:checkin', 'attendance:read_own', 'leave:submit', 'leave:read_own', 'correction:submit', 'payroll:read_own'
);

-- ----------------------------------------------------------------------------
-- 6. CHUẨN HÓA QUYỀN CỦA ROLE_EXECUTIVE THEO MA TRẬN V6.0
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_EXECUTIVE'
AND p.code IN (
    'payroll:read_all', 'payroll:approve', 'payroll:reject', 'payroll:sign_lock', 'payroll:reopen', 'payroll:export', 'payroll:export_unc',
    'user:read', 'org:read', 'schedule:read', 'attendance:read_all', 'leave:read_all', 'leave:approve', 'leave:approve_ot', 'correction:approve',
    'audit:read', 'report:executive', 'report:payroll_summary', 'report:export',
    'attendance:checkin', 'attendance:read_own', 'leave:submit', 'leave:read_own', 'correction:submit', 'payroll:read_own'
);

-- ----------------------------------------------------------------------------
-- 7. CHUẨN HÓA QUYỀN CỦA ROLE_LINE_MANAGER THEO MA TRẬN V6.0
--    Bổ sung timesheet:confirm_dept, report:department, approval:delegate.
--    Đảm bảo KHÔNG có quyền xem hay xuất lương toàn công ty.
-- ----------------------------------------------------------------------------
DELETE rp FROM `role_permissions` rp
JOIN `system_roles` r ON rp.role_id = r.id
JOIN `permissions` p ON rp.permission_id = p.id
WHERE r.role_code = 'ROLE_LINE_MANAGER'
AND p.code IN (
    'payroll:read_all', 'payroll:calculate', 'payroll:approve', 'payroll:lock',
    'payroll:sign_lock', 'payroll:export', 'payroll:export_unc', 'report:payroll_summary'
);

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_LINE_MANAGER'
AND p.code IN (
    'timesheet:confirm_dept', 'report:department', 'approval:delegate'
);

-- ----------------------------------------------------------------------------
-- 8. BỔ SUNG QUYỀN PLATFORM CHO ROLE_SUPER_ADMIN
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT r.id, p.id FROM `system_roles` r CROSS JOIN `permissions` p
WHERE r.role_code = 'ROLE_SUPER_ADMIN'
AND p.code IN (
    'platform:monitoring', 'platform:break_glass'
);

-- ----------------------------------------------------------------------------
-- 9. ĐỒNG BỘ USER_ROLES CHO CÁC TÀI KHOẢN HR_OFFICER NẾU ĐÃ CÓ TRONG USERS
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id, r.id FROM `users` u
JOIN `system_roles` r ON u.tenant_id = r.tenant_id AND r.role_code = 'ROLE_HR_OFFICER'
WHERE u.role = 'ROLE_HR_OFFICER';

INSERT IGNORE INTO `user_roles` (`user_id`, `role_id`)
SELECT u.id, r.id FROM `users` u
JOIN `system_roles` r ON u.tenant_id = r.tenant_id AND r.role_code = 'ROLE_PAYROLL_OFFICER'
WHERE u.role = 'ROLE_PAYROLL_OFFICER';
