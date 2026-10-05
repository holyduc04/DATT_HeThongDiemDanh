import requests
import json
import base64
import time
from concurrent.futures import ThreadPoolExecutor, as_completed

with open('ai-face-service/testbench/user4_encoding.json', 'r', encoding='utf-8') as f:
    known = json.load(f)

with open('ai-face-service/testbench/test_user4_avatar.jpg', 'rb') as f:
    b64 = base64.b64encode(f.read()).decode('utf-8')

payload = {
    'image_base64': b64,
    'known_encoding': known
}
headers = {
    'X-API-Key': 'change-this-ai-service-key',
    'Content-Type': 'application/json'
}

def send_request(session, url):
    t0 = time.perf_counter()
    try:
        r = session.post(url, json=payload, headers=headers, timeout=30)
        t1 = time.perf_counter()
        return (t1 - t0) * 1000, r.status_code, True
    except Exception as e:
        t1 = time.perf_counter()
        return (t1 - t0) * 1000, 0, False

def run_concurrency_test(url, concurrency_levels=[1, 5, 10, 20, 50]):
    print(f"\n--- Testing concurrency on {url} ---")
    for c in concurrency_levels:
        latencies = []
        successes = 0
        total = c * 2 # total requests = 2 rounds of concurrency
        
        t_start = time.perf_counter()
        with ThreadPoolExecutor(max_workers=c) as executor:
            with requests.Session() as session:
                futures = [executor.submit(send_request, session, url) for _ in range(total)]
                for f in as_completed(futures):
                    dur, status, ok = f.result()
                    latencies.append(dur)
                    if ok and status in [200, 400]:
                        successes += 1
        t_total = time.perf_counter() - t_start
        rps = total / t_total if t_total > 0 else 0
        
        latencies.sort()
        p50 = latencies[int(len(latencies) * 0.50)]
        p90 = latencies[int(len(latencies) * 0.90)]
        p95 = latencies[int(len(latencies) * 0.95)]
        p99 = latencies[min(int(len(latencies) * 0.99), len(latencies)-1)]
        mean = sum(latencies) / len(latencies)
        
        print(f"Concurrency {c:3d}: Total={total:3d} | OK={successes:3d}/{total:3d} ({successes/total*100:5.1f}%) | "
              f"RPS={rps:5.1f} | Mean={mean:6.1f}ms | P50={p50:6.1f}ms | P90={p90:6.1f}ms | P95={p95:6.1f}ms | P99={p99:6.1f}ms")

if __name__ == '__main__':
    run_concurrency_test('http://localhost:5000/api/v1/verify', concurrency_levels=[1, 5, 10, 20])
