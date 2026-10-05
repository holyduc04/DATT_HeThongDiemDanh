"""Train liveness classifier tren CelebA-Spoof.

Pipeline:
1. Extract features tu moi anh: liveness score, Laplacian, occlusion, color histogram
2. Train Random Forest classifier
3. Export model + threshold

Chay tren CPU, ~10-15 phut cho ~22000 anh.
"""
from __future__ import annotations

import os
import pickle
import sys
import time

import cv2
import numpy as np
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import classification_report, confusion_matrix
from sklearn.model_selection import train_test_split

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
os.environ.setdefault(
    "LIVENESS_MODEL_PATH",
    os.path.join(os.path.dirname(__file__), "..", "models", "MiniFASNetV2.onnx"),
)
from liveness import predict_live, laplacian_variance, occlusion_scores
from camera_verify_test import haar_bboxes

DATASET_ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "dataset")
MODEL_OUT = os.path.join(os.path.dirname(__file__), "..", "models", "liveness_rf.pkl")


def extract_features(img_bgr) -> dict | None:
    """Trich features tu anh BGR. Tra ve dict feat  ures hoac None neu khong detect duoc mat."""
    gray = cv2.cvtColor(img_bgr, cv2.COLOR_BGR2GRAY)
    boxes = haar_bboxes(gray)
    if not boxes:
        return None

    rgb = cv2.cvtColor(img_bgr, cv2.COLOR_BGR2RGB)
    rgb_np = np.array(rgb)
    loc = boxes[0]
    top, right, bottom, left = (int(v) for v in loc)

    features = {}

    # 1. Liveness score (MiniFASNetV2)
    try:
        lv = predict_live(rgb_np, loc)
        features["liveness_score"] = lv["score"]
        features["liveness_live"] = int(lv["live"])
    except Exception:
        features["liveness_score"] = 0.0
        features["liveness_live"] = 0

    # 2. Laplacian variance (texture)
    chip_gray = gray[top:bottom, left:right]
    features["laplacian"] = laplacian_variance(chip_gray)

    # 3. Occlusion scores
    try:
        chip = rgb_np[top:bottom, left:right]
        chip_g = chip[:, :, 0] * 0.299 + chip[:, :, 1] * 0.587 + chip[:, :, 2] * 0.114
        mth, eye = occlusion_scores(chip_g.astype(np.float32))
        features["mouth_occ"] = mth
        features["eyes_occ"] = eye
    except Exception:
        features["mouth_occ"] = 0.0
        features["eyes_occ"] = 0.0

    # 4. Color histogram (RGB)
    for ch_idx, ch_name in enumerate(["r", "g", "b"]):
        hist = cv2.calcHist([rgb], [ch_idx], None, [16], [0, 256])
        hist = hist.flatten() / hist.sum()
        for i, v in enumerate(hist):
            features[f"hist_{ch_name}_{i}"] = float(v)

    # 5. Brightness + contrast
    features["brightness"] = float(np.mean(gray))
    features["contrast"] = float(np.std(gray))

    # 6. Face size ratio
    img_h, img_w = gray.shape
    face_area = (right - left) * (bottom - top)
    features["face_ratio"] = face_area / (img_h * img_w)

    return features


