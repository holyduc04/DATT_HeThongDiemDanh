"""Train MobileNetV3-Large PAD CNN tren CelebA-Spoof (Kaggle GPU T4 x2) va export ONNX.

Thiet ke de khac phuc 2 diem yeu cua liveness_rf.pkl cu:
1. Chi crop vung vuong 2.5x quanh mat (bo hoan toan 80% background phong hop).
2. Augmentation manh (Gamma, Black-Level Lift, White-Balance, Blur, JPEG) + Multi-task (live + spoof_type)
   de tranh shortcut bin0 va chiu duoc nguoc sang webcam van phong.
"""
from __future__ import annotations

import importlib.util
import inspect
import json
import os
import random
import subprocess
import sys
import time
from pathlib import Path

os.environ.setdefault("OMP_NUM_THREADS", "2")
os.environ.setdefault("MKL_NUM_THREADS", "2")


def _ensure_packages() -> None:
    required = {
        "timm": "timm",
        "onnx": "onnx",
        "onnxruntime": "onnxruntime",
    }
    missing = [pkg for mod, pkg in required.items() if importlib.util.find_spec(mod) is None]
    if missing:
        print(f"Installing missing packages: {missing}")
        subprocess.check_call([sys.executable, "-m", "pip", "install", "-q", *missing])


_ensure_packages()

import cv2
import numpy as np
import onnx
import onnxruntime as ort
import pandas as pd
import timm
import torch
import torch.nn as nn
from sklearn.metrics import accuracy_score, f1_score, roc_auc_score
from sklearn.model_selection import GroupShuffleSplit
from torch.utils.data import DataLoader, Dataset

cv2.setNumThreads(0)

SEED = 42
DATASET_ROOT = Path(
    "/kaggle/input/datasets/attentionlayer241/celeba-spoof-for-face-antispoofing/CelebA_Spoof_/CelebA_Spoof"
)
WORK_DIR = Path("/kaggle/working") if Path("/kaggle/working").exists() else Path(".")
BEST_CKPT_PATH = WORK_DIR / "best_pad_cnn.pt"
ONNX_OUT_PATH = WORK_DIR / "pad_cnn.onnx"
REPORT_OUT_PATH = WORK_DIR / "pad_cnn_report.json"

IMG_SIZE = 128
CROP_SCALE = 2.5
IMAGENET_MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32)
IMAGENET_STD = np.array([0.229, 0.224, 0.225], dtype=np.float32)

BATCH_SIZE = 128
EPOCHS = 8
LR = 3e-4
WEIGHT_DECAY = 1e-4
NUM_WORKERS = 4
SPOOF_LOSS_WEIGHT = 0.3


def set_seed(seed: int = SEED) -> None:
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    torch.cuda.manual_seed_all(seed)


def read_celeba_bbox(img_path: Path, width: int, height: int) -> tuple[float, float, float, float]:
    """Doc bbox CelebA-Spoof (toa do chuan 224x224) va scale sang anh goc (left, top, right, bottom)."""
    bb_path = img_path.with_name(img_path.stem + "_BB.txt")
    if bb_path.is_file():
        try:
            parts = bb_path.read_text(encoding="utf-8", errors="ignore").split()
            if len(parts) >= 4:
                bx, by, bw, bh = map(float, parts[:4])
                if bw > 1.0 and bh > 1.0:
                    sx = width / 224.0
                    sy = height / 224.0
                    left = float(np.clip(bx * sx, 0.0, max(width - 2.0, 0.0)))
                    top = float(np.clip(by * sy, 0.0, max(height - 2.0, 0.0)))
                    right = float(np.clip((bx + bw) * sx, left + 2.0, float(width)))
                    bottom = float(np.clip((by + bh) * sy, top + 2.0, float(height)))
                    return left, top, right, bottom
        except Exception:
            pass
    # Fallback hop trung tam neu _BB.txt thieu hoac hong
    return 0.15 * width, 0.15 * height, 0.85 * width, 0.85 * height


