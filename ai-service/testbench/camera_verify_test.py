"""Testbench RIENG BIET - test verify-face + cac case bang CAMERA THAT.

Nguyen tac:
- KHONG import, KHONG sua code core (app.py). Goi vao logic he thong qua HTTP API
  cua ai-face-service (giong het FE/backend goi) -> test dung cai user se dung.
- Sau khi test het case, khong can "gop" code vi logic da nam san trong he thong;
  file log JSONL o day con dung lam du lieu do FAR/FRR (case C6).

Cach dung:
    pip install opencv-python requests
    # 1. Enroll: mo cam, nhan E 1-3 lan (chup mat thuong) -> luu encoding ra file
    python camera_verify_test.py --enroll --out myface.json
    # 2. Verify: nhan V de chup + kiem tra tung case
    python camera_verify_test.py --known myface.json

Test tung case:
    MATCH      : mat thuong -> expect match=True
    MISMATCH   : nhan V khi dua mat nguoi khac -> expect match=False
    NO_FACE    : chup tuong tran / tay che kin cam -> expect NO_FACE
    MULTI_FACE : 2 nguoi vao khung -> expect MULTI_FACE
    MASK/GLASSES: deo khau trang / kinh -> expect verification to continue
"""

from __future__ import annotations

import argparse
import base64
import datetime
import json
import os
import sys

import cv2
import numpy as np
import requests

_HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(_HERE, ".."))
os.environ.setdefault(
    "LIVENESS_MODEL_PATH",
    os.path.join(_HERE, "..", "models", "MiniFASNetV2.onnx"),
)
try:
    from liveness import chip_gray, occlusion_scores, predict_live  # thu nghiem, khong dung service
    _HAS_LIVENESS = True
except Exception as _live_err:  # noqa: BLE001 - thieu model/onnxruntime thi tat che do live
    predict_live = None
    _HAS_LIVENESS = False
    _LIVE_ERR = str(_live_err)

OCC_THRESH = 0.65  # tang tu 0.60 de bat photo-of-mask (score 0.41-0.45 < 0.65)
TEXTURE_MIN = 80.0  # Laplacian variance < 80 -> anh held-up / anh in (mat that > 100)

CASE_GUIDE = """
Chon case bang phim so, nhan E de chup. Moi log gan nhan intended_case.
  [1] MATCH mat thuong      [2] MISMATCH mat nguoi khac  [3] MASK khau trang
  [4] GLASSES kinh ram      [5] HAND tay che mat         [6] MULTI 2 nguoi
  [7] EMPTY khung trong     [8] LIVE that (liveness)     [9] PHOTO anh gia
  [0] VIDEO replay          [E] chup theo case dang chon  [L] liveness nhanh
  [Q] thoat
"""

# key -> (nhan case, loai test, huong dan hanh dong)
SCENARIOS = {
    "1": ("MATCH", "verify", "de MAT THUONG vao khung"),
    "2": ("MISMATCH", "verify", "dua MAT NGUOI KHAC vao"),
    "3": ("MASK", "verify", "DEO KHAU TRANG vao"),
    "4": ("GLASSES", "verify", "DEO KINH RAM vao"),
    "5": ("HAND", "verify", "dung TAY CHE mat vao"),
    "6": ("MULTI", "verify", "2 NGUOI cung vao khung"),
    "7": ("EMPTY", "verify", "chup TUONG TRAN / che kin cam"),
    "8": ("LIVE", "liveness", "MAT THAT nhin thang cam"),
    "9": ("PHOTO", "liveness", "gio ANH TINH truoc cam"),
    "0": ("VIDEO", "liveness", "phat VIDEO mat tren man hinh"),
}


def jpeg_bytes(frame, quality=90) -> bytes:
    ok, buf = cv2.imencode(".jpg", frame, [cv2.IMWRITE_JPEG_QUALITY, quality])
    if not ok:
        raise RuntimeError("Encode JPEG that bai")
    return buf.tobytes()


