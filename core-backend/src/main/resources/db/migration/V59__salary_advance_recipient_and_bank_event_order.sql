ALTER TABLE salary_advances
    ADD COLUMN recipient_account_hash CHAR(64) NULL,
    ADD COLUMN recipient_account_name VARCHAR(150) NULL,
    ADD COLUMN recipient_bank_name VARCHAR(120) NULL,
    ADD COLUMN recipient_bank_bin VARCHAR(16) NULL,
    ADD COLUMN bank_result_occurred_at DATETIME(6) NULL,
    ADD COLUMN disbursement_requested_at DATETIME(6) NULL;

-- Existing in-flight attempts do not contain an immutable recipient snapshot.
-- Their bank results cannot be safely matched to a beneficiary; quarantine them.
UPDATE salary_advances
SET disbursement_status = 'UNVERIFIED'
WHERE disbursement_status IN ('PROCESSING', 'FAILED');
