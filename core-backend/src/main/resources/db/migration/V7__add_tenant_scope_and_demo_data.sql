-- V7: Tenant isolation foundation and deterministic scope fixtures.
-- This migration is intentionally idempotent for seed rows and assumes Flyway
-- runs schema migrations exactly once.

CREATE TABLE IF NOT EXISTS tenants (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_code VARCHAR(50) NOT NULL,
    tenant_name VARCHAR(255) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenants_code (tenant_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO tenants (id, tenant_code, tenant_name, status)
VALUES (1, 'DEMO_ATTENDANCE', 'Doanh nghiệp mẫu chấm công', 'ACTIVE')
ON DUPLICATE KEY UPDATE tenant_name = VALUES(tenant_name), status = VALUES(status);

ALTER TABLE branches ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE departments ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE users ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE shifts ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE attendances ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE leave_requests ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE attendance_corrections ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE shift_change_requests ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE user_shift_schedules ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE business_trip_requests ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE payroll_periods ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE payroll_snapshots ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE payroll_adjustments ADD COLUMN tenant_id BIGINT NULL AFTER id;
ALTER TABLE audit_logs ADD COLUMN tenant_id BIGINT NULL AFTER id;

ALTER TABLE payroll_snapshots ADD COLUMN department_id BIGINT NULL AFTER branch_id;

UPDATE branches SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE departments SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE users SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE shifts SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE attendances SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE leave_requests SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE attendance_corrections SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE shift_change_requests SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE user_shift_schedules SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE business_trip_requests SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE payroll_periods SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE payroll_snapshots SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE payroll_adjustments SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE audit_logs SET tenant_id = 1 WHERE tenant_id IS NULL;

ALTER TABLE branches MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE departments MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE users MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE shifts MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE attendances MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE leave_requests MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE attendance_corrections MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE shift_change_requests MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE user_shift_schedules MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE business_trip_requests MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE payroll_periods MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE payroll_snapshots MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE payroll_adjustments MODIFY tenant_id BIGINT NOT NULL;
ALTER TABLE audit_logs MODIFY tenant_id BIGINT NOT NULL;

ALTER TABLE branches ADD CONSTRAINT fk_branches_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE departments ADD CONSTRAINT fk_departments_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE users ADD CONSTRAINT fk_users_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE shifts ADD CONSTRAINT fk_shifts_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE attendances ADD CONSTRAINT fk_attendances_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE leave_requests ADD CONSTRAINT fk_leave_requests_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE attendance_corrections ADD CONSTRAINT fk_attendance_corrections_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE shift_change_requests ADD CONSTRAINT fk_shift_change_requests_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE user_shift_schedules ADD CONSTRAINT fk_user_shift_schedules_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE business_trip_requests ADD CONSTRAINT fk_business_trip_requests_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE payroll_periods ADD CONSTRAINT fk_payroll_periods_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE payroll_snapshots ADD CONSTRAINT fk_payroll_snapshots_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE payroll_adjustments ADD CONSTRAINT fk_payroll_adjustments_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
ALTER TABLE audit_logs ADD CONSTRAINT fk_audit_logs_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);

CREATE INDEX idx_branches_tenant_parent ON branches (tenant_id, parent_id);
CREATE INDEX idx_branches_tenant_manager ON branches (tenant_id, manager_id);
CREATE INDEX idx_departments_tenant_parent ON departments (tenant_id, parent_id);
CREATE INDEX idx_departments_tenant_manager ON departments (tenant_id, manager_id);
CREATE INDEX idx_users_tenant_department ON users (tenant_id, department_id);
CREATE INDEX idx_users_tenant_branch ON users (tenant_id, branch_id);
CREATE INDEX idx_attendances_tenant_user_date ON attendances (tenant_id, user_id, date);
CREATE INDEX idx_leave_requests_tenant_user ON leave_requests (tenant_id, user_id);
CREATE INDEX idx_corrections_tenant_user ON attendance_corrections (tenant_id, user_id);
CREATE INDEX idx_shift_requests_tenant_user ON shift_change_requests (tenant_id, user_id);
CREATE INDEX idx_schedules_tenant_user_date ON user_shift_schedules (tenant_id, user_id, schedule_date);

-- Add two child departments to make parent-to-child access testable.
INSERT INTO departments (id, tenant_id, department_code, department_name, description, branch_id, parent_id, status)
VALUES
    (10, 1, 'IT_PLATFORM', 'Nhóm Nền tảng Công nghệ', 'Đơn vị con của Phòng Công nghệ Thông tin', 1, 2, 'ACTIVE'),
    (11, 1, 'SALES_HN_TEAM', 'Nhóm Kinh doanh Hà Nội', 'Đơn vị con của Kinh doanh Hà Nội', 4, 5, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    tenant_id = VALUES(tenant_id), parent_id = VALUES(parent_id), branch_id = VALUES(branch_id), status = VALUES(status);

-- Demo password hash is the same hash used by the existing local seed account.
-- Accounts are for local authorization testing only; production credentials must be rotated.
INSERT INTO users (id, tenant_id, employee_code, full_name, email, password, branch_id, department, department_id, role, status, must_change_password, leave_balance, base_salary)
VALUES
    (2, 1, 'CEO001', 'Nguyễn Minh Anh', 'ceo@demo.local', '$2a$10$2x52U4LRFLl.M1v1m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 1, 'Ban Giám đốc', 1, 'ROLE_EXECUTIVE', 'ACTIVE', 0, 12, 50000000),
    (3, 1, 'MGR_HN', 'Trần Quốc Bảo', 'manager.hn@demo.local', '$2a$10$2x52U4LRFLl.M1v1m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 4, 'Phòng Kinh Doanh Hà Nội', 5, 'ROLE_MANAGER', 'ACTIVE', 0, 12, 30000000),
    (4, 1, 'HEAD_IT', 'Lê Thu Hà', 'head.it@demo.local', '$2a$10$2x52U4LRFLl.M1v1m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 1, 'Phòng Công Nghệ Thông Tin', 2, 'ROLE_MANAGER', 'ACTIVE', 0, 12, 28000000),
    (5, 1, 'EMP_IT01', 'Phạm Đức Long', 'employee.it@demo.local', '$2a$10$2x52U4LRFLl.M1v1m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 1, 'Nhóm Nền tảng Công nghệ', 10, 'ROLE_EMPLOYEE', 'ACTIVE', 0, 12, 15000000),
    (6, 1, 'EMP_HN01', 'Vũ Ngọc Mai', 'employee.hn@demo.local', '$2a$10$2x52U4LRFLl.M1v1m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 4, 'Nhóm Kinh doanh Hà Nội', 11, 'ROLE_EMPLOYEE', 'ACTIVE', 0, 12, 14000000),
    (7, 1, 'EMP_DN01', 'Đỗ Hoàng Nam', 'employee.dn@demo.local', '$2a$10$2x52U4LRFLl.M1v1m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6', 2, 'Phòng Kỹ Thuật Đà Nẵng', 6, 'ROLE_EMPLOYEE', 'ACTIVE', 0, 12, 14500000)
ON DUPLICATE KEY UPDATE
    tenant_id = VALUES(tenant_id), branch_id = VALUES(branch_id), department = VALUES(department), department_id = VALUES(department_id), role = VALUES(role), status = VALUES(status);

UPDATE departments SET manager_id = 3 WHERE id = 5 AND tenant_id = 1;
UPDATE departments SET manager_id = 4 WHERE id = 2 AND tenant_id = 1;
UPDATE branches SET manager_id = 3 WHERE id = 4 AND tenant_id = 1;

UPDATE payroll_snapshots ps
JOIN users u ON u.id = ps.user_id
SET ps.department_id = u.department_id
WHERE ps.department_id IS NULL;
