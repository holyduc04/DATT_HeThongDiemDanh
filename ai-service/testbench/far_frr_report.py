"""Do FAR/FRR + goi y nguong theo protocol CelebA-Spoof / RFW (case C6).

Doc verify_test_log.jsonl cua testbench:
- genuine: verify match=true (distance nho)
- impostor: verify match=false co distance (mat nguoi khac)
- live: liveness_test live=true (score); spoof: live=false (score)

Quet nguong, in bang FAR/FRR + EER + diem van hanh de xuat (FAR~0.1% cho face,
spoof-reject~98% + FRR<2% cho liveness). Mau cang nhieu, so cang chac;
hien moi vai mau nen day la khung do, chua phai so chot.
"""
from __future__ import annotations

import json
import os
import sys

LOG = os.path.join(os.path.dirname(os.path.abspath(__file__)), "verify_test_log.jsonl")


def load():
    genuine, impostor, live, spoof = [], [], [], []
    with open(LOG, encoding="utf-8") as f:
        for line in f:
            try:
                j = json.loads(line)
            except json.JSONDecodeError:
                continue
            if j.get("mode") == "verify" and j.get("http") == 200 and "distance" in j:
                (genuine if j.get("match") else impostor).append(float(j["distance"]))
            elif j.get("mode") == "liveness_test" and j.get("ok") and "score" in j:
                (live if j.get("live") else spoof).append(float(j["score"]))
    return genuine, impostor, live, spoof


def sweep(genuine, impostor, lo, hi, step, higher_is_match=False):
    """Quet nguong T. Face: match khi d<=T. Liveness: live khi s>=T."""
    print(f"  {'T':>6} | {'FAR':>7} | {'FRR':>7}")
    best, best_eer = None, 1.0
    t = lo
    while t <= hi + 1e-12:
        if higher_is_match:
            far = sum(1 for d in impostor if d >= t) / max(len(impostor), 1)
            frr = sum(1 for d in genuine if d < t) / max(len(genuine), 1)
        else:
            far = sum(1 for d in impostor if d <= t) / max(len(impostor), 1)
            frr = sum(1 for d in genuine if d > t) / max(len(genuine), 1)
        print(f"  {t:6.2f} | {far:7.1%} | {frr:7.1%}")
        eer = abs(far - frr)
        if eer < best_eer:
            best_eer, best = eer, (t, far, frr)
        t = round(t + step, 10)
    return best


def main() -> int:
    genuine, impostor, live, spoof = load()
    print(f"Mau: genuine={len(genuine)} impostor={len(impostor)} "
          f"live={len(live)} spoof={len(spoof)}")
    if len(genuine) < 5 or len(impostor) < 5:
        print("CANH BAO: mau qua it (<5 moi nhom) - so duoi day chi minh hoa, chua chot duoc.")

    print("\n[Face distance] match khi d <= T (hien AI_FACE_TOLERANCE=0.45):")
    best = sweep(genuine, impostor, 0.30, 0.60, 0.05)
    if best:
        print(f"EER gan dung: T={best[0]:.2f} (FAR={best[1]:.1%}, FRR={best[2]:.1%})")

    print("\n[Liveness score] live khi s >= T (hien LIVENESS_THRESHOLD=0.5):")
    best = sweep(live, spoof, 0.1, 0.9, 0.1, higher_is_match=True)
    if best:
        print(f"EER gan dung: T={best[0]:.2f} (FAR={best[1]:.1%}, FRR={best[2]:.1%})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
