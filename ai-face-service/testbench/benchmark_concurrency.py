"""
BENCHMARK & LOAD TESTING SUITE
DATT_HeThongDiemDanh - Performance & Concurrency Measurement

Muc tieu:
1. Do thoi gian xu ly isolated AI (Face Detection + Liveness + Embedding Distance).
2. Do thoi gian xu ly Backend Attendance API (Spring Boot 3.2.5 + Virtual Threads + Async Snapshot).
3. Kiem thu tai Concurrency 1, 10, 20, 50, 100 de do luong Throughput (RPS), Success Rate, P50, P90, P95, P99.
"""

import sys
import os
import time
import json
import base64
import statistics
from concurrent.futures import ThreadPoolExecutor, as_completed
import requests

sys.stdout.reconfigure(encoding='utf-8')

AI_URL = "http://localhost:5000/api/v1/verify"
BACKEND_STATUS_URL = "http://localhost:8080/api/v1/attendance/check-status"
AI_API_KEY = "change-this-ai-service-key"

HERE = os.path.dirname(os.path.abspath(__file__))
TOKEN_PATH = os.path.join(HERE, "token_user4.txt")
ENCODING_PATH = os.path.join(HERE, "user4_encoding.json")
AVATAR_PATH = os.path.join(HERE, "test_user4_avatar.jpg")

# Load fixtures
with open(TOKEN_PATH, "r", encoding="utf-8") as f:
    JWT_TOKEN = f.read().strip()

with open(ENCODING_PATH, "r", encoding="utf-8") as f:
    KNOWN_ENCODING = json.load(f)

with open(AVATAR_PATH, "rb") as f:
    AVATAR_B64 = base64.b64encode(f.read()).decode("utf-8")

AI_PAYLOAD = {
    "image_base64": AVATAR_B64,
    "known_encoding": KNOWN_ENCODING
}
AI_HEADERS = {
    "X-API-Key": AI_API_KEY,
    "Content-Type": "application/json"
}

BACKEND_HEADERS = {
    "Authorization": f"Bearer {JWT_TOKEN}",
    "Content-Type": "application/json"
}

def print_banner(title):
    print("\n" + "=" * 80)
    print(f" {title.center(78)} ")
    print("=" * 80)

def calculate_percentiles(latencies):
    if not latencies:
        return {}
    s = sorted(latencies)
    n = len(s)
    return {
        "count": n,
        "mean": statistics.mean(s),
        "min": min(s),
        "max": max(s),
        "p50": s[int(n * 0.50)],
        "p90": s[min(int(n * 0.90), n - 1)],
        "p95": s[min(int(n * 0.95), n - 1)],
        "p99": s[min(int(n * 0.99), n - 1)],
    }

def benchmark_single_ai(runs=10):
    print_banner("1. ĐO ĐẠC ĐỘ TRỄ XỬ LÝ ẢNH AI (ISOLATED INFERENCE LATENCY)")
    print(f"Gửi {runs} requests tuần tự vào {AI_URL} (Face Detection + Liveness + ResNet 128-D)...")
    
    # Warmup
    requests.post(AI_URL, json=AI_PAYLOAD, headers=AI_HEADERS, timeout=10)
    
    latencies = []
    for i in range(runs):
        t0 = time.perf_counter()
        r = requests.post(AI_URL, json=AI_PAYLOAD, headers=AI_HEADERS, timeout=10)
        t1 = time.perf_counter()
        dur = (t1 - t0) * 1000
        latencies.append(dur)
        data = r.json()
        print(f"  Request #{i+1:2d}: {dur:6.1f} ms | Status={r.status_code} | Match={data.get('match')} | Liveness={data.get('liveness_score', 0):.4f}")
    
    stats = calculate_percentiles(latencies)
    print(f"\nKết quả độ trễ AI Isolated ({runs} requests):")
    print(f"  • Min    : {stats['min']:6.1f} ms")
    print(f"  • Mean   : {stats['mean']:6.1f} ms")
    print(f"  • P50    : {stats['p50']:6.1f} ms")
    print(f"  • P90    : {stats['p90']:6.1f} ms")
    print(f"  • P95    : {stats['p95']:6.1f} ms")
    print(f"  • P99    : {stats['p99']:6.1f} ms")
    print(f"  • Max    : {stats['max']:6.1f} ms")
    return stats

