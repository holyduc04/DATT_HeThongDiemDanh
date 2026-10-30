-- V74: Chuẩn hóa mô hình phân cấp 4 chức danh, sửa lỗi encoding tiếng Việt và bổ sung phòng ban mẫu cho Chi nhánh Hà Nội
-- Kế thừa 100% Base Permissions cho tất cả các chức danh

SET NAMES utf8mb4;

-- 1. Chuyển collation sang utf8mb4_unicode_ci cho các bảng cốt lõi
ALTER TABLE branches CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE departments CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE job_titles CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE users CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE permissions CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE system_roles CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- 2. Cập nhật bảng branches chuẩn tiếng Việt có dấu
UPDATE branches SET branch_name = 'Trụ sở chính', address = 'Tầng 10, Tòa nhà Keangnam Landmark 72, Nam Từ Liêm, Hà Nội' WHERE branch_code = 'TSC';
UPDATE branches SET branch_name = 'Chi nhánh Hà Nội', address = 'Số 1 Đại Cồ Việt, Hai Bà Trưng, Hà Nội' WHERE branch_code = 'CNHN';

-- 3. Cập nhật bảng departments chuẩn tiếng Việt có dấu
UPDATE departments SET department_name = 'Ban Giám đốc' WHERE department_code = 'HN-BGD';
UPDATE departments SET department_name = 'Phòng Nhân sự' WHERE department_code = 'HN-HR';
UPDATE departments SET department_name = 'Phòng Kế toán - Tài chính' WHERE department_code = 'HN-ACC';
UPDATE departments SET department_name = 'Phòng Kinh doanh' WHERE department_code = 'HN-SALES';

-- 4. Thêm 2 phòng ban mẫu trực thuộc Chi nhánh Hà Nội (branch_id = 4)
INSERT INTO departments (department_code, department_name, description, branch_id, status)
VALUES 
('HN-OPS', 'Phòng Vận hành & Kinh doanh', 'Phòng ban vận hành kinh doanh trực thuộc Chi nhánh Hà Nội', 4, 'ACTIVE'),
('HN-TECH', 'Phòng Kỹ thuật & Triển khai', 'Phòng ban kỹ thuật triển khai trực thuộc Chi nhánh Hà Nội', 4, 'ACTIVE')
ON DUPLICATE KEY UPDATE 
department_name = VALUES(department_name),
branch_id = VALUES(branch_id),
status = 'ACTIVE';

-- 5. Chuẩn hóa bảng job_titles đúng 4 chức danh cốt lõi theo mô hình phân cấp
-- DIRECTOR (Level 3, ROLE_EXECUTIVE) - Lãnh đạo cao nhất đơn vị, quản lý Trưởng phòng, không cần phòng ban
UPDATE job_titles 
SET title_code = 'DIRECTOR', 
    title_name = 'Giám đốc', 
    level = 3, 
    default_role = 'ROLE_EXECUTIVE', 
    status = 'ACTIVE',
    description = 'Lãnh đạo cao nhất đơn vị điều hành'
WHERE id = 1 OR title_code = 'CEO' OR title_code = 'DIRECTOR';

-- DEPT_HEAD (Level 2, ROLE_MANAGER) - Quản lý phòng ban, quản lý cả Nhân viên và Chuyên viên
UPDATE job_titles 
SET title_code = 'DEPT_HEAD', 
    title_name = 'Trưởng phòng', 
    level = 2, 
    default_role = 'ROLE_MANAGER', 
    status = 'ACTIVE',
    description = 'Quản lý toàn bộ phòng ban chuyên môn'
WHERE title_code = 'DEPT_HEAD';

-- OFFICIAL_STAFF (Level 1, ROLE_EMPLOYEE) - Nhân viên tác nghiệp
UPDATE job_titles 
SET title_code = 'OFFICIAL_STAFF', 
    title_name = 'Nhân viên', 
    level = 1, 
    default_role = 'ROLE_EMPLOYEE', 
    status = 'ACTIVE',
    description = 'Nhân sự thực thi tác nghiệp'
