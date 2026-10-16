-- ============================================================================
-- V20: IMPLEMENT AUTHORITY SOURCES, CANONICAL SCOPES AND FINE-GRAINED GRANTS
--      ĐỒNG BỘ TOÀN DIỆN HẠ TẦNG PHÂN QUYỀN THEO MA TRẬN ENTERPRISE V11.1
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. BỔ SUNG ĐẦY ĐỦ CÁC QUYỀN HẠT NHÂN MỚI THEO MA TRẬN V11.1
-- ----------------------------------------------------------------------------
INSERT INTO `permissions` (`code`, `name`, `module`, `description`) VALUES
    -- Phân hệ Cổng Tự Phục Vụ (ESS)
    ('user:read_own', 'Đọc hồ sơ cá nhân', 'USER', 'Xem hồ sơ thông tin của chính mình'),
    ('user:update_contact_own', 'Cập nhật liên hệ cá nhân', 'USER', 'Tự sửa SĐT, địa chỉ tạm trú, avatar cá nhân'),
    ('user:request_info_change', 'Yêu cầu đổi thông tin chính thức', 'USER', 'Yêu cầu đổi CCCD/Email chính thức chờ HR duyệt'),
    ('user:update_bank_own', 'Tự cập nhật STK nhận lương', 'USER', 'Tự đổi số tài khoản nhận lương có freeze period'),
    ('face:register_first', 'Chụp Face ID lần đầu', 'USER', 'Tự chụp khuôn mặt điểm danh lần đầu khi onboarding'),
    ('face:request_reregister', 'Yêu cầu chụp lại Face ID', 'USER', 'Gửi yêu cầu chụp lại dữ liệu khuôn mặt chờ HR duyệt'),
    ('schedule:read_own', 'Xem lịch ca cá nhân', 'SCHEDULE', 'Xem lịch phân ca làm việc của chính mình'),
    ('shift:swap_propose', 'Đề xuất đổi ca', 'SHIFT', 'Đề xuất đổi ca làm việc cho đồng nghiệp'),
    ('shift:swap_accept', 'Chấp thuận đổi ca', 'SHIFT', 'Đồng ý hoặc từ chối yêu cầu đổi ca từ đồng nghiệp'),
    ('leave:submit_own', 'Tự nộp đơn cá nhân', 'LEAVE', 'Tự nộp đơn nghỉ phép, làm thêm giờ, giải trình quên chấm công'),
    ('leave:cancel_own', 'Rút đơn cá nhân', 'LEAVE', 'Rút lại đơn khi cấp trên chưa phê duyệt'),

    -- Phân hệ Cơ Cấu Tổ Chức
    ('org:structure_propose', 'Đề xuất cơ cấu tổ chức', 'ORGANIZATION', 'Lập đề xuất cơ cấu phòng ban, chức danh mới'),
    ('org:structure_approve', 'Phê duyệt cơ cấu tổ chức', 'ORGANIZATION', 'Phê duyệt ban hành cơ cấu tổ chức doanh nghiệp'),
    ('org:device_location_manage', 'Cấu hình vị trí điểm danh', 'ORGANIZATION', 'Cấu hình tọa độ GPS, bán kính Geofence, IP Wifi điểm danh'),

    -- Phân hệ Ca Kíp
    ('shift:policy_propose', 'Đề xuất quy chế ca', 'SHIFT', 'Soạn thảo quy chế ca làm việc mới của doanh nghiệp'),
    ('shift:policy_approve', 'Phê duyệt quy chế ca', 'SHIFT', 'Phê duyệt ban hành quy chế ca làm việc doanh nghiệp'),
    ('shift:swap_approve', 'Phê duyệt đổi ca', 'SHIFT', 'Quản lý hoặc HR phê duyệt yêu cầu đổi ca làm việc'),

    -- Phân hệ Nhân Sự & Lương Hợp Đồng
    ('user:read_core', 'Xem hồ sơ nhân sự cơ bản', 'USER', 'Xem danh sách nhân viên cơ bản không chứa dữ liệu tài chính'),
    ('user:read_bank_details', 'Đọc tài khoản ngân hàng', 'USER', 'Xem số tài khoản và thông tin ngân hàng trong phạm vi được cấp'),
    ('contract:salary_read', 'Xem mức lương thỏa thuận', 'USER', 'Xem mức lương thỏa thuận trong hợp đồng lao động theo phạm vi'),
    ('contract:salary_propose', 'Đề xuất mức lương hợp đồng', 'USER', 'Lập phiếu đề xuất điều chỉnh mức lương hợp đồng lao động'),
    ('salary:change_approve', 'Phê duyệt mức lương hợp đồng', 'USER', 'Phê duyệt mức lương hợp đồng mới (Quy tắc chống duyệt ngược cấp)'),
    ('user:onboard', 'Tiếp nhận nhân sự mới', 'USER', 'Khởi tạo và tiếp nhận hồ sơ nhân sự mới'),
    ('user:profile_update', 'Cập nhật hồ sơ hành chính', 'USER', 'Cập nhật lý lịch, bằng cấp, điều khoản phi tài chính hợp đồng; duyệt đổi CCCD/Email'),
    ('user:reset_pwd_tech', 'Reset mật khẩu kỹ thuật', 'USER', 'Khởi tạo lại mật khẩu ban đầu hỗ trợ người dùng'),
    ('face:verify_manage', 'Xác minh Face ID đăng ký lại', 'USER', 'Xác minh và phê duyệt dữ liệu khuôn mặt đăng ký lại'),

    -- Phân hệ Chấm Công & Bảng Công
    ('attendance:read_scope', 'Xem chấm công theo scope', 'ATTENDANCE', 'Xem dữ liệu chấm công theo phạm vi quản lý được giao'),
    ('timesheet:reject_dept', 'Trả lại bảng công bộ phận', 'ATTENDANCE', 'Trả lại bảng công yêu cầu bộ phận giải trình lại'),

    -- Phân hệ Đơn Từ & Chính Sách Phép
    ('leave:read_scope', 'Xem danh sách đơn theo scope', 'LEAVE', 'Xem danh sách đơn từ trong phạm vi quản lý được giao'),
    ('leave:policy_manage', 'Quản lý chính sách phép', 'LEAVE', 'Cấu hình hạn mức phép năm, loại phép và quy định đơn từ'),

    -- Phân hệ Tiền Lương & Lệnh Chi
    ('timesheet:read_locked', 'Đọc bảng công đã khóa', 'PAYROLL', 'Đọc số liệu công đã khóa làm căn cứ tính lương'),
    ('payroll:verify', 'Kiểm tra bảng lương', 'PAYROLL', 'Checker kiểm tra tính đúng đắn số liệu bảng lương (Maker khác Checker)'),
    ('disbursement:create', 'Lập Lệnh chi ngân hàng', 'PAYROLL', 'Lập Lệnh chi từ bảng lương đã duyệt kiêm xuất file UNC nộp ngân hàng'),
    ('disbursement:sign_approve', 'Ký duyệt Lệnh chi ngân hàng', 'PAYROLL', 'Ký số PKI Lệnh chi ngân hàng theo hạn mức giao dịch'),
    ('payroll:reconcile_paid', 'Đối soát giải ngân ngân hàng', 'PAYROLL', 'Đối soát và xác nhận đã giải ngân xong từ ngân hàng'),
    ('payroll:adjustment_create', 'Tạo đợt chi trả bổ sung', 'PAYROLL', 'Tạo đợt thanh toán bổ sung hoặc điều chỉnh hồi tố độc lập'),

    -- Phân hệ Báo Cáo
    ('report:branch', 'Báo cáo cấp chi nhánh', 'SYSTEM', 'Báo cáo chuyên cần và nhân sự cấp chi nhánh'),

    -- Phân hệ Quản Trị Hệ Thống & Cấp Quyền Đặc Quyền
    ('role:assign_standard', 'Cấp vai trò tiêu chuẩn', 'SYSTEM', 'IT Admin cấp các vai trò tiêu chuẩn căn cứ văn bản bổ nhiệm'),
    ('role:assign_privileged_propose', 'Đề xuất cấp vai trò đặc quyền', 'SYSTEM', 'Lập đề xuất cấp vai trò đặc quyền hoặc mở rộng scope'),
    ('role:assign_privileged_approve', 'Phê duyệt cấp vai trò đặc quyền', 'SYSTEM', 'Ban Giám Đốc phê duyệt cấp vai trò đặc quyền (Cấm tự duyệt)'),
    ('audit:read_tenant', 'Xem nhật ký kiểm toán công ty', 'SYSTEM', 'Đọc nhật ký kiểm toán trong phạm vi tenant'),
    ('audit:read_platform', 'Xem nhật ký kiểm toán nền tảng', 'SYSTEM', 'Đọc nhật ký kiểm toán cấp nền tảng SaaS'),
    ('bank:config_propose', 'Đề xuất cấu hình ngân hàng', 'SYSTEM', 'Đề xuất cấu hình tài khoản trích nợ / API Key ngân hàng'),
    ('bank:config_approve', 'Phê duyệt cấu hình ngân hàng', 'SYSTEM', 'Phê duyệt cấu hình tài khoản trích nợ (Nguyên tắc 4 mắt)')
