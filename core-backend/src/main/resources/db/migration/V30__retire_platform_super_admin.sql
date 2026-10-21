-- Single-organization product: retire the platform-only account and role.
-- Keep the legacy user and tenant schema rows for audit and FK compatibility.

UPDATE users
SET status = 'INACTIVE'
WHERE role = 'ROLE_SUPER_ADMIN' AND tenant_id IS NULL;

DELETE ur FROM user_roles ur
JOIN system_roles sr ON sr.id = ur.role_id
WHERE sr.role_code = 'ROLE_SUPER_ADMIN' AND sr.tenant_id IS NULL;

DELETE rpst FROM role_permission_scope_types rpst
JOIN system_roles sr ON sr.id = rpst.role_id
WHERE sr.role_code = 'ROLE_SUPER_ADMIN' AND sr.tenant_id IS NULL;

DELETE rp FROM role_permissions rp
JOIN system_roles sr ON sr.id = rp.role_id
WHERE sr.role_code = 'ROLE_SUPER_ADMIN' AND sr.tenant_id IS NULL;

DELETE FROM system_roles
WHERE role_code = 'ROLE_SUPER_ADMIN' AND tenant_id IS NULL;
