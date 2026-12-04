#!/usr/bin/env node
// Guarded cleanup for the local 20-account demo database after Flyway V83.
import { spawnSync } from 'node:child_process';
import { closeSync, mkdirSync, openSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const rehearsalDatabase = 'attendance_title_rehearsal_20261125';
const database = process.env.TITLE_CLEANUP_DATABASE || 'attendance_current';
if (!['attendance_current', rehearsalDatabase].includes(database))
  throw new Error('Chỉ cho phép nguồn demo hoặc clone rehearsal cố định');
const expectedUuid = '8f4a12e8-99ec-11f1-ba9e-2e38c254d64d';
const retained = ['CEO', 'DIRECTOR', 'DEPT_HEAD', 'OFFICIAL_STAFF', 'SYS_ADMIN', 'INTERN'];
const obsolete = ['DEMO_ADMIN_IT', 'DEMO_CEO', 'DEMO_EMPLOYEE', 'DEMO_HR_HEAD',
  'DEMO_PAYROLL_HEAD', 'DEMO_PAYROLL_MAKER', 'DEMO_UNIT_MANAGER',
  'HR_SPECIALIST', 'PAYROLL_SPECIALIST'];
const expected = [...retained, ...obsolete].sort();

function docker(args, input) {
  const result = spawnSync('docker', args, { input, encoding: 'utf8', maxBuffer: 16 * 1024 * 1024 });
  if (result.error || result.status !== 0) throw new Error(`Docker failed: ${result.stderr || result.error}`);
  return result.stdout;
}
function query(sql) {
  return docker(['exec', '-i', 'attendance-db', 'sh', '-c',
    `export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql -uroot -N -B --default-character-set=utf8mb4 ${database}`], sql)
    .trim().split(/\r?\n/).filter(Boolean).map(line => line.split('\t'));
}
function state() {
  return {
    identity: query('SELECT DATABASE(),@@server_uuid,@@foreign_key_checks;')[0],
    flyway: query('SELECT MAX(CAST(version AS UNSIGNED)),SUM(success=0) FROM flyway_schema_history;')[0],
    titles: query('SELECT title_code,status FROM job_titles ORDER BY title_code;'),
    users: query('SELECT COUNT(*) FROM users;')[0][0],
    assignments: query('SELECT COUNT(*) FROM employment_assignment_versions;')[0][0],
    allowances: query('SELECT COUNT(*) FROM job_title_allowance_rules;')[0][0],
    payrollLines: query('SELECT COUNT(*) FROM payroll_lines;')[0][0],
  };
}
function assertBaseline(value, completed) {
  if (value.identity[0] !== database || value.identity[1] !== expectedUuid || value.identity[2] !== '1'
      || value.flyway[0] !== (database === rehearsalDatabase ? '82' : '83')
      || value.flyway[1] !== '0' || value.users !== '20'
      || value.assignments !== '12' || value.allowances !== '6' || value.payrollLines !== '0') {
    throw new Error('Không đúng database demo V83/20 user/12 bổ nhiệm/6 phụ cấp; dừng trước khi ghi');
  }
  const codes = value.titles.map(row => row[0]);
  if (JSON.stringify(codes) !== JSON.stringify(completed ? retained.slice().sort() : expected))
    throw new Error(`Danh mục chức danh khác baseline ${completed ? 'sau' : 'trước'} cleanup`);
  if (completed && value.titles.some(row => row[1] !== 'ACTIVE'))
    throw new Error('Có chức danh chuẩn không hoạt động');
}
function backup() {
  const dir = resolve('.local-backups/domain-role-seed-20261123');
  mkdirSync(dir, { recursive: true });
  const path = resolve(dir, `before-title-consolidation-${new Date().toISOString().replaceAll(':', '-')}.sql`);
  const fd = openSync(path, 'wx', 0o600);
  try {
    const result = spawnSync('docker', ['exec', 'attendance-db', 'sh', '-c',
      `export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump -uroot --single-transaction --routines --triggers --events --hex-blob --no-tablespaces --set-gtid-purged=OFF --databases ${database}`],
    { stdio: ['ignore', fd, 'pipe'] });
    if (result.error || result.status !== 0) throw new Error('Backup thất bại');
  } finally { closeSync(fd); }
  if (!readFileSync(path).subarray(-1024).toString('utf8').includes('Dump completed'))
    throw new Error('Backup không có footer hoàn tất');
  return path;
}

const mode = process.argv[2] || '--inspect';
if (!['--inspect', '--apply', '--verify', '--verify-api', '--reprovision', '--backup-pre-v83'].includes(mode) || process.argv.length > 3)
  throw new Error('Chỉ hỗ trợ --inspect, --apply, --verify, --verify-api, --reprovision, --backup-pre-v83');
const before = state();
if (mode === '--backup-pre-v83') {
  if (database !== 'attendance_current' || before.identity[0] !== database
      || before.identity[1] !== expectedUuid || before.identity[2] !== '1'
      || before.flyway[0] !== '82' || before.flyway[1] !== '0' || before.users !== '20'
      || before.assignments !== '12' || before.allowances !== '6'
      || JSON.stringify(before.titles.map(row => row[0])) !== JSON.stringify(expected))
    throw new Error('Không đúng nguồn demo V82; không backup');
  console.log(JSON.stringify({ backup: backup(), version: 82, titles: before.titles.length }));
} else if (mode === '--inspect') {
  assertBaseline(before, false);
  console.log(JSON.stringify({ titles: before.titles, users: before.users,
    assignments: before.assignments, allowances: before.allowances }, null, 2));
} else if (mode === '--verify') {
  assertBaseline(before, true);
  const refs = query(`SELECT COUNT(*) FROM users u JOIN job_titles jt ON jt.id=u.job_title_id
    WHERE jt.title_code NOT IN ('CEO','DIRECTOR','DEPT_HEAD','OFFICIAL_STAFF','SYS_ADMIN','INTERN');`)[0][0];
  const old = query(`SELECT COUNT(*) FROM job_titles WHERE title_code LIKE 'DEMO_%'
    OR title_code IN ('HR_SPECIALIST','PAYROLL_SPECIALIST');`)[0][0];
  const rules = query(`SELECT jt.title_code,a.domain,a.monthly_amount FROM job_title_allowance_rules a
    JOIN job_titles jt ON jt.id=a.job_title_id ORDER BY jt.title_code,a.domain;`);
  const unresolved = query(`SELECT COUNT(*) FROM employment_assignment_versions e
    LEFT JOIN job_title_allowance_rules a ON a.job_title_id=e.job_title_id AND a.domain=e.domain
      AND a.effective_from <= e.effective_from AND (a.effective_to IS NULL OR a.effective_to >= e.effective_from)
    WHERE a.id IS NULL;`)[0][0];
  const staff = query(`SELECT COUNT(*) FROM users u JOIN job_titles jt ON jt.id=u.job_title_id
    WHERE u.email IN ('hr.staff@demo.local','cb.specialist@demo.local') AND jt.title_code='OFFICIAL_STAFF';`)[0][0];
  if (refs !== '0' || old !== '0' || rules.length !== 6 || unresolved !== '0' || staff !== '2')
    throw new Error('Hậu kiểm chức danh, lịch sử bổ nhiệm hoặc phụ cấp không đạt');
  console.log(JSON.stringify({ retainedTitles: before.titles.map(row => row[0]),
    obsoleteTitles: Number(old), invalidUserTitles: Number(refs),
    assignmentsWithoutAllowance: Number(unresolved), allowanceRules: rules }, null, 2));
} else if (mode === '--verify-api') {
  if (database !== 'attendance_current') throw new Error('Chỉ kiểm API nguồn demo');
  assertBaseline(before, true);
  const password = readFileSync(resolve('.local-backups/reset-demo-implementation-20261104/demo-password.private'), 'utf8').trim();
  const emails = query('SELECT email FROM users ORDER BY email;').map(row => row[0]);
  let adminToken;
  let ceoToken;
  const personalTokens = new Map();
  for (const email of emails) {
    const response = await fetch('http://localhost:8080/api/v1/auth/login', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    });
    const result = await response.json();
    if (!response.ok || !result.data?.token) throw new Error(`Đăng nhập thất bại: ${email}`);
    if (email === 'admin@congty.com') adminToken = result.data.token;
    if (email === 'ceo@demo.local') ceoToken = result.data.token;
    if (['employee.hn@demo.local', 'cb.specialist@demo.local'].includes(email))
      personalTokens.set(email, result.data.token);
  }
  const response = await fetch('http://localhost:8080/api/v1/job-titles?activeOnly=true', {
    headers: { Authorization: `Bearer ${adminToken}` },
  });
  const result = await response.json();
  const codes = (result.data || []).map(row => row.titleCode).sort();
  if (!response.ok || JSON.stringify(codes) !== JSON.stringify(retained.slice().sort()))
    throw new Error('API không trả đúng sáu chức danh chuẩn');
  const staffId = result.data.find(row => row.titleCode === 'OFFICIAL_STAFF')?.id;
  const allowanceResponse = await fetch(`http://localhost:8080/api/v1/compensation/job-titles/${staffId}/allowances`, {
    headers: { Authorization: `Bearer ${ceoToken}` },
  });
  const allowanceResult = await allowanceResponse.json();
  const staffRules = (allowanceResult.data || []).map(row => [row.domain, Number(row.monthlyAmount)]).sort((a, b) => a[0].localeCompare(b[0]));
  if (!allowanceResponse.ok || JSON.stringify(staffRules) !== JSON.stringify([['BUSINESS', 500000], ['PAYROLL', 1000000]]))
    throw new Error('API phụ cấp Nhân viên không trả đúng hai mức theo domain');
  for (const [email, expectedDomain] of [['employee.hn@demo.local', 'BUSINESS'], ['cb.specialist@demo.local', 'PAYROLL']]) {
    const ownResponse = await fetch('http://localhost:8080/api/v1/compensation/me', {
      headers: { Authorization: `Bearer ${personalTokens.get(email)}` },
    });
    const own = await ownResponse.json();
    const domains = (own.data?.titleAllowances || []).map(row => row.domain);
    if (!ownResponse.ok || !domains.includes(expectedDomain) || domains.some(domain => domain !== expectedDomain && domain !== 'ALL'))
      throw new Error(`Phụ cấp tự phục vụ sai domain: ${email}`);
  }
  console.log(JSON.stringify({ loginPassed: emails.length, activeJobTitles: codes,
    staffAllowanceRules: staffRules, ownAllowanceDomains: '2/2' }));
} else if (mode === '--reprovision') {
  if (database !== 'attendance_current') throw new Error('Chỉ reprovision nguồn demo');
  assertBaseline(before, true);
  query(`INSERT IGNORE INTO job_title_permissions (job_title_id,permission_id)
    SELECT jt.id,p.id FROM job_titles jt JOIN permissions p
      ON p.code IN ('attendance:export','payroll:export')
    WHERE jt.title_code='OFFICIAL_STAFF';`);
  const password = readFileSync(resolve('.local-backups/reset-demo-implementation-20261104/demo-password.private'), 'utf8').trim();
  const login = await fetch('http://localhost:8080/api/v1/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: 'admin@congty.com', password }),
  });
  const auth = await login.json();
  if (!login.ok || !auth.data?.token) throw new Error('Đăng nhập admin để cấp lại grant thất bại');
  const targets = query(`SELECT u.id,u.email,sr.id,url.level FROM users u
    JOIN user_roles ur ON ur.user_id=u.id JOIN system_roles sr ON sr.id=ur.role_id
    JOIN user_role_levels url ON url.user_id=u.id AND url.role_id=sr.id
    WHERE u.email IN ('hr.staff@demo.local','cb.specialist@demo.local') ORDER BY u.email;`);
  if (targets.length !== 2) throw new Error('Không đủ hai nhân viên cần cấp lại grant');
  for (const [userId, email, roleId, level] of targets) {
    const response = await fetch(`http://localhost:8080/api/v1/users/${userId}/roles`, {
      method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${auth.data.token}` },
      body: JSON.stringify({ userId: Number(userId), roleIds: [Number(roleId)], roleLevel: Number(level) }),
    });
    const result = await response.json();
    if (!response.ok || result.success !== true) throw new Error(`Cấp lại grant thất bại: ${email}`);
  }
  const required = query(`SELECT u.email,p.code FROM permission_grants pg
    JOIN users u ON u.id=pg.subject_id JOIN permissions p ON p.id=pg.permission_id
    WHERE pg.status='ACTIVE' AND ((u.email='hr.staff@demo.local' AND p.code IN ('user:onboard','attendance:export'))
      OR (u.email='cb.specialist@demo.local' AND p.code IN ('payroll:calculate','payroll:export')))
    GROUP BY u.email,p.code ORDER BY u.email;`);
  if (required.length !== 4) throw new Error('Thiếu grant HR hoặc Payroll sau cấp lại');
  console.log(JSON.stringify({ reprovisioned: targets.map(row => row[1]), requiredGrants: required }));
} else {
  assertBaseline(before, false);
  const backupPath = backup();
  const sql = `START TRANSACTION;
    UPDATE employment_assignment_versions e
      JOIN job_titles old ON old.id=e.job_title_id
      JOIN job_titles canonical ON canonical.title_code=CASE old.title_code
        WHEN 'DEMO_CEO' THEN 'CEO'
        WHEN 'DEMO_HR_HEAD' THEN 'DEPT_HEAD'
        WHEN 'DEMO_PAYROLL_HEAD' THEN 'DEPT_HEAD'
        WHEN 'DEMO_UNIT_MANAGER' THEN 'DEPT_HEAD'
        WHEN 'DEMO_PAYROLL_MAKER' THEN 'OFFICIAL_STAFF'
        WHEN 'DEMO_EMPLOYEE' THEN 'OFFICIAL_STAFF'
        ELSE old.title_code END
      SET e.job_title_id=canonical.id,
          e.domain=CASE old.title_code
            WHEN 'DEMO_CEO' THEN 'GENERAL'
            WHEN 'DEMO_HR_HEAD' THEN 'HR'
            WHEN 'DEMO_PAYROLL_HEAD' THEN 'PAYROLL'
            WHEN 'DEMO_PAYROLL_MAKER' THEN 'PAYROLL'
            WHEN 'DEMO_UNIT_MANAGER' THEN 'BUSINESS'
            WHEN 'DEMO_EMPLOYEE' THEN 'BUSINESS'
            ELSE e.domain END
      WHERE old.title_code LIKE 'DEMO_%';
    UPDATE job_title_allowance_rules a
      JOIN job_titles old ON old.id=a.job_title_id
      JOIN job_titles canonical ON canonical.title_code=CASE old.title_code
        WHEN 'DEMO_CEO' THEN 'CEO'
        WHEN 'DEMO_HR_HEAD' THEN 'DEPT_HEAD'
        WHEN 'DEMO_PAYROLL_HEAD' THEN 'DEPT_HEAD'
        WHEN 'DEMO_UNIT_MANAGER' THEN 'DEPT_HEAD'
        WHEN 'DEMO_PAYROLL_MAKER' THEN 'OFFICIAL_STAFF'
        WHEN 'DEMO_EMPLOYEE' THEN 'OFFICIAL_STAFF'
        ELSE old.title_code END
      SET a.job_title_id=canonical.id,
          a.domain=CASE old.title_code
            WHEN 'DEMO_CEO' THEN 'GENERAL'
            WHEN 'DEMO_HR_HEAD' THEN 'HR'
            WHEN 'DEMO_PAYROLL_HEAD' THEN 'PAYROLL'
            WHEN 'DEMO_PAYROLL_MAKER' THEN 'PAYROLL'
            WHEN 'DEMO_UNIT_MANAGER' THEN 'BUSINESS'
            WHEN 'DEMO_EMPLOYEE' THEN 'BUSINESS'
            ELSE a.domain END
      WHERE old.title_code LIKE 'DEMO_%';
    UPDATE users u JOIN job_titles old ON old.id=u.job_title_id
      JOIN job_titles canonical ON canonical.title_code='OFFICIAL_STAFF'
      SET u.job_title_id=canonical.id,u.job_title=canonical.title_name
      WHERE old.title_code IN ('HR_SPECIALIST','PAYROLL_SPECIALIST');
    DELETE FROM job_titles WHERE title_code IN (${obsolete.map(code => `'${code}'`).join(',')});
    COMMIT;`;
  try { query(sql); } catch (error) { throw new Error(`${error.message}; backup: ${backupPath}`); }
  console.log(JSON.stringify({ completed: true, backup: backupPath, titles: state().titles }, null, 2));
}
