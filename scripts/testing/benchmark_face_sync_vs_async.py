"""
Benchmark đối chứng phân hệ Nhận diện khuôn mặt: Đồng bộ (Sync) vs. Bất đồng bộ (Async).

Cách chạy (từ thư mục gốc repository):
  1. Tạo 30 tài khoản benchmark tạm, ca 24h và cache vector khuôn mặt 512 chiều:
       python scripts/testing/benchmark_face_sync_vs_async.py --action setup

  2. Chạy đo tải chế độ Async (1 hoặc nhiều worker):
       python scripts/testing/benchmark_face_sync_vs_async.py --action bench --mode async --label async_1w --concurrency 10,20,30

  3. Chạy đo tải chế độ Sync (sau khi đặt AI_VERIFY_ASYNC_ENABLED=false cho container backend):
       python scripts/testing/benchmark_face_sync_vs_async.py --action bench --mode sync --label sync --concurrency 10,20,30

  4. Dọn sạch dữ liệu benchmark tạm sau khi đo xong:
       python scripts/testing/benchmark_face_sync_vs_async.py --action cleanup
"""

import argparse
import base64
import concurrent.futures
import glob
import json
import os
import statistics
import subprocess
import threading
import time
import urllib.error
import urllib.request
import uuid
from datetime import date, datetime
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_OUT_DIR = REPO_ROOT / "scripts" / "testing" / "benchmark-results"
BACKEND_URL = os.getenv("BENCH_BACKEND_URL", "http://localhost:8080")
AI_URL = os.getenv("BENCH_AI_URL", "http://localhost:5000")
DB_CONTAINER = os.getenv("BENCH_DB_CONTAINER", "attendance-db")
DB_NAME = os.getenv("MYSQL_DATABASE", "attendance_sys")
DB_PASS = os.getenv("MYSQL_ROOT_PASSWORD", "123456")

BRANCH_ID = 1
DEPT_ID = 1
BRANCH_LAT = 20.980523
BRANCH_LNG = 105.788002
NUM_USERS = 30


def load_env_value(key: str, default: str) -> str:
    if key in os.environ and os.environ[key]:
        return os.environ[key]
    env_path = REPO_ROOT / ".env"
    if env_path.exists():
        with env_path.open("r", encoding="utf-8", errors="ignore") as f:
            for line in f:
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                if k.strip() == key:
                    return v.strip().strip('"').strip("'")
    return default


AI_API_KEY = load_env_value("AI_SERVICE_API_KEY", "attendance-local-dev-key")
ADMIN_EMAIL = load_env_value("SEED_ADMIN_EMAIL", "admin@congty.com")
BENCH_PASSWORD = load_env_value("SEED_ADMIN_PASSWORD", "Admin@123")


def http_json(url, method="GET", data=None, headers=None, timeout=60):
    req_headers = {"Content-Type": "application/json"}
    if headers:
        req_headers.update(headers)
    body = json.dumps(data).encode("utf-8") if data is not None else None
    req = urllib.request.Request(url, data=body, headers=req_headers, method=method)
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8")
            dt_ms = (time.perf_counter() - t0) * 1000.0
            return resp.status, json.loads(raw) if raw else {}, dt_ms, None
    except urllib.error.HTTPError as e:
        dt_ms = (time.perf_counter() - t0) * 1000.0
        raw = e.read().decode("utf-8", errors="replace")
        try:
            parsed = json.loads(raw)
        except Exception:
            parsed = {"raw": raw[:300]}
        return e.code, parsed, dt_ms, f"HTTP {e.code}"
    except Exception as e:
        dt_ms = (time.perf_counter() - t0) * 1000.0
        return 0, {}, dt_ms, str(e)


def http_multipart_image(url, image_path, headers=None, timeout=30):
    boundary = f"----BenchBoundary{uuid.uuid4().hex}"
    filename = os.path.basename(image_path)
    with open(image_path, "rb") as f:
        img_bytes = f.read()
    body = (
        f"--{boundary}\r\n"
        f'Content-Disposition: form-data; name="image"; filename="{filename}"\r\n'
        f"Content-Type: image/jpeg\r\n\r\n"
    ).encode("utf-8") + img_bytes + f"\r\n--{boundary}--\r\n".encode("utf-8")
    req_headers = {"Content-Type": f"multipart/form-data; boundary={boundary}"}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, data=body, headers=req_headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8")
            return resp.status, json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw[:300]}


