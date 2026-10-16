import { chromium } from 'playwright';

async function main() {
  const browser = await chromium.launch({ headless: true });
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const page = await context.newPage();

  console.log('1. Đang truy cập trang đăng nhập...');
  await page.goto('http://localhost:5173/login', { waitUntil: 'networkidle' });

  console.log('2. Đăng nhập tài khoản admin@congty.com...');
  await page.fill('input[type="email"], input[placeholder*="email" i]', 'admin@congty.com');
  await page.fill('input[type="password"]', 'dung1409');
  await page.click('button[type="submit"]');

  await page.waitForNavigation({ waitUntil: 'networkidle' }).catch(() => {});
  await page.waitForTimeout(1500);

  console.log('3. Điều hướng tới /admin/audit-logs...');
  await page.goto('http://localhost:5173/admin/audit-logs', { waitUntil: 'networkidle' });
  await page.waitForTimeout(2000);

  // Kiểm tra scroll width vs client width của document/body
  const scrollInfo = await page.evaluate(() => {
    return {
      windowScrollWidth: document.documentElement.scrollWidth,
      windowClientWidth: document.documentElement.clientWidth,
      bodyScrollWidth: document.body.scrollWidth,
      bodyClientWidth: document.body.clientWidth,
      hasHorizontalScroll: document.documentElement.scrollWidth > document.documentElement.clientWidth
    };
  });
  console.log('Thông số cuộn trang:', scrollInfo);

  // Chụp screenshot bằng chứng
  await page.screenshot({ path: 'docs/evidence/admin_audit_logs_fixed_scroll.png' });
  console.log('Đã chụp ảnh: docs/evidence/admin_audit_logs_fixed_scroll.png');

  // Điều hướng qua Bảng lương /admin/payroll để kiểm tra phân quyền & scroll
  console.log('4. Điều hướng tới /admin/payroll...');
  await page.goto('http://localhost:5173/admin/payroll', { waitUntil: 'networkidle' });
  await page.waitForTimeout(2000);
  await page.screenshot({ path: 'docs/evidence/admin_payroll_fixed_scroll.png' });
  console.log('Đã chụp ảnh: docs/evidence/admin_payroll_fixed_scroll.png');

  await browser.close();
  console.log('Hoàn thành kiểm tra Playwright!');
}

main().catch(err => {
  console.error('Lỗi Playwright:', err);
  process.exit(1);
});
