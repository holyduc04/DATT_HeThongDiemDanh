import { chromium } from 'playwright';

const BASE_URL = 'http://localhost:5173';
const API_URL = 'http://localhost:8080/api/v1';

const testAccounts = [
  {
    name: 'Admin Doanh nghiệp',
    email: 'admin@congty.com',
    password: 'dung1409',
    routes: [
      '/admin/dashboard',
      '/admin/branches',
      '/admin/departments',
      '/admin/users',
      '/admin/users/add',
      '/admin/shifts',
      '/admin/schedules',
      '/admin/leaves',
      '/admin/payroll',
      '/admin/audit-logs',
      '/admin/metadata',
    ],
  },
  {
    name: 'CEO / Executive',
    email: 'ceo@demo.local',
    password: 'dung1409',
    routes: [
      '/admin/dashboard',
      '/admin/payroll',
      '/admin/audit-logs',
    ],
  },
  {
    name: 'Line Manager',
    email: 'manager.hn@demo.local',
    password: 'dung1409',
    routes: [
      '/admin/dashboard',
      '/admin/schedules',
      '/admin/leaves',
    ],
  },
  {
    name: 'HR Payroll Officer',
    email: 'cb.specialist@demo.local',
    password: 'dung1409',
    routes: [
      '/admin/payroll',
    ],
  },
  {
    name: 'Employee',
    email: 'employee.it@demo.local',
    password: 'dung1409',
    routes: [
      '/employee/dashboard',
      '/employee/leaves',
    ],
  },
  {
    name: 'Super Admin',
    email: 'superadmin@platform.local',
    password: 'dung1409',
    routes: [
      '/admin/tenants',
      '/admin/system-monitoring',
    ],
  },
];

async function runAudit() {
  const browser = await chromium.launch({ headless: true });
  const results = [];

  for (const account of testAccounts) {
    console.log(`\n======================================================`);
    console.log(`Kiểm thử tài khoản: ${account.name} (${account.email})`);
    console.log(`======================================================`);

    const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
    const page = await context.newPage();

    const consoleErrors = [];
    const failedRequests = [];

    page.on('console', msg => {
      if (msg.type() === 'error') {
        consoleErrors.push(msg.text());
      }
    });

    page.on('response', resp => {
      if (resp.status() >= 400 && !resp.url().includes('favicon')) {
        failedRequests.push({ url: resp.url(), status: resp.status() });
      }
    });

    try {
      // 1. Đăng nhập
      await page.goto(`${BASE_URL}/login`, { waitUntil: 'networkidle' });
      await page.waitForSelector('input[type="email"]');
      await page.fill('input[type="email"]', account.email);
      await page.fill('input[type="password"]', account.password);
      await page.click('button[type="submit"]');

      await page.waitForTimeout(2000);
      const afterLoginUrl = page.url();
      console.log(`-> Sau đăng nhập, chuyển hướng đến: ${afterLoginUrl}`);

      // 2. Duyệt qua từng route
      for (const route of account.routes) {
        consoleErrors.length = 0;
        failedRequests.length = 0;

        const targetUrl = `${BASE_URL}${route}`;
        const startTime = Date.now();
        await page.goto(targetUrl, { waitUntil: 'networkidle', timeout: 15000 }).catch(e => {
          failedRequests.push({ url: targetUrl, error: e.message });
        });
        await page.waitForTimeout(1000);
        const duration = Date.now() - startTime;

        const currentUrl = page.url();
        const content = await page.content();
        const isRedirectedToLogin = currentUrl.includes('/login');
        const hasErrorAlert = content.includes('Không thể tải') || content.includes('Lỗi khi tải');

        const status = {
          account: account.name,
          email: account.email,
          route,
          currentUrl,
          durationMs: duration,
          isAccessible: !isRedirectedToLogin && currentUrl.includes(route),
          errors: [...consoleErrors],
          failedHttp: [...failedRequests],
          hasErrorAlert,
        };

        results.push(status);

        const icon = status.isAccessible && status.failedHttp.length === 0 ? '✅' : '❌';
        console.log(`  ${icon} [${route}] (${duration}ms) - URL hiện tại: ${currentUrl}`);
        if (status.failedHttp.length > 0) {
          console.log(`     HTTP Errors:`, JSON.stringify(status.failedHttp));
        }
        if (status.errors.length > 0) {
          console.log(`     Console Errors:`, status.errors.slice(0, 2));
        }
      }
    } catch (err) {
      console.error(`Lỗi kiểm thử tài khoản ${account.email}:`, err.message);
    } finally {
      await context.close();
    }
  }

  await browser.close();

  console.log(`\n================ BẢNG TỔNG KẾT AUDIT ================`);
  const failedList = results.filter(r => !r.isAccessible || r.failedHttp.length > 0 || r.hasErrorAlert);
  console.log(`Tổng số routes kiểm tra: ${results.length}`);
  console.log(`Số routes bị lỗi hoặc không vào được: ${failedList.length}`);
  for (const f of failedList) {
    console.log(`- [${f.account}] ${f.route}: Accessible=${f.isAccessible}, FailedHTTP=${f.failedHttp.length}, ConsoleErr=${f.errors.length}`);
  }
}

runAudit().catch(err => {
  console.error('Audit fatal error:', err);
  process.exit(1);
});
