-- V75: Kế thừa 100% Base Permissions cho tất cả các vai trò, chức danh và người dùng
-- Đồng bộ chuẩn Unicode tiếng Việt cho permissions

SET NAMES utf8mb4;

-- 1. Chuẩn hóa tên tiếng Việt có dấu cho bảng permissions
UPDATE permissions SET name = 'Điểm danh cá nhân' WHERE code = 'attendance:checkin';
UPDATE permissions SET name = 'Xem chấm công cá nhân' WHERE code = 'attendance:read_own';
UPDATE permissions SET name = 'Tạo giải trình chấm công' WHERE code = 'correction:submit';
UPDATE permissions SET name = 'Chụp Face ID lần đầu' WHERE code = 'face:register_first';
UPDATE permissions SET name = 'Yêu cầu chụp lại Face ID' WHERE code = 'face:request_reregister';
UPDATE permissions SET name = 'Rút đơn cá nhân' WHERE code = 'leave:cancel_own';
UPDATE permissions SET name = 'Xem đơn cá nhân' WHERE code = 'leave:read_own';
UPDATE permissions SET name = 'Tạo đơn xin nghỉ/OT' WHERE code = 'leave:submit';
UPDATE permissions SET name = 'Tự nộp đơn cá nhân' WHERE code = 'leave:submit_own';
UPDATE permissions SET name = 'Xem phiếu lương cá nhân' WHERE code = 'payroll:read_own';
UPDATE permissions SET name = 'Xem lịch phân ca' WHERE code = 'schedule:read';
UPDATE permissions SET name = 'Xem lịch ca cá nhân' WHERE code = 'schedule:read_own';
UPDATE permissions SET name = 'Xem danh mục ca làm việc' WHERE code = 'shift:read';
UPDATE permissions SET name = 'Đọc hồ sơ cá nhân' WHERE code = 'user:read_own';
UPDATE permissions SET name = 'Tự cập nhật STK nhận lương' WHERE code = 'user:update_bank_own';
UPDATE permissions SET name = 'Cập nhật liên hệ cá nhân' WHERE code = 'user:update_contact_own';

-- 2. Đảm bảo toàn bộ 100% System Roles kế thừa trọn vẹn Base Permissions
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN (
    'ROLE_ADMIN',
    'ROLE_EXECUTIVE',
    'ROLE_LINE_MANAGER',
    'ROLE_EMPLOYEE',
    'ROLE_HR_OFFICER',
    'ROLE_PAYROLL_OFFICER'
)
AND p.code IN (
    'attendance:checkin', 'attendance:read_own',
    'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
    'correction:submit',
    'schedule:read_own', 'schedule:read',
    'payroll:read_own',
    'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
    'face:register_first', 'face:request_reregister',
    'shift:read'
);

-- 3. Cấu hình phạm vi SCOPE_SELF cho toàn bộ Base Permissions của 100% System Roles
INSERT IGNORE INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_SELF'
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN (
    'ROLE_ADMIN',
    'ROLE_EXECUTIVE',
    'ROLE_LINE_MANAGER',
    'ROLE_EMPLOYEE',
    'ROLE_HR_OFFICER',
    'ROLE_PAYROLL_OFFICER'
)
AND p.code IN (
    'attendance:checkin', 'attendance:read_own',
    'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
    'correction:submit',
    'schedule:read_own', 'schedule:read',
    'payroll:read_own',
    'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
    'face:register_first', 'face:request_reregister',
    'shift:read'
)
ON DUPLICATE KEY UPDATE scope_type = 'SCOPE_SELF';

-- 4. Đảm bảo toàn bộ 100% Job Titles kế thừa trọn vẹn Base Permissions
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE p.code IN (
    'attendance:checkin', 'attendance:read_own',
    'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
    'correction:submit',
    'schedule:read_own', 'schedule:read',
    'payroll:read_own',
    'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
    'face:register_first', 'face:request_reregister',
    'shift:read'
);

-- 5. Đồng bộ Authority Source cho người dùng
INSERT INTO `authority_sources` (`subject_id`, `source_type`, `role_assignment_ref`, `status`, `valid_from`)
SELECT u.id, 'ROLE_APPOINTMENT', CONCAT('ROLE_ASSIGNMENT:', u.id, ':', sr.id), 'ACTIVE', CURRENT_TIMESTAMP
FROM `users` u
JOIN `user_roles` ur ON ur.user_id = u.id
JOIN `system_roles` sr ON sr.id = ur.role_id
LEFT JOIN `authority_sources` existing
  ON existing.subject_id = u.id
 AND existing.source_type = 'ROLE_APPOINTMENT'
 AND existing.status = 'ACTIVE'
WHERE existing.id IS NULL
ON DUPLICATE KEY UPDATE status = 'ACTIVE';

-- 6. Cấp phát trực tiếp 100% Base Permissions với SCOPE_SELF vào permission_grants cho toàn bộ người dùng
INSERT IGNORE INTO `permission_grants` (
    `subject_id`, `source_id`, `permission_id`, `scope_id`, `status`, `valid_from`
)
SELECT u.id, src.id, p.id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM `users` u
JOIN `authority_sources` src
  ON src.subject_id = u.id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.status = 'ACTIVE'
CROSS JOIN `permissions` p
JOIN `authorization_scopes` scope
  ON scope.scope_type = 'SCOPE_SELF'
 AND scope.target_key = 'SELF'
WHERE p.code IN (
    'attendance:checkin', 'attendance:read_own',
    'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
    'correction:submit',
    'schedule:read_own', 'schedule:read',
    'payroll:read_own',
    'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
    'face:register_first', 'face:request_reregister',
    'shift:read'
)
ON DUPLICATE KEY UPDATE status = 'ACTIVE', valid_to = NULL;
