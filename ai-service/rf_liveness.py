"""PAD liveness verdict - model HistGradientBoostingClassifier train tren 50k CelebA-Spoof (case C4/C6).

Model `models/liveness_rf.pkl` train tren 50,000 mau CelebA-Spoof (35k train / 15k val tach subject_id,
scikit-learn 1.9.1, AUC 0.9821): input 56 features (MiniFASNet score/live + Laplacian + occlusion +
histogram RGB 16-bin x 3 + brightness/contrast + face_ratio), output proba live.
Verdict: proba >= RF_LIVENESS_THRESHOLD (default 0.70).

Features tai tao bang numpy/PIL thuan (khong them opencv vao container):
- gray = 0.299R+0.587G+0.114B, DUNG cong thuc cv2.BGR2GRAY nen khop train.
- hist 16-bin [0,256) == cv2.calcHist([16],[0,256]).
- Laplacian/occlusion tai dung liveness.py.
- Thu tu cot lay tu feature_names luu trong pkl (khoa chong lech).

Luu y: feature nhi phan liveness_live phu thuoc LIVENESS_THRESHOLD=0.5 luc train —
GIU NGUYEN 0.5, khong doi theo RF threshold.
"""
from __future__ import annotations

import logging
import os
import pickle

import numpy as np

from liveness import laplacian_variance, occlusion_scores
import config as ai_config

logger = logging.getLogger("ai-face-service")

RF_MODEL_PATH = os.getenv("RF_MODEL_PATH", "models/liveness_rf.pkl")
RF_THRESHOLD = ai_config.RF_LIVENESS_THRESHOLD

_bundle = None


def get_bundle():
    """Lazy-load RF bundle {classifier, feature_names} (load 1 lan duy nhat)."""
    global _bundle
    if _bundle is None:
        if not os.path.exists(RF_MODEL_PATH):
            raise FileNotFoundError(f"RF liveness model not found: {RF_MODEL_PATH}")
        with open(RF_MODEL_PATH, "rb") as f:
            _bundle = pickle.load(f)
        clf = _bundle.get("classifier")
        if clf is not None and hasattr(clf, "n_jobs"):
            # Set n_jobs=1 de tranh joblib thread overhead trong Gunicorn (giam tu 81ms xuong 21ms)
            clf.n_jobs = 1
        logger.info(
            "PAD liveness model loaded: %s (%s, %d features, sklearn=%s)",
            RF_MODEL_PATH,
            type(clf).__name__ if clf is not None else "unknown",
            len(_bundle["feature_names"]),
            _bundle.get("sklearn_version", "unknown"),
        )
    return _bundle


def extract_rf_features(face_rgb_np: np.ndarray, location,
                        minifas_score: float, minifas_live: bool) -> dict:
    """Trich DUNG 59 features nhu luc train (train_liveness_rf.py)."""
    top, right, bottom, left = (int(v) for v in location)
    img_h, img_w = face_rgb_np.shape[:2]

    # Gray theo cong thuc cv2.BGR2GRAY (khop train).
    gray_full = face_rgb_np[:, :, 0] * 0.299 + face_rgb_np[:, :, 1] * 0.587 + face_rgb_np[:, :, 2] * 0.114
    chip = gray_full[top:bottom, left:right]

    feats = {}
    feats["liveness_score"] = float(minifas_score)
    feats["liveness_live"] = int(bool(minifas_live))
    feats["laplacian"] = laplacian_variance(chip)

    mth, eye = occlusion_scores(chip.astype(np.float32))
    feats["mouth_occ"] = float(mth)
    feats["eyes_occ"] = float(eye)

    total_pixels = max(img_h * img_w, 1)
    for ch_idx, ch_name in enumerate(["r", "g", "b"]):
        hist = np.bincount((face_rgb_np[:, :, ch_idx] >> 4).ravel(), minlength=16).astype(np.float64) / total_pixels
        for i, v in enumerate(hist):
            feats[f"hist_{ch_name}_{i}"] = float(v)

    feats["brightness"] = float(np.mean(gray_full))
    feats["contrast"] = float(np.std(gray_full))

    face_area = max(right - left, 0) * max(bottom - top, 0)
    feats["face_ratio"] = float(face_area / total_pixels)

    return feats


def predict_rf(face_rgb_np: np.ndarray, location,
               minifas_score: float, minifas_live: bool) -> dict:
    """Tra ve {rf_live, rf_proba}. Verdict RF la verdict chinh cua route /liveness."""
    bundle = get_bundle()
    clf = bundle["classifier"]
    feat_names = bundle["feature_names"]

    feats = extract_rf_features(face_rgb_np, location, minifas_score, minifas_live)
    vec = np.array([[feats[f] for f in feat_names]], dtype=np.float32)
    proba = float(clf.predict_proba(vec)[0][1])
    live = bool(proba >= RF_THRESHOLD)

    logger.info(
        "RF liveness: live=%s proba=%.4f threshold=%.2f (minifas=%.4f)",
        live, proba, RF_THRESHOLD, minifas_score,
    )
    return {"rf_live": live, "rf_proba": proba}