def run_mysql(sql: str, fetch: bool = False) -> str:
    cmd = [
        "docker", "exec", "-i", DB_CONTAINER,
        "mysql", "-uroot", f"-p{DB_PASS}", DB_NAME, "-N", "-B",
    ]
    proc = subprocess.run(cmd, input=sql.encode("utf-8"), stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if proc.returncode != 0:
        err = proc.stderr.decode("utf-8", errors="replace")
        raise RuntimeError(f"MySQL error: {err}")
    if fetch:
        return proc.stdout.decode("utf-8", errors="replace").strip()
    return ""


def img_to_data_uri(path: str) -> str:
    with open(path, "rb") as f:
        b64 = base64.b64encode(f.read()).decode("ascii")
    return f"data:image/jpeg;base64,{b64}"


def find_working_face_set():
    lfw_root = REPO_ROOT / "ai-service" / "data" / "external" / "lfw" / "lfw_home" / "lfw_funneled"
    candidates = [
        lfw_root / "Aaron_Peirsol",
        lfw_root / "George_W_Bush",
        lfw_root / "Colin_Powell",
        lfw_root / "Tony_Blair",
    ]
    fallback = None
    for folder in candidates:
        if not folder.is_dir():
            continue
        imgs = sorted(glob.glob(str(folder / "*.jpg")))
        if len(imgs) < 4:
            continue
        st, body = http_multipart_image(
            f"{AI_URL}/api/v1/extract-face",
            imgs[0],
            headers={"X-API-Key": AI_API_KEY},
            timeout=30,
        )
        encoding = body.get("face_encoding") or body.get("encoding")
        if st == 200 and encoding:
            if fallback is None:
                fallback = (imgs[0], imgs[1:4], encoding)
            ok_imgs = []
            for p in imgs[1:10]:
                uri = img_to_data_uri(p)
                vst, vbody, _, _ = http_json(
                    f"{AI_URL}/api/v1/verify",
                    method="POST",
                    data={"image_base64": uri, "known_encoding": encoding},
                    headers={"X-API-Key": AI_API_KEY},
                    timeout=30,
                )
                print(
                    f"  Check {os.path.basename(p)}: status={vst}, "
                    f"match={vbody.get('match')}, dist={vbody.get('distance')}"
                )
                if vst == 200 and (vbody.get("result") == "MATCH" or vbody.get("match") is True):
                    ok_imgs.append(p)
                    if len(ok_imgs) == 3:
                        return imgs[0], ok_imgs, encoding
    if fallback is not None:
        return fallback
    raise RuntimeError("Không tìm được bộ 4 ảnh khuôn mặt hợp lệ trong ai-service/data/external/lfw.")


def load_or_create_face_cache(out_dir: Path):
    out_dir.mkdir(parents=True, exist_ok=True)
    cache_path = out_dir / "bench_face_cache.json"
    if cache_path.exists():
        with cache_path.open("r", encoding="utf-8") as f:
            return json.load(f)
    print("Đang quét tập ảnh LFW để chọn 1 ảnh đăng ký + 3 khung hình khớp hợp lệ...")
    enroll_img, check_imgs, encoding = find_working_face_set()
    cache = {
        "enroll_img": os.path.basename(enroll_img),
        "frames": [img_to_data_uri(p) for p in check_imgs],
        "frame_names": [os.path.basename(p) for p in check_imgs],
        "encoding": encoding,
    }
    with cache_path.open("w", encoding="utf-8") as f:
        json.dump(cache, f)
    print(f"Đã chọn enroll={cache['enroll_img']}, frames={cache['frame_names']}")
    return cache


def setup_bench(out_dir: Path, num_users: int = NUM_USERS):
    cache = load_or_create_face_cache(out_dir)
    enc_json = json.dumps(cache["encoding"]).replace("'", "''")
    today_str = date.today().isoformat()

    shift_id_str = run_mysql("SELECT id FROM shifts WHERE shift_code='BENCH_24H' LIMIT 1;", fetch=True)
    if not shift_id_str:
        run_mysql(
            "INSERT INTO shifts (shift_code, shift_name, start_time, end_time, break_duration_minutes, "
            "is_overnight, night_allowance_percent, is_split_shift, status, max_slots) "
            "VALUES ('BENCH_24H', 'Ca Benchmark 24H', '00:00:00', '23:59:59', 0, 0, 0, 0, 'ACTIVE', 200);"
        )
        shift_id_str = run_mysql("SELECT id FROM shifts WHERE shift_code='BENCH_24H' LIMIT 1;", fetch=True)
    shift_id = int(shift_id_str)

    bcrypt_hash = run_mysql(f"SELECT password FROM users WHERE email='{ADMIN_EMAIL}' LIMIT 1;", fetch=True)
    if not bcrypt_hash:
        raise RuntimeError(f"Không tìm thấy tài khoản quản trị mẫu {ADMIN_EMAIL}")
    bcrypt_escaped = bcrypt_hash.replace("'", "''")

    sql_parts = []
    for i in range(1, num_users + 1):
        email = f"bench_{i:02d}@bench.local"
        code = f"BENCH{i:03d}"
        full_name = f"Bench User {i:02d}"
        sql_parts.append(
            f"INSERT INTO users (email, employee_code, full_name, password, role, status, branch_id, "
            f"department_id, face_encoding, must_change_password, leave_balance) "
            f"VALUES ('{email}', '{code}', '{full_name}', '{bcrypt_escaped}', 'ROLE_EMPLOYEE', 'ACTIVE', "
            f"{BRANCH_ID}, {DEPT_ID}, '{enc_json}', 0, 12) "
            f"ON DUPLICATE KEY UPDATE face_encoding='{enc_json}', password='{bcrypt_escaped}', "
            f"role='ROLE_EMPLOYEE', status='ACTIVE', branch_id={BRANCH_ID}, department_id={DEPT_ID};"
        )
    run_mysql("\n".join(sql_parts))

    run_mysql(
        f"DELETE us FROM user_shift_schedules us JOIN users u ON us.user_id = u.id "
        f"WHERE u.email LIKE 'bench_%@bench.local' AND us.schedule_date = '{today_str}';\n"
        f"INSERT INTO user_shift_schedules (user_id, shift_id, schedule_date, department_id, note) "
        f"SELECT id, {shift_id}, '{today_str}', {DEPT_ID}, 'Benchmark' FROM users WHERE email LIKE 'bench_%@bench.local';"
    )
    print(f"Đã khởi tạo {num_users} tài khoản benchmark với ca BENCH_24H (shift_id={shift_id}).")


def reset_bench_attendance():
    run_mysql(
        "DELETE m FROM face_verification_messages m JOIN face_verification_jobs j ON m.job_id = j.id "
        "JOIN users u ON j.user_id = u.id WHERE u.email LIKE 'bench_%@bench.local';\n"
        "DELETE j FROM face_verification_jobs j JOIN users u ON j.user_id = u.id WHERE u.email LIKE 'bench_%@bench.local';\n"
        "DELETE l FROM attendance_logs l JOIN attendances a ON l.attendance_id = a.id "
        "JOIN users u ON a.user_id = u.id WHERE u.email LIKE 'bench_%@bench.local';\n"
        "DELETE a FROM attendances a JOIN users u ON a.user_id = u.id WHERE u.email LIKE 'bench_%@bench.local';"
    )


def get_bench_tokens(n: int):
    tokens = []
    for i in range(1, n + 1):
        email = f"bench_{i:02d}@bench.local"
        st, body, _, err = http_json(
            f"{BACKEND_URL}/api/v1/auth/login",
            method="POST",
            data={"email": email, "password": BENCH_PASSWORD},
            timeout=15,
        )
        if st != 200:
            raise RuntimeError(f"Đăng nhập thất bại cho {email}: {st} {body} {err}")
        data = body.get("data", {})
        tok = data.get("token") or data.get("accessToken")
        if not tok:
            raise RuntimeError(f"Không có JWT token cho {email}: {body}")
        tokens.append((email, tok))
    return tokens


def percentile(sorted_vals, p):
    if not sorted_vals:
        return 0.0
    k = (len(sorted_vals) - 1) * (p / 100.0)
    f = int(k)
    c = min(f + 1, len(sorted_vals) - 1)
    if f == c:
        return sorted_vals[f]
    return sorted_vals[f] + (sorted_vals[c] - sorted_vals[f]) * (k - f)


def http_put_bytes(url: str, raw_bytes: bytes, content_type="image/jpeg", timeout=60):
    req = urllib.request.Request(
        url,
        data=raw_bytes,
        headers={"Content-Type": content_type},
        method="PUT",
    )
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            resp.read()
            return resp.status, (time.perf_counter() - t0) * 1000.0, None
    except urllib.error.HTTPError as e:
        return e.code, (time.perf_counter() - t0) * 1000.0, f"HTTP {e.code}"
    except Exception as e:
        return 0, (time.perf_counter() - t0) * 1000.0, str(e)


def run_single_concurrency(mode: str, n: int, shift_id: int, frames):
    reset_bench_attendance()
    time.sleep(0.5)
    tokens = get_bench_tokens(n)
    barrier = threading.Barrier(n)
    results = []
    frame_bytes_list = []
    if mode == "presigned":
        for f_uri in frames:
            b64 = f_uri.split(",", 1)[1] if "," in f_uri else f_uri
            frame_bytes_list.append(base64.b64decode(b64))

    def worker(email, token):
        headers = {
            "Authorization": f"Bearer {token}",
            "X-Idempotency-Key": str(uuid.uuid4()),
        }
        barrier.wait()
        sent_wall = datetime.now()
        if mode == "presigned":
            t_total = time.perf_counter()
            pst, pbody, _, perr = http_json(
                f"{BACKEND_URL}/api/v1/attendance/presign-frames",
                method="POST",
                data={"frameCount": len(frame_bytes_list)},
                headers={"Authorization": f"Bearer {token}"},
                timeout=60,
            )
            if pst != 200 or not isinstance(pbody, dict):
                results.append({
                    "email": email, "status": pst,
                    "latency_ms": round((time.perf_counter() - t_total) * 1000.0, 2),
                    "error": perr or "presign_failed",
                    "sent_wall": sent_wall.isoformat(timespec="milliseconds"), "resp_msg": "",
                })
                return
            pdata = pbody.get("data", {})
            job_uuid = pdata.get("jobUuid")
            uploads = pdata.get("uploads") or []
            frame_keys = []
            put_ok = True
            with concurrent.futures.ThreadPoolExecutor(max_workers=len(uploads) or 1) as up_ex:
                up_futs = [
                    up_ex.submit(http_put_bytes, item["uploadUrl"], frame_bytes_list[idx])
                    for idx, item in enumerate(uploads)
                ]
                for idx, fut in enumerate(up_futs):
                    ust, _, uerr = fut.result()
                    if ust not in (200, 204):
                        put_ok = False
                    else:
                        frame_keys.append(uploads[idx]["objectKey"])
            if not put_ok or len(frame_keys) != len(frame_bytes_list):
                results.append({
                    "email": email, "status": 0,
                    "latency_ms": round((time.perf_counter() - t_total) * 1000.0, 2),
                    "error": "minio_put_failed",
                    "sent_wall": sent_wall.isoformat(timespec="milliseconds"), "resp_msg": "",
                })
                return
            payload = {
                "shiftId": shift_id,
                "lat": BRANCH_LAT,
                "lng": BRANCH_LNG,
                "accuracy": 10.0,
                "jobUuid": job_uuid,
                "frameKeys": frame_keys,
            }
            st, body, _, err = http_json(
                f"{BACKEND_URL}/api/v1/attendance/face-check-in",
                method="POST",
                data=payload,
                headers=headers,
                timeout=180,
            )
            dt_ms = (time.perf_counter() - t_total) * 1000.0
        else:
            payload = {
                "shiftId": shift_id,
                "lat": BRANCH_LAT,
                "lng": BRANCH_LNG,
                "accuracy": 10.0,
                "frames": frames,
            }
            st, body, dt_ms, err = http_json(
                f"{BACKEND_URL}/api/v1/attendance/face-check-in",
                method="POST",
                data=payload,
                headers=headers,
                timeout=180,
            )
        results.append({
            "email": email,
            "status": st,
            "latency_ms": round(dt_ms, 2),
            "error": err,
            "sent_wall": sent_wall.isoformat(timespec="milliseconds"),
            "resp_msg": body.get("message") if isinstance(body, dict) else "",
        })

    wall_start = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=n) as ex:
        futs = [ex.submit(worker, email, tok) for email, tok in tokens]
        for f in futs:
            f.result()
    api_wall_s = time.perf_counter() - wall_start

    drain_wall_s = api_wall_s
    job_stats = {}
    if mode in ("async", "presigned"):
        deadline = time.perf_counter() + 360
        while time.perf_counter() < deadline:
            pending = run_mysql(
                "SELECT COUNT(*) FROM face_verification_jobs j JOIN users u ON j.user_id = u.id "
                "WHERE u.email LIKE 'bench_%@bench.local' "
                "AND j.status IN ('PENDING_PUBLISH','QUEUED','PROCESSING','VERIFIED_MATCH');",
                fetch=True,
            )
            if pending == "0":
                break
            time.sleep(0.25)
        drain_wall_s = time.perf_counter() - wall_start
        rows = run_mysql(
            "SELECT j.status, COUNT(*), "
            "ROUND(AVG(TIMESTAMPDIFF(MICROSECOND, j.captured_at, j.applied_at))/1000.0, 1), "
            "ROUND(MAX(TIMESTAMPDIFF(MICROSECOND, j.captured_at, j.applied_at))/1000.0, 1), "
            "ROUND(AVG(ABS(TIMESTAMPDIFF(SECOND, j.captured_at, a.check_in_time))), 2) "
            "FROM face_verification_jobs j "
            "JOIN users u ON j.user_id = u.id "
            "LEFT JOIN attendances a ON j.attendance_id = a.id "
            "WHERE u.email LIKE 'bench_%@bench.local' "
            "GROUP BY j.status;",
            fetch=True,
        )
        job_stats["db_summary"] = rows
    else:
        rows = run_mysql(
            "SELECT COUNT(*) FROM attendances a JOIN users u ON a.user_id = u.id "
            "WHERE u.email LIKE 'bench_%@bench.local';",
            fetch=True,
        )
        job_stats["applied_attendances"] = int(rows or 0)

    latencies = sorted([r["latency_ms"] for r in results])
    ok_codes = {202} if mode in ("async", "presigned") else {200}
    ok_count = sum(1 for r in results if r["status"] in ok_codes)
    err_count = n - ok_count
    status_dist = {}
    for r in results:
        k = str(r["status"])
        status_dist[k] = status_dist.get(k, 0) + 1

    summary = {
        "mode": mode,
        "concurrency": n,
        "ok_count": ok_count,
        "error_count": err_count,
        "error_rate_pct": round((err_count / n) * 100.0, 2),
        "status_distribution": status_dist,
        "api_latency_ms": {
            "min": round(min(latencies), 1),
            "avg": round(statistics.mean(latencies), 1),
            "p50": round(percentile(latencies, 50), 1),
            "p90": round(percentile(latencies, 90), 1),
            "p95": round(percentile(latencies, 95), 1),
            "p99": round(percentile(latencies, 99), 1),
            "max": round(max(latencies), 1),
        },
        "api_wall_s": round(api_wall_s, 2),
        "e2e_drain_s": round(drain_wall_s, 2),
        "throughput_jobs_per_s": round(ok_count / drain_wall_s, 2) if drain_wall_s > 0 else 0.0,
        "job_stats": job_stats,
    }
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return summary


