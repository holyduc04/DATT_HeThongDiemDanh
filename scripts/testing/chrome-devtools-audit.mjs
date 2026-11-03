import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

// Browser actions go through the official Chrome DevTools CLI/MCP daemon.
// This audit signs in and reads pages; it does not submit business forms.
const root = process.cwd();
const toolRoot = path.join(process.env.USERPROFILE, '.codex/tools/chrome-devtools-mcp');
const node = path.join(toolRoot, 'node_modules/node/bin/node.exe');
const cli = path.join(toolRoot, 'node_modules/chrome-devtools-mcp/build/src/bin/chrome-devtools.js');
const evidence = path.join(root, 'docs/evidence/system-audit-20261103');
const password = process.env.ATTENDANCE_AUDIT_PASSWORD;
if (!password) throw new Error('Set ATTENDANCE_AUDIT_PASSWORD; credentials are never written to evidence.');
const origin = process.env.ATTENDANCE_AUDIT_ORIGIN || 'http://localhost:5173';
fs.mkdirSync(evidence, { recursive: true });
const accounts = [
  { key: 'employee', email: 'employee.hn@demo.local', expectedRole: 'ROLE_EMPLOYEE', portal: 'employee' },
  { key: 'admin', email: 'admin@congty.com', expectedRole: 'ROLE_ADMIN', portal: 'admin' },
  { key: 'manager', email: 'manager.hn@demo.local', expectedRole: 'ROLE_LINE_MANAGER', portal: 'manager' },
  { key: 'payroll', email: 'cb.specialist@demo.local', expectedRole: 'ROLE_PAYROLL_OFFICER', portal: 'payroll' },
  { key: 'executive', email: 'ceo@demo.local', expectedRole: 'ROLE_EXECUTIVE', portal: 'executive' },
  { key: 'hr', email: 'nhung.dh@demo.local', expectedRole: 'ROLE_HR_OFFICER', portal: 'hr' },
  { key: 'checker', email: 'chief.accountant@demo.local', expectedRole: 'ROLE_PAYROLL_OFFICER', portal: 'payroll' },
];
const personal = ['dashboard', 'history', 'schedule', 'leaves', 'late-requests', 'profile', 'compensation', 'policies'];
const routes = {
  employee: personal.map(p => `/employee/${p}`),
  admin: ['branches', 'departments', 'users', 'users/add', 'metadata', 'policies', 'system-monitoring', 'audit-logs', 'roles'].map(p => `/admin/${p}`),
  manager: ['dashboard', 'users', 'schedules', 'attendance', 'timesheets', 'leaves', 'audit-logs'].map(p => `/manager/${p}`),
  payroll: ['payroll', 'payroll-adjustments', 'advances', 'disbursements', 'compensation', 'users', 'attendance', 'timesheets', 'leaves'].map(p => `/payroll/${p}`),
  executive: ['dashboard', 'users', 'attendance', 'timesheets', 'leaves', 'payroll', 'payroll-adjustments', 'advances', 'disbursements', 'compensation', 'audit-logs', 'metadata'].map(p => `/executive/${p}`),
  hr: ['dashboard', 'users', 'users/add', 'branches', 'departments', 'schedules', 'shifts', 'attendance', 'timesheets', 'leaves', 'late-requests', 'payroll', 'payroll-adjustments', 'advances', 'compensation'].map(p => `/hr/${p}`),
};
const selected = process.argv.slice(2).filter(a => a !== '--reset');
const resultFile = path.join(evidence, 'results.json');
const report = fs.existsSync(resultFile) && !process.argv.includes('--reset') ? JSON.parse(fs.readFileSync(resultFile, 'utf8')) : {
  startedAt: new Date().toISOString(), origin, tool: 'chrome-devtools-mcp 1.12.0 official CLI',
  scope: 'Login, role assignments, read-only routes, route guards, responsive layouts, Console/Network. No business forms submitted.',
  accounts: [], checks: [], limitations: [
    'Native plugin tools are not loaded in this chat; the official CLI calls the same Chrome DevTools MCP daemon.',
    'Real camera/liveness, SMTP, bank reconciliation, concurrency and write workflows are not covered by a route audit.',
  ],
};
function sanitize(value) {
  return JSON.parse(JSON.stringify(value, (key, item) => {
    if (/^(password|authorization|cookie|accessToken|refreshToken|jwt_token)$/i.test(key)) return '[REDACTED]';
    if (typeof item === 'string') return item.replaceAll(password, '[REDACTED]').replace(/eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+/g, '[REDACTED_JWT]');
    return item;
  }));
}
function save() {
  report.updatedAt = new Date().toISOString();
  fs.writeFileSync(resultFile, JSON.stringify(sanitize(report), null, 2));
}
function record(check) {
  report.checks.push({ ...check, at: new Date().toISOString() });
  save();
  console.log(JSON.stringify(sanitize(check)));
}
function call(name, ...args) {
  const output = execFileSync(node, [cli, name, ...args.map(String), '--output-format=json'], {
    cwd: root, encoding: 'utf8', timeout: 90000, maxBuffer: 12 * 1024 * 1024,
    windowsHide: true, env: { ...process.env, CHROME_DEVTOOLS_MCP_NO_USAGE_STATISTICS: '1' },
  });
  const data = JSON.parse(output.trim());
  if (data.isError) throw new Error(JSON.stringify(sanitize(data)));
  if (Array.isArray(data) && data.some(x => /^Error:/.test(x.text || ''))) throw new Error(JSON.stringify(sanitize(data)));
  return data;
}
function walk(tree, output = []) {
  if (!tree) return output;
  output.push(tree);
  for (const child of tree.children || []) walk(child, output);
  return output;
}
function evaluate(id, fn) {
  const data = call('evaluate_script', fn, '--pageId', id);
  if (typeof data.message === 'string') {
    const match = data.message.match(/```json\s*([\s\S]*?)\s*```/);
    if (match) return JSON.parse(match[1]);
  }
  return data.result ?? data;
}
const stateFunction = `() => ({path:location.pathname, textLength:document.body.innerText.length, loginRejected:document.body.innerText.includes('Sai email hoặc mật khẩu'), busy:document.querySelectorAll('.ant-spin-spinning,[aria-busy="true"]').length, headings:[...document.querySelectorAll('h1,h2,h3')].map(e=>e.innerText), alerts:[...document.querySelectorAll('[role="alert"],.ant-message-notice-content')].map(e=>e.innerText), horizontalOverflow:document.documentElement.scrollWidth>innerWidth+2, rawEnums:[...new Set(document.body.innerText.match(/\\b(?:ROLE_[A-Z_]+|ACTIVE|INACTIVE|ON_TIME|GPS_OR_IP)\\b/g)||[])]})`;
function settle(id) {
  let data;
  for (let i = 0; i < 8; i++) {
    data = evaluate(id, stateFunction);
    if (typeof data.path !== 'string') throw new Error('Missing page path in Chrome DevTools evaluation response; check output parser.');
    if (!data.busy && data.textLength > 50) break;
  }
  return data;
}
function saveJson(name, data) {
  fs.writeFileSync(path.join(evidence, `${name}.json`), JSON.stringify(sanitize(data), null, 2));
}
function networkErrors(network) {
  const requests = network.requests || network.networkRequests || [];
  return requests.filter(r => {
    const status = Number(r.statusCode ?? String(r.status ?? '').match(/\d{3}/)?.[0]);
    return status >= 400 || r.failed === true;
  }).map(r => ({ method: r.method, url: r.url, status: r.statusCode ?? r.status, failure: r.failureText }));
}
if (path.resolve(process.argv[1] || '') === fileURLToPath(import.meta.url)) {
for (const account of accounts.filter(a => !selected.length || selected.includes(a.key))) {
  console.log(`START ${account.key}`);
  try {
    const opened = call('new_page', `${origin}/login`, '--isolatedContext', `audit-${account.key}-${Date.now()}`);
    const page = opened.pages.find(p => p.selected) || opened.pages.at(-1);
    const id = page.id;
    account.pageId = id;
    const login = call('take_snapshot', id);
    const nodes = walk(login.snapshot);
    const inputs = nodes.filter(n => n.role === 'textbox');
    const button = nodes.find(n => n.role === 'button' && /Đăng nhập/.test(n.name || ''));
    if (inputs.length < 2 || !button) throw new Error('Login controls were not found in the page snapshot.');
    call('fill', id, inputs[0].id, account.email);
    call('fill', id, inputs[1].id, password);
    call('click', id, button.id);
    let state;
    for (let i = 0; i < 8; i++) {
      state = settle(id);
      if (state.path !== '/login') break;
      if (state.loginRejected || state.alerts?.length) break;
    }
    if (state.path === '/login') {
      saveJson(`${account.key}-login-failure`, { state, network: call('list_network_requests', id) });
      record({ category: 'login', account: account.key, status: 'FAIL', expected: 'Successful login', actual: state });
      continue;
    }
    const session = evaluate(id, `() => ({roles:JSON.parse(localStorage.getItem('user_roles')||'[]'),permissions:JSON.parse(localStorage.getItem('user_permissions')||'[]'),mustChangePassword:localStorage.getItem('must_change_password')==='true',authenticated:Boolean(localStorage.getItem('jwt_token'))})`);
    if (!session.authenticated || !Array.isArray(session.roles)) throw new Error('No authenticated session after login.');
    report.accounts.push({ key: account.key, email: account.email, pageId: id, ...session });
    record({ category: 'login', account: account.key, status: 'PASS', actual: { path: state.path, roles: session.roles, permissionCount: session.permissions?.length } });
    const correctRole = session.roles?.includes(account.expectedRole);
    record({ category: 'demo-role', account: account.key, status: correctRole ? 'PASS' : 'FAIL', expected: account.expectedRole, actual: session.roles });
    call('take_screenshot', id, '--filePath', path.join(evidence, `${account.key}-landing.png`), '--fullPage');
    if (!correctRole) {
      record({ category: 'coverage', account: account.key, status: 'BLOCKED', expected: `Audit ${account.portal} portal`, actual: 'Demo account has a different role; no role changes were made.' });
      continue;
    }
    for (const route of routes[account.portal]) {
      const slug = `${account.key}-${route.slice(1).replaceAll('/', '-')}`;
      call('navigate_page', id, '--url', origin + route);
      state = settle(id);
      const snapshot = call('take_snapshot', id);
      const network = call('list_network_requests', id);
      const consoleMessages = call('list_console_messages', id, '--types', 'error');
      const errors = networkErrors(network);
      saveJson(slug, { route, state, snapshot, network, consoleMessages });
      const sameRoute = state.path === route;
      const failed = errors.some(r => Number(r.status) >= 500 || (r.url?.includes('/api/') && Number(r.status) >= 400)) || state.textLength < 50;
      record({ category: 'route', account: account.key, route, status: !sameRoute ? 'BLOCKED' : failed ? 'FAIL' : 'PASS', actual: { path: state.path, headings: state.headings, textLength: state.textLength, alerts: state.alerts, networkErrors: errors, rawEnums: state.rawEnums }, evidence: `${slug}.json` });
      if (sameRoute && (failed || state.rawEnums?.length || state.horizontalOverflow)) {
        call('take_screenshot', id, '--filePath', path.join(evidence, `${slug}.png`), '--fullPage');
        if (state.rawEnums?.length) record({ category: 'display-labels', account: account.key, route, status: 'FAIL', actual: state.rawEnums });
        if (state.horizontalOverflow) record({ category: 'desktop-layout', account: account.key, route, status: 'FAIL', actual: 'Horizontal overflow at desktop viewport' });
      }
    }
    const forbidden = account.key === 'admin' ? '/payroll/payroll' : '/admin/system-monitoring';
    call('navigate_page', id, '--url', origin + forbidden);
    const guarded = settle(id);
    record({ category: 'route-guard', account: account.key, route: forbidden, status: guarded.path !== forbidden || guarded.alerts?.some(t=>/quyền|truy cập/i.test(t)) ? 'PASS' : 'FAIL', actual: { path: guarded.path, headings: guarded.headings } });
    call('navigate_page', id, '--url', origin + routes[account.portal][0]);
    call('emulate', id, '--viewport', '390x844x1,mobile,touch');
    const mobile = settle(id);
    const viewport = evaluate(id, '()=>({width:innerWidth,height:innerHeight,documentWidth:document.documentElement.scrollWidth})');
    call('take_screenshot', id, '--filePath', path.join(evidence, `${account.key}-mobile.png`), '--fullPage');
    record({ category: 'mobile-layout', account: account.key, status: mobile.horizontalOverflow || viewport.width !== 390 || viewport.height !== 844 ? 'FAIL' : 'PASS', actual: { requestedViewport: '390x844', viewport, horizontalOverflow: mobile.horizontalOverflow, path: mobile.path } });
    call('emulate', id);
  } catch (error) {
    record({ category: 'execution', account: account.key, status: 'FAIL', actual: String(error.message).slice(0, 1500) });
  }
}
save();
console.log('SUMMARY ' + JSON.stringify(report.checks.reduce((a,c)=>(a[c.status]=(a[c.status]||0)+1,a),{})));
}

export { call, walk, evaluate, settle, saveJson };
