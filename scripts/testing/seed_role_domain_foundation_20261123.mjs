#!/usr/bin/env node
// Apply after Flyway V82 and the corresponding backend build. Never print credentials.
import { spawnSync } from 'node:child_process';
import { closeSync, mkdirSync, openSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const database = 'attendance_current';
const expectedUuid = '8f4a12e8-99ec-11f1-ba9e-2e38c254d64d';
const api = 'http://localhost:8080';
const cohort = [
  ['admin@congty.com', 'TECH', 'SYS_ADMIN', 'ROLE_ADMIN', 0],
  ['ceo@demo.local', 'GENERAL', 'CEO', 'ROLE_DIRECTOR', 2],
  ['nhung.dh@demo.local', 'HR', 'DEPT_HEAD', 'ROLE_MANAGER', 1],
  ['hr.staff@demo.local', 'HR', 'HR_SPECIALIST', 'ROLE_STAFF', 0],
  ['chief.accountant@demo.local', 'PAYROLL', 'DEPT_HEAD', 'ROLE_MANAGER', 1],
  ['cb.specialist@demo.local', 'PAYROLL', 'PAYROLL_SPECIALIST', 'ROLE_STAFF', 0],
  ['manager.tech@demo.local', 'TECH', 'DEPT_HEAD', 'ROLE_MANAGER', 1],
  ['tech.staff@demo.local', 'TECH', 'OFFICIAL_STAFF', 'ROLE_STAFF', 0],
  ['director.hcm@demo.local', 'BUSINESS', 'DIRECTOR', 'ROLE_DIRECTOR', 1],
  ['manager.hn@demo.local', 'BUSINESS', 'DEPT_HEAD', 'ROLE_MANAGER', 1],
  ['manager.child@demo.local', 'BUSINESS', 'DEPT_HEAD', 'ROLE_MANAGER', 1],
  ['manager.hcm@demo.local', 'BUSINESS', 'DEPT_HEAD', 'ROLE_MANAGER', 1],
  ['employee.hn@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF', 0],
  ['employee.peer@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF', 0],
  ['employee.child@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF', 0],
  ['employee.hcm@demo.local', 'BUSINESS', 'OFFICIAL_STAFF', 'ROLE_STAFF', 0],
  ['intern.hr@demo.local', 'HR', 'INTERN', 'ROLE_INTERN', 0],
  ['intern.payroll@demo.local', 'PAYROLL', 'INTERN', 'ROLE_INTERN', 0],
  ['intern.tech@demo.local', 'TECH', 'INTERN', 'ROLE_INTERN', 0],
  ['intern.business@demo.local', 'BUSINESS', 'INTERN', 'ROLE_INTERN', 0],
];
const interns = [
  ['intern.hr@demo.local', 'Thực tập sinh nhân sự', 'hr.staff@demo.local'],
  ['intern.payroll@demo.local', 'Thực tập sinh tiền lương', 'cb.specialist@demo.local'],
  ['intern.tech@demo.local', 'Thực tập sinh kỹ thuật', 'tech.staff@demo.local'],
  ['intern.business@demo.local', 'Thực tập sinh kinh doanh', 'employee.hn@demo.local'],
];
const profileAccounts = [
  ['director.hcm@demo.local','DEMO_DIR_HCM','ACTIVE'],
  ['hr.staff@demo.local','DEMO_HR_STAFF','ACTIVE'],
  ['tech.staff@demo.local','DEMO_TECH_STAFF','ACTIVE'],
  ['intern.hr@demo.local','DEMO_INTERN_HR','INTERN'],
  ['intern.payroll@demo.local','DEMO_INTERN_PAY','INTERN'],
  ['intern.tech@demo.local','DEMO_INTERN_TECH','INTERN'],
  ['intern.business@demo.local','DEMO_INTERN_BUS','INTERN'],
];
const quote = value => `'${value.replaceAll("'", "''")}'`;
function docker(args, input) {
  const result = spawnSync('docker', args, { input, encoding: 'utf8', maxBuffer: 16 * 1024 * 1024 });
  if (result.error || result.status !== 0) throw new Error(`Docker exit ${result.status ?? 'unavailable'}; dữ liệu chưa xác minh`);
  return result.stdout;
}
function query(sql) {
  return docker(['exec', '-i', 'attendance-db', 'sh', '-c',
    'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql -uroot -N -B --default-character-set=utf8mb4 attendance_current'], sql)
    .trim().split(/\r?\n/).filter(Boolean).map(line => line.split('\t'));
}
function snapshot() {
  return {
    identity: query('SELECT DATABASE(),@@server_uuid,@@foreign_key_checks;')[0],
    flyway: query('SELECT MAX(CAST(version AS UNSIGNED)),SUM(success=0) FROM flyway_schema_history;')[0],
    domains: query('SELECT domain,COUNT(*) FROM departments GROUP BY domain ORDER BY domain;'),
    roles: query('SELECT role_code,id FROM system_roles ORDER BY role_code;'),
    users: query(`SELECT u.id,u.email,d.domain,COALESCE(jt.title_code,''),COALESCE(sr.role_code,''),
        COALESCE(url.level,-1),u.role,
        (SELECT COUNT(*) FROM authority_sources a WHERE a.subject_id=u.id AND a.source_type='ROLE_APPOINTMENT' AND a.status='ACTIVE'),
        (SELECT COUNT(*) FROM permission_grants pg WHERE pg.subject_id=u.id AND pg.status='ACTIVE')
      FROM users u LEFT JOIN departments d ON d.id=u.department_id
      LEFT JOIN job_titles jt ON jt.id=u.job_title_id
      LEFT JOIN user_roles ur ON ur.user_id=u.id LEFT JOIN system_roles sr ON sr.id=ur.role_id
      LEFT JOIN user_role_levels url ON url.user_id=u.id AND url.role_id=ur.role_id
      ORDER BY u.email;`),
    specialGrants: query(`SELECT u.email,p.code FROM permission_grants pg
      JOIN users u ON u.id=pg.subject_id JOIN permissions p ON p.id=pg.permission_id
      WHERE pg.status='ACTIVE' AND u.email IN ('ceo@demo.local','director.hcm@demo.local',
      'nhung.dh@demo.local','chief.accountant@demo.local','hr.staff@demo.local',
      'cb.specialist@demo.local') AND p.code IN ('report:executive','report:department',
      'user:onboard','payroll:verify','payroll:calculate') GROUP BY u.email,p.code ORDER BY u.email,p.code;`),
    profiles: query(`SELECT u.email,COALESCE(u.employee_code,''),COALESCE(ep.employment_status,'')
      FROM users u LEFT JOIN employment_profiles ep ON ep.user_id=u.id
      WHERE u.email IN (${profileAccounts.map(row => quote(row[0])).join(',')}) ORDER BY u.email;`),
  };
}
function checkState(state, final = false) {
  if (state.identity[0] !== database || state.identity[1] !== expectedUuid || state.identity[2] !== '1'
      || state.flyway[0] !== '82' || state.flyway[1] !== '0' || state.domains.length !== 5) {
    throw new Error('DB/UUID/Flyway/FK/domain khác baseline được duyệt');
  }
  if (state.users.length !== (final ? 20 : 16) && state.users.length !== 20) throw new Error('Số user khác cohort demo');
  if (state.users.some(row => !cohort.some(([email,domain]) => row[1] === email && row[2] === domain)))
    throw new Error('Có user ngoài cohort hoặc sai domain');
  if (final) {
    if (profileAccounts.some(([email,code,status]) => !state.profiles.some(row =>
      row[0] === email && row[1] === code && row[2] === status)))
      throw new Error('Thiếu mã nhân viên hoặc hồ sơ lao động của user mới');
    if (state.users.length !== 20 || cohort.some(([email, domain, title, role, level]) =>
      !state.users.some(row => row[1] === email && row[2] === domain && row[3] === title
        && row[4] === role && Number(row[5]) === level && row[6] === role
        && Number(row[7]) === 1 && Number(row[8]) > 0))) throw new Error('Ma trận tài khoản/role/domain/title/grant không đạt');
    for (const [email, permission] of [
      ['ceo@demo.local','report:executive'], ['director.hcm@demo.local','report:department'],
      ['nhung.dh@demo.local','user:onboard'], ['chief.accountant@demo.local','payroll:verify'],
      ['hr.staff@demo.local','user:onboard'], ['cb.specialist@demo.local','payroll:calculate'],
    ]) if (!state.specialGrants.some(row => row[0] === email && row[1] === permission))
      throw new Error(`Thiếu quyền nghiệp vụ: ${email} / ${permission}`);
  }
}
function backup() {
  const dir = resolve('.local-backups/domain-role-seed-20261123');
  mkdirSync(dir, { recursive: true });
  const path = resolve(dir, `before-role-domain-foundation-${new Date().toISOString().replaceAll(':','-')}.sql`);
  const fd = openSync(path, 'wx', 0o600);
  try {
    const result = spawnSync('docker', ['exec','attendance-db','sh','-c',
      'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump -uroot --single-transaction --routines --triggers --events --hex-blob --no-tablespaces --set-gtid-purged=OFF --databases attendance_current'],
    { stdio: ['ignore', fd, 'pipe'] });
    if (result.error || result.status !== 0) throw new Error('Backup thất bại');
  } finally { closeSync(fd); }
  if (!readFileSync(path).subarray(-1024).toString('utf8').includes('Dump completed')) throw new Error('Backup thiếu footer');
  return path;
}
async function main() {
  const option = process.argv[2] || '--summary';
  if (!['--summary','--apply','--verify-login','--verify-boundaries','--backup-pre-migration'].includes(option) || process.argv.length > 3)
    throw new Error('Chỉ hỗ trợ --summary, --apply, --verify-login, --verify-boundaries hoặc --backup-pre-migration');
  if (option === '--backup-pre-migration') {
    const identity = query('SELECT DATABASE(),@@server_uuid,@@foreign_key_checks;')[0];
    const flyway = query('SELECT MAX(CAST(version AS UNSIGNED)),SUM(success=0) FROM flyway_schema_history;')[0];
    const users = Number(query('SELECT COUNT(*) FROM users;')[0]?.[0]);
    if (identity[0] !== database || identity[1] !== expectedUuid || identity[2] !== '1'
        || flyway[0] !== '81' || flyway[1] !== '0' || users !== 16)
      throw new Error('Không phải baseline V81/16 user; không backup để migrate');
    console.log(JSON.stringify({ backup:backup(), flyway:81, users }));
    return;
  }
  const before = snapshot();
  checkState(before);
  if (option === '--verify-boundaries') {
    checkState(before, true);
    const password = readFileSync(resolve('.local-backups/reset-demo-implementation-20261104/demo-password.private'), 'utf8').trim();
    const login = await fetch(`${api}/api/v1/auth/login`, { method:'POST',
      headers:{'Content-Type':'application/json'}, body:JSON.stringify({email:'admin@congty.com',password}) });
    const auth = await login.json();
    if (!login.ok || !auth.data?.token) throw new Error('Đăng nhập admin thất bại');
    const roles = new Map(before.roles.map(([code,id]) => [code,Number(id)]));
    for (const [email,role,level] of [
      ['director.hcm@demo.local','ROLE_DIRECTOR',2],
      ['ceo@demo.local','ROLE_DIRECTOR',1],
      ['chief.accountant@demo.local','ROLE_MANAGER',2],
      ['hr.staff@demo.local','ROLE_ADMIN',0],
    ]) {
      const userId = Number(before.users.find(row => row[1] === email)[0]);
      const response = await fetch(`${api}/api/v1/users/${userId}/roles`, { method:'POST',
        headers:{'Content-Type':'application/json',Authorization:`Bearer ${auth.data.token}`},
        body:JSON.stringify({userId,roleIds:[roles.get(role)],roleLevel:level}) });
      const result = await response.json();
      if (response.ok && result.success === true) {
        const intended = cohort.find(row => row[0] === email);
        const restore = await fetch(`${api}/api/v1/users/${userId}/roles`, { method:'POST',
          headers:{'Content-Type':'application/json',Authorization:`Bearer ${auth.data.token}`},
          body:JSON.stringify({userId,roleIds:[roles.get(intended[3])],roleLevel:intended[4]}) });
        if (!restore.ok) throw new Error(`Không thể phục hồi role sau phép thử: ${email}`);
        throw new Error(`Role/domain/level sai được chấp nhận rồi đã phục hồi: ${email}`);
      }
    }
    const after = snapshot();
    checkState(after, true);
    const forbidden = query(`SELECT COUNT(*) FROM permission_grants pg
      JOIN users u ON u.id=pg.subject_id JOIN permissions p ON p.id=pg.permission_id
      WHERE pg.status='ACTIVE' AND (
        (u.email='hr.staff@demo.local' AND p.code LIKE 'payroll:%' AND p.code<>'payroll:read_own') OR
        (u.email='cb.specialist@demo.local' AND p.code='user:onboard') OR
        (u.email LIKE 'intern.%@demo.local' AND p.code IN ('user:onboard','payroll:calculate','report:executive','org:device_location_manage'))
      );`)[0]?.[0];
    if (forbidden !== '0' || JSON.stringify(before.users) !== JSON.stringify(after.users))
      throw new Error('Boundary hoặc cohort thay đổi sau các request bị từ chối');
    console.log(JSON.stringify({ rejectedInvalidAssignments:4, forbiddenGrants:0, cohortUnchanged:true }));
    return;
  }
  if (option === '--verify-login') {
    checkState(before, true);
    const password = readFileSync(resolve('.local-backups/reset-demo-implementation-20261104/demo-password.private'), 'utf8').trim();
    let passed = 0;
    for (const [email] of cohort) {
      const response = await fetch(`${api}/api/v1/auth/login`, { method:'POST',
        headers:{'Content-Type':'application/json'}, body:JSON.stringify({email,password}) });
      const result = await response.json();
      if (!response.ok || result.success !== true || !result.data?.token)
        throw new Error(`Đăng nhập thất bại: ${email}, HTTP ${response.status}`);
      passed++;
    }
    console.log(JSON.stringify({ loginPassed:passed, users:cohort.length }));
    return;
  }
  if (option === '--summary') {
    console.log(JSON.stringify({ domains: before.domains, roles: before.roles.map(row => row[0]),
      users: before.users.map(row => row.slice(1)), profiles:before.profiles,
      specialGrants: before.specialGrants }, null, 2));
    return;
  }
  try { checkState(before, true); console.log(JSON.stringify({ completed: true, noOp: true, users: 20 })); return; }
  catch { /* Resume an incomplete seed after a full backup. */ }
  const spec = await fetch(`${api}/v3/api-docs`).then(r => r.json());
  if (!spec.components?.schemas?.UserRoleAssignmentDTO?.properties?.roleLevel) throw new Error('Backend đang chạy chưa hỗ trợ cấp bậc bổ nhiệm');
  const password = readFileSync(resolve('.local-backups/reset-demo-implementation-20261104/demo-password.private'), 'utf8').trim();
  const login = await fetch(`${api}/api/v1/auth/login`, { method:'POST', headers:{'Content-Type':'application/json'},
    body:JSON.stringify({email:'admin@congty.com',password}) });
  const auth = await login.json();
  const token = auth.data?.token;
  if (!login.ok || !token) throw new Error('Đăng nhập admin thất bại');
  const path = backup();
  const sql = [`START TRANSACTION;`,
    `UPDATE users u JOIN job_titles jt ON jt.title_code='HR_SPECIALIST' SET u.job_title_id=jt.id,u.job_title=jt.title_name WHERE u.email='hr.staff@demo.local';`,
    `UPDATE users u JOIN job_titles jt ON jt.title_code='PAYROLL_SPECIALIST' SET u.job_title_id=jt.id,u.job_title=jt.title_name WHERE u.email='cb.specialist@demo.local';`];
  for (const [email,name,source] of interns) sql.push(`INSERT INTO users
    (full_name,email,password,role,job_title_id,job_title,branch_id,department_id,status,must_change_password,leave_balance,shift_id)
    SELECT ${quote(name)},${quote(email)},s.password,'ROLE_INTERN',jt.id,jt.title_name,s.branch_id,s.department_id,
      'ACTIVE',1,12,s.shift_id FROM users s JOIN job_titles jt ON jt.title_code='INTERN'
    WHERE s.email=${quote(source)} AND NOT EXISTS (SELECT 1 FROM users WHERE email=${quote(email)});`);
  for (const [email,code] of profileAccounts) sql.push(`UPDATE users SET employee_code=${quote(code)}
    WHERE email=${quote(email)} AND employee_code IS NULL;`);
  sql.push(`INSERT INTO employment_profiles (user_id,employment_status,start_date,notes)
    SELECT u.id,CASE WHEN u.email LIKE 'intern.%@demo.local' THEN 'INTERN' ELSE 'ACTIVE' END,
      CURRENT_DATE(),'SYNTHETIC_DEMO: role-domain seed 2026-11-23'
    FROM users u WHERE u.email IN (${profileAccounts.map(row => quote(row[0])).join(',')})
      AND NOT EXISTS (SELECT 1 FROM employment_profiles ep WHERE ep.user_id=u.id);`);
  sql.push('COMMIT;');
  query(sql.join('\n'));
  const staged = snapshot();
  const roleIds = new Map(staged.roles.map(([code,id]) => [code, Number(id)]));
  for (const [email,domain,,role,level] of cohort) {
    const row = staged.users.find(user => user[1] === email);
    if (!row || row[2] !== domain || !roleIds.has(role)) throw new Error(`Sai domain/role: ${email}`);
    const response = await fetch(`${api}/api/v1/users/${row[0]}/roles`, {
      method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${token}`},
      body:JSON.stringify({userId:Number(row[0]),roleIds:[roleIds.get(role)],roleLevel:level}),
    });
    const result = await response.json();
    if (!response.ok || result.success !== true)
      throw new Error(`Cấp role/grant thất bại: ${email}, HTTP ${response.status}; backup ${path}`);
  }
  const after = snapshot();
  checkState(after, true);
  console.log(JSON.stringify({ completed:true, backup:path, users:20, domains:after.domains,
    roles:after.roles.map(row => row[0]), specialGrants:after.specialGrants }, null, 2));
}
await main();