def load_dataset(max_per_class: int = 2500) -> tuple[list[dict], list[int]]:
    """Load CelebA-Spoof, extract features. Labels: 1=live/real, 0=spoof/fake.
    
    Args:
        max_per_class: max anh moi class de train nhanh (default 2500 = 5k total).
    """
    import random
    X, y = [], []

    # CelebA-Spoof (live + spoof)
    celeba_folder = os.path.join(DATASET_ROOT, "_celeba_full", "CelebA_Spoof", "Data", "test")
    if not os.path.isdir(celeba_folder):
        print(f"ERROR: CelebA-Spoof not found: {celeba_folder}")
        return X, y

    # Collect all image paths first
    live_paths, spoof_paths = [], []
    for subject in os.listdir(celeba_folder):
        subject_path = os.path.join(celeba_folder, subject)
        if not os.path.isdir(subject_path):
            continue
        for sub, path_list in [("live", live_paths), ("spoof", spoof_paths)]:
            sub_path = os.path.join(subject_path, sub)
            if not os.path.isdir(sub_path):
                continue
            for fname in os.listdir(sub_path):
                if fname.endswith(".png"):
                    path_list.append(os.path.join(sub_path, fname))

    print(f"CelebA-Spoof: {len(live_paths)} live, {len(spoof_paths)} spoof available")

    # Sample if too many
    if len(live_paths) > max_per_class:
        live_paths = random.sample(live_paths, max_per_class)
    if len(spoof_paths) > max_per_class:
        spoof_paths = random.sample(spoof_paths, max_per_class)

    # Extract features
    for label, paths in [(1, live_paths), (0, spoof_paths)]:
        count = 0
        for path in paths:
            img = cv2.imread(path)
            if img is None:
                continue
            feats = extract_features(img)
            if feats is None:
                continue
            X.append(feats)
            y.append(label)
            count += 1
            if (count % 500) == 0:
                print(f"  {count}/{len(paths)} ...")
        class_name = "live" if label == 1 else "spoof"
        print(f"  Class {class_name}: {count} features extracted")

    return X, y


def main() -> int:
    print("=== LOAD + EXTRACT FEATURES ===")
    t0 = time.time()
    X, y = load_dataset()
    print(f"Extract xong: {len(X)} mau ({sum(y)} live, {len(y)-sum(y)} spoof) [{time.time()-t0:.0f}s]")

    if len(X) < 100:
        print("ERROR: qua it mau de train")
        return 1

    # Convert to numpy
    feat_names = list(X[0].keys())
    X_np = np.array([[x[f] for f in feat_names] for x in X])
    y_np = np.array(y)

    # Train/test split
    X_train, X_test, y_train, y_test = train_test_split(
        X_np, y_np, test_size=0.2, random_state=42, stratify=y_np
    )
    print(f"Train: {len(X_train)} | Test: {len(X_test)}")

    # Train Random Forest
    print("\n=== TRAIN RANDOM FOREST ===")
    clf = RandomForestClassifier(
        n_estimators=200, max_depth=15, min_samples_leaf=5,
        random_state=42, n_jobs=-1, class_weight="balanced"
    )
    clf.fit(X_train, y_train)

    # Evaluate
    y_pred = clf.predict(X_test)
    y_proba = clf.predict_proba(X_test)[:, 1]

    print("\n=== CLASSIFICATION REPORT ===")
    print(classification_report(y_test, y_pred, target_names=["spoof", "live"]))

    print("=== CONFUSION MATRIX ===")
    cm = confusion_matrix(y_test, y_pred)
    print(f"TN={cm[0][0]} FP={cm[0][1]} FN={cm[1][0]} TP={cm[1][1]}")

    # Feature importance
    print("\n=== TOP 10 FEATURES ===")
    importances = sorted(zip(feat_names, clf.feature_importances_), key=lambda x: -x[1])
    for name, imp in importances[:10]:
        print(f"  {name:20s} {imp:.4f}")

    # Threshold sweep on test set
    print("\n=== THRESHOLD SWEEP ===")
    print(f"{'T':>6} | {'FAR':>7} | {'FRR':>7}")
    for t in [x / 100 for x in range(5, 100, 5)]:
        pred_t = (y_proba >= t).astype(int)
        cm_t = confusion_matrix(y_test, pred_t)
        far = cm_t[0][1] / max(cm_t[0].sum(), 1)
        frr = cm_t[1][0] / max(cm_t[1].sum(), 1)
        print(f"{t:6.2f} | {far:7.1%} | {frr:7.1%}")

    # Save model
    os.makedirs(os.path.dirname(MODEL_OUT), exist_ok=True)
    with open(MODEL_OUT, "wb") as f:
        pickle.dump({"classifier": clf, "feature_names": feat_names}, f)
    print(f"\nModel saved: {MODEL_OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