ON DUPLICATE KEY UPDATE
    `name` = VALUES(`name`),
    `module` = VALUES(`module`),
    `description` = VALUES(`description`);

-- ----------------------------------------------------------------------------
-- 2. TẠO CÁC BẢNG QUẢN TRỊ THẨM QUYỀN NGUỒN GỐC & SCOPE ENGINE
-- ----------------------------------------------------------------------------

-- Bảng lưu trữ nguồn cấp thẩm quyền (Bổ nhiệm, Ủy quyền, Trực tiếp)
CREATE TABLE IF NOT EXISTS `authority_sources` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `tenant_id` BIGINT NULL,
    `subject_id` BIGINT NOT NULL,
    `source_type` VARCHAR(32) NOT NULL, -- ROLE_APPOINTMENT, DELEGATION, DIRECT_GRANT, PLATFORM_BOOTSTRAP
    `role_assignment_ref` VARCHAR(64) NULL,
    `parent_source_id` BIGINT NULL,
    `approval_id` BIGINT NULL,
    `status` VARCHAR(24) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, EXPIRED, REVOKED, SUSPENDED
    `valid_from` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `valid_to` DATETIME NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX `idx_auth_src_subject` (`tenant_id`, `subject_id`, `status`),
    INDEX `idx_auth_src_parent` (`parent_source_id`),
    CONSTRAINT `fk_auth_src_user` FOREIGN KEY (`subject_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Bảng định danh các phạm vi dữ liệu chuẩn (Canonical Scopes)
CREATE TABLE IF NOT EXISTS `authorization_scopes` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `tenant_id` BIGINT NULL,
    `scope_type` VARCHAR(32) NOT NULL, -- SCOPE_SELF, SCOPE_DEPT_DIRECT, SCOPE_UNIT_TREE, SCOPE_ASSIGNED_BRANCH, SCOPE_TENANT, SCOPE_PLATFORM
    `target_kind` VARCHAR(32) NOT NULL DEFAULT 'NONE', -- NONE, DEPARTMENT, BRANCH
    `branch_id` BIGINT NULL,
    `department_id` BIGINT NULL,
    `target_key` VARCHAR(64) NOT NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uq_auth_scope_tenant_type_key` (`tenant_id`, `scope_type`, `target_key`),
    INDEX `idx_auth_scope_lookup` (`tenant_id`, `scope_type`, `department_id`, `branch_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Bảng phân quyền hạt nhân theo nguồn và phạm vi (Permission Grants)
CREATE TABLE IF NOT EXISTS `permission_grants` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `tenant_id` BIGINT NULL,
    `subject_id` BIGINT NOT NULL,
    `source_id` BIGINT NOT NULL,
    `permission_id` BIGINT NOT NULL,
    `scope_id` BIGINT NOT NULL,
    `status` VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    `valid_from` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `valid_to` DATETIME NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uq_perm_grant_src_perm_scope` (`source_id`, `permission_id`, `scope_id`),
    INDEX `idx_perm_grant_eval` (`tenant_id`, `subject_id`, `status`),
    CONSTRAINT `fk_perm_grant_source` FOREIGN KEY (`source_id`) REFERENCES `authority_sources` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_perm_grant_perm` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_perm_grant_scope` FOREIGN KEY (`scope_id`) REFERENCES `authorization_scopes` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Bảng yêu cầu phê duyệt cấp vai trò đặc quyền (Privileged Role Approval Requests)
CREATE TABLE IF NOT EXISTS `permission_approval_requests` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `tenant_id` BIGINT NOT NULL,
    `requester_id` BIGINT NOT NULL,
    `beneficiary_id` BIGINT NOT NULL,
    `proposed_role` VARCHAR(64) NOT NULL,
    `target_scope_type` VARCHAR(32) NOT NULL,
    `target_scope_id` BIGINT NULL,
    `requested_actions` TEXT NOT NULL,
    `reason` VARCHAR(500) NOT NULL,
    `status` VARCHAR(24) NOT NULL DEFAULT 'SUBMITTED', -- SUBMITTED, APPROVED, REJECTED, PROVISIONED
    `approver_id` BIGINT NULL,
    `decision_at` DATETIME NULL,
    `rejection_reason` VARCHAR(500) NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX `idx_perm_req_tenant_status` (`tenant_id`, `status`),
    CONSTRAINT `fk_perm_req_requester` FOREIGN KEY (`requester_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_perm_req_beneficiary` FOREIGN KEY (`beneficiary_id`) REFERENCES `users` (`id`) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ----------------------------------------------------------------------------
-- 3. KHỞI TẠO CÁC CANONICAL SCOPES MẶC ĐỊNH
-- ----------------------------------------------------------------------------

-- Scope cấp Platform
INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `target_key`)
VALUES (NULL, 'SCOPE_PLATFORM', 'NONE', 'PLATFORM');

-- Scope SELF và TENANT cho mọi tenant hiện có
INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `target_key`)
SELECT t.id, 'SCOPE_SELF', 'NONE', 'SELF' FROM `tenants` t;

INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `target_key`)
SELECT t.id, 'SCOPE_TENANT', 'NONE', 'TENANT' FROM `tenants` t;