def cleanup_bench():
    reset_bench_attendance()
    run_mysql(
        "DELETE us FROM user_shift_schedules us JOIN users u ON us.user_id = u.id WHERE u.email LIKE 'bench_%@bench.local';\n"
        "DELETE FROM users WHERE email LIKE 'bench_%@bench.local';\n"
        "DELETE FROM shifts WHERE shift_code = 'BENCH_24H';"
    )
    print("Đã dọn sạch toàn bộ tài khoản, lịch ca, bản ghi chấm công và ca tạm BENCH_24H.")


def main():
    parser = argparse.ArgumentParser(description="Benchmark Sync vs. Async cho phân hệ nhận diện khuôn mặt")
    parser.add_argument("--action", choices=["setup", "bench", "cleanup"], required=True)
    parser.add_argument("--mode", choices=["async", "sync", "presigned"], default="async")
    parser.add_argument("--label", default="", help="Tên nhãn file kết quả (mặc định dùng --mode)")
    parser.add_argument("--concurrency", default="10,20,30")
    parser.add_argument("--num-users", type=int, default=NUM_USERS)
    parser.add_argument("--output-dir", default=str(DEFAULT_OUT_DIR))
    args = parser.parse_args()

    out_dir = Path(args.output_dir)
    if args.action == "setup":
        setup_bench(out_dir, args.num_users)
    elif args.action == "bench":
        cache = load_or_create_face_cache(out_dir)
        shift_id = int(run_mysql("SELECT id FROM shifts WHERE shift_code='BENCH_24H' LIMIT 1;", fetch=True))
        levels = [int(x.strip()) for x in args.concurrency.split(",") if x.strip()]
        all_res = []
        for n in levels:
            print(f"\n=== Running {args.mode.upper()} ({args.label or args.mode}) concurrency={n} ===")
            all_res.append(run_single_concurrency(args.mode, n, shift_id, cache["frames"]))
        out_dir.mkdir(parents=True, exist_ok=True)
        out_name = f"results_{args.label or args.mode}.json"
        out_path = out_dir / out_name
        with out_path.open("w", encoding="utf-8") as f:
            json.dump(all_res, f, ensure_ascii=False, indent=2)
        print(f"\nĐã lưu kết quả tại {out_path}")
    elif args.action == "cleanup":
        cleanup_bench()


if __name__ == "__main__":
    main()
