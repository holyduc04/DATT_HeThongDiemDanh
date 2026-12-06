"""Benchmark SCRFD-500M + ArcFace (512-D) tren LFW official test pairs va che khuat gia lap.

Danh gia 3 kich ban:
1. Clean pairs (500 cung nguoi + 500 khac nguoi): detection rate, ROC-AUC, EER, FAR/FRR.
2. Lower-face mask occlusion (che 42% phan duoi khuon mat o anh B): detection rate + FRR.
3. Sunglasses/eye occlusion (che dai mat [22%..46%] o anh B): detection rate + FRR.

Lenh chay:
    python ai-service/testbench/benchmark_arcface_threshold.py
"""
from __future__ import annotations

import os
import sys
import time
from pathlib import Path

import numpy as np
from sklearn.datasets import fetch_lfw_pairs
from sklearn.metrics import roc_auc_score

TESTBENCH_DIR = Path(__file__).resolve().parent
AI_SERVICE_DIR = TESTBENCH_DIR.parent
sys.path.insert(0, str(AI_SERVICE_DIR))
os.chdir(AI_SERVICE_DIR)

from detector import detect_faces  # noqa: E402
from embedder import create_embedder  # noqa: E402


def pick_center_face(dets, img_h: int, img_w: int):
    """Chon khuon mat gan tam anh nhat (tranh chon nham nguoi dung nen trong anh LFW)."""
    cx0, cy0 = img_w / 2.0, img_h / 2.0
    return min(
        dets,
        key=lambda d: ((d[0][3] + d[0][1]) / 2.0 - cx0) ** 2 + ((d[0][0] + d[0][2]) / 2.0 - cy0) ** 2,
    )


def apply_lower_mask(img_rgb: np.ndarray, loc: tuple[int, int, int, int]) -> np.ndarray:
    """Che 42% phan duoi khuon mat (gia lap khau trang)."""
    out = img_rgb.copy()
    t, r, b, l = loc
    y0 = t + int((b - t) * 0.58)
    out[y0:b, l:r] = np.array([205, 222, 238], dtype=np.uint8)
    return out


def apply_sunglasses(img_rgb: np.ndarray, loc: tuple[int, int, int, int]) -> np.ndarray:
    """Che dai mat [22%..46%] chieu cao khuon mat (gia lap kinh ram)."""
    out = img_rgb.copy()
    t, r, b, l = loc
    h = b - t
    y0 = t + int(h * 0.22)
    y1 = t + int(h * 0.46)
    out[y0:y1, l:r] = np.array([25, 25, 28], dtype=np.uint8)
    return out