WHERE title_code = 'OFFICIAL_STAFF';

-- SPECIALIST (Level 1, ROLE_EMPLOYEE) - Chuyên viên chuyên môn
INSERT INTO job_titles (title_code, title_name, level, default_role, status, description)
VALUES ('SPECIALIST', 'Chuyên viên', 1, 'ROLE_EMPLOYEE', 'ACTIVE', 'Nhân sự chuyên môn nghiệp vụ')
ON DUPLICATE KEY UPDATE 
title_name = 'Chuyên viên',
level = 1,
default_role = 'ROLE_EMPLOYEE',
status = 'ACTIVE';

-- Đặt các chức danh phụ khác thành INACTIVE để dropdown chỉ nạp 4 chức danh phân cấp chuẩn
UPDATE job_titles 
SET status = 'INACTIVE' 
WHERE title_code NOT IN ('DIRECTOR', 'DEPT_HEAD', 'SPECIALIST', 'OFFICIAL_STAFF');

-- Cập nhật font tiếng Việt cho các chức danh còn lại để không còn lỗi dấu hỏi chấm
UPDATE job_titles SET title_name = 'Quản trị viên Hệ thống (IT Admin)' WHERE title_code = 'SYS_ADMIN';
UPDATE job_titles SET title_name = 'Kế toán trưởng' WHERE title_code = 'CHIEF_ACCOUNTANT';
UPDATE job_titles SET title_name = 'Chuyên viên Tiền lương & Phúc lợi (C&B)' WHERE title_code = 'PAYROLL_SPECIALIST';
UPDATE job_titles SET title_name = 'Chuyên viên Nhân sự & Phân ca' WHERE title_code = 'HR_OFFICER';

-- 6. Cập nhật font tiếng Việt chuẩn cho bảng users
UPDATE users SET full_name = 'Phạm Quốc Dũng' WHERE id = 1;
UPDATE users SET full_name = 'Nguyễn Minh Anh', department_id = NULL, department = NULL WHERE id = 2;
UPDATE users SET full_name = 'Trần Quốc Bảo' WHERE id = 3;
UPDATE users SET full_name = 'Vũ Ngọc Mai' WHERE id = 6;
UPDATE users SET full_name = 'Nguyễn Văn Tuấn' WHERE id = 10;
UPDATE users SET full_name = 'Trần Thị Mai' WHERE id = 11;
UPDATE users SET full_name = 'Đặng Hồng Nhung' WHERE id = 19;

-- Cập nhật bảng system_roles tên chuẩn tiếng Việt
UPDATE system_roles SET role_name = 'Quản trị viên Hệ thống (IT Admin)' WHERE role_code = 'ROLE_ADMIN';
UPDATE system_roles SET role_name = 'Ban Lãnh đạo (Executive/Director)' WHERE role_code = 'ROLE_EXECUTIVE';
UPDATE system_roles SET role_name = 'Quản lý Đơn vị (Line Manager)' WHERE role_code = 'ROLE_LINE_MANAGER';
UPDATE system_roles SET role_name = 'Chuyên viên Tiền lương (C&B/Payroll)' WHERE role_code = 'ROLE_PAYROLL_OFFICER';
UPDATE system_roles SET role_name = 'Nhân viên Tiêu chuẩn (Employee)' WHERE role_code = 'ROLE_EMPLOYEE';
UPDATE system_roles SET role_name = 'Chuyên viên Nhân sự (HR Officer)' WHERE role_code = 'ROLE_HR_OFFICER';

-- 7. Bổ sung INTERN vào employment_status của bảng employment_profiles
ALTER TABLE employment_profiles MODIFY COLUMN employment_status ENUM('ACTIVE','PROBATION','INTERN','SUSPENDED','TERMINATED') NOT NULL DEFAULT 'ACTIVE';

