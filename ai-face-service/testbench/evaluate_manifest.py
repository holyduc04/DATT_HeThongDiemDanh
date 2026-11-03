"""Chay liveness API tren mot manifest anh/video.

Vi du:
    python testbench/evaluate_manifest.py \
        --manifest data/external/manifest.csv \
        --root data/external \
        --api-key attendance-local-dev-key

Script nay chi danh gia smoke-test. Khong dung mau UNKNOWN de train hoac tinh FAR/FRR.
"""

from __future__ import annotations

import argparse
import base64
import csv
import json
import time
from pathlib import Path

import cv2
import requests


def encode_frame(frame) -> str:
    ok, buffer = cv2.imencode(".jpg", frame, [cv2.IMWRITE_JPEG_QUALITY, 90])
    if not ok:
        raise ValueError("Khong encode duoc frame thanh JPEG")
    return base64.b64encode(buffer.tobytes()).decode("ascii")


def iter_frames(path: Path, max_frames: int):
    if path.suffix.lower() in {".jpg", ".jpeg", ".png", ".bmp", ".webp"}:
        frame = cv2.imread(str(path))
        if frame is None:
            raise ValueError(f"Khong doc duoc anh: {path}")
        yield 0, frame
        return

    capture = cv2.VideoCapture(str(path))
    if not capture.isOpened():
        raise ValueError(f"Khong mo duoc video: {path}")

    total = int(capture.get(cv2.CAP_PROP_FRAME_COUNT))
    step = max(1, total // max_frames) if total > 0 else 1
    index = 0
    emitted = 0
    try:
        while emitted < max_frames:
            ok, frame = capture.read()
            if not ok:
                break
            if index % step == 0:
                yield index, frame
                emitted += 1
            index += 1
    finally:
        capture.release()


def call_liveness(session: requests.Session, api_url: str, api_key: str, frame) -> dict:
    started = time.perf_counter()
    response = session.post(
        f"{api_url.rstrip('/')}/api/v1/liveness",
        json={"image_base64": encode_frame(frame)},
        headers={"X-API-Key": api_key},
        timeout=30,
    )
    elapsed_ms = round((time.perf_counter() - started) * 1000, 1)
    try:
        body = response.json()
    except ValueError:
        body = {"raw": response.text[:500]}
    return {
        "http_status": response.status_code,
        "elapsed_ms": elapsed_ms,
        "live": body.get("live"),
        "score": body.get("score"),
        "rf_live": body.get("rf_live"),
        "rf_proba": body.get("rf_proba"),
        "error": body.get("error"),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Danh gia manifest anh/video qua AI liveness API")
    parser.add_argument("--manifest", required=True, help="CSV manifest")
    parser.add_argument("--root", default=".", help="Thu muc goc cua cac path trong manifest")
    parser.add_argument("--api-url", default="http://localhost:5000")
    parser.add_argument("--api-key", default="attendance-local-dev-key")
    parser.add_argument("--max-frames", type=int, default=3)
    parser.add_argument("--output", default="testbench/manifest_results.jsonl")
    args = parser.parse_args()

    root = Path(args.root).resolve()
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    rows = []

    with Path(args.manifest).open("r", encoding="utf-8", newline="") as handle:
        for item in csv.DictReader(handle):
            path = root / item["path"]
            base = {
                "path": item["path"],
                "modality": item.get("modality"),
                "source_label": item.get("label"),
            }
            if not path.is_file():
                rows.append({**base, "error": "FILE_NOT_FOUND"})
                continue

            try:
                with requests.Session() as session:
                    for frame_index, frame in iter_frames(path, args.max_frames):
                        result = call_liveness(session, args.api_url, args.api_key, frame)
                        rows.append({**base, "frame_index": frame_index, **result})
            except Exception as exc:  # noqa: BLE001 - bao loi tung mau, khong dung ca batch
                rows.append({**base, "error": str(exc)})

    with output.open("w", encoding="utf-8") as handle:
        for row in rows:
            handle.write(json.dumps(row, ensure_ascii=False) + "\n")

    print(f"Da xu ly {len(rows)} ket qua; output: {output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