def call_extract(api_url, api_key, frame) -> dict:
    files = {"image": ("capture.jpg", jpeg_bytes(frame), "image/jpeg")}
    r = requests.post(
        f"{api_url}/api/v1/extract-face",
        files=files,
        headers={"X-API-Key": api_key},
        timeout=30,
    )
    return {"http": r.status_code, "body": r.json()}


def call_verify(api_url, api_key, frame, known_encoding) -> dict:
    b64 = base64.b64encode(jpeg_bytes(frame)).decode()
    r = requests.post(
        f"{api_url}/api/v1/verify-face",
        json={"image_base64": b64, "known_encoding": known_encoding},
        headers={"X-API-Key": api_key, "Content-Type": "application/json"},
        timeout=30,
    )
    return {"http": r.status_code, "body": r.json()}


def log_result(log_path, payload: dict):
    payload["ts"] = datetime.datetime.now().isoformat(timespec="seconds")
    with open(log_path, "a", encoding="utf-8") as f:
        f.write(json.dumps(payload, ensure_ascii=False) + "\n")


def haar_bboxes(gray):
    """Detect mat bang Haar cascade (chi dung cho thu nghiem testbench).

    Host khong co dlib; Haar du tot de lay bbox thu liveness. Production van
    dung dlib detector trong service.
    """
    cascade_path = cv2.data.haarcascades + "haarcascade_frontalface_default.xml"
    cascade = cv2.CascadeClassifier(cascade_path)
    found = cascade.detectMultiScale(gray, scaleFactor=1.1, minNeighbors=5, minSize=(80, 80))
    # dlib-style (top, right, bottom, left), lon nhat truoc
    boxes = sorted(
        ((y, x + w, y + h, x) for (x, y, w, h) in found),
        key=lambda b: (b[1] - b[3]) * (b[2] - b[0]),
        reverse=True,
    )
    return boxes


def texture_check(face_chip_gray: np.ndarray) -> dict:
    """Kiem tra texture anh bang Laplacian variance. Anh held-up/in co texture phang hon anh that.

    Anh that: Laplacian variance > 100 (mat phong phu, da, long mi).
    Anh in/held-up: < 80 (phang, khong co chi tiet nho).
    Tra ve {ok, laplacian, verdict}.
    """
    from liveness import laplacian_variance
    lv = laplacian_variance(face_chip_gray)
    verdict = "MAT_THAT" if lv >= TEXTURE_MIN else "ANH_HELD_UP"
    return {"ok": lv >= TEXTURE_MIN, "laplacian": lv, "verdict": verdict}


def try_liveness(frame_bgr):
    """Chay thu liveness tren bbox Haar lon nhat. Tra ve dict ket qua / loi."""
    if not _HAS_LIVENESS:
        return {"ok": False, "error": f"liveness chua san sang: {_LIVE_ERR}"}
    gray = cv2.cvtColor(frame_bgr, cv2.COLOR_BGR2GRAY)
    boxes = haar_bboxes(gray)
    if not boxes:
        return {"ok": False, "error": "Haar khong thay mat (thu dua mat vao giua khung, du sang)"}
    rgb = cv2.cvtColor(frame_bgr, cv2.COLOR_BGR2RGB)
    try:
        res = predict_live(np.array(rgb), boxes[0])
        res["ok"] = True
        res["note"] = "bbox tu Haar (testbench), production dung dlib bbox"
        # Texture check: anh held-up co Laplacian < TEXTURE_MIN
        chip = chip_gray(np.array(rgb), boxes[0])
        tx = texture_check(chip)
        res["texture"] = tx
        if not tx["ok"]:
            res["live"] = False
            res["note"] += f" | TEXTURE REJECT: Laplacian={tx['laplacian']:.1f} < {TEXTURE_MIN}"
        return res
    except Exception as exc:  # noqa: BLE001 - testbench: in loi ra man hinh
        return {"ok": False, "error": f"liveness loi: {exc}"}


