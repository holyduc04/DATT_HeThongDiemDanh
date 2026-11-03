import { chromium } from 'playwright';
import * as fs from 'fs';
import * as path from 'path';

async function testSystemMonitoring() {
  const browser = await chromium.launch({ headless: true });
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const page = await context.newPage();

  console.log('1. Navigating to login page...');
  await page.goto('http://localhost:5173/login', { waitUntil: 'networkidle' });

  console.log('2. Logging in as Super Admin...');
  await page.waitForSelector('input[type="email"], input#email');
  await page.fill('input[type="email"], input#email', 'superadmin@platform.local');
  await page.fill('input[type="password"], input#password', process.env.ATTENDANCE_AUDIT_PASSWORD);
  await page.click('button[type="submit"]');

  await page.waitForTimeout(2500);
  console.log('Current URL after login:', page.url());

  console.log('3. Navigating to System Monitoring page...');
  await page.goto('http://localhost:5173/admin/system-monitoring', { waitUntil: 'networkidle' });
  await page.waitForTimeout(3000);

  const evidenceDir = 'D:/DATN/DATT_HeThongDiemDanh/docs/evidence';
  if (!fs.existsSync(evidenceDir)) {
    fs.mkdirSync(evidenceDir, { recursive: true });
  }

  const screenshotPath = path.join(evidenceDir, 'superadmin_system_monitoring_live.png');
  await page.screenshot({ path: screenshotPath, fullPage: true });
  console.log('4. Screenshot captured successfully at:', screenshotPath);

  // Validate elements present
  const content = await page.content();
  const hasHealthSection = content.includes('Trạng thái Sức khỏe Dịch vụ') || content.includes('Sức khỏe Dịch vụ');
  const hasTrafficSection = content.includes('Lưu lượng') || content.includes('Lượt điểm danh');
  const hasBackendTag = content.includes('Core Backend');
  
  console.log('Validation results:');
  console.log('- Has Health Section:', hasHealthSection);
  console.log('- Has Traffic Section:', hasTrafficSection);
  console.log('- Has Core Backend Card:', hasBackendTag);

  await browser.close();
}

testSystemMonitoring().catch(err => {
  console.error('Test error:', err);
  process.exit(1);
});