def crop_face_square_rgb(
    img_rgb: np.ndarray,
    bbox_ltrb: tuple[float, float, float, float],
    scale: float = CROP_SCALE,
    out_size: int = IMG_SIZE,
    jitter_dx: float = 0.0,
    jitter_dy: float = 0.0,
) -> np.ndarray:
    """Crop hinh vuong quanh tam bbox voi edge-pad, resize ve out_size x out_size RGB."""
    src_h, src_w = img_rgb.shape[:2]
    left, top, right, bottom = bbox_ltrb
    box_w = max(right - left, 4.0)
    box_h = max(bottom - top, 4.0)

    side = max(4, int(round(max(box_w, box_h) * scale)))
    cx = 0.5 * (left + right) + jitter_dx * side
    cy = 0.5 * (top + bottom) + jitter_dy * side

    x1 = int(round(cx - 0.5 * side))
    y1 = int(round(cy - 0.5 * side))
    x2 = x1 + side
    y2 = y1 + side

    pad_left = max(0, -x1)
    pad_top = max(0, -y1)
    pad_right = max(0, x2 - src_w)
    pad_bottom = max(0, y2 - src_h)

    if pad_left or pad_top or pad_right or pad_bottom:
        padded = cv2.copyMakeBorder(
            img_rgb,
            pad_top,
            pad_bottom,
            pad_left,
            pad_right,
            borderType=cv2.BORDER_REPLICATE,
        )
    else:
        padded = img_rgb

    crop = padded[y1 + pad_top : y2 + pad_top, x1 + pad_left : x2 + pad_left]
    if crop.size == 0:
        crop = img_rgb
    return cv2.resize(crop, (out_size, out_size), interpolation=cv2.INTER_LINEAR)


def augment_pad_train(img_rgb: np.ndarray, rng: np.random.Generator) -> np.ndarray:
    """Augmentation chong shortcut black-level va domain shift webcam van phong."""
    out = img_rgb

    if rng.random() < 0.5:
        out = np.ascontiguousarray(out[:, ::-1, :])

    # Random Gamma (nguoc sang / toi)
    if rng.random() < 0.7:
        gamma = float(rng.uniform(0.55, 1.85))
        lut = np.clip(((np.arange(256, dtype=np.float32) / 255.0) ** gamma) * 255.0, 0, 255).astype(np.uint8)
        out = lut[out]

    # Random Contrast & Black-Level Lift (pha shortcut hist bin0)
    if rng.random() < 0.6:
        alpha = float(rng.uniform(0.70, 1.30))
        beta = float(rng.uniform(-25.0, 35.0))
        out = np.clip(out.astype(np.float32) * alpha + beta, 0.0, 255.0).astype(np.uint8)

    # Random White-Balance / gain tung kenh mau
    if rng.random() < 0.5:
        gains = rng.uniform(0.88, 1.12, size=(1, 1, 3)).astype(np.float32)
        out = np.clip(out.astype(np.float32) * gains, 0.0, 255.0).astype(np.uint8)

    # Random Gaussian Blur nhe mo phong webcam
    if rng.random() < 0.35:
        ksize = 3 if rng.random() < 0.65 else 5
        sigma = float(rng.uniform(0.4, 1.1))
        out = cv2.GaussianBlur(out, (ksize, ksize), sigmaX=sigma)

    # Random JPEG compression mo phong webcam stream
    if rng.random() < 0.5:
        quality = int(rng.integers(55, 97))
        bgr = cv2.cvtColor(out, cv2.COLOR_RGB2BGR)
        ok, enc = cv2.imencode(".jpg", bgr, [int(cv2.IMWRITE_JPEG_QUALITY), quality])
        if ok:
            dec = cv2.imdecode(enc, cv2.IMREAD_COLOR)
            if dec is not None:
                out = cv2.cvtColor(dec, cv2.COLOR_BGR2RGB)

    return out


