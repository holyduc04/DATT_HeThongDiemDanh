-- Company decisions and insurance enrollment have separate authority from salary approval.
INSERT INTO permissions (code, name, module, description) VALUES
 ('allowance:policy_approve', 'Phê duyệt phụ cấp chức danh', 'PAYROLL', 'Ban hành phụ cấp cố định theo chức danh'),
 ('insurance:enrollment_manage', 'Quản lý hồ sơ tham gia bảo hiểm', 'PAYROLL', 'Ghi nhận phân loại hợp đồng để xác định tham gia bảo hiểm'),
 ('insurance:declaration_approve', 'Xác nhận kê khai căn cứ bảo hiểm tháng', 'PAYROLL', 'Xác nhận hồ sơ kê khai căn cứ khi hợp đồng đổi giữa kỳ')
ON DUPLICATE KEY UPDATE name = VALUES(name), description = VALUES(description);

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM system_roles r CROSS JOIN permissions p
WHERE (r.role_code = 'ROLE_EXECUTIVE' AND p.code IN ('allowance:policy_approve','insurance:declaration_approve'))
   OR (r.role_code = 'ROLE_HR_OFFICER' AND p.code = 'insurance:enrollment_manage');

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT rp.role_id, rp.permission_id, 'SCOPE_TENANT'
FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id
WHERE p.code IN ('allowance:policy_approve','insurance:enrollment_manage','insurance:declaration_approve');

INSERT IGNORE INTO permission_grants
  (subject_id, source_id, permission_id, scope_id, status, valid_from)
SELECT ur.user_id, src.id, rpst.permission_id, scope.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles ur
JOIN role_permission_scope_types rpst ON rpst.role_id = ur.role_id
JOIN permissions p ON p.id = rpst.permission_id
JOIN authority_sources src ON src.subject_id = ur.user_id
 AND src.source_type = 'ROLE_APPOINTMENT'
 AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
JOIN authorization_scopes scope ON scope.scope_type = 'SCOPE_TENANT'
 AND scope.target_kind = 'NONE'
WHERE p.code IN ('allowance:policy_approve','insurance:enrollment_manage','insurance:declaration_approve');

CREATE TABLE insurance_monthly_declarations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    payroll_year INT NOT NULL,
    payroll_month INT NOT NULL,
    version_number INT NOT NULL,
    basis_effective_date DATE NOT NULL,
    insurance_basis DECIMAL(15,2) NOT NULL,
    employee_insurance DECIMAL(15,2) NOT NULL,
    employer_insurance DECIMAL(15,2) NOT NULL,
    salary_version_id BIGINT NOT NULL,
    allowance_rule_id BIGINT NOT NULL,
    assignment_version_id BIGINT NOT NULL,
    insurance_rule_id BIGINT NOT NULL,
    branch_wage_rule_id BIGINT NOT NULL,
    insurance_enrollment_id BIGINT NOT NULL,
    declaration_reference VARCHAR(255) NOT NULL,
    approved_by BIGINT NOT NULL,
    approved_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_insurance_declaration_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_ins_decl_salary FOREIGN KEY (salary_version_id) REFERENCES contract_salary_versions(id),
    CONSTRAINT fk_ins_decl_allowance FOREIGN KEY (allowance_rule_id) REFERENCES job_title_allowance_rules(id),
    CONSTRAINT fk_ins_decl_assignment FOREIGN KEY (assignment_version_id) REFERENCES employment_assignment_versions(id),
    CONSTRAINT fk_ins_decl_ins_rule FOREIGN KEY (insurance_rule_id) REFERENCES statutory_insurance_rules(id),
    CONSTRAINT fk_ins_decl_wage_rule FOREIGN KEY (branch_wage_rule_id) REFERENCES branch_wage_rules(id),
    CONSTRAINT fk_ins_decl_enrollment FOREIGN KEY (insurance_enrollment_id) REFERENCES employee_insurance_enrollments(id),
    CONSTRAINT uq_insurance_declaration_version UNIQUE (user_id, payroll_year, payroll_month, version_number),
    CONSTRAINT chk_insurance_declaration_month CHECK (payroll_month BETWEEN 1 AND 12),
    CONSTRAINT chk_insurance_declaration_version CHECK (version_number > 0),
    CONSTRAINT chk_insurance_declaration_basis CHECK (insurance_basis >= 0 AND employee_insurance >= 0 AND employer_insurance >= 0),
    CONSTRAINT chk_insurance_declaration_period CHECK (YEAR(basis_effective_date) = payroll_year AND MONTH(basis_effective_date) = payroll_month),
    INDEX idx_insurance_declaration_period (user_id, payroll_year, payroll_month)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE payroll_lines
  ADD COLUMN insurance_declaration_id BIGINT NULL,
  ADD CONSTRAINT fk_payroll_insurance_declaration
    FOREIGN KEY (insurance_declaration_id) REFERENCES insurance_monthly_declarations(id);