def benchmark_single_backend(runs=20):
    print_banner("2. ĐO ĐẠC ĐỘ TRỄ BACKEND API (CHECK-STATUS / ATTENDANCE QUERY)")
    print(f"Gửi {runs} requests vào {BACKEND_STATUS_URL} (JWT Auth + DB Query + Virtual Threads)...")
    
    # Warmup
    requests.get(BACKEND_STATUS_URL, headers=BACKEND_HEADERS, timeout=5)
    
    latencies = []
    for i in range(runs):
        t0 = time.perf_counter()
        r = requests.get(BACKEND_STATUS_URL, headers=BACKEND_HEADERS, timeout=5)
        t1 = time.perf_counter()
        dur = (t1 - t0) * 1000
        latencies.append(dur)
        if (i + 1) % 5 == 0:
            print(f"  Progress: {i+1:2d}/{runs} completed (Last={dur:5.1f}ms)...")
            
    stats = calculate_percentiles(latencies)
    print(f"\nKết quả độ trễ Backend API ({runs} requests):")
    print(f"  • Min    : {stats['min']:6.1f} ms")
    print(f"  • Mean   : {stats['mean']:6.1f} ms")
    print(f"  • P50    : {stats['p50']:6.1f} ms")
    print(f"  • P90    : {stats['p90']:6.1f} ms")
    print(f"  • P95    : {stats['p95']:6.1f} ms")
    print(f"  • P99    : {stats['p99']:6.1f} ms")
    print(f"  • Max    : {stats['max']:6.1f} ms")
    return stats

def test_load_concurrency(target="backend", concurrency_levels=[1, 10, 20, 50, 100], multiplier=2):
    is_backend = (target == "backend")
    url = BACKEND_STATUS_URL if is_backend else AI_URL
    headers = BACKEND_HEADERS if is_backend else AI_HEADERS
    payload = None if is_backend else AI_PAYLOAD
    
    title = f"3. KIỂM THỬ TẢI ĐỒNG THỜI (CONCURRENCY BENCHMARK: {target.upper()})"
    print_banner(title)
    print(f"Target URL: {url}")
    print(f"{'Concurrency':>12} | {'Total':>6} | {'Success':>10} | {'RPS':>8} | {'Mean':>9} | {'P50':>9} | {'P90':>9} | {'P95':>9} | {'P99':>9}")
    print("-" * 92)
    
    results = {}
    
    for c in concurrency_levels:
        total = c * multiplier
        latencies = []
        success = 0
        
        def worker(session):
            t0 = time.perf_counter()
            try:
                if is_backend:
                    res = session.get(url, headers=headers, timeout=15)
                else:
                    res = session.post(url, json=payload, headers=headers, timeout=30)
                t1 = time.perf_counter()
                dur = (t1 - t0) * 1000
                is_ok = (res.status_code in [200, 400])
                return dur, is_ok
            except Exception:
                t1 = time.perf_counter()
                return (t1 - t0) * 1000, False

        t_start = time.perf_counter()
        with ThreadPoolExecutor(max_workers=c) as executor:
            with requests.Session() as session:
                futures = [executor.submit(worker, session) for _ in range(total)]
                for f in as_completed(futures):
                    dur, ok = f.result()
                    latencies.append(dur)
                    if ok:
                        success += 1
        t_elapsed = time.perf_counter() - t_start
        rps = total / t_elapsed if t_elapsed > 0 else 0
        
        stats = calculate_percentiles(latencies)
        results[c] = {**stats, "rps": rps, "success_rate": (success / total) * 100}
        
        print(f"{c:12d} | {total:6d} | {success:5d}/{total:<4d} | {rps:8.1f} | {stats['mean']:7.1f}ms | {stats['p50']:7.1f}ms | {stats['p90']:7.1f}ms | {stats['p95']:7.1f}ms | {stats['p99']:7.1f}ms")
        
        time.sleep(0.5)
        
    return results

if __name__ == '__main__':
    ai_single = benchmark_single_ai(runs=10)
    backend_single = benchmark_single_backend(runs=20)
    
    backend_concurrency = test_load_concurrency("backend", [1, 10, 20, 50, 100], multiplier=3)
    ai_concurrency = test_load_concurrency("ai", [1, 5, 10, 20, 30], multiplier=2)
    
    summary = {
        "ai_single": ai_single,
        "backend_single": backend_single,
        "backend_concurrency": backend_concurrency,
        "ai_concurrency": ai_concurrency
    }
    with open(os.path.join(HERE, "benchmark_report.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2)
    print("\n[V] Da ghi bao cao benchmark day du vao ai-face-service/testbench/benchmark_report.json")
