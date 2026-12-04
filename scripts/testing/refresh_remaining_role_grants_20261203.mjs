import { spawnSync } from 'node:child_process';
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';

const database = process.argv[2];
if (process.argv[3] && process.argv[3] !== '--backup-only') throw new Error('Unknown option');
const environments = { attendance_current: 'http://127.0.0.1:8080', remaining_flow_qa_20261128: 'http://127.0.0.1:18086', remaining_fix_clean_qa_20261203: 'http://127.0.0.1:18087' };
const api = environments[database];
if (!api) throw new Error('Only the verified source or payroll fix QA clone is allowed');
const folder = `.local-backups/remaining-grant-fix-20261203/${database}-${Date.now()}`;
const mysql = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql -uroot -N -B';
function docker(args, input) {
  const r = spawnSync('docker', args, { input, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
  if (r.status !== 0 || r.error) throw new Error('Docker database command failed');
  return r.stdout;
}
function query(sql) { return docker(['exec', '-i', 'attendance-db', 'sh', '-c', `${mysql} ${database}`], sql).trim(); }
const guard = query('SELECT @@server_uuid,(SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history),(SELECT COUNT(*) FROM users WHERE id BETWEEN 1302 AND 1321),(SELECT COUNT(*) FROM job_titles);');
if (!['83','84'].some(version => guard === `8f4a12e8-99ec-11f1-ba9e-2e38c254d64d\t${version}\t20\t6`)) throw new Error('Unexpected database identity or baseline');
const identitySql = `SELECT u.id,u.email,u.role,u.department_id,u.job_title_id,ur.role_id,ul.level
 FROM users u JOIN user_roles ur ON ur.user_id=u.id
 JOIN user_role_levels ul ON ul.user_id=u.id AND ul.role_id=ur.role_id ORDER BY u.id;`;
const before = query(identitySql);
const actors = before.split('\n').map(line => line.trim().split('\t'))
  .filter(row => ['1303', '1304'].includes(row[0]));
if (actors.length !== 2) throw new Error('Expected CEO and HR manager');
const catalogSql = `SELECT CONCAT(domain,':',permission_id) FROM domain_permissions ORDER BY domain,permission_id; SELECT id,code FROM permissions ORDER BY id;`;
const catalog = query(catalogSql);
const password = readFileSync('.local-backups/reset-demo-implementation-20261104/demo-password.private', 'utf8').trim();
const login = await fetch(`${api}/api/v1/auth/login`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: 'admin@congty.com', password }) });
const auth = await login.json();
if (!login.ok || !auth.data?.token) throw new Error('Admin login failed');
mkdirSync(folder, { recursive: true });
const dump = docker(['exec', 'attendance-db', 'sh', '-c', `export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump -uroot --single-transaction --routines --triggers --hex-blob --no-tablespaces ${database}`]);
if (!dump.includes('Dump completed')) throw new Error('Incomplete backup');
writeFileSync(`${folder}/before.private.sql`, dump);
writeFileSync(`${folder}/identities.private.tsv`, before);
if (process.argv[3] === '--backup-only') {
  console.log(JSON.stringify({ database, backup: folder, modified: false }));
  process.exit(0);
}
for (const row of actors) {
  const response = await fetch(`${api}/api/v1/users/${row[0]}/roles`, { method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${auth.data.token}` }, body: JSON.stringify({ userId: Number(row[0]), roleIds: [Number(row[5])], roleLevel: Number(row[6]) }) });
  const result = await response.json();
  if (!response.ok || !result.success) throw new Error(`Provision failed for user ${row[0]}; backup ${folder}`);
}
if (query(identitySql) !== before || query(catalogSql) !== catalog) throw new Error('Identity or catalog changed unexpectedly');
console.log(JSON.stringify({ database, refreshed: actors.length, identitiesUnchanged: true, catalogsUnchanged: true, backup: folder }));