-- 8. Kế thừa toàn bộ BASE PERMISSIONS cho 100% chức danh (DIRECTOR, DEPT_HEAD, SPECIALIST, OFFICIAL_STAFF)
-- Base Permissions (Tự phục vụ cá nhân):
-- Chấm công: attendance:checkin, attendance:read_own
-- Đơn từ: leave:submit_own, leave:read_own, leave:cancel_own, leave:submit
-- Giải trình: correction:submit
-- Lịch ca & Phiếu lương: schedule:read_own, schedule:read, payroll:read_own
-- Hồ sơ: user:read_own, user:update_contact_own, user:update_bank_own
-- Khuôn mặt Face ID: face:register_first, face:request_reregister
-- Ca kíp: shift:read
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE jt.title_code IN ('DIRECTOR', 'DEPT_HEAD', 'SPECIALIST', 'OFFICIAL_STAFF')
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

-- Thêm quyền chuyên môn / đổi ca / tạm ứng cho SPECIALIST & OFFICIAL_STAFF (Level 1)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE jt.title_code IN ('SPECIALIST', 'OFFICIAL_STAFF')
  AND p.code IN (
      'shift:swap_propose', 'shift:swap_accept',
      'salary-advance:submit_own'
  );

-- Thêm quyền quản lý phòng ban cho DEPT_HEAD (Level 2)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE jt.title_code = 'DEPT_HEAD'
  AND p.code IN (
      'attendance:read_dept', 'attendance:read_scope', 'attendance:approve_remote', 'attendance:manual_checkout',
      'leave:read_scope', 'leave:approve', 'leave:approve_ot',
      'correction:approve',
      'schedule:assign',
      'shift:swap_approve', 'shift:swap_propose', 'shift:swap_accept',
      'user:read', 'user:read_core',
      'timesheet:confirm_dept',
      'report:department', 'report:export',
      'salary-advance:submit_own'
  );

-- Thêm quyền lãnh đạo toàn công ty cho DIRECTOR (Level 3)
INSERT IGNORE INTO `job_title_permissions` (`job_title_id`, `permission_id`)
SELECT jt.id, p.id
FROM `job_titles` jt
CROSS JOIN `permissions` p
WHERE jt.title_code = 'DIRECTOR'
  AND p.code IN (
      'attendance:read_all', 'attendance:read_scope',
      'leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'leave:policy_manage',
      'correction:approve',
      'schedule:assign',
      'timesheet:unlock',
      'payroll:read_all', 'payroll:approve', 'payroll:lock', 'payroll:export', 'payroll:export_unc',
      'payroll:reconcile_paid', 'payroll:reject', 'payroll:reopen', 'payroll:sign_lock',
      'salary-advance:read', 'salary-advance:policy_manage', 'salary-advance:submit_own',
      'salary:change_approve', 'allowance:policy_approve', 'insurance:declaration_approve',
      'audit:read', 'audit:read_tenant',
      'report:executive', 'report:payroll_summary', 'report:export',
      'org:read', 'org:structure_approve',
      'user:read', 'user:read_core'
  );

-- 9. Đồng bộ quyền vai trò (role_permissions) và phạm vi (role_permission_scope_types)
-- Đảm bảo ROLE_EMPLOYEE, ROLE_LINE_MANAGER, ROLE_EXECUTIVE sở hữu trọn vẹn Base Permissions
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_EMPLOYEE', 'ROLE_LINE_MANAGER', 'ROLE_EXECUTIVE')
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

INSERT IGNORE INTO `role_permission_scope_types` (`role_id`, `permission_id`, `scope_type`)
SELECT sr.id, p.id, 'SCOPE_SELF'
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_EMPLOYEE', 'ROLE_LINE_MANAGER', 'ROLE_EXECUTIVE')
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