-- Scope DEPT_DIRECT và UNIT_TREE cho các phòng ban hiện có
INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `department_id`, `target_key`)
SELECT d.tenant_id, 'SCOPE_DEPT_DIRECT', 'DEPARTMENT', d.id, CONCAT('DEPARTMENT:', d.id)
FROM `departments` d
WHERE d.tenant_id IS NOT NULL;

INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `department_id`, `target_key`)
SELECT d.tenant_id, 'SCOPE_UNIT_TREE', 'DEPARTMENT', d.id, CONCAT('DEPARTMENT_TREE:', d.id)
FROM `departments` d
WHERE d.tenant_id IS NOT NULL;

-- Scope ASSIGNED_BRANCH cho các chi nhánh hiện có
INSERT IGNORE INTO `authorization_scopes` (`tenant_id`, `scope_type`, `target_kind`, `branch_id`, `target_key`)
SELECT b.tenant_id, 'SCOPE_ASSIGNED_BRANCH', 'BRANCH', b.id, CONCAT('BRANCH:', b.id)
FROM `branches` b
WHERE b.tenant_id IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 4. CẬP NHẬT MAPPING QUYỀN MẶC ĐỊNH CHO SYSTEM ROLES THEO MATRIX V11.1
-- ----------------------------------------------------------------------------