class PadFaceDataset(Dataset):
    def __init__(self, df: pd.DataFrame, is_train: bool) -> None:
        self.paths = [Path(p) for p in df["path"].tolist()]
        self.live_targets = df["live_target"].to_numpy(dtype=np.float32)
        self.spoof_types = np.clip(df["spoof_type"].to_numpy(dtype=np.int64), 0, 10)
        self.is_train = is_train

    def __len__(self) -> int:
        return len(self.paths)

    def __getitem__(self, idx: int):
        path = self.paths[idx]
        img_bgr = cv2.imread(str(path), cv2.IMREAD_COLOR)
        if img_bgr is None:
            patch = np.zeros((IMG_SIZE, IMG_SIZE, 3), dtype=np.uint8)
        else:
            img_rgb = cv2.cvtColor(img_bgr, cv2.COLOR_BGR2RGB)
            h, w = img_rgb.shape[:2]
            bbox = read_celeba_bbox(path, w, h)
            if self.is_train:
                rng = np.random.default_rng()
                scale = float(rng.uniform(2.0, 2.9))
                dx = float(rng.uniform(-0.08, 0.08))
                dy = float(rng.uniform(-0.08, 0.08))
                patch = crop_face_square_rgb(img_rgb, bbox, scale=scale, out_size=IMG_SIZE, jitter_dx=dx, jitter_dy=dy)
                patch = augment_pad_train(patch, rng)
            else:
                patch = crop_face_square_rgb(img_rgb, bbox, scale=CROP_SCALE, out_size=IMG_SIZE)

        arr = patch.astype(np.float32) / 255.0
        arr = (arr - IMAGENET_MEAN) / IMAGENET_STD
        tensor = torch.from_numpy(np.transpose(arr, (2, 0, 1)).copy())
        return tensor, torch.tensor(self.live_targets[idx], dtype=torch.float32), torch.tensor(self.spoof_types[idx], dtype=torch.long)


