#!/usr/bin/env node
// One-time clone rehearsal before V83 reaches the local source database.
import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const clone = 'attendance_title_rehearsal_20261125';
const mysql = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql -uroot --default-character-set=utf8mb4';
function docker(args, input) {
  const result = spawnSync('docker', args, { input, encoding: 'utf8', maxBuffer: 32 * 1024 * 1024 });
  if (result.error || result.status !== 0) throw new Error(`Docker failure: ${result.stderr || result.error}`);
  return result.stdout;
}
const identity = docker(['exec', '-i', 'attendance-db', 'sh', '-c', `${mysql} -N -B attendance_current`],
  'SELECT @@server_uuid,(SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history),(SELECT COUNT(*) FROM users);').trim().split('\t');
if (identity.join('|') !== '8f4a12e8-99ec-11f1-ba9e-2e38c254d64d|82|20')
  throw new Error('Nguồn không phải demo V82/20 user');
const exists = docker(['exec', '-i', 'attendance-db', 'sh', '-c', `${mysql} -N -B`],
  `SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='${clone}';`).trim();
if (exists !== '0') throw new Error('Clone rehearsal đã tồn tại; không ghi đè');
docker(['exec', '-i', 'attendance-db', 'sh', '-c', mysql],
  `CREATE DATABASE ${clone} CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;`);
const dump = docker(['exec', 'attendance-db', 'sh', '-c',
  'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump -uroot --single-transaction --routines --triggers --hex-blob --no-tablespaces attendance_current']);
if (!dump.includes('Dump completed')) throw new Error('Dump rehearsal thiếu footer');
docker(['exec', '-i', 'attendance-db', 'sh', '-c', `${mysql} ${clone}`], dump);
const migration = readFileSync('core-backend/src/main/resources/db/migration/V83__snapshot_assignment_domain_and_allowance_domain.sql', 'utf8');
docker(['exec', '-i', 'attendance-db', 'sh', '-c', `${mysql} ${clone}`], migration);
const schema = docker(['exec', '-i', 'attendance-db', 'sh', '-c', `${mysql} -N -B ${clone}`],
  `SELECT (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='${clone}'
    AND table_name='employment_assignment_versions' AND column_name='domain'),
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='${clone}'
    AND table_name='job_title_allowance_rules' AND column_name='domain');`).trim();
if (schema !== '1\t1') throw new Error(`V83 schema rehearsal thất bại: ${schema}`);
console.log(JSON.stringify({ clone, sourceVersion: 82, migration: 'V83', schema: 'passed' }));