-- A. ROLE_HR_OFFICER: Đầy đủ quyền quản trị nhân sự, ca kíp, đơn từ, bảng công và báo cáo điều hành
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_HR_OFFICER'
  AND p.code IN (
      'user:read', 'user:read_core', 'user:create', 'user:update', 'user:lock', 'user:delete', 'user:reset_password', 'user:reset_pwd_tech', 'user:import', 'user:onboard', 'user:profile_update', 'face:manage', 'face:verify_manage',
      'contract:salary_read', 'contract:salary_propose',
      'org:read', 'org:write', 'org:structure_propose',
      'shift:read', 'shift:write', 'shift:policy_propose', 'shift:swap_approve',
      'schedule:read', 'schedule:assign',
      'attendance:read', 'attendance:read_all', 'attendance:read_scope', 'attendance:approve_remote', 'attendance:export',
      'timesheet:lock_company', 'timesheet:unlock', 'timesheet:reject_dept',
      'leave:read', 'leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'correction:approve', 'approval:delegate', 'holiday:manage', 'leave:policy_manage',
      'report:executive', 'report:branch', 'report:export',
      'role:assign_privileged_propose',
      -- ESS
      'attendance:checkin', 'attendance:read_own', 'leave:submit', 'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'correction:submit', 'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:request_info_change', 'user:update_bank_own', 'user:read_bank_details', 'face:register_first', 'face:request_reregister', 'schedule:read_own', 'shift:swap_propose', 'shift:swap_accept'
  );

