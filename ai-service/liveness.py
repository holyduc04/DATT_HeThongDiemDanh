"""Passive liveness - chong anh in / video phat lai (case C4).

Model MiniFASNetV2 (~0.4M params, ~1.7MB ONNX) chay CPU bang onnxruntime (~20-40ms).
Input: crop mat margin 2.7x quanh tam bbox (dung chuan scale model train),
80x80 BGR /255. Output softmax 3 lop [live, print, replay].
score = p_live; spoof = score < LIVENESS_THRESHOLD (default 0.5, tune o C6).

File nay KHONG phu thuoc dlib/flask -> unit test duoc tren host bang onnxruntime.
"""
from __future__ import annotations

import logging
import os

import numpy as np
from PIL import Image

logger = logging.getLogger("ai-face-service")

MODEL_PATH = os.getenv("LIVENESS_MODEL_PATH", "models/MiniFASNetV2.onnx")
LIVENESS_THRESHOLD = float(os.getenv("LIVENESS_THRESHOLD", "0.5"))
CROP_SCALE = 2.7
CROP_SIZE = 80

_session = None


def build_onnx_session(model_path: str):
    """Tạo ONNXRuntime InferenceSession có ghim thread CPU qua env để tránh thrashing lúc cao tải."""
    import onnxruntime as ort

    opts = ort.SessionOptions()
    intra = int(os.getenv("AI_ONNX_INTRA_THREADS", "2"))
    inter = int(os.getenv("AI_ONNX_INTER_THREADS", "1"))
    if intra > 0:
        opts.intra_op_num_threads = intra
    if inter > 0:
        opts.inter_op_num_threads = inter
    opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
    return ort.InferenceSession(model_path, sess_options=opts, providers=["CPUExecutionProvider"])


def get_session():
    """Lazy-load onnx session (model ~1.7MB, load 1 lan duy nhat)."""
    global _session
    if _session is None:
        if not os.path.exists(MODEL_PATH):
            raise FileNotFoundError(f"Liveness model not found: {MODEL_PATH}")
        _session = build_onnx_session(MODEL_PATH)
        logger.info("Liveness model loaded: %s", MODEL_PATH)
    return _session


def laplacian_variance(gray: np.ndarray) -> float:
    """Do net/texture cua vung xam bang phuong sai Laplacian (numpy thuan)."""
    padded = np.pad(gray.astype(np.float32), 1, mode="edge")
    lap = (
        padded[:-2, 1:-1] + padded[2:, 1:-1]
        + padded[1:-1, :-2] + padded[1:-1, 2:]
        - 4 * padded[1:-1, 1:-1]
    )
    return float(lap.var())


def _norm_band(band: np.ndarray) -> np.ndarray:
    """Chuan hoa do sang tung dai mat de giam bao nham che mat khi nguoc sang."""
    mean_val = float(np.mean(band))
    if mean_val < 1.0:
        return band
    scale = 100.0 / max(mean_val, 25.0)
    return np.clip(band.astype(np.float32) * scale, 0.0, 255.0)


def occlusion_scores(face_chip_gray: np.ndarray):
    """Diem che mat theo tung vung (case C8).

    Chia crop mat thanh 3 phan doc: tren (mat/tran), giua, duoi (mieng/ham).
    Tra ve (mouth_score, eyes_score) trong [0, 1].
    """
    thirds = np.array_split(face_chip_gray, 3, axis=0)
    var_top = laplacian_variance(_norm_band(thirds[0]))
    var_mid = laplacian_variance(_norm_band(thirds[1]))
    var_bot = laplacian_variance(_norm_band(thirds[2]))
    eps = 1e-6
    mouth_score = max(0.0, 1.0 - var_bot / max(var_top, var_mid, eps))
    eyes_score = max(0.0, 1.0 - var_top / max(var_mid, var_bot, eps))
    return mouth_score, eyes_score


def chip_gray(face_rgb_np: np.ndarray, location) -> np.ndarray:
    """Crop bbox + doi sang gray (cung cong thuc moi noi de nhat quan)."""
    top, right, bottom, left = (int(v) for v in location)
    chip = face_rgb_np[top:bottom, left:right].astype(np.float32)
    return chip[:, :, 0] * 0.299 + chip[:, :, 1] * 0.587 + chip[:, :, 2] * 0.114


def liveness_crop(face_rgb_np: np.ndarray, location, scale: float = CROP_SCALE,
                  size: int = CROP_SIZE) -> np.ndarray:
    """Crop margin scale quanh tam bbox -> tensor NCHW float32 BGR [0,255].

    Copy dung preprocess cua tac gia (yakhyo onnx_inference.py):
    - KHONG chia 255 (model train tren pixel raw).
    - BGR (khong phai RGB).
    - Thu nho scale khi crop vuot bien anh de giu ti le (thay vi clip meo hinh).
    Lay them nen xung quanh (vung chua dau vet in an/moire) chu khong crop sat mat.
    """
    top, right, bottom, left = (int(v) for v in location)
    src_h, src_w = face_rgb_np.shape[:2]
    box_w, box_h = right - left, bottom - top
    scale = min((src_h - 1) / max(box_h, 1), (src_w - 1) / max(box_w, 1), scale)
    new_w, new_h = box_w * scale, box_h * scale
    cx, cy = left + box_w / 2.0, top + box_h / 2.0
    x1, y1 = int(max(0, cx - new_w / 2)), int(max(0, cy - new_h / 2))
    x2, y2 = int(min(src_w - 1, cx + new_w / 2)), int(min(src_h - 1, cy + new_h / 2))
    crop = face_rgb_np[y1:y2 + 1, x1:x2 + 1]
    pil = Image.fromarray(crop).resize((size, size))
    arr = np.array(pil).astype(np.float32)  # RGB raw [0,255]
    bgr = arr[:, :, ::-1]  # model train tren BGR
    return np.expand_dims(bgr.transpose(2, 0, 1), axis=0)  # NCHW


def softmax(logits: np.ndarray) -> np.ndarray:
    e = np.exp(logits - logits.max(axis=-1, keepdims=True))
    return e / e.sum(axis=-1, keepdims=True)


def predict_live(face_rgb_np: np.ndarray, location) -> dict:
    """Tra ve {live, score, scores{live,spoof_a,spoof_b}}.

    Theo code inference cua tac gia weights (yakhyo onnx_inference.py):
    lop index 1 = Real, argmax != 1 = Fake. live = p[1] >= LIVENESS_THRESHOLD.
    (Luu y: card HF mo ta [live,print,replay] nhung export nay dung quy uoc
    Real=argmax==1 — tin code inference di kem weights, khong tin card.)
    """
    session = get_session()
    tensor = liveness_crop(face_rgb_np, location)
    input_name = session.get_inputs()[0].name
    logits = np.array(session.run(None, {input_name: tensor})[0])[0]
    probs = softmax(logits)
    p0, p_live, p2 = (float(v) for v in probs)
    result = {
        "live": bool(p_live >= LIVENESS_THRESHOLD),
        "score": p_live,
        "scores": {"live": p_live, "spoof_a": p0, "spoof_b": p2},
    }
    logger.info(
        "Liveness: live=%s score=%.4f (spoof_a=%.4f spoof_b=%.4f) threshold=%.2f",
        result["live"], p_live, p0, p2, LIVENESS_THRESHOLD,
    )
    return result
