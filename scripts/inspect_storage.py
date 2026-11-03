import os
from playwright.sync_api import sync_playwright
import time
import json

with sync_playwright() as p:
    browser = p.chromium.launch(headless=True)
    page = browser.new_page()
    page.goto('http://localhost:5173/login')
    page.wait_for_load_state('networkidle')
    page.fill("input[type='email']", 'admin@congty.com')
    page.fill("input[type='password']", os.environ["ATTENDANCE_AUDIT_PASSWORD"])
    page.click("button[type='submit']")
    time.sleep(3)
    storage = page.evaluate('() => Object.assign({}, window.localStorage)')
    print(json.dumps(storage, indent=2))
    browser.close()
