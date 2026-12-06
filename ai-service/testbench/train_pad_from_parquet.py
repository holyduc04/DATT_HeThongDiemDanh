"""Train HistGradientBoosting PAD classifier tu features_50k.parquet (scikit-learn 1.9.1).

Script tai lap mo hinh PAD tren 56 dac trung dung chuan `rf_liveness.py`
tu file parquet da trich xuat (35k train / 15k val tach subject_id).

Vi du:
    python ai-service/testbench/train_pad_from_parquet.py
    python ai-service/testbench/train_pad_from_parquet.py --threshold 0.70
"""
from __future__ import annotations

import argparse
import pickle
import time
from pathlib import Path

import numpy as np
import pandas as pd
import sklearn
from sklearn.ensemble import HistGradientBoostingClassifier
from sklearn.metrics import roc_auc_score

TESTBENCH_DIR = Path(__file__).resolve().parent
AI_SERVICE_DIR = TESTBENCH_DIR.parent

FEATURE_NAMES = (
    ["liveness_score", "liveness_live", "laplacian", "mouth_occ", "eyes_occ"]
    + [f"hist_r_{i}" for i in range(16)]
    + [f"hist_g_{i}" for i in range(16)]
    + [f"hist_b_{i}" for i in range(16)]
    + ["brightness", "contrast", "face_ratio"]
)


def compute_metrics_at(y_true: np.ndarray, proba: np.ndarray, threshold: float) -> dict[str, float]:
    """Tinh FAR, FRR va HTER tai nguong quyet dinh."""
    spoof_mask = y_true == 0
    live_mask = y_true == 1
    far = float((proba[spoof_mask] >= threshold).mean()) if spoof_mask.any() else 0.0
    frr = float((proba[live_mask] < threshold).mean()) if live_mask.any() else 0.0
    return {
        "threshold": round(float(threshold), 4),
        "far": round(far, 6),
        "frr": round(frr, 6),
        "hter": round((far + frr) / 2.0, 6),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Train PAD classifier tu features parquet")
    parser.add_argument(
        "--parquet",
        default=str(AI_SERVICE_DIR / "data" / "features_50k.parquet"),
        help="Duong dan toi file parquet chua 56 dac trung va split/live_target",
    )
    parser.add_argument(
        "--output",
        default=str(AI_SERVICE_DIR / "models" / "liveness_rf.pkl"),
        help="Duong dan xuat file bundle .pkl tuong thich rf_liveness.py",
    )
    parser.add_argument("--threshold", type=float, default=0.70, help="Nguong van hanh danh gia")
    args = parser.parse_args()

    parquet_path = Path(args.parquet).resolve()
    if not parquet_path.is_file():
        print(f"ERROR: khong tim thay parquet: {parquet_path}")
        return 2

    df = pd.read_parquet(parquet_path)
    required_cols = set(FEATURE_NAMES) | {"split", "subject_id", "live_target", "spoof_type", "eyeglasses"}
    missing = sorted(required_cols - set(df.columns))
    if missing:
        print(f"ERROR: thieu cot trong parquet: {missing}")
        return 2

    train_df = df[df["split"] == "train"].reset_index(drop=True)
    val_df = df[df["split"] == "val"].reset_index(drop=True)
    overlap = set(train_df["subject_id"].astype(str)) & set(val_df["subject_id"].astype(str))
    if overlap:
        print(f"ERROR: phat hien ro ri subject_id giua train va val: {len(overlap)}")
        return 2

    X_train = train_df[FEATURE_NAMES].to_numpy(dtype=np.float32)
    y_train = train_df["live_target"].to_numpy(dtype=np.int64)
    X_val = val_df[FEATURE_NAMES].to_numpy(dtype=np.float32)
    y_val = val_df["live_target"].to_numpy(dtype=np.int64)

    t0 = time.time()
    clf = HistGradientBoostingClassifier(
        max_iter=300,
        learning_rate=0.06,
        max_leaf_nodes=31,
        l2_regularization=0.2,
        random_state=42,
    )
    clf.fit(X_train, y_train)
    fit_seconds = time.time() - t0

    val_proba = clf.predict_proba(X_val)[:, 1]
    auc = float(roc_auc_score(y_val, val_proba))

    sweep = [compute_metrics_at(y_val, val_proba, float(t)) for t in np.arange(0.01, 1.00, 0.01)]
    best_hter = min(sweep, key=lambda item: item["hter"])
    at_target = compute_metrics_at(y_val, val_proba, args.threshold)

    spoof_print = val_df["spoof_type"].isin([1, 2, 3]).to_numpy()
    spoof_video = val_df["spoof_type"].isin([7, 8, 9]).to_numpy()
    live_glasses = ((val_df["live_target"] == 1) & (val_df["eyeglasses"] == 1)).to_numpy()

    print_far = float((val_proba[spoof_print] >= args.threshold).mean()) if spoof_print.any() else 0.0
    video_far = float((val_proba[spoof_video] >= args.threshold).mean()) if spoof_video.any() else 0.0
    eyeglasses_frr = float((val_proba[live_glasses] < args.threshold).mean()) if live_glasses.any() else 0.0

    val_metrics = {
        "auc": round(auc, 6),
        "best_hter": best_hter,
        "at_threshold": {
            **at_target,
            "print_far": round(print_far, 6),
            "video_far": round(video_far, 6),
            "eyeglasses_frr": round(eyeglasses_frr, 6),
        },
    }

    output_path = Path(args.output).resolve()
    output_path.parent.mkdir(parents=True, exist_ok=True)
    with output_path.open("wb") as handle:
        pickle.dump(
            {
                "classifier": clf,
                "feature_names": list(FEATURE_NAMES),
                "model_type": "HistGradientBoostingClassifier",
                "sklearn_version": sklearn.__version__,
                "recommended_threshold": float(args.threshold),
                "train_samples": int(len(train_df)),
                "val_samples": int(len(val_df)),
                "val_metrics": val_metrics,
            },
            handle,
        )

    size_mb = output_path.stat().st_size / (1024 * 1024)
    print(f"sklearn={sklearn.__version__} | overlap={len(overlap)} | fit={fit_seconds:.2f}s")
    print(f"Train={len(train_df):,} | Val={len(val_df):,} | AUC={auc:.6f}")
    print(f"Best HTER: t={best_hter['threshold']:.2f} FAR={best_hter['far']:.2%} FRR={best_hter['frr']:.2%} HTER={best_hter['hter']:.2%}")
    print(
        f"At t={args.threshold:.2f}: FAR={at_target['far']:.2%} FRR={at_target['frr']:.2%} HTER={at_target['hter']:.2%} "
        f"| Print FAR={print_far:.2%} | Video FAR={video_far:.2%} | Eyeglasses FRR={eyeglasses_frr:.2%}"
    )
    print(f"Saved: {output_path} ({size_mb:.2f} MB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