-- B. ROLE_PAYROLL_OFFICER: Đầy đủ quyền tính lương, thẩm tra (Lead), lập lệnh chi, xuất UNC, đối soát
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_PAYROLL_OFFICER'
  AND p.code IN (
      'payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:reject', 'payroll:export', 'payroll:export_unc', 'payroll:confirm_paid', 'payroll:dispute_handle', 'payroll:reconcile_paid', 'payroll:adjustment_create',
      'disbursement:create',
      'timesheet:lock_company', 'timesheet:read_locked',
      'contract:salary_read', 'user:read', 'user:read_core', 'user:read_bank_details',
      'attendance:read_all', 'leave:read_all', 'schedule:read', 'org:read', 'report:payroll_summary',
      'bank:config_propose',
      -- ESS
      'attendance:checkin', 'attendance:read_own', 'leave:submit', 'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'correction:submit', 'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:request_info_change', 'user:update_bank_own', 'face:register_first', 'face:request_reregister', 'schedule:read_own', 'shift:swap_propose', 'shift:swap_accept'
  );

-- C. ROLE_EXECUTIVE: Ban Giám Đốc phê duyệt chiến lược, bảng lương, ký số lệnh chi, phê duyệt đặc quyền
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_EXECUTIVE'
  AND p.code IN (
      'org:read', 'org:structure_approve',
      'shift:read', 'shift:policy_approve',
      'schedule:read',
      'user:read', 'user:read_core', 'user:read_bank_details', 'contract:salary_read', 'salary:change_approve',
      'attendance:read_all', 'attendance:read_scope', 'timesheet:unlock',
      'leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'correction:approve', 'approval:delegate', 'leave:policy_manage',
      'payroll:read_all', 'payroll:approve', 'payroll:reject', 'payroll:sign_lock', 'payroll:reopen', 'payroll:export', 'payroll:export_unc', 'payroll:reconcile_paid',
      'disbursement:sign_approve',
      'report:executive', 'report:payroll_summary', 'report:export',
      'audit:read', 'audit:read_tenant',
      'role:assign_privileged_approve', 'bank:config_approve',
      -- ESS
      'attendance:checkin', 'attendance:read_own', 'leave:submit', 'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'correction:submit', 'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:request_info_change', 'user:update_bank_own', 'face:register_first', 'face:request_reregister', 'schedule:read_own', 'shift:swap_propose', 'shift:swap_accept'
  );

