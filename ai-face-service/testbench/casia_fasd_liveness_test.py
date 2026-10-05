"""Batch test liveness tren CASIA-FASD dataset.

Chay MiniFASNetV2 tren tat ca anh real/fake, xuat bang diem + nguong opt.
"""
from __future__ import annotations

import os
import sys
import time

import cv2
import numpy as np

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
os.environ.setdefault(
    "LIVENESS_MODEL_PATH",
    os.path.join(os.path.dirname(__file__), "..", "models", "MiniFASNetV2.onnx"),
)
from liveness import predict_live, laplacian_variance
from camera_verify_test import haar_bboxes


def main() -> int:
    dataset_root = os.path.join(os.path.dirname(__file__), "..", "..", "dataset")
    results = []

    for split in ["train_img", "test_img"]:
        folder = os.path.join(dataset_root, split, split, "color")
        if not os.path.isdir(folder):
            continue
        files = sorted(f for f in os.listdir(folder) if f.endswith(".jpg"))
        print(f"\n=== {split}: {len(files)} anh ===")

        for i, fname in enumerate(files):
            path = os.path.join(folder, fname)
            img = cv2.imread(path)
            if img is None:
                continue

            is_real = "_real" in fname
            gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)

            # Detect face
            boxes = haar_bboxes(gray)
            if not boxes:
                results.append({"file": f"{split}/{fname}", "label": "real" if is_real else "fake",
                                "error": "no_face"})
                continue

            rgb = cv2.cvtColor(img, cv2.COLOR_BGR2RGB)
            try:
                res = predict_live(np.array(rgb), boxes[0])
                lv = laplacian_variance(gray)
                results.append({
                    "file": f"{split}/{fname}",
                    "label": "real" if is_real else "fake",
                    "live": res["live"],
                    "score": res["score"],
                    "laplacian": lv,
                })
            except Exception as e:
                results.append({"file": f"{split}/{fname}", "label": "real" if is_real else "fake",
                                "error": str(e)})

            if (i + 1) % 200 == 0:
                print(f"  {i+1}/{len(files)} done...")

    # Phan tich
    real_scores = [r["score"] for r in results if r["label"] == "real" and "score" in r]
    fake_scores = [r["score"] for r in results if r["label"] == "fake" and "score" in r]
    real_lap = [r["laplacian"] for r in results if r["label"] == "real" and "laplacian" in r]
    fake_lap = [r["laplacian"] for r in results if r["label"] == "fake" and "laplacian" in r]

    print(f"\n=== KET QUA ===")
    print(f"Real: {len(real_scores)} mau | Fake: {len(fake_scores)} mau")
    print(f"Real score:  min={min(real_scores):.4f} max={max(real_scores):.4f} avg={np.mean(real_scores):.4f}")
    print(f"Fake score:  min={min(fake_scores):.4f} max={max(fake_scores):.4f} avg={np.mean(fake_scores):.4f}")
    print(f"Real Laplacian: min={min(real_lap):.1f} max={max(real_lap):.1f} avg={np.mean(real_lap):.1f}")
    print(f"Fake Laplacian: min={min(fake_lap):.1f} max={max(fake_lap):.1f} avg={np.mean(fake_lap):.1f}")

    # Quet nguong liveness
    print(f"\n=== SWEEP LIVENESS THRESHOLD ===")
    print(f"{'T':>6} | {'FAR':>7} | {'FRR':>7} | {'EER':>7}")
    best_t, best_eer = 0.5, 1.0
    for t in [x / 100 for x in range(10, 100, 5)]:
        far = sum(1 for s in fake_scores if s >= t) / max(len(fake_scores), 1)
        frr = sum(1 for s in real_scores if s < t) / max(len(real_scores), 1)
        eer = abs(far - frr)
        marker = " <-- best" if eer < best_eer else ""
        if eer < best_eer:
            best_eer, best_t = eer, t
        print(f"{t:6.2f} | {far:7.1%} | {frr:7.1%} | {eer:7.1%}{marker}")

    print(f"\nBest T={best_t:.2f} (EER={best_eer:.1%})")
    print(f"Current LIVENESS_THRESHOLD=0.50")
    return 0


if __name__ == "__main__":
    sys.exit(main())
