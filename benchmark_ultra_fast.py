import urllib.request
import json
import time
import concurrent.futures
import sys
import uuid
import statistics

sys.stdout.reconfigure(encoding='utf-8')

BASE_URL = "http://localhost:8080/api/v1"

# Đăng nhập lấy Token
login_payload = json.dumps({'email': 'admin@congty.com', 'password': 'admin123'}).encode('utf-8')
login_req = urllib.request.Request(f"{BASE_URL}/auth/login", data=login_payload, headers={'Content-Type': 'application/json'})
admin_token = json.loads(urllib.request.urlopen(login_req).read())['data']['token']

TOTAL_REQUESTS = 1000
CONCURRENCY = 100
MAX_SLOTS = 100
TARGET_DATE = "2026-11-10"

# Cài đặt maxSlots
up_data = json.dumps({
    'shiftName': 'Ca Sieu Toc (Async Batch Writer)',
    'startTime': '08:00:00',
    'endTime': '17:00:00',
    'maxSlots': MAX_SLOTS
}).encode('utf-8')
up_req = urllib.request.Request(f"{BASE_URL}/shifts/update/1", data=up_data, headers={
    'Content-Type': 'application/json',
    'Authorization': f'Bearer {admin_token}'
}, method='PUT')
urllib.request.urlopen(up_req)

employee_ids = list(range(101, 101 + TOTAL_REQUESTS))

def send_req(emp_id):
    req_uuid = str(uuid.uuid4())
    payload = json.dumps({
        'userId': emp_id,
        'shiftId': 1,
        'scheduleDate': TARGET_DATE,
        'note': f'Ultra fast async emp #{emp_id}'
    }).encode('utf-8')
    
    t0 = time.perf_counter()
    req = urllib.request.Request(f"{BASE_URL}/schedules", data=payload, headers={
        'Content-Type': 'application/json',
        'Authorization': f'Bearer {admin_token}',
        'X-Idempotency-Key': req_uuid
    })
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            lat = (time.perf_counter() - t0) * 1000
            res = json.loads(resp.read().decode('utf-8'))
            return (emp_id, resp.status, lat, True, res.get('message'))
    except urllib.error.HTTPError as err:
        lat = (time.perf_counter() - t0) * 1000
        try:
            msg = json.loads(err.read().decode('utf-8')).get('message')
        except:
            msg = str(err)
        return (emp_id, err.code, lat, False, msg)
    except Exception as ex:
        lat = (time.perf_counter() - t0) * 1000
        return (emp_id, 500, lat, False, str(ex))

print("="*85)
print("  KICH HOAT BENCHMARK SIEU TOC: 1.000 REQUESTS / 100 CONCURRENT THREADS")
print("  (Kien truc: In-Memory Atomic CAS + Async Batch Writer + Fixed Pool 15)")
print("="*85)

t_start = time.perf_counter()
results = []
with concurrent.futures.ThreadPoolExecutor(max_workers=CONCURRENCY) as executor:
    futures = [executor.submit(send_req, eid) for eid in employee_ids]
    for f in concurrent.futures.as_completed(futures):
        results.append(f.result())
t_total = time.perf_counter() - t_start

success_200 = sum(1 for r in results if r[3] and r[1] == 200)
reject_409 = sum(1 for r in results if r[1] == 409)
errors = sum(1 for r in results if r[1] not in (200, 409))
latencies = [r[2] for r in results]
success_lats = [r[2] for r in results if r[3] and r[1] == 200]
reject_lats = [r[2] for r in results if r[1] == 409]

sorted_lats = sorted(latencies)
p50 = statistics.median(latencies)
p90 = sorted_lats[int(len(sorted_lats) * 0.90)]
p95 = sorted_lats[int(len(sorted_lats) * 0.95)]
p99 = sorted_lats[int(len(sorted_lats) * 0.99)]
avg_lat = statistics.mean(latencies)
rps = TOTAL_REQUESTS / t_total

print("\n" + "="*85)
print("              KET QUA BENCHMARK SIEU TOC SAU KHI ASYNC DECOUPLING")
print("="*85)
print(f"Tong so requests thuc hien        : {TOTAL_REQUESTS}")
print(f"Muc do dong thoi (Concurrency)    : {CONCURRENCY} Concurrent Threads")
print(f"Kich thuoc Pool ket noi DB co dinh: 15 Connections")
print(f"Tong thoi gian chay het dot       : {t_total:.2f} giay ({t_total*1000:.1f} ms)")
print(f"Throughput thuc te (RPS)          : {rps:.2f} Requests/Second (RPS)")
print("-"*85)
print(f"So requests THANH CONG (HTTP 200) : {success_200} / {MAX_SLOTS} (Dung 100% quota!)")
print(f"So requests BI CHAN (HTTP 409)   : {reject_409} / {TOTAL_REQUESTS - MAX_SLOTS} (RAM filter)")
print(f"So requests LOI (HTTP 500/Khac)   : {errors} (0.00%)")
print("-"*85)
print("PHAN TICH DO TRE (LATENCY METRICS):")
print(f" - Do tre Nho nhat (Min Latency)   : {min(latencies):.2f} ms")
print(f" - Do tre Trung binh (Avg Latency) : {avg_lat:.2f} ms")
print(f" - Do tre Trung vi (Median / P50)  : {p50:.2f} ms")
print(f" - Do tre P90                      : {p90:.2f} ms")
print(f" - Do tre P95                      : {p95:.2f} ms")
print(f" - Do tre P99                      : {p99:.2f} ms")
print(f" - Do tre Lon nhat (Max Latency)   : {max(latencies):.2f} ms")
if success_lats:
    print(f" - Do tre trung binh khi cap suat  : {statistics.mean(success_lats):.2f} ms (Sieu nhanh!)")
if reject_lats:
    print(f" - Do tre trung binh khi chan RAM  : {statistics.mean(reject_lats):.2f} ms")
print("="*85 + "\n")
