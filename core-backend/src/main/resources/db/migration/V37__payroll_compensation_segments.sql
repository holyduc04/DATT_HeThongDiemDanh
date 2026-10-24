-- Snapshot the policy source and earned pay for each paid work date.
CREATE TABLE payroll_line_segments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    payroll_line_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    paid_fraction DECIMAL(12,8) NOT NULL,
    earned_base_salary DECIMAL(15,2) NOT NULL,
    earned_allowance DECIMAL(15,2) NOT NULL,
    salary_version_id BIGINT NOT NULL,
    allowance_rule_id BIGINT NOT NULL,
    assignment_version_id BIGINT NOT NULL,
    CONSTRAINT fk_payroll_segment_line FOREIGN KEY (payroll_line_id) REFERENCES payroll_lines(id),
    CONSTRAINT fk_payroll_segment_salary FOREIGN KEY (salary_version_id) REFERENCES contract_salary_versions(id),
    CONSTRAINT fk_payroll_segment_allowance FOREIGN KEY (allowance_rule_id) REFERENCES job_title_allowance_rules(id),
    CONSTRAINT fk_payroll_segment_assignment FOREIGN KEY (assignment_version_id) REFERENCES employment_assignment_versions(id),
    CONSTRAINT uq_payroll_segment_date UNIQUE (payroll_line_id, work_date),
    CONSTRAINT chk_payroll_segment_fraction CHECK (paid_fraction >= 0 AND paid_fraction <= 1),
    CONSTRAINT chk_payroll_segment_earnings CHECK (earned_base_salary >= 0 AND earned_allowance >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