-- D. ROLE_ADMIN: Quản trị kỹ thuật, tọa độ Geofence, cấp role tiêu chuẩn, audit log (Bị loại khỏi report:executive và payroll)
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_ADMIN'
  AND p.code IN (
      'user:read', 'user:read_core', 'user:lock', 'user:reset_password', 'user:reset_pwd_tech',
      'org:read', 'org:device_location_manage',
      'shift:read', 'schedule:read',
      'attendance:read', 'attendance:export',
      'system:config', 'role:manage', 'role:assign_standard', 'role:assign_privileged_propose',
      'bank:config', 'bank:config_propose',
      'audit:read', 'audit:read_tenant', 'report:export',
      -- ESS
      'attendance:checkin', 'attendance:read_own', 'leave:submit', 'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'correction:submit', 'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:request_info_change', 'user:update_bank_own', 'user:read_bank_details', 'face:register_first', 'face:request_reregister', 'schedule:read_own', 'shift:swap_propose', 'shift:swap_accept'
  );

-- E. ROLE_LINE_MANAGER (Quản lý phòng ban): Quản lý ca kíp, đơn từ và xác nhận công cấp phòng ban
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code IN ('ROLE_LINE_MANAGER', 'ROLE_MANAGER')
  AND p.code IN (
      'user:read', 'user:read_core',
      'org:read', 'shift:read', 'schedule:read', 'schedule:assign', 'shift:swap_approve',
      'attendance:checkin', 'attendance:read_own', 'attendance:read_dept', 'attendance:read_scope', 'attendance:approve_remote',
      'timesheet:confirm_dept',
      'leave:submit', 'leave:submit_own', 'leave:read_own', 'leave:cancel_own', 'leave:read_scope', 'leave:approve', 'leave:approve_ot',
      'correction:submit', 'correction:approve', 'approval:delegate',
      'report:department', 'report:export',
      'audit:read_tenant',
      -- ESS
      'payroll:read_own', 'user:read_own', 'user:update_contact_own', 'user:request_info_change', 'user:update_bank_own', 'user:read_bank_details', 'face:register_first', 'face:request_reregister', 'schedule:read_own', 'shift:swap_propose', 'shift:swap_accept'
  );

-- F. ROLE_EMPLOYEE (Nhân viên thông thường)
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_EMPLOYEE'
  AND p.code IN (
      'attendance:checkin', 'attendance:read_own',
      'leave:submit', 'leave:submit_own', 'leave:read_own', 'leave:cancel_own',
      'correction:submit',
      'shift:read', 'schedule:read', 'schedule:read_own', 'shift:swap_propose', 'shift:swap_accept',
      'payroll:read_own',
      'user:read_own', 'user:update_contact_own', 'user:request_info_change', 'user:update_bank_own', 'user:read_bank_details', 'face:register_first', 'face:request_reregister'
  );

-- G. ROLE_SUPER_ADMIN (Quản trị viên nền tảng SaaS)
INSERT IGNORE INTO `role_permissions` (`role_id`, `permission_id`)
SELECT sr.id, p.id
FROM `system_roles` sr
CROSS JOIN `permissions` p
WHERE sr.role_code = 'ROLE_SUPER_ADMIN'
  AND p.code IN (
      'tenant:create', 'tenant:read_all', 'tenant:update', 'tenant:update_status', 'tenant:assign_admin',
      'audit:read', 'audit:read_platform', 'system:config', 'platform:monitoring', 'platform:break_glass'
  );
