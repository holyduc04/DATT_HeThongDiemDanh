#!/usr/bin/env node
// Rehearse V82 against an isolated database in the existing MySQL container.
import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const clone = 'attendance_role_rehearsal_20261123';
const mysql = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql -uroot --default-character-set=utf8mb4';
function docker(args, input) {
  const result = spawnSync('docker', args, { input, encoding:'utf8', maxBuffer:16*1024*1024 });
  if (result.error || result.status !== 0) throw new Error(`Docker exit ${result.status ?? 'unavailable'}`);
  return result.stdout;
}
const identity = docker(['exec','-i','attendance-db','sh','-c',mysql+' -N -B attendance_current'],
  'SELECT @@server_uuid,MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history;').trim().split('\t');
if (identity[0] !== '8f4a12e8-99ec-11f1-ba9e-2e38c254d64d' || identity[1] !== '81')
  throw new Error('Source không phải V81 baseline');
const exists = docker(['exec','-i','attendance-db','sh','-c',mysql+' -N -B'],
  `SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='${clone}';`).trim();
if (exists !== '0') throw new Error('Clone rehearsal đã tồn tại; không ghi đè');
docker(['exec','-i','attendance-db','sh','-c',mysql], `CREATE DATABASE ${clone} CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;`);
const dump = docker(['exec','attendance-db','sh','-c',
  'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump -uroot --single-transaction --routines --triggers --hex-blob --no-tablespaces attendance_current']);
if (!dump.includes('Dump completed')) throw new Error('Clone dump thiếu footer');
docker(['exec','-i','attendance-db','sh','-c',mysql+` ${clone}`], dump);
const migration = readFileSync('core-backend/src/main/resources/db/migration/V82__role_domain_foundation.sql','utf8');
docker(['exec','-i','attendance-db','sh','-c',mysql+` ${clone}`], migration);
const verify = docker(['exec','-i','attendance-db','sh','-c',mysql+` -N -B ${clone}`],
  `SELECT (SELECT COUNT(*) FROM user_role_levels),(SELECT COUNT(*) FROM system_roles WHERE role_code='ROLE_INTERN'),
   (SELECT COUNT(*) FROM job_titles WHERE title_code IN ('INTERN','HR_SPECIALIST','PAYROLL_SPECIALIST')),
   (SELECT level FROM user_role_levels url JOIN user_roles ur ON ur.user_id=url.user_id AND ur.role_id=url.role_id
    JOIN users u ON u.id=ur.user_id WHERE u.email='ceo@demo.local' LIMIT 1);`).trim();
if (verify !== '16\t1\t3\t2') throw new Error(`V82 rehearsal failed: ${verify}`);
console.log(JSON.stringify({clone, roleLevels:16, internRole:1, addedTitles:3, ceoLevel:2, result:'passed'}));
