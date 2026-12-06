-- One-off repair for the synthetic attendance_sys dataset observed on 2026-11-07.
-- Back up the database first. IDs and old emails are guards; this is not a generic seed.
-- This script changes directory metadata only and does not grant runtime permissions.
SET NAMES utf8mb4;
START TRANSACTION;

UPDATE users u JOIN job_titles j ON j.id = 70
SET u.job_title_id = j.id, u.job_title = j.title_name
WHERE u.id = 2 AND u.job_title_id = 1;

UPDATE users u JOIN job_titles j ON j.id = 4
SET u.job_title_id = j.id, u.job_title = j.title_name
WHERE u.id IN (11, 19) AND u.job_title_id = 8;

UPDATE users SET full_name = CONVERT(0x4E677579E1BB856E20486FC3A06E67205068C3BA63 USING utf8mb4), email = 'phuc.nguyen@demo.local'
WHERE id = 1304 AND email = 'doc.nguyen@company.local';
UPDATE users SET full_name = CONVERT(0x4CC3AA205468752048C3A0 USING utf8mb4), email = 'ha.le@demo.local'
WHERE id = 1305 AND email = 'vien.le@company.local';
UPDATE users SET full_name = CONVERT(0x5068616E20C490E1BBA963204C6F6E67 USING utf8mb4), email = 'long.phan@demo.local', branch_id = 4
WHERE id = 1306 AND email = 'test.phan@company.local';
UPDATE users SET full_name = CONVERT(0x4CC3AA204D696E68204B68C3B469 USING utf8mb4), email = 'khoi.le@demo.local'
WHERE id = 1307 AND email = 'test.le@company.local';

UPDATE departments SET branch_id = 4 WHERE id = 5 AND branch_id = 1;
UPDATE branches SET manager_id = 1304 WHERE id = 1 AND manager_id IS NULL;
UPDATE branches SET manager_id = 1306 WHERE id = 4 AND manager_id = 3;
UPDATE users u JOIN departments d ON d.id = u.department_id
SET u.department = d.department_name
WHERE u.department IS NULL OR u.department <> d.department_name;

COMMIT;

SELECT id,email,HEX(full_name),branch_id,department_id,job_title_id,HEX(job_title),role FROM users ORDER BY id;
SELECT id,branch_id,manager_id FROM departments ORDER BY id;
SELECT id,manager_id FROM branches ORDER BY id;
