-- V59 quarantined all legacy FAILED attempts because they lacked a recipient snapshot.
-- A failed attempt with an already verified, signed bank event is safe to retry with
-- a new request code and a fresh recipient snapshot. Keep every unproven attempt
-- UNVERIFIED; this migration never infers that money was transferred.
UPDATE salary_advances sa
JOIN salary_advance_bank_result_evidence e
  ON e.advance_id = sa.id
 -- Both tables were created under different utf8mb4 defaults. Match identifiers
 -- case-sensitively with the same explicit collation on both sides.
 AND e.bank_provider COLLATE utf8mb4_0900_bin = sa.bank_provider COLLATE utf8mb4_0900_bin
 AND e.event_id COLLATE utf8mb4_0900_bin = sa.bank_event_id COLLATE utf8mb4_0900_bin
 AND e.status = 'FAILED'
SET sa.disbursement_status = 'FAILED'
WHERE sa.disbursement_status = 'UNVERIFIED'
  AND sa.status = 'APPROVED'
  AND sa.bank_verified_at IS NOT NULL
  AND sa.disbursement_reference IS NOT NULL
  AND sa.disbursement_reference <> ''
  AND sa.disbursement_failure_reason IS NOT NULL
  AND sa.disbursement_failure_reason <> ''
  AND sa.recipient_account_hash IS NULL;
