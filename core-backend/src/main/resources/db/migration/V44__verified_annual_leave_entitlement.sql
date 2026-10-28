-- Legacy employment_profiles.start_date was backfilled with migration day in V21.
-- Never infer statutory annual leave from that date or from job title/department.
ALTER TABLE employment_profiles
    ADD COLUMN annual_leave_service_start_date DATE NULL,
    ADD COLUMN annual_leave_category VARCHAR(24) NULL,
    ADD COLUMN annual_leave_basis VARCHAR(500) NULL,
    ADD COLUMN annual_leave_verified_by BIGINT NULL,
    ADD COLUMN annual_leave_verified_at DATETIME NULL,
    ADD CONSTRAINT chk_emp_annual_leave_category
        CHECK (annual_leave_category IS NULL OR annual_leave_category IN
            ('NORMAL', 'MINOR_OR_DISABLED_OR_HAZARDOUS', 'ESPECIALLY_HAZARDOUS'));

ALTER TABLE annual_leave_periods
    ADD COLUMN legacy_unverified_opening_days INT NULL,
    ADD COLUMN legacy_opening_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN qualifying_months INT NULL,
    ADD COLUMN statutory_exact_days DECIMAL(8,4) NULL,
    ADD COLUMN statutory_rounded_days INT NULL,
    ADD COLUMN statutory_base_days INT NULL,
    ADD COLUMN statutory_seniority_days INT NULL,
    ADD COLUMN entitlement_basis VARCHAR(500) NULL,
    ADD COLUMN entitlement_certified_by BIGINT NULL,
    ADD COLUMN entitlement_certified_at DATETIME NULL,
    ADD COLUMN entitlement_category VARCHAR(24) NULL,
    ADD COLUMN entitlement_service_start_date DATE NULL,
    ADD CONSTRAINT chk_annual_leave_qualifying_months
        CHECK (qualifying_months IS NULL OR qualifying_months BETWEEN 0 AND 12),
    ADD CONSTRAINT chk_annual_leave_category
        CHECK (entitlement_category IS NULL OR entitlement_category IN
            ('NORMAL', 'MINOR_OR_DISABLED_OR_HAZARDOUS', 'ESPECIALLY_HAZARDOUS'));

-- V42 copied users.leave_balance into opening_days. That value could be a
-- default, a legitimate remaining balance, or a balance after historical leave.
-- Preserve it for HR comparison, but keep it out of spendable entitlement until
-- HR records the verified remaining amount with a source document.
UPDATE annual_leave_periods
SET legacy_unverified_opening_days = opening_days,
    opening_days = 0;

UPDATE users SET leave_balance = 0;
