"""Train va so sanh nhieu model PAD tren feature pipeline hien tai.

Dataset mac dinh phai co dang:
    <dataset-root>/_celeba_full/CelebA_Spoof/Data/test/<subject>/{live,spoof}/*.png

Lenh mau:
    python testbench/train_pad_model_zoo.py --dataset-root ../dataset --max-per-class 2500

Script khong train neu dataset thieu nhan live/spoof. Model output tach rieng
de khong vo tinh thay the model production dang chay.
"""

from __future__ import annotations

import argparse
import csv
import os
import pickle
import sys
import time
from pathlib import Path

import numpy as np
from sklearn.ensemble import ExtraTreesClassifier, HistGradientBoostingClassifier, RandomForestClassifier, VotingClassifier
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, confusion_matrix, f1_score, roc_auc_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

TESTBENCH_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(TESTBENCH_DIR))
import train_liveness_rf as feature_pipeline  # noqa: E402


def threshold_metrics(y_true: np.ndarray, probabilities: np.ndarray) -> dict:
    best = {"threshold": 0.5, "far": 1.0, "frr": 1.0, "balanced_error": 1.0}
    for threshold in np.arange(0.05, 1.0, 0.01):
        predicted = (probabilities >= threshold).astype(int)
        matrix = confusion_matrix(y_true, predicted, labels=[0, 1])
        far = matrix[0, 1] / max(matrix[0].sum(), 1)
        frr = matrix[1, 0] / max(matrix[1].sum(), 1)
        balanced_error = (far + frr) / 2
        if balanced_error < best["balanced_error"]:
            best = {
                "threshold": round(float(threshold), 2),
                "far": round(float(far), 6),
                "frr": round(float(frr), 6),
                "balanced_error": round(float(balanced_error), 6),
            }
    return best


def build_models() -> dict:
    return {
        "random_forest": RandomForestClassifier(
            n_estimators=300,
            max_depth=18,
            min_samples_leaf=3,
            class_weight="balanced",
            random_state=42,
            n_jobs=-1,
        ),
        "extra_trees": ExtraTreesClassifier(
            n_estimators=300,
            max_depth=18,
            min_samples_leaf=2,
            class_weight="balanced",
            random_state=42,
            n_jobs=-1,
        ),
        "hist_gradient_boosting": HistGradientBoostingClassifier(
            max_iter=250,
            learning_rate=0.06,
            max_leaf_nodes=31,
            l2_regularization=0.2,
            random_state=42,
        ),
        "logistic_regression": Pipeline([
            ("scale", StandardScaler()),
            ("classifier", LogisticRegression(max_iter=1000, class_weight="balanced", random_state=42)),
        ]),
    }


def load_manifest_features(manifest: Path) -> tuple[list[dict], list[int]]:
    features, labels = [], []
    with manifest.open("r", encoding="utf-8", newline="") as handle:
        for row in csv.DictReader(handle):
            if row.get("label") not in {"0", "1"}:
                raise ValueError(
                    f"Manifest {manifest} co label khong hop le: {row.get('label')!r}; "
                    "chi chap nhan 0=spoof hoac 1=live"
                )
            image = feature_pipeline.cv2.imread(row["path"])
            if image is None:
                continue
            extracted = feature_pipeline.extract_features(image)
            if extracted is not None:
                features.append(extracted)
                labels.append(int(row["label"]))
    return features, labels


def evaluate(name: str, model, x_test: np.ndarray, y_test: np.ndarray) -> tuple[dict, np.ndarray]:
    probabilities = model.predict_proba(x_test)[:, 1]
    predictions = (probabilities >= 0.5).astype(int)
    metrics = {
        "accuracy": round(float(accuracy_score(y_test, predictions)), 6),
        "f1": round(float(f1_score(y_test, predictions, zero_division=0)), 6),
        "roc_auc": round(float(roc_auc_score(y_test, probabilities)), 6),
        "threshold": threshold_metrics(y_test, probabilities),
    }
    print(
        f"{name:24s} accuracy={metrics['accuracy']:.3f} "
        f"f1={metrics['f1']:.3f} auc={metrics['roc_auc']:.3f} "
        f"best_t={metrics['threshold']['threshold']:.2f}"
    )
    return metrics, probabilities


def main() -> int:
    parser = argparse.ArgumentParser(description="Train model zoo cho face anti-spoofing")
    parser.add_argument("--dataset-root", default="../dataset")
    parser.add_argument("--manifest", help="CSV manifest co cot path va label 0=spoof, 1=live")
    parser.add_argument("--max-per-class", type=int, default=2500)
    parser.add_argument("--output", default="models/pad_model_zoo.pkl")
    args = parser.parse_args()

    started = time.time()
    if args.manifest:
        manifest = Path(args.manifest).resolve()
        if not manifest.is_file():
            print(f"ERROR: khong tim thay manifest: {manifest}")
            return 2
        try:
            features, labels = load_manifest_features(manifest)
        except ValueError as exc:
            print(f"ERROR: {exc}")
            return 2
        dataset_root = manifest.parent
    else:
        dataset_root = Path(args.dataset_root).resolve()
        expected = dataset_root / "_celeba_full" / "CelebA_Spoof" / "Data" / "test"
        if not expected.is_dir():
            print(f"ERROR: khong tim thay dataset co nhan: {expected}")
            print("Khong train de tranh dung nham subset UNKNOWN.")
            return 2
        feature_pipeline.DATASET_ROOT = str(dataset_root)
        features, labels = feature_pipeline.load_dataset(max_per_class=args.max_per_class)
    if len(features) < 100 or len(set(labels)) != 2:
        print(f"ERROR: can it nhat 100 mau va ca 2 class live/spoof; hien co {len(features)} mau")
        return 2

    feature_names = list(features[0].keys())
    x = np.asarray([[row[name] for name in feature_names] for row in features], dtype=np.float32)
    y = np.asarray(labels, dtype=np.int64)
    x_train, x_test, y_train, y_test = train_test_split(
        x, y, test_size=0.2, random_state=42, stratify=y
    )
    print(f"Loaded {len(x)} samples ({int((y == 1).sum())} live, {int((y == 0).sum())} spoof) in {time.time() - started:.1f}s")

    models = build_models()
    metrics = {}
    fitted_models = {}
    probabilities = {}
    for name, model in models.items():
        print(f"Training {name}...")
        model.fit(x_train, y_train)
        fitted_models[name] = model
        metrics[name], probabilities[name] = evaluate(name, model, x_test, y_test)

    ensemble = VotingClassifier(
        estimators=[(name, model) for name, model in models.items()],
        voting="soft",
        weights=[2, 2, 1, 1],
        n_jobs=-1,
    )
    print("Training soft_voting_ensemble...")
    ensemble.fit(x_train, y_train)
    ensemble_metrics, _ = evaluate("soft_voting_ensemble", ensemble, x_test, y_test)
    fitted_models["soft_voting_ensemble"] = ensemble
    metrics["soft_voting_ensemble"] = ensemble_metrics

    output = Path(args.output)
    if not output.is_absolute():
        output = Path(__file__).resolve().parent.parent / output
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("wb") as handle:
        pickle.dump({
            "models": fitted_models,
            "feature_names": feature_names,
            "metrics": metrics,
            "label_mapping": {"0": "spoof", "1": "live"},
            "dataset_root": str(dataset_root),
            "manifest": str(Path(args.manifest).resolve()) if args.manifest else None,
        }, handle)
    print(f"Saved model zoo: {output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
