import subprocess
import os
import sys

sys.stdout.reconfigure(encoding='utf-8')

HERE = os.path.dirname(os.path.abspath(__file__))
BOMBARDIER = os.path.join(HERE, "bombardier.exe")
TOKEN_FILE = os.path.join(HERE, "token_user4.txt")

with open(TOKEN_FILE, "r", encoding="utf-8") as f:
    token = f.read().strip()

def run_test(target_url, concurrency=20, requests_count=200, is_post=False, body_file=None):
    cmd = [
        BOMBARDIER,
        "-c", str(concurrency),
        "-n", str(requests_count),
        "-l",
        "-H", f"Authorization: Bearer {token}",
    ]
    if is_post:
        cmd.extend(["-m", "POST", "-H", "Content-Type: application/json"])
        if body_file:
            cmd.extend(["-f", body_file])
    cmd.append(target_url)

    print(f"\n{'='*70}")
    print(f"Chạy Bombardier: Concurrency={concurrency}, Requests={requests_count}")
    print(f"Target: {target_url}")
    print(f"{'='*70}\n")
    
    subprocess.run(cmd)

if __name__ == "__main__":
    c = int(sys.argv[1]) if len(sys.argv) > 1 else 20
    n = int(sys.argv[2]) if len(sys.argv) > 2 else 200
    target = sys.argv[3] if len(sys.argv) > 3 else "backend"

    if target == "backend":
        url = "http://localhost:8080/api/v1/attendance/check-status"
        run_test(url, concurrency=c, requests_count=n)
    elif target == "ai":
        url = "http://localhost:5000/api/v1/verify"
        # We need AI request payload
        payload_file = os.path.join(HERE, "ai_payload.json")
        cmd = [
            BOMBARDIER,
            "-c", str(c),
            "-n", str(n),
            "-l",
            "-m", "POST",
            "-H", "X-API-Key: change-this-ai-service-key",
            "-H", "Content-Type: application/json",
            "-f", payload_file,
            url
        ]
        subprocess.run(cmd)
