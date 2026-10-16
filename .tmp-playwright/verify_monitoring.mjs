import { chromium } from 'playwright';

async function main() {
  const browser = await chromium.launch({ headless: true });
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const page = await context.newPage();

  console.log('1. Navigating to login...');
  await page.goto('http://localhost:5173/login', { waitUntil: 'networkidle' });

  console.log('2. Logging in with superadmin@platform.local / dung1409...');
  await page.waitForSelector('input[type="email"]');
  await page.fill('input[type="email"]', 'superadmin@platform.local');
  await page.fill('input[type="password"]', 'dung1409');
  await page.click('button[type="submit"]');

  await page.waitForTimeout(2500);
  console.log('After login URL:', page.url());

  console.log('3. Navigating to System Monitoring page...');
  await page.goto('http://localhost:5173/admin/system-monitoring', { waitUntil: 'networkidle' });
  await page.waitForTimeout(3000);

  const screenshotPath = 'D:/DATN/DATT_HeThongDiemDanh/docs/evidence/superadmin_system_monitoring_live.png';
  await page.screenshot({ path: screenshotPath, fullPage: true });
  console.log('4. Screenshot taken at:', screenshotPath);

  const content = await page.content();
  console.log('Has "Giám sát & Vận hành Hệ thống":', content.includes('Giám sát & Vận hành Hệ thống'));
  console.log('Has "Live Service Health":', content.includes('Live Service Health'));
  console.log('Has "Core Backend":', content.includes('Core Backend'));
  console.log('Has "AI Face Service":', content.includes('AI Face Service'));
  console.log('Has "MySQL Database":', content.includes('MySQL Database'));
  console.log('Has "Xung nhịp Điểm danh":', content.includes('Xung nhịp Điểm danh'));

  await browser.close();
}

main().catch(err => {
  console.error('Test error:', err);
  process.exit(1);
});
