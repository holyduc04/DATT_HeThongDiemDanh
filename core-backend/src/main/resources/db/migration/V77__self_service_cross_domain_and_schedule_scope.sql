-- V77: Bổ sung quyền lợi cá nhân xuyên miền (Self-Service Cross-Domain) và khóa quyền xem lịch ca phòng ban (schedule:read) chỉ cho Trưởng phòng trở lên

SET NAMES utf8mb4;

-- 1. Khai báo bổ sung các quyền lợi cá nhân xuyên miền vào bảng permissions
INSERT INTO `permissions` (`code`, `name`, `module`, `description`)
VALUES
('compensation:read_own', 'Xem lương hợp đồng và phụ cấp cá nhân', 'PAYROLL', 'Cho phép mọi nhân viên xem quyết định lương cơ bản và phụ cấp của chính mình'),
('insurance:read_own', 'Xem chế độ bảo hiểm cá nhân', 'PAYROLL', 'Cho phép mọi nhân viên xem lịch sử và trạng thái tham gia BHXH, BHYT, BHTN của chính mình'),
('salary-advance:read_own', 'Xem lịch sử tạm ứng lương cá nhân', 'PAYROLL', 'Cho phép mọi nhân viên xem danh sách yêu cầu tạm ứng và trạng thái giải ngân của chính mình'),
('policy:read', 'Xem chính sách phúc lợi & quy chế chung', 'SYSTEM', 'Cho phép mọi nhân viên xem chính sách phép, làm thêm giờ, quy chế lương và tạm ứng chung')
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `module` = VALUES(`module`),
    `description` = VALUES(`description`);

-- 2. Thu hồi quyền xem lịch ca của cả phòng (schedule:read) khỏi các chức danh và vai trò cấp Nhân viên / Chuyên viên
DELETE jtp FROM `job_title_permissions` jtp
JOIN `job_titles` jt ON jt.id = jtp.job_title_id
JOIN `permissions` p ON p.id = jtp.permission_id
WHERE p.code = 'schedule:read'
  AND jt.title_code IN ('SPECIALIST', 'OFFICIAL_STAFF');

DELETE rp FROM `role_permissions` rp
JOIN `system_roles` sr ON sr.id = rp.role_id
JOIN `permissions` p ON p.id = rp.permission_id
WHERE p.code = 'schedule:read'
  AND sr.role_code IN ('ROLE_EMPLOYEE', 'ROLE_STAFF', 'ROLE_SPECIALIST', 'ROLE_PAYROLL_OFFICER', 'ROLE_HR_OFFICER', 'ROLE_HR_PAYROLL');

DELETE rpst FROM `role_permission_scope_types` rpst
JOIN `system_roles` sr ON sr.id = rpst.role_id
JOIN `permissions` p ON p.id = rpst.permission_id
WHERE p.code = 'schedule:read'
  AND sr.role_code IN ('ROLE_EMPLOYEE', 'ROLE_STAFF', 'ROLE_SPECIALIST', 'ROLE_PAYROLL_OFFICER', 'ROLE_HR_OFFICER', 'ROLE_HR_PAYROLL');

-- Thu hồi permission_grants của schedule:read đối với các tài khoản không phải Trưởng phòng / Giám đốc / Tổng Giám đốc
UPDATE `permission_grants` pg
JOIN `permissions` p ON p.id = pg.permission_id
JOIN `users` u ON u.id = pg.subject_id
LEFT JOIN `job_titles` jt ON jt.id = u.job_title_id
SET pg.status = 'REVOKED'
WHERE p.code = 'schedule:read'
  AND COALESCE(jt.title_code, '') NOT IN ('CEO', 'DIRECTOR', 'DEPT_HEAD')
  AND COALESCE(u.role, '') NOT IN ('ROLE_DIRECTOR', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_ADMIN');

-- 3. Đảm bảo Trưởng phòng (DEPT_HEAD) và Giám đốc (DIRECTOR, CEO) có quyền xem lịch ca của phòng/đơn vị mình (schedule:read)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE jt.title_code IN ('CEO', 'DIRECTOR', 'DEPT_HEAD')
  AND p.code = 'schedule:read';

INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_EXECUTIVE', 'ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER')
  AND p.code = 'schedule:read';

INSERT INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id,
       CASE
           WHEN sr.role_code IN ('ROLE_EXECUTIVE') THEN 'SCOPE_TENANT'
           WHEN sr.role_code IN ('ROLE_DIRECTOR') THEN 'SCOPE_ASSIGNED_BRANCH'
           ELSE 'SCOPE_DEPT_DIRECT'
       END
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_EXECUTIVE', 'ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER')
  AND p.code = 'schedule:read'
ON DUPLICATE KEY UPDATE `scope_type` = VALUES(`scope_type`);

-- 4. Kế thừa 100% Quyền lợi cá nhân xuyên miền (Self-Service Cross-Domain, KHÔNG gồm schedule:read) cho mọi chức danh
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE jt.title_code IN ('CEO', 'DIRECTOR', 'DEPT_HEAD', 'SPECIALIST', 'OFFICIAL_STAFF')
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
      'correction:submit',
      'schedule:read_own',
      'payroll:read_own', 'compensation:read_own', 'insurance:read_own',
      'salary-advance:read_own', 'salary-advance:submit_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read', 'shift:swap_propose', 'shift:swap_accept',
      'policy:read'
  );

-- 5. Kế thừa 100% Quyền lợi cá nhân xuyên miền cho mọi vai trò hệ thống
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN (
    'ROLE_EXECUTIVE', 'ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER',
    'ROLE_SPECIALIST', 'ROLE_STAFF', 'ROLE_HR_OFFICER', 'ROLE_PAYROLL_OFFICER',
    'ROLE_HR_PAYROLL', 'ROLE_EMPLOYEE', 'ROLE_ADMIN'
)
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
      'correction:submit',
      'schedule:read_own',
      'payroll:read_own', 'compensation:read_own', 'insurance:read_own',
      'salary-advance:read_own', 'salary-advance:submit_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read', 'shift:swap_propose', 'shift:swap_accept',
      'policy:read'
  );

INSERT INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_SELF'
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN (
    'ROLE_EXECUTIVE', 'ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER',
    'ROLE_SPECIALIST', 'ROLE_STAFF', 'ROLE_HR_OFFICER', 'ROLE_PAYROLL_OFFICER',
    'ROLE_HR_PAYROLL', 'ROLE_EMPLOYEE', 'ROLE_ADMIN'
)
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:submit',
      'correction:submit',
      'schedule:read_own',
      'payroll:read_own', 'compensation:read_own', 'insurance:read_own',
      'salary-advance:read_own', 'salary-advance:submit_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read', 'shift:swap_propose', 'shift:swap_accept',
      'policy:read'
  )
ON DUPLICATE KEY UPDATE `scope_type` = 'SCOPE_SELF';

-- 6. Đồng bộ permission_grants (SCOPE_SELF) các quyền cá nhân mới cho toàn bộ người dùng đang hoạt động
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
      'schedule:read_own',
      'payroll:read_own', 'compensation:read_own', 'insurance:read_own',
      'salary-advance:read_own', 'salary-advance:submit_own',
      'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
      'face:register_first', 'face:request_reregister',
      'shift:read', 'shift:swap_propose', 'shift:swap_accept',
      'policy:read'
);