C5_GUIDE = """
Che do thu du lieu C5 (phuc vu tune nguong EAR/yaw khi implement challenge):
  1. Nhin thang camera (tu the nghi), nhan E -> luu frame 'rest'
  2. Thuc hien hanh dong ({action}), nhan E -> luu frame 'action'
  3. Lap lai 5-10 cap moi hanh dong. Q de thoat.
Cap frame luu tai: {dataset}/pair_NNNN_rest.jpg + pair_NNNN_action.jpg
"""

ACTIONS_VN = {
    "blink": "CHOP MAT 1 cai roi mo ra",
    "turn_left": "QUAY MAT SANG TRAI het co roi giu yen",
    "turn_right": "QUAY MAT SANG PHAI het co roi giu yen",
}


def collect_c5(args) -> int:
    """Thu cap frame (nghi + hanh dong) co nhan de tune C5 sau nay.

    Khong goi API nao (C5 chua implement) — chi luu anh + metadata.
    """
    action = args.action
    if action not in ACTIONS_VN:
        print(f"action khong hop le: {action}. Chon: blink | turn_left | turn_right")
        return 2
    os.makedirs(args.dataset, exist_ok=True)
    index_path = os.path.join(args.dataset, "index.jsonl")
    existing = 0
    if os.path.exists(index_path):
        with open(index_path, encoding="utf-8") as f:
            existing = sum(1 for _ in f)

    cap = cv2.VideoCapture(args.cam)
    if not cap.isOpened():
        print(f"Khong mo duoc camera {args.cam}")
        return 1
    print(C5_GUIDE.format(action=ACTIONS_VN[action], dataset=args.dataset))

    pair_no = existing
    rest_frame = None
    try:
        while True:
            ret, frame = cap.read()
            if not ret:
                print("Khong doc duoc frame")
                break
            hint = "nghi" if rest_frame is None else ACTIONS_VN[action]
            view = frame.copy()
            cv2.putText(view, f"Giai doan: {hint} (E=chup, Q=thoat)",
                        (10, 30), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (0, 255, 0), 2)
            cv2.imshow("Thu du lieu C5", view)
            key = cv2.waitKey(30) & 0xFF
            if key in (ord("q"), ord("Q")):
                break
            if key not in (ord("e"), ord("E")):
                continue
            if rest_frame is None:
                rest_frame = frame.copy()
                print("Da luu frame nghi. Bay gio:", ACTIONS_VN[action], "roi nhan E.")
            else:
                pair_no += 1
                rest_path = os.path.join(args.dataset, f"pair_{pair_no:04d}_rest.jpg")
                act_path = os.path.join(args.dataset, f"pair_{pair_no:04d}_action.jpg")
                cv2.imwrite(rest_path, rest_frame)
                cv2.imwrite(act_path, frame)
                with open(index_path, "a", encoding="utf-8") as f:
                    f.write(json.dumps({
                        "pair": pair_no,
                        "action": action,
                        "rest": os.path.basename(rest_path),
                        "action_file": os.path.basename(act_path),
                        "ts": datetime.datetime.now().isoformat(timespec="seconds"),
                    }, ensure_ascii=False) + "\n")
                print(f"Da luu cap #{pair_no}. Tiep tuc (E=cap nghi moi) hoac Q de thoat.")
                rest_frame = None
    except KeyboardInterrupt:
        print("\nDa nhan Ctrl+C, dang thoat...")

    cap.release()
    cv2.destroyAllWindows()
    print(f"Da thu tong {pair_no} cap. Index: {index_path}")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description="Camera testbench cho verify-face")
    ap.add_argument("--api-url", default="http://localhost:5000")
    ap.add_argument("--api-key", default="change-this-ai-service-key")
    ap.add_argument("--enroll", action="store_true", help="che do enroll (luu encoding)")
    ap.add_argument("--known", default="", help="file encoding JSON de verify")
    ap.add_argument("--out", default="myface.json", help="file luu encoding khi enroll")
    ap.add_argument("--log", default="verify_test_log.jsonl", help="file log ket qua")
    ap.add_argument("--cam", type=int, default=0)
    ap.add_argument("--collect-c5", action="store_true",
                    help="che do thu du lieu cho C5: chup cap frame (nghi + hanh dong)")
    ap.add_argument("--action", default="blink",
                    help="hanh dong can thu: blink | turn_left | turn_right")
    ap.add_argument("--dataset", default="c5data",
                    help="thu muc luu cap frame C5")
    args = ap.parse_args()

    if args.collect_c5:
        return collect_c5(args)

    known_encoding = None
    if not args.enroll:
        if not args.known:
            print("Thieu --known <file>. Enroll truoc: --enroll --out myface.json")
            return 2
        with open(args.known, encoding="utf-8") as f:
            known_encoding = json.load(f)

    cap = cv2.VideoCapture(args.cam)
    if not cap.isOpened():
        print(f"Khong mo duoc camera {args.cam}")
        return 1
    print(CASE_GUIDE)
    current = "1"
    print(f"Case dang chon: [{current}] {SCENARIOS[current][0]} - {SCENARIOS[current][2]}")
    print("Phim so doi case, E chup, Q (hoac Ctrl+C) thoat.")

    def do_capture(frame, scenario_key, force_liveness=False):
        intended, kind, _ = SCENARIOS[scenario_key]
        if force_liveness:
            kind = "liveness"  # giu nguyen intended cua scenario (LIVE/PHOTO/VIDEO)
        if args.enroll and kind != "liveness":
            res = call_extract(args.api_url, args.api_key, frame)
            print(f"[{intended}] HTTP {res['http']}: {json.dumps(res['body'])[:200]}")
            if res["http"] == 200:
                with open(args.out, "w", encoding="utf-8") as f:
                    json.dump(res["body"]["face_encoding"], f)
                print(f"Da luu encoding -> {args.out}")
                log_result(args.log, {"mode": "enroll", "intended": intended, "http": 200})
            else:
                print("Enroll that bai (thu: 1 mat, bo khau trang, du sang).")
                log_result(args.log, {"mode": "enroll", "intended": intended, **res})
        elif kind == "liveness":
            res = try_liveness(frame)
            if res.get("ok"):
                tx = res.get("texture", {})
                print(f"[{intended}] LIVE={res['live']} | score={res['score']:.4f} | "
                      f"spoof_a={res['scores']['spoof_a']:.4f} spoof_b={res['scores']['spoof_b']:.4f} | "
                      f"texture={tx.get('verdict','N/A')} lap={tx.get('laplacian',0):.1f}")
            else:
                print(f"[{intended}] Liveness loi: {res.get('error')}")
            log_result(args.log, {"mode": "liveness_test", "intended": intended, **res})
        else:
            res = call_verify(args.api_url, args.api_key, frame, known_encoding)
            body = res["body"]
            case = body.get("error", "MATCH" if body.get("match") else "MISMATCH")
            print(f"[{intended}] HTTP {res['http']} | case={case} | "
                  f"distance={body.get('distance')} | msg={body.get('message')}")
            log_result(args.log, {"mode": "verify", "intended": intended,
                                  "http": res["http"], **body})

    overlay_faces = []  # [(top,right,bottom,left, text, mau BGR)] - moi mat 1 nhan rieng
    overlay_tick = 0
    overlay_none_msg = ""
    try:
        while True:
            ret, frame = cap.read()
            if not ret:
                print("Khong doc duoc frame")
                break
            intended, _, instruction = SCENARIOS[current]
            view = frame.copy()
            cv2.putText(view, f"[{current}] {intended}: {instruction}",
                        (10, 30), cv2.FONT_HERSHEY_SIMPLEX, 0.65, (0, 255, 0), 2)

            # Overlay realtime: detect TAT CA mat + liveness RIENG tung mat, moi 3 frame
            overlay_tick += 1
            if overlay_tick % 3 == 0:
                gray = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
                try:
                    boxes = haar_bboxes(gray)
                except Exception:  # noqa: BLE001 - Haar loi thi bo qua overlay
                    boxes = []
                rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
                rgb_np = np.array(rgb)
                overlay_faces = []
                for (top, right, bottom, left) in boxes:
                    loc = (top, right, bottom, left)
                    try:
                        # 1. Che mat truoc (giong service): mieng/mats
                        mth, eye = occlusion_scores(chip_gray(rgb_np, loc))
                        if eye >= OCC_THRESH:
                            overlay_faces.append(
                                (top, right, bottom, left,
                                 f"DEO KINH/CHE MAT {eye:.2f}", (0, 255, 255)))
                            continue
                        if mth >= OCC_THRESH:
                            overlay_faces.append(
                                (top, right, bottom, left,
                                 f"CHE MIENG {mth:.2f}", (0, 255, 255)))
                            continue
                        # 2. Khong che -> liveness + texture check
                        if _HAS_LIVENESS:
                            lv = predict_live(rgb_np, loc)
                            # Texture check: anh held-up co Laplacian < TEXTURE_MIN
                            chip = chip_gray(rgb_np, loc)
                            tx = texture_check(chip)
                            if not tx["ok"]:
                                overlay_faces.append(
                                    (top, right, bottom, left,
                                     f"ANH_HELD_UP lap={tx['laplacian']:.0f}", (0, 0, 255)))
                                continue
                            if lv["live"]:
                                overlay_faces.append(
                                    (top, right, bottom, left,
                                     f"MAT THAT {lv['score']:.2f}", (0, 255, 0)))
                            else:
                                overlay_faces.append(
                                    (top, right, bottom, left,
                                     f"GIA MAO {1 - lv['score']:.2f}", (0, 0, 255)))
                            continue
                    except Exception:  # noqa: BLE001 - roi xuong nhan vang
                        pass
                    overlay_faces.append(
                        (top, right, bottom, left, "CHUA XAC DINH", (0, 255, 255)))
                if len(boxes) > 1:
                    overlay_none_msg = f"NHIEU MAT: {len(boxes)} - verify chi nhan 1 nguoi"
                else:
                    overlay_none_msg = "" if boxes else "KHONG THAY MAT"

            for (top, right, bottom, left, text, color) in overlay_faces:
                cv2.rectangle(view, (left, top), (right, bottom), color, 2)
                cv2.putText(view, text, (left, max(0, top - 10)),
                            cv2.FONT_HERSHEY_SIMPLEX, 0.8, color, 2)
            if overlay_none_msg:
                cv2.putText(view, overlay_none_msg, (10, 60),
                            cv2.FONT_HERSHEY_SIMPLEX, 0.8, (0, 255, 255), 2)
            cv2.imshow("Camera verify test", view)
            key = cv2.waitKey(30) & 0xFF
            if key in (ord("q"), ord("Q")):
                break
            ch = chr(key) if key < 128 else ""
            if ch in SCENARIOS:
                current = ch
                print(f"Doi sang case [{current}] {SCENARIOS[current][0]} - {SCENARIOS[current][2]}")
                continue
            if key in (ord("l"), ord("L")):
                try:
                    # L dung case liveness dang chon (8/9/0); neu dang o case verify thi mac dinh LIVE
                    live_key = current if SCENARIOS[current][1] == "liveness" else "8"
                    do_capture(frame, live_key, force_liveness=True)
                except Exception as exc:  # noqa: BLE001
                    print(f"Loi goi API: {exc}")
                continue
            if key not in (ord("e"), ord("E")):
                continue

            try:
                do_capture(frame, current)
            except Exception as exc:  # noqa: BLE001 - testbench: in loi ra man hinh
                print(f"Loi goi API: {exc}")
    except KeyboardInterrupt:
        print("\nDa nhan Ctrl+C, dang thoat...")

    cap.release()
    cv2.destroyAllWindows()
    print(f"Log ket qua: {args.log}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
