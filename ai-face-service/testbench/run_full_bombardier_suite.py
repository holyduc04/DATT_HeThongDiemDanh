import subprocess
import os
import sys
import json
import re

sys.stdout.reconfigure(encoding='utf-8')

HERE = os.path.dirname(os.path.abspath(__file__))
BOMBARDIER = os.path.join(HERE, "bombardier.exe")
TOKEN_FILE = os.path.join(HERE, "token_user4.txt")

with open(TOKEN_FILE, "r", encoding="utf-8") as f:
    token = f.read().strip()

url = "http://localhost:8080/api/v1/attendance/check-status"

test_tiers = [
    {"c": 1, "n": 50, "desc": "1 kết nối (Đo độ trễ Baseline / Đơn lẻ)"},
    {"c": 10, "n": 200, "desc": "10 kết nối đồng thời"},
    {"c": 20, "n": 200, "desc": "20 kết nối đồng thời"},
    {"c": 50, "n": 500, "desc": "50 kết nối đồng thời (Mục tiêu 1)"},
    {"c": 100, "n": 500, "desc": "100 kết nối đồng thời (Mục tiêu 2)"},
]

results = []

print("BẮT ĐẦU CHẠY BỘ KIỂM THỬ TẢI BOMBARDIER TRÊN BACKEND SPRING BOOT (JAVA 21 VIRTUAL THREADS)...\n")

for tier in test_tiers:
    c = tier["c"]
    n = tier["n"]
    desc = tier["desc"]
    
    print(f"\n{'='*75}")
    print(f"TIẾN HÀNH TEST: {desc.upper()} (C={c}, N={n})")
    print(f"{'='*75}")
    
    cmd = [
        BOMBARDIER,
        "-c", str(c),
        "-n", str(n),
        "-l",
        "-t", "5s",
        "-H", f"Authorization: Bearer {token}",
        url
    ]
    
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8")
    output = proc.stdout
    print(output)
    
    results.append({
        "tier": desc,
        "concurrency": c,
        "requests": n,
        "raw_output": output
    })

with open(os.path.join(HERE, "bombardier_results.json"), "w", encoding="utf-8") as f:
    json.dump(results, f, ensure_ascii=False, indent=2)

print("\nHOÀN TẤT TOÀN BỘ CÁC MỨC KIỂM THỬ BOMBARDIER!")