class MultiTaskPadNet(nn.Module):
    def __init__(self, backbone_name: str = "mobilenetv3_large_100", pretrained: bool = True) -> None:
        super().__init__()
        self.backbone = timm.create_model(backbone_name, pretrained=pretrained, num_classes=0)
        self.backbone.eval()
        with torch.no_grad():
            dummy_feat = self.backbone(torch.zeros(1, 3, IMG_SIZE, IMG_SIZE))
        self.backbone.train()
        in_dim = int(dummy_feat.shape[-1])
        self.dropout = nn.Dropout(p=0.25)
        self.live_head = nn.Linear(in_dim, 1)
        self.spoof_head = nn.Linear(in_dim, 11)

    def forward(self, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        feat = self.dropout(self.backbone(x))
        live_logit = self.live_head(feat).squeeze(-1)
        spoof_logits = self.spoof_head(feat)
        return live_logit, spoof_logits


class PadCnnOnnxWrapper(nn.Module):
    """Mo hinh export ONNX: chi giu nhanh du doan p_live (B, 1)."""

    def __init__(self, pad_net: MultiTaskPadNet) -> None:
        super().__init__()
        self.backbone = pad_net.backbone
        self.live_head = pad_net.live_head

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        feat = self.backbone(x)
        return torch.sigmoid(self.live_head(feat))


def build_split_dataframes() -> tuple[pd.DataFrame, pd.DataFrame]:
    label_file = DATASET_ROOT / "metas/intra_test/train_label.json"
    assert label_file.is_file(), f"Missing label file: {label_file}"
    with open(label_file, "r", encoding="utf-8") as f:
        labels_by_path = json.load(f)

    all_df = pd.DataFrame.from_records([
        {
            "path": str(DATASET_ROOT / rel_path),
            "subject_id": rel_path.split("/")[2],
            "official_label": int(ann[43]),
            "live_target": 1 - int(ann[43]),
            "spoof_type": int(ann[40]),
            "eyeglasses": int(float(ann[15]) > 0),
        }
        for rel_path, ann in labels_by_path.items()
    ])

    splitter = GroupShuffleSplit(n_splits=1, test_size=0.30, random_state=SEED)
    train_idx, val_idx = next(splitter.split(all_df, groups=all_df["subject_id"]))
    train_pool = all_df.iloc[train_idx].reset_index(drop=True)
    val_pool = all_df.iloc[val_idx].reset_index(drop=True)

    train_df = (
        train_pool.groupby("live_target", group_keys=False)
        .sample(n=17500, random_state=SEED)
        .reset_index(drop=True)
    )
    val_df = (
        val_pool.groupby("live_target", group_keys=False)
        .sample(n=7500, random_state=SEED)
        .reset_index(drop=True)
    )

    overlap = set(train_df["subject_id"]) & set(val_df["subject_id"])
    assert len(overlap) == 0, f"Subject leakage detected: {len(overlap)}"
    print(
        f"Dataset ready | train={len(train_df):,} (live={(train_df['live_target']==1).sum():,}) | "
        f"val={len(val_df):,} (live={(val_df['live_target']==1).sum():,}) | overlap_subjects=0"
    )
    return train_df, val_df


def metrics_at(y_true: np.ndarray, proba: np.ndarray, threshold: float) -> tuple[float, float, float]:
    spoof_mask = y_true == 0
    live_mask = y_true == 1
    far = float((proba[spoof_mask] >= threshold).mean()) if spoof_mask.any() else 0.0
    frr = float((proba[live_mask] < threshold).mean()) if live_mask.any() else 0.0
    hter = 0.5 * (far + frr)
    return far, frr, hter


def sweep_thresholds(y_true: np.ndarray, proba: np.ndarray) -> dict:
    grid = np.arange(0.01, 1.00, 0.01)
    rows = [(round(float(t), 2), *metrics_at(y_true, proba, float(t))) for t in grid]
    best_hter = min(rows, key=lambda r: r[3])
    far1 = [r for r in rows if r[1] <= 0.01]
    best_far1 = min(far1, key=lambda r: r[2]) if far1 else None
    far05 = [r for r in rows if r[1] <= 0.005]
    best_far05 = min(far05, key=lambda r: r[2]) if far05 else None
    return {
        "auc": round(float(roc_auc_score(y_true, proba)), 6),
        "acc_050": round(float(accuracy_score(y_true, (proba >= 0.5).astype(int))), 6),
        "f1_050": round(float(f1_score(y_true, (proba >= 0.5).astype(int))), 6),
        "best_hter": {
            "t": best_hter[0],
            "far": round(best_hter[1], 5),
            "frr": round(best_hter[2], 5),
            "hter": round(best_hter[3], 5),
        },
        "far_le_1pct": {
            "t": best_far1[0],
            "far": round(best_far1[1], 5),
            "frr": round(best_far1[2], 5),
            "hter": round(best_far1[3], 5),
        } if best_far1 else None,
        "far_le_05pct": {
            "t": best_far05[0],
            "far": round(best_far05[1], 5),
            "frr": round(best_far05[2], 5),
            "hter": round(best_far05[3], 5),
        } if best_far05 else None,
    }


def make_autocast(use_cuda: bool):
    if hasattr(torch, "amp") and hasattr(torch.amp, "autocast"):
        return torch.amp.autocast("cuda", dtype=torch.float16, enabled=use_cuda)
    return torch.cuda.amp.autocast(enabled=use_cuda)


def make_scaler(use_cuda: bool):
    if hasattr(torch, "amp") and hasattr(torch.amp, "GradScaler"):
        return torch.amp.GradScaler("cuda", enabled=use_cuda)
    return torch.cuda.amp.GradScaler(enabled=use_cuda)


@torch.no_grad()
def evaluate(model: nn.Module, loader: DataLoader, device: torch.device, use_cuda: bool) -> np.ndarray:
    model.eval()
    probs = []
    for x, _, _ in loader:
        x = x.to(device, non_blocking=True)
        with make_autocast(use_cuda):
            live_logit, _ = model(x)
            p = torch.sigmoid(live_logit.float())
        probs.append(p.cpu().numpy())
    return np.concatenate(probs, axis=0)


def export_and_verify_onnx(base_model: MultiTaskPadNet, device: torch.device) -> tuple[float, float, float]:
    base_model.eval()
    wrapper = PadCnnOnnxWrapper(base_model).to("cpu").eval()

    dummy = torch.randn(8, 3, IMG_SIZE, IMG_SIZE, dtype=torch.float32)
    with torch.no_grad():
        torch_out = wrapper(dummy).numpy()

    export_kwargs = dict(
        export_params=True,
        opset_version=17,
        do_constant_folding=True,
        input_names=["input"],
        output_names=["live_proba"],
        dynamic_axes={"input": {0: "batch"}, "live_proba": {0: "batch"}},
    )
    if "dynamo" in inspect.signature(torch.onnx.export).parameters:
        export_kwargs["dynamo"] = False

    torch.onnx.export(wrapper, dummy, str(ONNX_OUT_PATH), **export_kwargs)

    # Gop thanh 1 file ONNX tu chua neu PyTorch tach external data
    ext_data = Path(str(ONNX_OUT_PATH) + ".data")
    if ext_data.exists():
        onnx_model = onnx.load(str(ONNX_OUT_PATH), load_external_data=True)
        onnx.save_model(onnx_model, str(ONNX_OUT_PATH), save_as_external_data=False)
        ext_data.unlink()

    sess = ort.InferenceSession(str(ONNX_OUT_PATH), providers=["CPUExecutionProvider"])
    ort_out = sess.run(["live_proba"], {"input": dummy.numpy()})[0]
    max_abs_diff = float(np.max(np.abs(torch_out - ort_out)))

    single = dummy[:1].numpy()
    for _ in range(10):
        sess.run(["live_proba"], {"input": single})
    t0 = time.perf_counter()
    runs = 100
    for _ in range(runs):
        sess.run(["live_proba"], {"input": single})
    cpu_ms = (time.perf_counter() - t0) * 1000.0 / runs
    size_mb = ONNX_OUT_PATH.stat().st_size / (1024 * 1024)
    return max_abs_diff, cpu_ms, size_mb


def main() -> None:
    set_seed(SEED)
    use_cuda = torch.cuda.is_available()
    device = torch.device("cuda" if use_cuda else "cpu")
    gpu_count = torch.cuda.device_count() if use_cuda else 0
    print(f"Device={device} | gpu_count={gpu_count} | PyTorch={torch.__version__} | timm={timm.__version__}")

    train_df, val_df = build_split_dataframes()
    y_val = val_df["live_target"].to_numpy(dtype=np.int64)

    train_loader = DataLoader(
        PadFaceDataset(train_df, is_train=True),
        batch_size=BATCH_SIZE,
        shuffle=True,
        num_workers=NUM_WORKERS,
        pin_memory=use_cuda,
        drop_last=True,
    )
    val_loader = DataLoader(
        PadFaceDataset(val_df, is_train=False),
        batch_size=BATCH_SIZE,
        shuffle=False,
        num_workers=NUM_WORKERS,
        pin_memory=use_cuda,
    )

    base_model = MultiTaskPadNet(backbone_name="mobilenetv3_large_100", pretrained=True).to(device)
    model: nn.Module = nn.DataParallel(base_model) if gpu_count > 1 else base_model

    bce = nn.BCEWithLogitsLoss()
    ce = nn.CrossEntropyLoss(label_smoothing=0.05)
    optimizer = torch.optim.AdamW(model.parameters(), lr=LR, weight_decay=WEIGHT_DECAY)
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, T_max=EPOCHS, eta_min=1e-5)
    scaler = make_scaler(use_cuda)

    best_hter = 1.0
    best_epoch = 0
    best_val_proba = None

    for epoch in range(1, EPOCHS + 1):
        t_ep = time.time()
        model.train()
        running_loss = 0.0
        steps = 0

        for x, y_live, y_spoof in train_loader:
            x = x.to(device, non_blocking=True)
            y_live = y_live.to(device, non_blocking=True)
            y_spoof = y_spoof.to(device, non_blocking=True)

            optimizer.zero_grad(set_to_none=True)
            with make_autocast(use_cuda):
                live_logit, spoof_logits = model(x)
                loss = bce(live_logit.float(), y_live) + SPOOF_LOSS_WEIGHT * ce(spoof_logits.float(), y_spoof)

            scaler.scale(loss).backward()
            scaler.step(optimizer)
            scaler.update()

            running_loss += float(loss.item())
            steps += 1

        scheduler.step()
        val_proba = evaluate(model, val_loader, device, use_cuda)
        stats = sweep_thresholds(y_val, val_proba)
        bh = stats["best_hter"]
        ep_sec = time.time() - t_ep

        is_best = bh["hter"] < best_hter
        if is_best:
            best_hter = bh["hter"]
            best_epoch = epoch
            best_val_proba = val_proba
            torch.save(base_model.state_dict(), BEST_CKPT_PATH)

        print(
            f"Epoch {epoch:02d}/{EPOCHS:02d} ({ep_sec:.1f}s) | loss={running_loss/max(steps,1):.4f} | "
            f"val_AUC={stats['auc']:.5f} | HTER={bh['hter']:.5f}@t={bh['t']:.2f} "
            f"(FAR={bh['far']:.5f}, FRR={bh['frr']:.5f})" + (" [*BEST]" if is_best else "")
        )

    assert best_val_proba is not None
    base_model.load_state_dict(torch.load(BEST_CKPT_PATH, map_location="cpu"))
    final_stats = sweep_thresholds(y_val, best_val_proba)

    print("\n=== BEST CNN VALIDATION REPORT (15K DISJOINT-SUBJECT SET) ===")
    print(f"Best epoch={best_epoch} | AUC={final_stats['auc']:.6f} | ACC@0.50={final_stats['acc_050']:.6f}")
    print(f"Best HTER: {final_stats['best_hter']}")
    print(f"FAR<=1.0%: {final_stats['far_le_1pct']}")
    print(f"FAR<=0.5%: {final_stats['far_le_05pct']}")

    t_opt = final_stats["best_hter"]["t"]
    t_far1 = (final_stats["far_le_1pct"] or {}).get("t")
    eye_report = {}
    print("\n=== EYEGLASSES BREAKDOWN ===")
    for t_check in sorted({t_opt, 0.50, *([t_far1] if t_far1 is not None else [])}):
        for g_val, g_name in [(0, "Khong kinh"), (1, "Co kinh")]:
            mask = val_df["eyeglasses"].to_numpy() == g_val
            far, frr, hter = metrics_at(y_val[mask], best_val_proba[mask], float(t_check))
            eye_report[f"t={t_check:.2f}|{g_name}"] = {
                "n": int(mask.sum()),
                "far": round(far, 5),
                "frr": round(frr, 5),
                "hter": round(hter, 5),
            }
            print(f"  t={t_check:.2f} | {g_name:10s} (n={mask.sum():,}): FAR={far:.5f}, FRR={frr:.5f}, HTER={hter:.5f}")

    spoof_report = {}
    print("\n=== SPOOF TYPE FAR BREAKDOWN ===")
    spoof_col = val_df["spoof_type"].to_numpy()
    for stype in range(1, 11):
        mask = spoof_col == stype
        if not mask.any():
            continue
        far_opt = float((best_val_proba[mask] >= t_opt).mean())
        far_050 = float((best_val_proba[mask] >= 0.50).mean())
        far_f1 = float((best_val_proba[mask] >= t_far1).mean()) if t_far1 is not None else None
        spoof_report[str(stype)] = {
            "n": int(mask.sum()),
            "far_best_t": round(far_opt, 5),
            "far_050": round(far_050, 5),
            "far_far1": round(far_f1, 5) if far_f1 is not None else None,
        }
        extra = f" | FAR@{t_far1:.2f}={far_f1:.5f}" if far_f1 is not None else ""
        print(f"  spoof_type={stype:2d} (n={mask.sum():4d}): FAR@{t_opt:.2f}={far_opt:.5f} | FAR@0.50={far_050:.5f}{extra}")

    max_diff, cpu_ms, size_mb = export_and_verify_onnx(base_model, device)
    print(f"\nONNX exported: {ONNX_OUT_PATH} ({size_mb:.2f} MB) | max_abs_diff={max_diff:.2e} | cpu_latency={cpu_ms:.2f} ms/frame")

    report_payload = {
        "backbone": "mobilenetv3_large_100",
        "best_epoch": best_epoch,
        "summary": final_stats,
        "eyeglasses_breakdown": eye_report,
        "spoof_type_breakdown": spoof_report,
        "onnx_size_mb": round(size_mb, 3),
        "onnx_max_abs_diff": max_diff,
        "cpu_ms_per_frame": round(cpu_ms, 3),
        "preprocess_spec": {
            "img_size": IMG_SIZE,
            "crop_scale": CROP_SCALE,
            "pad_mode": "edge",
            "color_space": "RGB",
            "mean": IMAGENET_MEAN.tolist(),
            "std": IMAGENET_STD.tolist(),
        },
    }
    REPORT_OUT_PATH.write_text(json.dumps(report_payload, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Report saved: {REPORT_OUT_PATH}")
    print("=== PAD CNN TRAINING & EXPORT COMPLETE ===")


if __name__ == "__main__":
    main()
