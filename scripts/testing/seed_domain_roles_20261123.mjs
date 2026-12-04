#!/usr/bin/env node
// Historical V81/13-user -> V81/16-user seed only. For V82/20 users use
// seed_role_domain_foundation_20261123.mjs. Never print credentials.
import { spawnSync } from 'node:child_process';
import { closeSync, mkdirSync, openSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const database = 'attendance_current';
const container = 'attendance-db';
const mysql = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --user=root --batch --raw --skip-column-names --default-character-set=utf8mb4';
const expectedUuid = '8f4a12e8-99ec-11f1-ba9e-2e38c254d64d';
const privateDir = resolve('.local-backups/domain-role-seed-20261123');
const targets = [
  ['admin@congty.com', 'TECH', 'SYS_ADMIN', 'ROLE_ADMIN'],
  ['ceo@demo.local', 'GENERAL', 'CEO', 'ROLE_DIRECTOR'],
  ['nhung.dh@demo.local', 'HR', 'DEPT_HEAD', 'ROLE_MANAGER'],
  ['cb.specialist@demo.local', 'PAYROLL', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
  ['chief.accountant@demo.local', 'PAYROLL', 'DEPT_HEAD', 'ROLE_MANAGER'],
  ['manager.tech@demo.local', 'TECH', 'DEPT_HEAD', 'ROLE_MANAGER'],
  ['manager.hn@demo.local', 'BUSINESS', 'DEPT_HEAD', 'ROLE_MANAGER'],
  ['manager.child@demo.local', 'BUSINESS', 'DEPT_HEAD', 'ROLE_MANAGER'],
  ['manager.hcm@demo.local', 'BUSINESS', 'DEPT_HEAD', 'ROLE_MANAGER'],
  ['employee.hn@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
  ['employee.peer@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
  ['employee.child@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
  ['employee.hcm@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
  ['director.hcm@demo.local', 'BUSINESS', 'DIRECTOR', 'ROLE_DIRECTOR'],
  ['hr.staff@demo.local', 'HR', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
  ['tech.staff@demo.local', 'TECH', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
];
const newAccounts = [
  ['director.hcm@demo.local', 'Nguyễn Minh Giang', 'DEMO_OPERATIONS_HCM', 'DIRECTOR', 'ROLE_DIRECTOR'],
  ['hr.staff@demo.local', 'Lê Thu Hương', 'DEMO_HR', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
  ['tech.staff@demo.local', 'Trần Hải Nam', 'DEMO_TECH', 'OFFICIAL_STAFF', 'ROLE_STAFF'],
];
const quote = (value) => `'${value.replaceAll("'", "''")}'`;

function runDocker(args, input) {
  const result = spawnSync('docker', args, { input, encoding: 'utf8', maxBuffer: 16 * 1024 * 1024 });
  if (result.error || result.status !== 0) throw new Error(`Docker thất bại (exit ${result.status ?? 'unavailable'})`);
  return result.stdout;
}

function query(statement) {
  return runDocker(['exec', '-i', container, 'sh', '-c', mysql], `USE ${database};\n${statement}\n`)
    .trim().split(/\r?\n/).filter(Boolean).map((line) => line.split('\t'));
}

function inventory() {
  return {
    identity: query('SELECT DATABASE(), @@server_uuid, @@version, @@foreign_key_checks;')[0],
    migration: query('SELECT MAX(CAST(version AS UNSIGNED)), SUM(success=0) FROM flyway_schema_history;')[0],
    domains: query('SELECT domain, COUNT(*) FROM departments GROUP BY domain ORDER BY domain;'),
    org: query(`SELECT d.department_code, d.domain, b.branch_code, COALESCE(u.email,'')
      FROM departments d JOIN branches b ON b.id=d.branch_id LEFT JOIN users u ON u.id=d.manager_id
      ORDER BY d.department_code;`),
    branchHeads: query(`SELECT b.branch_code, COALESCE(u.email,'') FROM branches b
      LEFT JOIN users u ON u.id=b.manager_id ORDER BY b.branch_code;`),
    roles: query('SELECT role_code, is_system_default FROM system_roles ORDER BY role_code;'),
    columns: query(`SELECT table_name, column_name, is_nullable, column_default FROM information_schema.columns
      WHERE table_schema='attendance_current' AND table_name IN
      ('users','job_titles','user_roles','authority_sources','permission_grants','departments','branches')
      ORDER BY table_name, ordinal_position;`),
    roleScopeCounts: query(`SELECT sr.role_code, COUNT(DISTINCT rp.permission_id), COUNT(DISTINCT rpst.permission_id)
      FROM system_roles sr LEFT JOIN role_permissions rp ON rp.role_id=sr.id
      LEFT JOIN role_permission_scope_types rpst ON rpst.role_id=sr.id
      GROUP BY sr.id, sr.role_code ORDER BY sr.role_code;`),
    roleScopeTypes: query(`SELECT sr.role_code, rpst.scope_type, COUNT(*) FROM role_permission_scope_types rpst
      JOIN system_roles sr ON sr.id=rpst.role_id
      WHERE sr.role_code IN ('ROLE_ADMIN','ROLE_DIRECTOR','ROLE_MANAGER','ROLE_STAFF')
      GROUP BY sr.role_code, rpst.scope_type ORDER BY sr.role_code, rpst.scope_type;`),
    activeSourceTypes: query(`SELECT a.source_type, COUNT(*) FROM authority_sources a
      JOIN users u ON u.id=a.subject_id WHERE a.status='ACTIVE'
      GROUP BY a.source_type ORDER BY a.source_type;`),
    sourceIndexes: query(`SELECT index_name, non_unique, GROUP_CONCAT(column_name ORDER BY seq_in_index)
      FROM information_schema.statistics WHERE table_schema='attendance_current'
      AND table_name='authority_sources' GROUP BY index_name, non_unique ORDER BY index_name;`),
    roleChecks: query(`SELECT tc.table_name, tc.constraint_name, cc.check_clause
      FROM information_schema.table_constraints tc JOIN information_schema.check_constraints cc
      ON cc.constraint_schema=tc.constraint_schema AND cc.constraint_name=tc.constraint_name
      WHERE tc.table_schema='attendance_current' AND tc.table_name IN ('users','job_titles')
      AND tc.constraint_type='CHECK' ORDER BY tc.table_name,tc.constraint_name;`),
    jobTitles: query('SELECT title_code, level, default_role, status FROM job_titles ORDER BY title_code;'),
    accounts: query(`SELECT u.email, d.domain, jt.title_code, u.role,
      COALESCE(GROUP_CONCAT(DISTINCT sr.role_code ORDER BY sr.role_code), ''),
      (SELECT COUNT(*) FROM permission_grants pg WHERE pg.subject_id=u.id AND pg.status='ACTIVE')
      FROM users u LEFT JOIN departments d ON d.id=u.department_id
      LEFT JOIN job_titles jt ON jt.id=u.job_title_id
      LEFT JOIN user_roles ur ON ur.user_id=u.id LEFT JOIN system_roles sr ON sr.id=ur.role_id
      GROUP BY u.id, u.email, d.domain, jt.title_code, u.role ORDER BY u.email;`),
  };
}

function backup() {
  mkdirSync(privateDir, { recursive: true });
  const path = resolve(privateDir, `before-seed-${new Date().toISOString().replaceAll(':', '-')}.sql`);
  const fd = openSync(path, 'wx', 0o600);
  try {
    const command = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump --user=root --single-transaction --routines --triggers --events --hex-blob --no-tablespaces --set-gtid-purged=OFF --databases attendance_current';
    const result = spawnSync('docker', ['exec', container, 'sh', '-c', command],
      { stdio: ['ignore', fd, 'pipe'] });
    if (result.error || result.status !== 0) throw new Error(`Backup thất bại (exit ${result.status ?? 'unavailable'})`);
  } finally { closeSync(fd); }
  if (!readFileSync(path).subarray(-1024).toString('utf8').includes('Dump completed')) {
    throw new Error('Backup thiếu footer hoàn tất');
  }
  return path;
}

function assertBefore(snapshot) {
  if (snapshot.identity[0] !== database || snapshot.identity[1] !== expectedUuid || snapshot.identity[3] !== '1'
      || snapshot.migration[0] !== '81' || snapshot.migration[1] !== '0') throw new Error('Sai DB/UUID/Flyway/FK');
  if (snapshot.accounts.length !== 13 || snapshot.jobTitles.length !== 7 || snapshot.domains.length !== 5) {
    throw new Error('Dữ liệu nguồn đã thay đổi; dừng seed');
  }
  if (targets.slice(0, 13).some(([email, domain]) => !snapshot.accounts.some((a) => a[0] === email && a[1] === domain))) {
    throw new Error('Thiếu tài khoản hoặc sai domain nguồn');
  }
  if (targets.some(([, , , role]) => !snapshot.roles.some((r) => r[0] === role))) throw new Error('Thiếu role đích');
  if (newAccounts.some(([email]) => snapshot.accounts.some((a) => a[0] === email))) throw new Error('User mới đã tồn tại');
}

function isFinal(snapshot) {
  return snapshot.accounts.length === 16
    && snapshot.accounts.every((a) => Number(a[5]) > 0
      && targets.some((t) => t[0] === a[0] && t[1] === a[1]
        && t[2] === a[2] && t[3] === a[3] && t[3] === a[4]))
    && snapshot.jobTitles.filter((t) => t[3] === 'ACTIVE').length === 5
    && snapshot.activeSourceTypes.length === 1 && snapshot.activeSourceTypes[0][1] === '16';
}

async function verifyLogin(snapshot) {
  if (!isFinal(snapshot)) throw new Error('Ma trận dữ liệu chưa đạt, dừng kiểm login');
  const password = readFileSync(resolve('.local-backups/reset-demo-implementation-20261104/demo-password.private'), 'utf8').trim();
  if (!password) throw new Error('Thiếu credential private');
  const results = [];
  for (const [email, domain, title, role] of targets) {
    const response = await fetch('http://localhost:5173/api/v1/auth/login', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    });
    const body = await response.json();
    const passed = response.ok && body.success === true;
    results.push({ email, domain, title, role, passed });
    if (!passed) throw new Error(`Đăng nhập thất bại: ${email}, HTTP ${response.status}`);
  }
  console.log(JSON.stringify({ loginPassed: results.length, results }, null, 2));
}

function seedSql() {
  const titles = [
    ['CEO', 'Tổng Giám đốc', 2, 'ROLE_DIRECTOR', 'Tổng Giám đốc điều hành toàn công ty'],
    ['DIRECTOR', 'Giám đốc Chi nhánh', 1, 'ROLE_DIRECTOR', 'Giám đốc điều hành chi nhánh'],
    ['DEPT_HEAD', 'Trưởng phòng', 1, 'ROLE_MANAGER', 'Quản lý toàn bộ phòng ban chuyên môn'],
    ['OFFICIAL_STAFF', 'Nhân viên', 1, 'ROLE_STAFF', 'Nhân sự thực thi tác nghiệp'],
    ['SYS_ADMIN', 'Quản trị viên Hệ thống', 1, 'ROLE_ADMIN', 'Vận hành kỹ thuật, bảo mật và cấu hình'],
  ];
  const lines = ['USE attendance_current;',
    'CREATE TEMPORARY TABLE seed_targets (email VARCHAR(255) PRIMARY KEY, domain VARCHAR(50), title_code VARCHAR(50), role_code VARCHAR(50));',
    `INSERT INTO seed_targets VALUES ${targets.map((row) => `(${row.map(quote).join(',')})`).join(',')};`,
    'START TRANSACTION;',
    "UPDATE job_titles SET status='INACTIVE' WHERE title_code LIKE 'DEMO_%';",
    `INSERT INTO job_titles (title_code,title_name,level,default_role,status,description) VALUES ${titles.map(([code,name,level,role,desc]) => `(${quote(code)},${quote(name)},${level},${quote(role)},'ACTIVE',${quote(desc)})`).join(',')} ON DUPLICATE KEY UPDATE title_name=VALUES(title_name),level=VALUES(level),default_role=VALUES(default_role),status='ACTIVE',description=VALUES(description);`,
    `INSERT IGNORE INTO job_title_permissions(job_title_id,permission_id)
      SELECT jt.id,jtp.permission_id FROM job_titles jt CROSS JOIN job_titles prior
      JOIN job_title_permissions jtp ON jtp.job_title_id=prior.id
      WHERE jt.title_code IN ('CEO','DIRECTOR','DEPT_HEAD','OFFICIAL_STAFF','SYS_ADMIN')
        AND prior.title_code='DEMO_EMPLOYEE';`,
  ];
  for (const [email, name, department, title, role] of newAccounts) {
    lines.push(`INSERT INTO users (full_name,email,password,role,job_title_id,job_title,branch_id,department_id,status,must_change_password,leave_balance,shift_id)
      SELECT ${quote(name)},${quote(email)},sample.password,${quote(role)},jt.id,jt.title_name,d.branch_id,d.id,'ACTIVE',1,12,sample.shift_id
      FROM users sample JOIN departments d ON d.department_code=${quote(department)}
      JOIN job_titles jt ON jt.title_code=${quote(title)} WHERE sample.email='employee.hn@demo.local';`);
  }
  lines.push(`UPDATE users u JOIN seed_targets t ON t.email=u.email JOIN departments d ON d.id=u.department_id AND d.domain=t.domain
    JOIN job_titles jt ON jt.title_code=t.title_code SET u.job_title_id=jt.id,u.job_title=jt.title_name,u.role=t.role_code;`);
  lines.push(`UPDATE branches b JOIN users u ON u.email='director.hcm@demo.local' SET b.manager_id=u.id WHERE b.branch_code='DEMO_HCM';`);
  lines.push(`UPDATE permission_grants pg JOIN authority_sources a ON a.id=pg.source_id
    JOIN users u ON u.id=a.subject_id JOIN seed_targets t ON t.email=u.email
    SET pg.status='REVOKED',pg.valid_to=NOW() WHERE a.source_type='ROLE_APPOINTMENT' AND pg.status='ACTIVE';`);
  lines.push(`UPDATE authority_sources a JOIN users u ON u.id=a.subject_id JOIN seed_targets t ON t.email=u.email
    SET a.status='REVOKED',a.valid_to=NOW() WHERE a.source_type='ROLE_APPOINTMENT' AND a.status='ACTIVE';`);
  lines.push('DELETE ur FROM user_roles ur JOIN users u ON u.id=ur.user_id JOIN seed_targets t ON t.email=u.email;');
  lines.push(`INSERT INTO user_roles(user_id,role_id) SELECT u.id,sr.id FROM seed_targets t
    JOIN users u ON u.email=t.email JOIN system_roles sr ON sr.role_code=t.role_code;`);
  lines.push(`INSERT INTO authority_sources(subject_id,source_type,role_assignment_ref,status,valid_from)
    SELECT u.id,'ROLE_APPOINTMENT',CONCAT('ROLE_ASSIGNMENT:',u.id,':',sr.id),'ACTIVE',NOW()
    FROM seed_targets t JOIN users u ON u.email=t.email JOIN system_roles sr ON sr.role_code=t.role_code;`);
  lines.push(`INSERT INTO permission_grants(subject_id,source_id,permission_id,scope_id,status,valid_from)
    SELECT u.id,a.id,rpst.permission_id,sc.id,'ACTIVE',NOW()
    FROM seed_targets t JOIN users u ON u.email=t.email
    JOIN system_roles sr ON sr.role_code=t.role_code
    JOIN authority_sources a ON a.subject_id=u.id AND a.source_type='ROLE_APPOINTMENT'
      AND a.status='ACTIVE' AND a.role_assignment_ref=CONCAT('ROLE_ASSIGNMENT:',u.id,':',sr.id)
    JOIN role_permission_scope_types rpst ON rpst.role_id=sr.id
    JOIN authorization_scopes sc ON sc.scope_type=rpst.scope_type AND (
      (rpst.scope_type='SCOPE_SELF' AND sc.target_key='SELF') OR
      (rpst.scope_type='SCOPE_TENANT' AND sc.target_key='TENANT') OR
      (rpst.scope_type='SCOPE_DEPT_DIRECT' AND sc.department_id IN (SELECT id FROM departments WHERE manager_id=u.id)) OR
      (rpst.scope_type='SCOPE_UNIT_TREE' AND sc.department_id IN (SELECT id FROM departments WHERE manager_id=u.id)) OR
      (rpst.scope_type='SCOPE_ASSIGNED_BRANCH' AND sc.branch_id IN (SELECT id FROM branches WHERE manager_id=u.id))
    );`);
  lines.push('COMMIT;');
  return lines.join('\n');
}

if (process.argv.length > 3 || (process.argv[2] && !['--summary','--apply','--verify-login'].includes(process.argv[2]))) {
  throw new Error('Chỉ hỗ trợ --summary, --apply hoặc --verify-login');
}
const snapshot = inventory();
if (process.argv[2] === '--verify-login') {
  await verifyLogin(snapshot);
  process.exit(0);
}
if (process.argv[2] === '--apply') {
  if (isFinal(snapshot)) {
    console.log(JSON.stringify({ completed: true, noOp: true, users: 16 }));
    process.exit(0);
  }
  assertBefore(snapshot);
  const path = backup();
  runDocker(['exec','-i',container,'sh','-c',mysql], seedSql());
  const after = inventory();
  if (!isFinal(after)) {
    throw new Error('Hậu kiểm tài khoản/role không đạt; giữ backup và dừng');
  }
  console.log(JSON.stringify({ completed: true, backup: path, users: after.accounts.length,
    activeTitles: after.jobTitles.filter((t) => t[3] === 'ACTIVE'),
    grants: after.accounts.map((a) => [a[0], a[5]]) }, null, 2));
  process.exit(0);
}
console.log(JSON.stringify(process.argv[2] === '--summary'
  ? { identity: snapshot.identity, migration: snapshot.migration, domains: snapshot.domains,
      roles: snapshot.roles, jobTitles: snapshot.jobTitles, activeSourceTypes: snapshot.activeSourceTypes,
      sourceIndexes: snapshot.sourceIndexes,
      roleChecks: snapshot.roleChecks,
      accounts: snapshot.accounts }
  : snapshot, null, 2));
