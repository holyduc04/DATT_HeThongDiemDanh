-- Employee reason remains in leave_requests.reason as free text. The active
-- leave workflow has only annual paid leave and unpaid leave policies.
-- Preserve legacy classification before normalizing it so the migration is
-- auditable and does not silently reinterpret pending requests.
CREATE TABLE IF NOT EXISTS leave_policy_migration_audit (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    leave_request_id BIGINT NOT NULL,
    previous_type VARCHAR(50) NULL,
    previous_pay_policy VARCHAR(40) NULL,
    previous_personal_leave_event VARCHAR(40) NULL,
    previous_insurance_claim_status VARCHAR(32) NULL,
    previous_insurance_claim_reference VARCHAR(100) NULL,
    previous_insurance_claim_note VARCHAR(500) NULL,
    previous_insurance_benefit_amount BIGINT NULL,
    migrated_pay_policy VARCHAR(40) NULL,
    migration_note VARCHAR(255) NOT NULL,
    migrated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_leave_policy_migration_request UNIQUE (leave_request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO leave_policy_migration_audit (
    leave_request_id, previous_type, previous_pay_policy,
    previous_personal_leave_event, previous_insurance_claim_status,
    previous_insurance_claim_reference, previous_insurance_claim_note,
    previous_insurance_benefit_amount, migrated_pay_policy, migration_note
)
SELECT id, type, pay_policy, personal_leave_event, insurance_claim_status,
       insurance_claim_reference, insurance_claim_note, insurance_benefit_amount,
       CASE
           WHEN status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2') THEN NULL
           WHEN pay_policy = 'VIEC_RIENG_HUONG_LUONG' THEN 'NGHI_PHEP'
           ELSE 'NGHI_KHONG_LUONG'
       END,
       CASE
           WHEN status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2') THEN 'Pending request requires HR reclassification'
           WHEN pay_policy = 'VIEC_RIENG_HUONG_LUONG' THEN 'Historical company-paid leave retained'
           ELSE 'Historical non-company-paid leave retained'
       END
FROM leave_requests
WHERE request_kind = 'LEAVE'
  AND COALESCE(pay_policy, '') NOT IN ('', 'NGHI_PHEP', 'NGHI_KHONG_LUONG')
ON DUPLICATE KEY UPDATE leave_request_id = leave_request_id;

-- Pending legacy requests are returned to the HR classification step. Their
-- provisional day allocation cannot survive because it was based on a policy
-- that is no longer accepted.
DELETE d
FROM leave_request_days d
JOIN leave_requests l ON l.id = d.leave_request_id
WHERE l.request_kind = 'LEAVE'
  AND l.status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2')
  AND COALESCE(l.pay_policy, '') NOT IN ('', 'NGHI_PHEP', 'NGHI_KHONG_LUONG');

UPDATE leave_requests
SET pay_policy = NULL,
    type = 'LEAVE',
    accept_unpaid_excess = FALSE,
    accept_unpaid_leave = FALSE
WHERE request_kind = 'LEAVE'
  AND status IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2')
  AND COALESCE(pay_policy, '') NOT IN ('', 'NGHI_PHEP', 'NGHI_KHONG_LUONG');

-- Keep terminal historical day rows unchanged for payroll/audit evidence. Only
-- normalize their top-level policy into the two values the active API exposes.
UPDATE leave_requests
SET type = CASE
        WHEN pay_policy = 'VIEC_RIENG_HUONG_LUONG' THEN 'NGHI_PHEP'
        ELSE 'NGHI_KHONG_LUONG'
    END,
    pay_policy = CASE
        WHEN pay_policy = 'VIEC_RIENG_HUONG_LUONG' THEN 'NGHI_PHEP'
        ELSE 'NGHI_KHONG_LUONG'
    END
WHERE request_kind = 'LEAVE'
  AND status NOT IN ('PENDING', 'PENDING_TIER_1', 'PENDING_TIER_2')
  AND COALESCE(pay_policy, '') NOT IN ('', 'NGHI_PHEP', 'NGHI_KHONG_LUONG');

UPDATE leave_requests
SET personal_leave_event = NULL,
    insurance_claim_status = 'NOT_APPLICABLE',
    insurance_claim_reference = NULL,
    insurance_claim_note = NULL,
    insurance_benefit_amount = NULL
WHERE request_kind = 'LEAVE';

SET @drop_policy_check = IF(
    EXISTS (SELECT 1 FROM information_schema.table_constraints
            WHERE table_schema = DATABASE() AND table_name = 'leave_requests'
              AND constraint_name = 'chk_leave_pay_policy' AND constraint_type = 'CHECK'),
    'ALTER TABLE leave_requests DROP CHECK chk_leave_pay_policy', 'SELECT 1');
PREPARE stmt FROM @drop_policy_check;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE leave_requests ADD CONSTRAINT chk_leave_pay_policy
    CHECK (pay_policy IS NULL OR pay_policy IN ('NGHI_PHEP', 'NGHI_KHONG_LUONG'));
