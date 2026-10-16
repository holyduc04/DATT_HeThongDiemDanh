-- =============================================================================
-- V27: one operating organization guard
--
-- The application is intentionally single-organization. Existing tenant_id
-- columns remain compatibility keys for legacy tables; this generated unique
-- key prevents a second organization row without rewriting every FK at once.
-- =============================================================================

ALTER TABLE tenants
    ADD COLUMN singleton_key TINYINT
        GENERATED ALWAYS AS (1) STORED,
    ADD UNIQUE KEY uq_tenants_single_organization (singleton_key);
