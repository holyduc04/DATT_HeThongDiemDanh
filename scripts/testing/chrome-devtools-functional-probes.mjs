import fs from 'node:fs';
import path from 'node:path';
import { call, walk, evaluate, settle, saveJson } from './chrome-devtools-audit.mjs';

const evidence = path.resolve('docs/evidence/system-audit-20261103');
const audit = JSON.parse(fs.readFileSync(path.join(evidence, 'results.json'), 'utf8'));
const checks = [];
function record(check) {
  checks.push(check);
  saveJson('functional-probes', { origin: audit.origin, updatedAt: new Date().toISOString(), checks });
  console.log(JSON.stringify(check));
}
function probe(name, action) {
  try { action(); } catch (error) { record({ name, status: 'FAIL', actual: String(error.message).replaceAll(process.env.ATTENDANCE_AUDIT_PASSWORD, '[REDACTED]').slice(0, 900) }); }
}
const page = key => audit.accounts.find(a => a.key === key)?.pageId;
function navigate(id, route) {
  call('navigate_page', id, '--url', audit.origin + route);
  settle(id);
}
function snap(id) { return call('take_snapshot', id); }
function control(id, role, name) {
  return walk(snap(id).snapshot).find(n => n.role === role && name.test(n.name || ''));
}
function readApi(id, url) {
  return evaluate(id, `async () => {
    const token=localStorage.getItem('jwt_token');
    const r=await fetch(${JSON.stringify(url)},{headers:token?{Authorization:'Bearer '+token}:{}});
    let body; let validJson=true;
    try { body=await r.json(); } catch(e) { validJson=false; }
    const data=body?.data;
    const rows=Array.isArray(data)?data:(data?.content||data?.users||[]);
    return {url:${JSON.stringify(url)},status:r.status,validJson,message:body?.message,code:body?.code,
      dataKeys:data&&typeof data==='object'?Object.keys(data):[],
      ownProfile:!!data&&String(data.id)===localStorage.getItem('user_id'),
      rows:Array.isArray(rows)?rows.length:0,
      hasPasswordField:Array.isArray(rows)&&rows.some(x=>Object.hasOwn(x,'password'))};
  }`);
}

