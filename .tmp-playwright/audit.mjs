import { chromium } from 'playwright';
import fs from 'node:fs/promises';

const baseUrl = 'http://localhost:5174';
const routes = [
  '/admin/dashboard', '/admin/branches', '/admin/departments', '/admin/users',
  '/admin/users/add', '/admin/shifts', '/admin/schedules', '/admin/leaves',
  '/admin/payroll', '/admin/audit-logs', '/admin/metadata',
  '/employee/dashboard', '/employee/leaves',
];

const authResponse = await fetch('http://localhost:8080/api/v1/auth/login', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email: 'admin@congty.com', password: 'dung1409' }),
});
const authPayload = await authResponse.json();
if (!authResponse.ok || !authPayload?.data?.token) throw new Error(`Seed login failed: ${JSON.stringify(authPayload)}`);

const browser = await chromium.launch({ headless: true });
const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
await context.addInitScript(({ token, user }) => {
  localStorage.setItem('jwt_token', token);
  localStorage.setItem('user_id', String(user.id));
  localStorage.setItem('user_name', user.fullName || '');
  localStorage.setItem('user_role', user.role || 'ROLE_ADMIN');
  localStorage.setItem('employee_code', user.employeeCode || '');
  localStorage.setItem('must_change_password', 'false');
}, { token: authPayload.data.token, user: authPayload.data.user });
const page = await context.newPage();
const issues = [];
const screenshots = [];

page.on('console', (message) => {
  if (message.type() === 'error') issues.push({ kind: 'console', text: message.text(), url: page.url() });
});
page.on('pageerror', (error) => issues.push({ kind: 'pageerror', text: error.message, url: page.url() }));

await page.goto(`${baseUrl}/admin/dashboard`, { waitUntil: 'networkidle' });
await page.waitForTimeout(500);

for (const route of routes) {
  await page.goto(`${baseUrl}${route}`, { waitUntil: 'networkidle' });
  await page.waitForTimeout(500);
  const title = await page.title();
  const bodyText = await page.locator('body').innerText();
  const overflow = await page.evaluate(() => ({
    width: document.documentElement.scrollWidth,
    viewport: window.innerWidth,
    height: document.documentElement.scrollHeight,
  }));
  if (page.url().includes('/login')) issues.push({ kind: 'redirect', route, url: page.url() });
  if (!bodyText.trim()) issues.push({ kind: 'empty', route, url: page.url() });
  if (overflow.width > overflow.viewport + 2) issues.push({ kind: 'horizontal-overflow', route, overflow });
  const file = `.tmp-playwright/${route.replaceAll('/', '_').replace(/^_/, '')}.png`;
  await page.screenshot({ path: file, fullPage: true });
  screenshots.push(file);
}

// Main tabs that must be reachable and render content.
const tabChecks = [
  { route: '/admin/metadata', names: ['Tham số cấu hình hệ thống', 'Chức danh & Vị trí công việc', 'Lịch nghỉ Lễ / Tết', 'Chính sách loại nghỉ phép'] },
  { route: '/admin/leaves', names: ['Nghỉ Phép & Tăng Ca', 'Đổi Ca', 'Giải Trình Công'] },
  { route: '/admin/branches', names: ['Cây tổ chức', 'Danh sách đơn vị'] },
  { route: '/employee/leaves', names: ['Nghỉ phép & làm thêm giờ', 'Đơn Xin Đổi Ca', 'Giải Trình Sai Giờ'] },
];
for (const check of tabChecks) {
  await page.goto(`${baseUrl}${check.route}`, { waitUntil: 'networkidle' });
  for (const name of check.names) {
    const tab = page.getByRole('tab', { name: new RegExp(name, 'i') }).first();
    if (await tab.count()) {
      await tab.click();
      await page.waitForTimeout(250);
    } else {
      const button = page.getByText(new RegExp(name, 'i')).first();
      if (await button.count()) await button.click();
      else issues.push({ kind: 'missing-tab', route: check.route, name });
    }
  }
}

await fs.writeFile('.tmp-playwright/result.json', JSON.stringify({ issues, screenshots }, null, 2));
console.log(JSON.stringify({ issues, screenshots }, null, 2));
await browser.close();
