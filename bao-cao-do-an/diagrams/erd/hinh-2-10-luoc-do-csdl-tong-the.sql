-- Lược đồ cơ sở dữ liệu hệ thống (Hình 2.10) - MySQL 8.0 DDL
-- Dùng để Reverse Engineering / Import DDL vào Visual Paradigm (Tools -> DB -> Reverse DDL)
SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE `branches` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `branch_code` VARCHAR(50) NOT NULL,
  `branch_name` VARCHAR(255) NOT NULL,
  `address` VARCHAR(500),
  `latitude` DOUBLE,
  `longitude` DOUBLE,
  `radius_meters` DOUBLE,
  `accuracy_tolerance_meters` DOUBLE,
  `allowed_ip_ranges` VARCHAR(500),
  `wifi_ssid` VARCHAR(255),
  `verification_mode` VARCHAR(30),
  `is_headquarters` BOOLEAN NOT NULL,
  `manager_id` BIGINT,
  `parent_id` BIGINT,
  `status` VARCHAR(30) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_branches_branch_code` (`branch_code`),
  CONSTRAINT `fk_branches_parent_id` FOREIGN KEY (`parent_id`) REFERENCES `branches` (`id`),
  CONSTRAINT `fk_branches_manager_id` FOREIGN KEY (`manager_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `departments` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `department_code` VARCHAR(50) NOT NULL,
  `department_name` VARCHAR(255) NOT NULL,
  `domain` ENUM('GENERAL','HR','PAYROLL','TECH','BUSINESS') NOT NULL,
  `description` VARCHAR(500),
  `branch_id` BIGINT NOT NULL,
  `manager_id` BIGINT,
  `parent_id` BIGINT,
  `status` VARCHAR(30) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_departments_department_code` (`department_code`),
  CONSTRAINT `fk_departments_branch_id` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`),
  CONSTRAINT `fk_departments_parent_id` FOREIGN KEY (`parent_id`) REFERENCES `departments` (`id`),
  CONSTRAINT `fk_departments_manager_id` FOREIGN KEY (`manager_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `job_titles` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `title_code` VARCHAR(50) NOT NULL,
  `title_name` VARCHAR(255) NOT NULL,
  `level` INT NOT NULL,
  `default_role` VARCHAR(50),
  `description` VARCHAR(500),
  `status` VARCHAR(30) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_job_titles_title_code` (`title_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `users` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `employee_code` VARCHAR(50),
  `full_name` VARCHAR(255) NOT NULL,
  `email` VARCHAR(255) NOT NULL,
  `password` VARCHAR(255) NOT NULL,
  `status` VARCHAR(30) NOT NULL,
  `must_change_password` BOOLEAN NOT NULL,
  `face_encoding` TEXT,
  `avatar_path` VARCHAR(500),
  `phone_number` VARCHAR(30),
  `personal_email` VARCHAR(255),
  `citizen_id` VARCHAR(30),
  `gender` VARCHAR(20),
  `bank_account_number` VARCHAR(50),
  `bank_account_name` VARCHAR(255),
  `bank_name` VARCHAR(255),
  `bank_bin` VARCHAR(20),
  `branch_id` BIGINT,
  `department_id` BIGINT,
  `job_title_id` BIGINT,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_users_employee_code` (`employee_code`),
  UNIQUE KEY `uk_users_email` (`email`),
  CONSTRAINT `fk_users_branch_id` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`),
  CONSTRAINT `fk_users_department_id` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`),
  CONSTRAINT `fk_users_job_title_id` FOREIGN KEY (`job_title_id`) REFERENCES `job_titles` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `contract_salary_versions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `version_number` INT NOT NULL,
  `base_salary` DECIMAL(15,2) NOT NULL,
  `insurance_salary` DECIMAL(15,2),
  `allowance` DECIMAL(15,2) NOT NULL,
  `status` VARCHAR(24) NOT NULL,
  `effective_date` DATE NOT NULL,
  `decision_reference` VARCHAR(255),
  `proposed_by` BIGINT,
  `approved_by` BIGINT,
  `approved_at` DATETIME,
  `created_at` TIMESTAMP,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_contract_salary_versions_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_contract_salary_versions_proposed_by` FOREIGN KEY (`proposed_by`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_contract_salary_versions_approved_by` FOREIGN KEY (`approved_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `system_roles` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `role_code` VARCHAR(50) NOT NULL,
  `role_name` VARCHAR(255) NOT NULL,
  `description` VARCHAR(500),
  `is_system_default` BOOLEAN NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_system_roles_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `permissions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `code` VARCHAR(100) NOT NULL,
  `name` VARCHAR(255) NOT NULL,
  `module` VARCHAR(50) NOT NULL,
  `description` VARCHAR(500),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_permissions_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `user_roles` (
  `user_id` BIGINT NOT NULL,
  `role_id` BIGINT NOT NULL,
  `level` INT NOT NULL DEFAULT 0,
  PRIMARY KEY (`user_id`, `role_id`),
  CONSTRAINT `fk_user_roles_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_user_roles_role_id` FOREIGN KEY (`role_id`) REFERENCES `system_roles` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `role_permissions` (
  `role_id` BIGINT NOT NULL,
  `permission_id` BIGINT NOT NULL,
  `scope_type` ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY') NOT NULL,
  PRIMARY KEY (`role_id`, `permission_id`),
  CONSTRAINT `fk_role_permissions_role_id` FOREIGN KEY (`role_id`) REFERENCES `system_roles` (`id`),
  CONSTRAINT `fk_role_permissions_permission_id` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `domain_permissions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `domain` ENUM('GENERAL','HR','PAYROLL','TECH','BUSINESS') NOT NULL,
  `permission_id` BIGINT NOT NULL,
  `scope_type` ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY') NOT NULL,
  `description` VARCHAR(255),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_domain_permissions_domain` (`domain`),
  UNIQUE KEY `uk_domain_permissions_permission_id` (`permission_id`),
  CONSTRAINT `fk_domain_permissions_permission_id` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `permission_grants` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `permission_id` BIGINT NOT NULL,
  `source_type` ENUM('ROLE','DOMAIN','DIRECT') NOT NULL,
  `scope_type` ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY') NOT NULL,
  `scope_key` VARCHAR(64) NOT NULL,
  `branch_id` BIGINT,
  `department_id` BIGINT,
  `status` ENUM('ACTIVE','REVOKED','EXPIRED','SUSPENDED') NOT NULL,
  `valid_from` DATETIME NOT NULL,
  `valid_to` DATETIME,
  `created_at` TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_permission_grants_user_id` (`user_id`),
  UNIQUE KEY `uk_permission_grants_permission_id` (`permission_id`),
  UNIQUE KEY `uk_permission_grants_source_type` (`source_type`),
  UNIQUE KEY `uk_permission_grants_scope_key` (`scope_key`),
  CONSTRAINT `fk_permission_grants_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_permission_grants_permission_id` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`),
  CONSTRAINT `fk_permission_grants_branch_id` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`),
  CONSTRAINT `fk_permission_grants_department_id` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `shifts` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `shift_code` VARCHAR(50) NOT NULL,
  `shift_name` VARCHAR(255) NOT NULL,
  `start_time` TIME NOT NULL,
  `end_time` TIME NOT NULL,
  `break_start_time` TIME,
  `break_end_time` TIME,
  `break_duration_minutes` INT,
  `is_overnight` BOOLEAN NOT NULL,
  `night_allowance_percent` DOUBLE,
  `is_split_shift` BOOLEAN NOT NULL,
  `status` VARCHAR(30) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_shifts_shift_code` (`shift_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `department_shift_capacities` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `department_id` BIGINT NOT NULL,
  `shift_id` BIGINT NOT NULL,
  `max_slots` INT NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_department_shift_capacities_department_id` (`department_id`),
  UNIQUE KEY `uk_department_shift_capacities_shift_id` (`shift_id`),
  CONSTRAINT `fk_department_shift_capacities_department_id` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`),
  CONSTRAINT `fk_department_shift_capacities_shift_id` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `user_shift_schedules` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `shift_id` BIGINT NOT NULL,
  `department_id` BIGINT NOT NULL,
  `schedule_date` DATE NOT NULL,
  `note` VARCHAR(500),
  `assigned_by` BIGINT,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_shift_schedules_user_id` (`user_id`),
  UNIQUE KEY `uk_user_shift_schedules_shift_id` (`shift_id`),
  UNIQUE KEY `uk_user_shift_schedules_schedule_date` (`schedule_date`),
  CONSTRAINT `fk_user_shift_schedules_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_user_shift_schedules_assigned_by` FOREIGN KEY (`assigned_by`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_user_shift_schedules_shift_id` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`),
  CONSTRAINT `fk_user_shift_schedules_department_id` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `calendar_exceptions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `title` VARCHAR(255) NOT NULL,
  `day_type` ENUM('PUBLIC_HOLIDAY','COMPENSATORY_OFF','COMPENSATORY_WORKDAY') NOT NULL,
  `start_date` DATE NOT NULL,
  `end_date` DATE NOT NULL,
  `total_days` INT NOT NULL,
  `pay_multiplier` DECIMAL(5,2) NOT NULL,
  `is_recurring_yearly` BOOLEAN NOT NULL,
  `description` VARCHAR(500),
  `source_policy_id` BIGINT,
  `status` VARCHAR(30) NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_calendar_exceptions_source_policy_id` FOREIGN KEY (`source_policy_id`) REFERENCES `policies` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `attendances` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `shift_id` BIGINT,
  `work_date` DATE NOT NULL,
  `check_in_time` DATETIME,
  `check_out_time` DATETIME,
  `status` ENUM('PRESENT','LATE','EARLY_LEAVE','ABSENT','PENDING_REMOTE','REMOTE_APPROVED','REMOTE_REJECTED') NOT NULL,
  `worked_minutes` INT,
  `overtime_minutes` INT NOT NULL,
  `night_minutes` INT NOT NULL,
  `note` VARCHAR(500),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_attendances_user_id` (`user_id`),
  UNIQUE KEY `uk_attendances_shift_id` (`shift_id`),
  UNIQUE KEY `uk_attendances_work_date` (`work_date`),
  CONSTRAINT `fk_attendances_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_attendances_shift_id` FOREIGN KEY (`shift_id`) REFERENCES `shifts` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `attendance_logs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `attendance_id` BIGINT NOT NULL,
  `event_type` ENUM('CHECK_IN','CHECK_OUT') NOT NULL,
  `event_time` DATETIME NOT NULL,
  `verify_method` ENUM('FACE_GPS','FACE_IP','REMOTE','MANUAL') NOT NULL,
  `branch_id` BIGINT,
  `latitude` DOUBLE,
  `longitude` DOUBLE,
  `ip_address` VARCHAR(45),
  `snapshot_path` VARCHAR(500),
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_attendance_logs_attendance_id` FOREIGN KEY (`attendance_id`) REFERENCES `attendances` (`id`),
  CONSTRAINT `fk_attendance_logs_branch_id` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `timesheet_periods` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `year` INT NOT NULL,
  `month` INT NOT NULL,
  `current_revision` INT NOT NULL,
  `status` ENUM('OPEN','LOCKED','REOPENED_FOR_ADJUSTMENT') NOT NULL,
  `content_hash` VARCHAR(64),
  `locked_at` DATETIME,
  `locked_by` BIGINT,
  `reopen_reason` VARCHAR(500),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_timesheet_periods_year` (`year`),
  UNIQUE KEY `uk_timesheet_periods_month` (`month`),
  CONSTRAINT `fk_timesheet_periods_locked_by` FOREIGN KEY (`locked_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `timesheet_dept_confirmations` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `period_id` BIGINT NOT NULL,
  `revision_number` INT NOT NULL,
  `department_id` BIGINT NOT NULL,
  `status` ENUM('DRAFT','CONFIRMED','REJECTED_BY_HR') NOT NULL,
  `confirmed_by` BIGINT,
  `confirmed_at` DATETIME,
  `note` VARCHAR(500),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_timesheet_dept_confirmations_period_id` (`period_id`),
  UNIQUE KEY `uk_timesheet_dept_confirmations_revision_number` (`revision_number`),
  UNIQUE KEY `uk_timesheet_dept_confirmations_department_id` (`department_id`),
  CONSTRAINT `fk_timesheet_dept_confirmations_period_id` FOREIGN KEY (`period_id`) REFERENCES `timesheet_periods` (`id`),
  CONSTRAINT `fk_timesheet_dept_confirmations_department_id` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`),
  CONSTRAINT `fk_timesheet_dept_confirmations_confirmed_by` FOREIGN KEY (`confirmed_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `timesheet_lines` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `period_id` BIGINT NOT NULL,
  `revision_number` INT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `department_id` BIGINT NOT NULL,
  `nominal_workdays` INT NOT NULL,
  `standard_hours` DECIMAL(10,2) NOT NULL,
  `actual_hours` DECIMAL(10,2) NOT NULL,
  `paid_hours` DECIMAL(10,2) NOT NULL,
  `unpaid_hours` DECIMAL(10,2) NOT NULL,
  `unpaid_leave_workdays` INT NOT NULL,
  `leave_days` DECIMAL(5,2) NOT NULL,
  `overtime_hours` DECIMAL(10,2) NOT NULL,
  `late_minutes` INT NOT NULL,
  `early_minutes` INT NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_timesheet_lines_period_id` (`period_id`),
  UNIQUE KEY `uk_timesheet_lines_revision_number` (`revision_number`),
  UNIQUE KEY `uk_timesheet_lines_user_id` (`user_id`),
  CONSTRAINT `fk_timesheet_lines_period_id` FOREIGN KEY (`period_id`) REFERENCES `timesheet_periods` (`id`),
  CONSTRAINT `fk_timesheet_lines_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_timesheet_lines_department_id` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `leave_types` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `type_code` VARCHAR(50) NOT NULL,
  `type_name` VARCHAR(255) NOT NULL,
  `is_paid` BOOLEAN NOT NULL,
  `salary_rate` DECIMAL(5,2) NOT NULL,
  `deduct_annual_leave` BOOLEAN NOT NULL,
  `requires_attachment` BOOLEAN NOT NULL,
  `max_days_allowed` INT,
  `approval_tiers` INT NOT NULL,
  `status` VARCHAR(30) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_leave_types_type_code` (`type_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `annual_leave_periods` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `leave_year` INT NOT NULL,
  `granted_days` INT NOT NULL,
  `carryover_days` INT NOT NULL,
  `adjustment_days` INT NOT NULL,
  `entitlement_basis` VARCHAR(100),
  `certified_by` BIGINT,
  `certified_at` DATETIME,
  `source_note` VARCHAR(500),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_annual_leave_periods_user_id` (`user_id`),
  UNIQUE KEY `uk_annual_leave_periods_leave_year` (`leave_year`),
  CONSTRAINT `fk_annual_leave_periods_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_annual_leave_periods_certified_by` FOREIGN KEY (`certified_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `employee_requests` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `request_type` ENUM('LEAVE','OVERTIME','ATTENDANCE_CORRECTION','SHIFT_CHANGE','LATE_INTAKE') NOT NULL,
  `leave_type_id` BIGINT,
  `attendance_id` BIGINT,
  `start_date` DATE NOT NULL,
  `end_date` DATE NOT NULL,
  `reason` VARCHAR(500) NOT NULL,
  `attachment_path` VARCHAR(500),
  `is_post_payroll` BOOLEAN NOT NULL,
  `payload_json` JSON,
  `status` ENUM('PENDING_PEER','PENDING','APPROVED','REJECTED','CANCELLED') NOT NULL,
  `created_at` TIMESTAMP NOT NULL,
  `updated_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_employee_requests_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_employee_requests_leave_type_id` FOREIGN KEY (`leave_type_id`) REFERENCES `leave_types` (`id`),
  CONSTRAINT `fk_employee_requests_attendance_id` FOREIGN KEY (`attendance_id`) REFERENCES `attendances` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `leave_request_days` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `request_id` BIGINT NOT NULL,
  `leave_date` DATE NOT NULL,
  `annual_leave_period_id` BIGINT,
  `pay_type` ENUM('PAID_ANNUAL','PAID_STATUTORY','SOCIAL_INSURANCE','UNPAID_EXCESS','UNPAID_FULL') NOT NULL,
  `counts_against_period` BOOLEAN NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_leave_request_days_request_id` (`request_id`),
  UNIQUE KEY `uk_leave_request_days_leave_date` (`leave_date`),
  CONSTRAINT `fk_leave_request_days_request_id` FOREIGN KEY (`request_id`) REFERENCES `employee_requests` (`id`),
  CONSTRAINT `fk_leave_request_days_annual_leave_period_id` FOREIGN KEY (`annual_leave_period_id`) REFERENCES `annual_leave_periods` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `approval_decisions` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `request_id` BIGINT NOT NULL,
  `approver_id` BIGINT NOT NULL,
  `decision` ENUM('APPROVED','REJECTED') NOT NULL,
  `reason` VARCHAR(500),
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_approval_decisions_request_id` FOREIGN KEY (`request_id`) REFERENCES `employee_requests` (`id`),
  CONSTRAINT `fk_approval_decisions_approver_id` FOREIGN KEY (`approver_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `compensation_rules` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `rule_type` ENUM('ALLOWANCE','INSURANCE_RATE','REGIONAL_MIN_WAGE','OVERTIME_RATE','SALARY_ADVANCE_LIMIT') NOT NULL,
  `rule_name` VARCHAR(255) NOT NULL,
  `branch_id` BIGINT,
  `role_id` BIGINT,
  `role_level` INT,
  `domain` ENUM('ALL','GENERAL','HR','PAYROLL','TECH','BUSINESS'),
  `source_policy_id` BIGINT,
  `effective_from` DATE NOT NULL,
  `effective_to` DATE,
  `decision_reference` VARCHAR(255) NOT NULL,
  `rule_payload` JSON NOT NULL,
  `status` ENUM('DRAFT','APPROVED','EXPIRED','REJECTED') NOT NULL,
  `approved_by` BIGINT,
  `approved_at` DATETIME,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_compensation_rules_branch_id` FOREIGN KEY (`branch_id`) REFERENCES `branches` (`id`),
  CONSTRAINT `fk_compensation_rules_role_id` FOREIGN KEY (`role_id`) REFERENCES `system_roles` (`id`),
  CONSTRAINT `fk_compensation_rules_source_policy_id` FOREIGN KEY (`source_policy_id`) REFERENCES `policies` (`id`),
  CONSTRAINT `fk_compensation_rules_approved_by` FOREIGN KEY (`approved_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `insurance_enrollments` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `contract_type` ENUM('INDEFINITE','FIXED_TERM','PROBATION','SHORT_TERM','RETIREE','FOREIGN') NOT NULL,
  `nationality` VARCHAR(50) NOT NULL,
  `is_retired` BOOLEAN NOT NULL,
  `participates_bhxh` BOOLEAN NOT NULL,
  `participates_bhyt` BOOLEAN NOT NULL,
  `participates_bhtn` BOOLEAN NOT NULL,
  `insurance_basis_override` DECIMAL(15,2),
  `declaration_year` INT,
  `declaration_month` INT,
  `effective_from` DATE NOT NULL,
  `effective_to` DATE,
  `decision_reference` VARCHAR(255),
  `status` ENUM('PENDING','ACTIVE','INACTIVE','REJECTED') NOT NULL,
  `approved_by` BIGINT,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_insurance_enrollments_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_insurance_enrollments_approved_by` FOREIGN KEY (`approved_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `payroll_runs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `timesheet_period_id` BIGINT NOT NULL,
  `timesheet_revision_number` INT NOT NULL,
  `run_type` ENUM('REGULAR','ADJUSTMENT') NOT NULL,
  `run_no` INT NOT NULL,
  `base_run_id` BIGINT,
  `state` ENUM('CALCULATED','VERIFIED','HR_CONFIRMED','APPROVED','PAID','REJECTED','INVALIDATED') NOT NULL,
  `content_hash` VARCHAR(64),
  `maker_id` BIGINT NOT NULL,
  `checker_id` BIGINT,
  `hr_confirmer_id` BIGINT,
  `approver_id` BIGINT,
  `verified_at` DATETIME,
  `hr_confirmed_at` DATETIME,
  `approved_at` DATETIME,
  `rejection_reason` VARCHAR(500),
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_payroll_runs_timesheet_period_id` (`timesheet_period_id`),
  UNIQUE KEY `uk_payroll_runs_run_type` (`run_type`),
  UNIQUE KEY `uk_payroll_runs_run_no` (`run_no`),
  CONSTRAINT `fk_payroll_runs_timesheet_period_id` FOREIGN KEY (`timesheet_period_id`) REFERENCES `timesheet_periods` (`id`),
  CONSTRAINT `fk_payroll_runs_base_run_id` FOREIGN KEY (`base_run_id`) REFERENCES `payroll_runs` (`id`),
  CONSTRAINT `fk_payroll_runs_maker_id` FOREIGN KEY (`maker_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_payroll_runs_checker_id` FOREIGN KEY (`checker_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_payroll_runs_hr_confirmer_id` FOREIGN KEY (`hr_confirmer_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_payroll_runs_approver_id` FOREIGN KEY (`approver_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `payroll_lines` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `payroll_run_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `salary_version_id` BIGINT NOT NULL,
  `base_salary` DECIMAL(15,2) NOT NULL,
  `allowance` DECIMAL(15,2) NOT NULL,
  `ot_salary` DECIMAL(15,2) NOT NULL,
  `insurance_basis` DECIMAL(15,2) NOT NULL,
  `employee_insurance` DECIMAL(15,2) NOT NULL,
  `employer_insurance` DECIMAL(15,2) NOT NULL,
  `personal_income_tax` DECIMAL(15,2) NOT NULL,
  `deductions` DECIMAL(15,2) NOT NULL,
  `advance_amount` DECIMAL(15,2) NOT NULL,
  `net_salary` DECIMAL(15,2) NOT NULL,
  `delta_amount` DECIMAL(15,2),
  `currency` VARCHAR(10) NOT NULL,
  `policy_input_sha256` VARCHAR(64) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_payroll_lines_payroll_run_id` (`payroll_run_id`),
  UNIQUE KEY `uk_payroll_lines_user_id` (`user_id`),
  CONSTRAINT `fk_payroll_lines_payroll_run_id` FOREIGN KEY (`payroll_run_id`) REFERENCES `payroll_runs` (`id`),
  CONSTRAINT `fk_payroll_lines_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_payroll_lines_salary_version_id` FOREIGN KEY (`salary_version_id`) REFERENCES `contract_salary_versions` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `salary_advances` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `year` INT NOT NULL,
  `month` INT NOT NULL,
  `amount` DECIMAL(15,2) NOT NULL,
  `rule_id` BIGINT NOT NULL,
  `reason` VARCHAR(500),
  `status` ENUM('PENDING','APPROVED','REJECTED','DISBURSED','DEDUCTED') NOT NULL,
  `approved_by` BIGINT,
  `approved_at` DATETIME,
  `rejection_reason` VARCHAR(500),
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_salary_advances_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_salary_advances_rule_id` FOREIGN KEY (`rule_id`) REFERENCES `compensation_rules` (`id`),
  CONSTRAINT `fk_salary_advances_approved_by` FOREIGN KEY (`approved_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `bank_disbursement_orders` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `order_code` VARCHAR(64) NOT NULL,
  `order_type` ENUM('PAYROLL','SALARY_ADVANCE','ADJUSTMENT') NOT NULL,
  `payroll_run_id` BIGINT,
  `bank_provider` VARCHAR(50) NOT NULL,
  `total_amount` DECIMAL(15,2) NOT NULL,
  `total_recipients` INT NOT NULL,
  `payload_hash` VARCHAR(64) NOT NULL,
  `digital_signature` TEXT,
  `created_by` BIGINT NOT NULL,
  `signed_by` BIGINT,
  `signed_at` DATETIME,
  `status` ENUM('DRAFT','SIGNED','EXPORTED','PARTIALLY_PAID','PAID','FAILED') NOT NULL,
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bank_disbursement_orders_order_code` (`order_code`),
  CONSTRAINT `fk_bank_disbursement_orders_payroll_run_id` FOREIGN KEY (`payroll_run_id`) REFERENCES `payroll_runs` (`id`),
  CONSTRAINT `fk_bank_disbursement_orders_created_by` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_bank_disbursement_orders_signed_by` FOREIGN KEY (`signed_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `disbursement_items` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `order_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `payroll_line_id` BIGINT,
  `salary_advance_id` BIGINT,
  `direction` ENUM('PAY','RECOVER') NOT NULL,
  `amount` DECIMAL(15,2) NOT NULL,
  `currency` VARCHAR(10) NOT NULL,
  `recipient_name` VARCHAR(255) NOT NULL,
  `recipient_account_name` VARCHAR(255) NOT NULL,
  `recipient_bank_name` VARCHAR(255) NOT NULL,
  `recipient_account_last4` VARCHAR(4) NOT NULL,
  `recipient_account_hash` VARCHAR(64) NOT NULL,
  `attempt_no` INT NOT NULL,
  `status` ENUM('PENDING','SUCCESS','FAILED','VERIFIED_RECOVERY') NOT NULL,
  `bank_transaction_id` VARCHAR(100),
  `bank_event_id` VARCHAR(100),
  `evidence_reference` VARCHAR(255),
  `evidence_payload_hash` VARCHAR(64),
  `failure_reason` VARCHAR(500),
  `reconciled_by` BIGINT,
  `reconciled_at` DATETIME,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_disbursement_items_bank_event_id` (`bank_event_id`),
  CONSTRAINT `fk_disbursement_items_order_id` FOREIGN KEY (`order_id`) REFERENCES `bank_disbursement_orders` (`id`),
  CONSTRAINT `fk_disbursement_items_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_disbursement_items_payroll_line_id` FOREIGN KEY (`payroll_line_id`) REFERENCES `payroll_lines` (`id`),
  CONSTRAINT `fk_disbursement_items_salary_advance_id` FOREIGN KEY (`salary_advance_id`) REFERENCES `salary_advances` (`id`),
  CONSTRAINT `fk_disbursement_items_reconciled_by` FOREIGN KEY (`reconciled_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `policies` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `title` VARCHAR(255) NOT NULL,
  `category` VARCHAR(100) NOT NULL,
  `summary` VARCHAR(500),
  `content` TEXT NOT NULL,
  `attachment_url` VARCHAR(500),
  `attachment_name` VARCHAR(255),
  `file_type` VARCHAR(50),
  `visibility` ENUM('PUBLIC','PRIVATE') NOT NULL,
  `required_permission_id` BIGINT,
  `department_id` BIGINT,
  `effective_from` DATE NOT NULL,
  `effective_to` DATE,
  `is_active` BOOLEAN NOT NULL,
  `created_by` BIGINT NOT NULL,
  `updated_by` BIGINT,
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_policies_department_id` FOREIGN KEY (`department_id`) REFERENCES `departments` (`id`),
  CONSTRAINT `fk_policies_required_permission_id` FOREIGN KEY (`required_permission_id`) REFERENCES `permissions` (`id`),
  CONSTRAINT `fk_policies_created_by` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_policies_updated_by` FOREIGN KEY (`updated_by`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `policy_knowledge_chunks` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `policy_id` BIGINT NOT NULL,
  `section_code` VARCHAR(100),
  `title` VARCHAR(255),
  `chunk_content` TEXT NOT NULL,
  `content_hash` VARCHAR(64) NOT NULL,
  `embedding_provider` VARCHAR(50) NOT NULL,
  `embedding_dimension` INT NOT NULL,
  `embedding_vector` MEDIUMBLOB,
  `token_estimate` INT NOT NULL,
  `lifecycle_stage` ENUM('ACTIVE','STAGING','ARCHIVED') NOT NULL,
  `cluster_namespace` VARCHAR(100),
  `is_active` BOOLEAN NOT NULL,
  `superseded_by_chunk_id` BIGINT,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_policy_knowledge_chunks_policy_id` FOREIGN KEY (`policy_id`) REFERENCES `policies` (`id`),
  CONSTRAINT `fk_policy_knowledge_chunks_superseded_by_chunk_id` FOREIGN KEY (`superseded_by_chunk_id`) REFERENCES `policy_knowledge_chunks` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `chat_conversations` (
  `id` VARCHAR(64) NOT NULL,
  `owner_user_id` BIGINT NOT NULL,
  `focus_json` JSON,
  `created_at` TIMESTAMP NOT NULL,
  `updated_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_chat_conversations_owner_user_id` FOREIGN KEY (`owner_user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `chat_turns` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `conversation_id` VARCHAR(64) NOT NULL,
  `user_message` TEXT NOT NULL,
  `bot_reply` TEXT NOT NULL,
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_chat_turns_conversation_id` FOREIGN KEY (`conversation_id`) REFERENCES `chat_conversations` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `chatbot_action_jobs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tracking_id` VARCHAR(64) NOT NULL,
  `user_id` BIGINT NOT NULL,
  `action_type` VARCHAR(64) NOT NULL,
  `payload` JSON NOT NULL,
  `status` ENUM('PENDING','AWAITING_PEER','PROCESSING','COMPLETED','FAILED') NOT NULL,
  `result_request_id` BIGINT,
  `error_message` VARCHAR(500),
  `retry_count` INT NOT NULL,
  `max_retries` INT NOT NULL,
  `next_retry_at` DATETIME,
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_chatbot_action_jobs_tracking_id` (`tracking_id`),
  CONSTRAINT `fk_chatbot_action_jobs_user_id` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `fk_chatbot_action_jobs_result_request_id` FOREIGN KEY (`result_request_id`) REFERENCES `employee_requests` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `system_metadata` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `config_group` VARCHAR(50) NOT NULL,
  `config_key` VARCHAR(100) NOT NULL,
  `config_name` VARCHAR(255) NOT NULL,
  `config_value` TEXT NOT NULL,
  `data_type` VARCHAR(30) NOT NULL,
  `description` VARCHAR(500),
  `is_system` BOOLEAN NOT NULL,
  `updated_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_system_metadata_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `audit_logs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `action` VARCHAR(100) NOT NULL,
  `entity_name` VARCHAR(100) NOT NULL,
  `entity_id` BIGINT,
  `performed_by_user_id` BIGINT,
  `performed_by_label` VARCHAR(255) NOT NULL,
  `old_values` JSON,
  `new_values` JSON,
  `created_at` TIMESTAMP NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_audit_logs_performed_by_user_id` FOREIGN KEY (`performed_by_user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET FOREIGN_KEY_CHECKS = 1;
