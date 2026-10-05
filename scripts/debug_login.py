from playwright.sync_api import sync_playwright
import time
import os

os.makedirs("docs/evidence", exist_ok=True)

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page()
    page.on('console', lambda msg: print(f'[CONSOLE {msg.type}] {msg.text}'))
    page.on('pageerror', lambda err: print(f'[PAGE ERROR] {err}'))
    page.goto('http://localhost:5173/login')
    page.wait_for_load_state('networkidle')
    page.fill("input[type='email']", 'admin@congty.com')
    page.fill("input[type='password']", 'admin123')
    page.click("button[type='submit']")
    time.sleep(3)
    print('Current URL:', page.url)
    page.screenshot(path='docs/evidence/debug_login.png')
    content = page.text_content("body")
    print('Body excerpt:', content[:200] if content else 'empty')
    browser.close()
