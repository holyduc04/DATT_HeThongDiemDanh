import requests
import json
import base64
import time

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

print(f"Known vector length: {len(known)}, Image base64 length: {len(b64)}")

# Warmup
r = requests.post('http://localhost:5000/api/v1/verify', json=payload, headers=headers)
print('Warmup status:', r.status_code, r.json())

# Measure 5 runs
latencies = []
for i in range(5):
    t0 = time.perf_counter()
    r = requests.post('http://localhost:5000/api/v1/verify', json=payload, headers=headers)
    t1 = time.perf_counter()
    dur = (t1 - t0) * 1000
    latencies.append(dur)
    res_data = r.json()
    print(f"Run {i+1}: {dur:.1f}ms - match={res_data.get('match')} distance={res_data.get('distance')} liveness={res_data.get('liveness_score')}")

print(f"\nAI Inference Benchmark (Single Request):")
print(f"Mean: {sum(latencies)/len(latencies):.1f}ms | Min: {min(latencies):.1f}ms | Max: {max(latencies):.1f}ms")