probe('API authentication and authorization', () => {
  const cases = [
    ['employee', '/api/v1/profile', 200],
    ['employee', '/api/v1/auth/me', 200],
    ['employee', '/api/v1/admin/users?page=0&size=5', 403],
    ['employee', '/api/v1/system/monitoring/health', 403],
    ['admin', '/api/v1/admin/users?page=0&size=5', 200],
  ];
  for (const [account, url, expected] of cases) {
    const actual = readApi(page(account), url);
    record({ name: 'api-authorization', account, expected, actual, status: actual.status === expected && actual.validJson && !actual.hasPasswordField ? 'PASS' : 'FAIL' });
  }
});
probe('Own profile isolation', () => {
  const actual = readApi(page('employee'), '/api/v1/profile');
  record({ name: 'own-profile', status: actual.status === 200 && actual.ownProfile ? 'PASS' : 'FAIL', actual });
});
probe('Payroll prerequisites', () => {
  const cases = [
    ['employee', '/api/v1/salary-advances/policies/current?month=11&year=2026'],
    ['employee', '/api/v1/payroll/workflow/my/payslips?month=11&year=2026'],
    ['payroll', '/api/v1/payroll/workflow/periods?month=11&year=2026'],
    ['payroll', '/api/v1/payroll/workflow/periods?month=10&year=2026'],
  ];
  for (const [account, url] of cases) {
    const actual = readApi(page(account), url);
    record({ name: 'payroll-prerequisite', account, status: actual.status === 200 ? 'PASS' : 'BLOCKED', actual });
  }
});
probe('Personal leave forms', () => {
  const id = page('employee');
  for (const label of ['Xin nghỉ', 'Đăng ký làm thêm', 'Đề nghị đổi ca', 'Giải Trình Sai Giờ']) {
    navigate(id, '/employee/leaves');
    const button = control(id, 'button', new RegExp(`^${label}$`));
    if (!button) { record({ name: 'open-request-form', label, status: 'FAIL', actual: 'Button not found' }); continue; }
    call('click', id, button.id);
    const snapshot = snap(id);
    const fields = walk(snapshot.snapshot).filter(n => ['textbox','combobox','spinbutton'].includes(n.role));
    const modal = evaluate(id, `() => ({count:document.querySelectorAll('[role="dialog"]').length,visible:[...document.querySelectorAll('[role="dialog"]')].some(e=>e.getBoundingClientRect().height>0)})`);
    saveJson(`employee-form-${label === 'Xin nghỉ' ? 'leave' : label === 'Đăng ký làm thêm' ? 'overtime' : label === 'Đề nghị đổi ca' ? 'swap' : 'correction'}`, { snapshot, modal });
    record({ name: 'open-request-form', label, status: modal.visible && fields.length ? 'PASS' : 'FAIL', actual: { modal, fields: fields.map(f=>({role:f.role,name:f.name,required:f.required})) } });
    call('press_key', id, 'Escape');
  }
});
probe('Personal request tabs', () => {
  const id = page('employee');
  for (const label of ['Đơn Xin Đổi Ca', 'Giải Trình Sai Giờ']) {
    navigate(id, '/employee/leaves');
    const tab = control(id, 'tab', new RegExp(`^${label}$`));
    if (!tab) { record({ name: 'request-tab', label, status:'FAIL', actual:'Tab not found' }); continue; }
    call('click', id, tab.id);
    const state = settle(id);
    const snapshot = snap(id);
    const network = call('list_network_requests', id);
    const bad = (network.networkRequests || []).filter(r=>Number(r.status)>=400 && r.url.includes('/api/'));
    saveJson(`employee-tab-${label === 'Đơn Xin Đổi Ca' ? 'swap' : 'correction'}`, { state, snapshot, network });
    record({ name:'request-tab', label, status:bad.length?'FAIL':'PASS', actual:{path:state.path,networkErrors:bad} });
  }
});
probe('Admin user search', () => {
  const id=page('admin');
  navigate(id, '/admin/users');
  const field=control(id,'textbox',/tìm|tên|email/i);
  if (!field) { record({name:'user-search',status:'BLOCKED',actual:'Search input not identified by accessible name'}); return; }
  call('fill',id,field.id,'employee.hn@demo.local');
  call('press_key',id,'Enter');
  settle(id);
  const actual=evaluate(id,`() => ({containsTarget:document.body.innerText.includes('employee.hn@demo.local'),rowCount:document.querySelectorAll('tbody tr').length})`);
  saveJson('admin-user-search',{actual,snapshot:snap(id),network:call('list_network_requests',id)});
  record({name:'user-search',status:actual.containsTarget&&actual.rowCount<=2?'PASS':'FAIL',actual});
});
probe('Guest login validation and protected route', () => {
  const opened=call('new_page',audit.origin+'/login','--isolatedContext','audit-guest-'+Date.now());
  const id=opened.pages.find(p=>p.selected).id;
  const snapshot=snap(id);
  const inputs=walk(snapshot.snapshot).filter(n=>n.role==='textbox');
  const missing=evaluate(id,`() => ({emailRequired:document.querySelector('input[type="email"]').validity.valueMissing,passwordRequired:document.querySelector('input[type="password"]').validity.valueMissing})`);
  record({name:'empty-login-validation',status:missing.emailRequired&&missing.passwordRequired?'PASS':'FAIL',actual:missing});
  call('fill',id,inputs[0].id,'not-an-email');
  const malformed=evaluate(id,`() => ({emailRejected:document.querySelector('input[type="email"]').validity.typeMismatch})`);
  record({name:'invalid-email-validation',status:malformed.emailRejected?'PASS':'FAIL',actual:malformed});
  navigate(id,'/admin/system-monitoring');
  const guarded=settle(id);
  record({name:'guest-route-guard',status:guarded.path==='/login'?'PASS':'FAIL',actual:{path:guarded.path}});
  const denied=readApi(id,'/api/v1/profile');
  record({name:'guest-api-guard',status:[401,403].includes(denied.status)?'PASS':'FAIL',actual:{status:denied.status}});
  navigate(id,'/forgot-password');
  const forgot=settle(id);
  saveJson('forgot-password',{state:forgot,snapshot:snap(id)});
  record({name:'forgot-password-page',status:forgot.path==='/forgot-password'&&forgot.textLength>50?'PASS':'FAIL',actual:forgot});
});
probe('Public ngrok browser access', () => {
  const opened=call('new_page','https://tricky-unsorted-diaphragm.ngrok-free.dev/login','--isolatedContext','audit-public-'+Date.now());
  const id=opened.pages.find(p=>p.selected).id;
  let snapshot=snap(id);
  const visit=walk(snapshot.snapshot).find(n=>n.role==='button'&&/visit site/i.test(n.name||''));
  if(visit) { call('click',id,visit.id); snapshot=snap(id); }
  const inputs=walk(snapshot.snapshot).filter(n=>n.role==='textbox');
  const actual=evaluate(id,`() => ({origin:location.origin,path:location.pathname,secureContext:isSecureContext,title:document.title})`);
  call('take_screenshot',id,'--filePath',path.join(evidence,'public-login.png'),'--fullPage');
  saveJson('public-login',{snapshot,actual,network:call('list_network_requests',id)});
  record({name:'public-login-page',status:inputs.length>=2&&actual.secureContext?'PASS':'FAIL',actual:{...actual,interstitialDismissed:Boolean(visit),inputCount:inputs.length}});
});
console.log('PROBE SUMMARY '+JSON.stringify(checks.reduce((a,c)=>(a[c.status]=(a[c.status]||0)+1,a),{})));
