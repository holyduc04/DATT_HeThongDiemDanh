-- Admin defines shift time; HR and line managers assign schedules.
-- Remove only grants originating from the standard HR role appointment.
DELETE pg FROM permission_grants pg
JOIN permissions p ON p.id = pg.permission_id AND p.code = 'shift:write'
JOIN authority_sources src ON src.id = pg.source_id AND src.source_type = 'ROLE_APPOINTMENT'
JOIN user_roles ur ON ur.user_id = pg.subject_id
JOIN system_roles sr ON sr.id = ur.role_id AND sr.role_code = 'ROLE_HR_OFFICER'
WHERE src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id);

DELETE rpst FROM role_permission_scope_types rpst
JOIN system_roles sr ON sr.id = rpst.role_id AND sr.role_code = 'ROLE_HR_OFFICER'
JOIN permissions p ON p.id = rpst.permission_id AND p.code = 'shift:write';

DELETE rp FROM role_permissions rp
JOIN system_roles sr ON sr.id = rp.role_id AND sr.role_code = 'ROLE_HR_OFFICER'
JOIN permissions p ON p.id = rp.permission_id AND p.code = 'shift:write';

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT sr.id, p.id FROM system_roles sr CROSS JOIN permissions p
WHERE sr.role_code = 'ROLE_ADMIN' AND p.code = 'shift:write';

INSERT IGNORE INTO role_permission_scope_types (role_id, permission_id, scope_type)
SELECT sr.id, p.id, 'SCOPE_TENANT' FROM system_roles sr CROSS JOIN permissions p
WHERE sr.role_code = 'ROLE_ADMIN' AND p.code = 'shift:write';

INSERT IGNORE INTO permission_grants (subject_id, source_id, permission_id, scope_id, status, valid_from)
SELECT ur.user_id, src.id, p.id, sc.id, 'ACTIVE', CURRENT_TIMESTAMP
FROM user_roles ur
JOIN system_roles sr ON sr.id = ur.role_id AND sr.role_code = 'ROLE_ADMIN'
JOIN permissions p ON p.code = 'shift:write'
JOIN authority_sources src ON src.subject_id = ur.user_id
  AND src.source_type = 'ROLE_APPOINTMENT'
  AND src.role_assignment_ref = CONCAT('ROLE_ASSIGNMENT:', ur.user_id, ':', ur.role_id)
JOIN authorization_scopes sc ON sc.scope_type = 'SCOPE_TENANT' AND sc.target_kind = 'NONE';

CREATE TABLE department_shift_capacities (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    department_id BIGINT NOT NULL,
    shift_id BIGINT NOT NULL,
    max_slots INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_department_shift_capacity UNIQUE (department_id, shift_id),
    CONSTRAINT fk_department_shift_capacity_department FOREIGN KEY (department_id) REFERENCES departments(id) ON DELETE CASCADE,
    CONSTRAINT fk_department_shift_capacity_shift FOREIGN KEY (shift_id) REFERENCES shifts(id) ON DELETE CASCADE,
    CONSTRAINT chk_department_shift_capacity_nonnegative CHECK (max_slots >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE shifts DROP COLUMN max_slots;