def main() -> int:
    data_home = AI_SERVICE_DIR / "data" / "external" / "lfw"
    data_home.mkdir(parents=True, exist_ok=True)
    print(f"Loading LFW test pairs into {data_home} ...")
    lfw = fetch_lfw_pairs(subset="test", color=True, resize=1.0, slice_=None, data_home=str(data_home))
    pairs = lfw.pairs  # shape (1000, 2, 250, 250, 3), float32 [0..1] or uint8
    targets = lfw.target  # 1 = same person (500), 0 = different (500)
    if pairs.max() <= 1.5:
        pairs = (pairs * 255.0).clip(0, 255).astype(np.uint8)
    else:
        pairs = pairs.astype(np.uint8)

    embedder = create_embedder("arcface")
    t0 = time.time()

    clean_dists, clean_labels = [], []
    clean_missed = 0
    mask_dists, mask_missed = [], 0
    glasses_dists, glasses_missed = [], 0

    for idx in range(len(pairs)):
        img_a = np.ascontiguousarray(pairs[idx, 0])
        img_b = np.ascontiguousarray(pairs[idx, 1])
        label = int(targets[idx])

        dets_a = detect_faces(img_a, detector_type="scrfd")
        dets_b = detect_faces(img_b, detector_type="scrfd")
        if not dets_a or not dets_b:
            clean_missed += 1
            continue

        loc_a, lm_a, _ = pick_center_face(dets_a, img_a.shape[0], img_a.shape[1])
        loc_b, lm_b, _ = pick_center_face(dets_b, img_b.shape[0], img_b.shape[1])
        vec_a = embedder.embed(img_a, loc_a, landmarks=lm_a)
        vec_b = embedder.embed(img_b, loc_b, landmarks=lm_b)
        clean_dists.append(embedder.compute_distance(vec_a, vec_b))
        clean_labels.append(label)

        if label == 1:
            img_b_mask = apply_lower_mask(img_b, loc_b)
            dets_m = detect_faces(img_b_mask, detector_type="scrfd")
            if not dets_m:
                mask_missed += 1
            else:
                fm = pick_center_face(dets_m, img_b_mask.shape[0], img_b_mask.shape[1])
                vec_m = embedder.embed(img_b_mask, fm[0], landmarks=fm[1])
                mask_dists.append(embedder.compute_distance(vec_a, vec_m))

            img_b_gl = apply_sunglasses(img_b, loc_b)
            dets_g = detect_faces(img_b_gl, detector_type="scrfd")
            if not dets_g:
                glasses_missed += 1
            else:
                fg = pick_center_face(dets_g, img_b_gl.shape[0], img_b_gl.shape[1])
                vec_g = embedder.embed(img_b_gl, fg[0], landmarks=fg[1])
                glasses_dists.append(embedder.compute_distance(vec_a, vec_g))

    elapsed = time.time() - t0
    clean_dists_arr = np.asarray(clean_dists)
    clean_labels_arr = np.asarray(clean_labels)
    mask_dists_arr = np.asarray(mask_dists)
    glasses_dists_arr = np.asarray(glasses_dists)

    gen = clean_dists_arr[clean_labels_arr == 1]
    imp = clean_dists_arr[clean_labels_arr == 0]
    auc = roc_auc_score(clean_labels_arr, -clean_dists_arr)

    print(f"\n=== LFW SCRFD + ArcFace BENCHMARK ({elapsed:.1f}s) ===")
    print(f"Clean detection: {len(clean_dists)}/{len(pairs)} pairs (missed={clean_missed}) | ROC-AUC={auc:.6f}")
    print(f"Clean genuine dist : mean={gen.mean():.4f} p95={np.percentile(gen, 95):.4f}")
    print(f"Clean impostor dist: mean={imp.mean():.4f} p05={np.percentile(imp, 5):.4f}")
    print(f"Lower-mask det rate: {len(mask_dists)}/{len(mask_dists) + mask_missed} (missed={mask_missed}) | mean dist={mask_dists_arr.mean():.4f}")
    print(f"Sunglasses det rate: {len(glasses_dists)}/{len(glasses_dists) + glasses_missed} (missed={glasses_missed}) | mean dist={glasses_dists_arr.mean():.4f}")

    print("\nThreshold | Clean FAR | Clean FRR | Clean HTER | Mask FRR (end-to-end) | Glasses FRR (end-to-end)")
    total_gen_m = len(mask_dists) + mask_missed
    total_gen_g = len(glasses_dists) + glasses_missed
    for t in [0.40, 0.45, 0.50, 0.55, 0.60, 0.65, 0.70, 0.75, 0.80]:
        far = float((imp <= t).mean())
        frr = float((gen > t).mean())
        hter = (far + frr) / 2.0
        m_frr = float(((mask_dists_arr > t).sum() + mask_missed) / max(total_gen_m, 1))
        g_frr = float(((glasses_dists_arr > t).sum() + glasses_missed) / max(total_gen_g, 1))
        print(f"  {t:5.2f}   |  {far:7.2%}  |  {frr:7.2%}  |   {hter:7.2%}  |        {m_frr:7.2%}         |         {g_frr:7.2%}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
