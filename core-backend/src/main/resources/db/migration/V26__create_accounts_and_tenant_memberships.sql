-- =============================================================================
-- V26: Identity foundation for tenant-aware membership (expand phase)
--
-- accounts keeps global login identity. tenant_memberships keeps the business
-- identity within one tenant. Legacy users remains the runtime source until the
-- application cutover migration; legacy_identity_mappings records provenance.
-- =============================================================================

-- Composite keys make tenant ownership enforceable for the new membership
-- boundary without changing legacy writers in this migration.
ALTER TABLE branches
    ADD UNIQUE KEY uq_branches_tenant_id (tenant_id, id);

ALTER TABLE departments
    ADD UNIQUE KEY uq_departments_tenant_id (tenant_id, id),
    ADD CONSTRAINT fk_departments_tenant_branch
        FOREIGN KEY (tenant_id, branch_id) REFERENCES branches (tenant_id, id)
        ON DELETE RESTRICT;

ALTER TABLE users
    ADD UNIQUE KEY uq_users_tenant_id (tenant_id, id);

CREATE TABLE accounts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    account_kind VARCHAR(24) NOT NULL,
    account_status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    security_revision BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_accounts_email UNIQUE (email),
    CONSTRAINT ck_accounts_kind CHECK (account_kind IN ('HUMAN', 'PLATFORM', 'SERVICE')),
    CONSTRAINT ck_accounts_status CHECK (account_status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_accounts_security_revision CHECK (security_revision >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE tenant_memberships (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    account_id BIGINT NOT NULL,
    current_department_id BIGINT NULL,
    membership_status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    permission_revision BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_membership_tenant_account UNIQUE (tenant_id, account_id),
    CONSTRAINT uq_membership_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_membership_status CHECK (membership_status IN ('INVITED', 'ACTIVE', 'SUSPENDED', 'ENDED')),
    CONSTRAINT ck_membership_permission_revision CHECK (permission_revision >= 1),
    CONSTRAINT fk_membership_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_account FOREIGN KEY (account_id) REFERENCES accounts (id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_department FOREIGN KEY (tenant_id, current_department_id)
        REFERENCES departments (tenant_id, id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- The mapping is migration provenance only. Business tables will be switched to
-- (tenant_id, membership_id) in later phases; no legacy user is deleted here.
CREATE TABLE legacy_identity_mappings (
    legacy_user_id BIGINT NOT NULL,
    account_id BIGINT NOT NULL,
    membership_id BIGINT NULL,
    migration_class VARCHAR(32) NOT NULL,
    imported_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (legacy_user_id),
    CONSTRAINT uq_legacy_identity_account UNIQUE (account_id),
    CONSTRAINT uq_legacy_identity_membership UNIQUE (membership_id),
    CONSTRAINT ck_legacy_identity_class CHECK (migration_class IN ('TENANT_MEMBER', 'PLATFORM_ACCOUNT', 'QUARANTINED')),
    CONSTRAINT ck_legacy_identity_shape CHECK (
        (migration_class = 'TENANT_MEMBER' AND membership_id IS NOT NULL)
        OR (migration_class IN ('PLATFORM_ACCOUNT', 'QUARANTINED') AND membership_id IS NULL)
    ),
    CONSTRAINT fk_legacy_identity_user FOREIGN KEY (legacy_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_legacy_identity_account FOREIGN KEY (account_id) REFERENCES accounts (id) ON DELETE RESTRICT,
    CONSTRAINT fk_legacy_identity_membership FOREIGN KEY (membership_id) REFERENCES tenant_memberships (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Existing V25 data was preflighted: emails are present and globally unique.
-- Store normalized emails so all future login lookups use the same identity key.
INSERT INTO accounts (email, password_hash, account_kind, account_status, security_revision)
SELECT
    LOWER(TRIM(u.email)),
    u.password,
    CASE WHEN u.tenant_id IS NULL THEN 'PLATFORM' ELSE 'HUMAN' END,
    CASE WHEN u.status = 'INACTIVE' THEN 'INACTIVE' ELSE 'ACTIVE' END,
    1
FROM users u;

INSERT INTO tenant_memberships (tenant_id, account_id, current_department_id, membership_status, permission_revision)
SELECT
    u.tenant_id,
    a.id,
    u.department_id,
    CASE
        WHEN u.status = 'INACTIVE' THEN 'ENDED'
        ELSE 'ACTIVE'
    END,
    1
FROM users u
JOIN accounts a ON a.email COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(u.email))
WHERE u.tenant_id IS NOT NULL;

INSERT INTO legacy_identity_mappings (legacy_user_id, account_id, membership_id, migration_class)
SELECT
    u.id,
    a.id,
    tm.id,
    CASE WHEN u.tenant_id IS NULL THEN 'PLATFORM_ACCOUNT' ELSE 'TENANT_MEMBER' END
FROM users u
JOIN accounts a ON a.email COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(u.email))
LEFT JOIN tenant_memberships tm
    ON tm.tenant_id = u.tenant_id
    AND tm.account_id = a.id;
