-- V25 introduced a maker/checker DRAFT phase, while V17 still required a signature on INSERT.
-- Keep signed history unchanged; only unsigned drafts may omit signing evidence.
ALTER TABLE bank_disbursement_orders
    MODIFY COLUMN payload_hash VARCHAR(64) NULL,
    MODIFY COLUMN signature TEXT NULL,
    MODIFY COLUMN signed_by_user_id BIGINT NULL,
    MODIFY COLUMN signed_by_name VARCHAR(150) NULL,
    MODIFY COLUMN signed_at TIMESTAMP NULL DEFAULT NULL,
    ADD CONSTRAINT chk_disbursement_signing_evidence CHECK (
        status = 'DRAFT' OR (
            payload_hash IS NOT NULL AND CHAR_LENGTH(payload_hash) = 64
            AND signature IS NOT NULL AND CHAR_LENGTH(signature) > 0
            AND signed_by_user_id IS NOT NULL
            AND signed_by_name IS NOT NULL
            AND signed_at IS NOT NULL
        )
    );
