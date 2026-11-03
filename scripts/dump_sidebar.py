from playwright.sync_api import sync_playwright
import time
import os

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page()
    page.goto('http://localhost:5173/login')
    page.wait_for_load_state('networkidle')
    page.fill("input[type='email']", 'admin@congty.com')
    page.fill("input[type='password']", os.environ["ATTENDANCE_AUDIT_PASSWORD"])
    page.click("button[type='submit']")
    time.sleep(3)
    aside = page.locator('aside')
    if aside.count() > 0:
        os.makedirs('docs/evidence', exist_ok=True)
        with open('docs/evidence/sidebar_dump.txt', 'w', encoding='utf-8') as f:
            f.write(aside.inner_text())
        print('Dumped aside successfully!')
    else:
        print('No aside found! Current url:', page.url)
    browser.close()
