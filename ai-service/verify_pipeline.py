"""Pure 2-stage batch face verification pipeline with Early Breaker.

Stage 1 (FAS / Anti-Spoofing per frame):
    SCRFD detection -> Occlusion check -> MiniFASNetV2 + HistGB PAD.
    Immediately breaks on any SPOOF frame (0ms spent on remaining frames or FR),
    and immediately breaks once enough frames fail Stage 1 to make 2/3 impossible.

Stage 2 (Quality ranking + Batch FR):
    Ranks passing frames (unoccluded -> smallest yaw_ratio -> highest rf_proba -> sharpest),
    runs batch ArcFace/Dlib on Top-2 first (early-accept on 2/2, early-reject on 0/2,
    fallback to Top-3 only when 1/2), and selects best_frame_index with minimum distance.
"""
from __future__ import annotations

import logging
import os
import time
from dataclasses import dataclass
from typing import Callable, Optional

import numpy as np

from liveness import chip_gray, laplacian_variance, occlusion_scores, predict_live

logger = logging.getLogger("ai-face-service")

NO_FACE = "NO_FACE"
MULTI_FACE = "MULTI_FACE"
OCCLUDED = "OCCLUDED"

OCCLUSION_THRESHOLD = float(os.getenv("AI_OCCLUSION_THRESHOLD", "0.60"))
SKIN_HINT_THRESHOLD = float(os.getenv("AI_SKIN_HINT_THRESHOLD", "0.03"))


def parse_allowed_dimensions(raw: str | None) -> set[int]:
    """Đọc danh sách số chiều embedding hợp lệ từ env AI_FACE_ALLOWED_DIMENSIONS."""
    dims: set[int] = set()
    for part in str(raw or "").split(","):
        token = part.strip()
        if not token:
            continue
        try:
            val = int(token)
            if val > 0:
                dims.add(val)
        except ValueError:
            continue
    return dims or {128, 512}


def resolve_embedder_type(known_encoding, requested_type: str | None = None) -> str | None:
    """Tự động chọn ArcFace (512-D) hoặc dlib (128-D) theo vector đã lưu nếu client không chỉ định."""
    if requested_type and str(requested_type).strip():
        return str(requested_type).strip().lower()
    if isinstance(known_encoding, list):
        if len(known_encoding) == 512:
            return "arcface"
        if len(known_encoding) == 128:
            return "dlib"
    return None


def compute_yaw_ratio(landmarks: Optional[np.ndarray]) -> float:
    """Ước lượng độ nghiêng ngang của khuôn mặt từ 5 điểm mốc SCRFD (0.0 là nhìn thẳng)."""
    if landmarks is None:
        return 0.0
    pts = np.asarray(landmarks, dtype=np.float64)
    if pts.shape != (5, 2):
        return 0.0
    left_eye_x = float(pts[0, 0])
    right_eye_x = float(pts[1, 0])
    nose_x = float(pts[2, 0])
    eye_mid_x = 0.5 * (left_eye_x + right_eye_x)
    eye_dist = max(abs(right_eye_x - left_eye_x), 1.0)
    return float((nose_x - eye_mid_x) / eye_dist)


def default_skin_ratio(image_np: np.ndarray) -> float:
    rgb = image_np.astype(np.float32)
    r, g, b = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]
    y = 0.299 * r + 0.587 * g + 0.114 * b
    cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b
    cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b
    skin = (y > 80) & (cb >= 77) & (cb <= 127) & (cr >= 133) & (cr <= 173)
    return float(skin.mean())


def default_occlusion_check(image_np: np.ndarray, location) -> tuple[float, float, bool, Optional[str], float]:
    """Trả về (mouth_score, eyes_score, any_occluded, hard_reject_code, sharpness)."""
    top, right, bottom, left = (int(v) for v in location)
    if bottom - top < 60 or right - left < 60:
        return 0.0, 0.0, False, None, 0.0
    gray = chip_gray(image_np, location)
    sharpness = laplacian_variance(gray)
    mouth_score, eyes_score = occlusion_scores(gray)
    if mouth_score >= OCCLUSION_THRESHOLD and eyes_score >= OCCLUSION_THRESHOLD:
        return float(mouth_score), float(eyes_score), True, OCCLUDED, float(sharpness)
    any_occ = bool(mouth_score >= OCCLUSION_THRESHOLD or eyes_score >= OCCLUSION_THRESHOLD)
    return float(mouth_score), float(eyes_score), any_occ, None, float(sharpness)


@dataclass
class _Stage1Candidate:
    index: int
    image_np: np.ndarray
    location: tuple[int, int, int, int]
    landmarks: Optional[np.ndarray]
    occluded: bool
    mouth_score: float
    eyes_score: float
    rf_proba: float
    yaw_ratio: float
    sharpness: float


def verify_frames_batch(
    images: list[np.ndarray],
    known_encoding: list[float],
    allowed_dims: Optional[set[int]] = None,
    embedder_type: Optional[str] = None,
    *,
    detect_fn: Optional[Callable[[np.ndarray], list[tuple[tuple[int, int, int, int], Optional[np.ndarray]]]]] = None,
    occlusion_fn: Optional[Callable[[np.ndarray, tuple], tuple[float, float, bool]]] = None,
    liveness_fn: Optional[Callable[[np.ndarray, tuple], dict]] = None,
    rf_fn: Optional[Callable[[np.ndarray, tuple, float, bool], dict]] = None,
    skin_ratio_fn: Optional[Callable[[np.ndarray], float]] = None,
    embedder_factory: Optional[Callable[[Optional[str]], object]] = None,
    job_uuid: Optional[str] = None,
) -> dict:
    """Chạy verify 2 tầng với Early Breaker & Batch ArcFace trên tối đa N frame."""
    dims = allowed_dims if allowed_dims else parse_allowed_dimensions(os.getenv("AI_FACE_ALLOWED_DIMENSIONS", "128,512"))
    if not isinstance(known_encoding, list) or len(known_encoding) not in dims:
        return {
            "status": "INVALID_INPUT",
            "match": False,
            "is_real": False,
            "error": "Invalid known face encoding",
            "early_break": True,
            "early_break_reason": "INVALID_INPUT",
            "per_frame": [],
        }
    if not images:
        return {
            "status": NO_FACE,
            "match": False,
            "is_real": False,
            "error": NO_FACE,
            "early_break": True,
            "early_break_reason": NO_FACE,
            "per_frame": [],
        }

    if detect_fn is None:
        from detector import detect_faces
        detect_fn = lambda img: [(loc, lm) for (loc, lm, _score) in detect_faces(img)]
    if liveness_fn is None:
        liveness_fn = predict_live
    if skin_ratio_fn is None:
        skin_ratio_fn = default_skin_ratio
    if embedder_factory is None:
        from embedder import create_embedder
        embedder_factory = lambda et: create_embedder(embedder_type=et)

    total = len(images)
    required_matches = 2 if total >= 3 else total
    max_failures_allowed = total - required_matches

    candidates: list[_Stage1Candidate] = []
    per_frame: list[dict] = []
    stage1_failures: list[str] = []
    min_rf_proba: Optional[float] = None

    # --- TẦNG 1: Detect -> Occlusion -> Passive PAD (với Early Breaker) ---
    for idx, image_np in enumerate(images):
        frame_started = time.perf_counter()
        detect_started = frame_started
        detections = detect_fn(image_np)
        detect_ms = int((time.perf_counter() - detect_started) * 1000)
        occlusion_ms = 0
        pad_ms = 0
        if len(detections) == 0:
            ratio = skin_ratio_fn(image_np)
            code = OCCLUDED if ratio >= SKIN_HINT_THRESHOLD else NO_FACE
            stage1_failures.append(code)
            per_frame.append({"index": idx, "status": code})
        elif len(detections) > 1:
            stage1_failures.append(MULTI_FACE)
            per_frame.append({"index": idx, "status": MULTI_FACE})
        else:
            face_loc, face_lm = detections[0]
            occlusion_started = time.perf_counter()
            if occlusion_fn is not None:
                try:
                    m_sc, e_sc, any_occ = occlusion_fn(image_np, face_loc)
                    hard_occ = None
                except Exception as exc:
                    stage1_failures.append(getattr(exc, "code", OCCLUDED))
                    per_frame.append({"index": idx, "status": OCCLUDED})
                    m_sc, e_sc, any_occ, hard_occ = 0.0, 0.0, True, OCCLUDED
                sharpness = laplacian_variance(chip_gray(image_np, face_loc))
            else:
                m_sc, e_sc, any_occ, hard_occ, sharpness = default_occlusion_check(image_np, face_loc)
            occlusion_ms = int((time.perf_counter() - occlusion_started) * 1000)

            if hard_occ is None:
                pad_started = time.perf_counter()
                live_raw = liveness_fn(image_np, face_loc)
                if rf_fn is not None:
                    rf_res = rf_fn(np.asarray(image_np), face_loc, live_raw["score"], live_raw["live"])
                    is_live = bool(rf_res["rf_live"])
                    pad_score = float(rf_res["rf_proba"])
                else:
                    is_live = bool(live_raw["live"])
                    pad_score = float(live_raw["score"])
                pad_ms = int((time.perf_counter() - pad_started) * 1000)
                min_rf_proba = pad_score if min_rf_proba is None else min(min_rf_proba, pad_score)

                if not is_live:
                    per_frame.append({"index": idx, "status": "SPOOF_SUSPECTED", "pad": pad_score})
                    logger.info(
                        "[PIPELINE_TIMING] job=%s stage=frame index=%d detect_ms=%d occlusion_ms=%d "
                        "pad_ms=%d frame_total_ms=%d outcome=SPOOF_SUSPECTED",
                        job_uuid, idx, detect_ms, occlusion_ms, pad_ms,
                        int((time.perf_counter() - frame_started) * 1000),
                    )
                    return {
                        "status": "SPOOF_SUSPECTED",
                        "match": False,
                        "is_real": False,
                        "best_frame_index": None,
                        "min_rf_proba": min_rf_proba,
                        "distance": None,
                        "tolerance": None,
                        "embedder_type": None,
                        "early_break": True,
                        "early_break_reason": "SPOOF",
                        "message": "Spoof attack suspected (printed photo or screen replay)",
                        "per_frame": per_frame,
                    }

                yaw = compute_yaw_ratio(face_lm)
                candidates.append(_Stage1Candidate(
                    index=idx,
                    image_np=image_np,
                    location=face_loc,
                    landmarks=face_lm,
                    occluded=any_occ,
                    mouth_score=m_sc,
                    eyes_score=e_sc,
                    rf_proba=pad_score,
                    yaw_ratio=yaw,
                    sharpness=sharpness,
                ))
                per_frame.append({
                    "index": idx,
                    "status": "PAD_OK",
                    "pad": pad_score,
                    "yaw_ratio": round(yaw, 4),
                    "occluded": any_occ,
                })
                logger.info(
                    "[PIPELINE_TIMING] job=%s stage=frame index=%d detect_ms=%d occlusion_ms=%d "
                    "pad_ms=%d frame_total_ms=%d outcome=PAD_OK",
                    job_uuid, idx, detect_ms, occlusion_ms, pad_ms,
                    int((time.perf_counter() - frame_started) * 1000),
                )
                continue

        logger.info(
            "[PIPELINE_TIMING] job=%s stage=frame index=%d detect_ms=%d occlusion_ms=%d "
            "pad_ms=%d frame_total_ms=%d outcome=%s",
            job_uuid, idx, detect_ms, occlusion_ms, pad_ms,
            int((time.perf_counter() - frame_started) * 1000),
            per_frame[-1].get("status") if per_frame else "UNKNOWN",
        )

        if len(stage1_failures) > max_failures_allowed:
            first_code = stage1_failures[0]
            return {
                "status": first_code,
                "match": False,
                "is_real": False,
                "best_frame_index": None,
                "min_rf_proba": min_rf_proba,
                "distance": None,
                "tolerance": None,
                "embedder_type": None,
                "early_break": True,
                "early_break_reason": first_code,
                "message": f"Verification aborted in stage 1 ({first_code})",
                "per_frame": per_frame,
            }

    if len(candidates) < required_matches:
        first_code = stage1_failures[0] if stage1_failures else NO_FACE
        return {
            "status": first_code,
            "match": False,
            "is_real": False,
            "best_frame_index": None,
            "min_rf_proba": min_rf_proba,
            "distance": None,
            "tolerance": None,
            "embedder_type": None,
            "early_break": False,
            "early_break_reason": first_code,
            "message": f"Insufficient valid frames ({first_code})",
            "per_frame": per_frame,
        }

    # --- TẦNG 2: Quality Ranking -> Top-2 Batch ArcFace -> Top-3 chỉ khi 1/2 ---
    ranked = sorted(
        candidates,
        key=lambda c: (1 if c.occluded else 0, abs(c.yaw_ratio), -c.rf_proba, -c.sharpness, c.index),
    )

    resolved_type = resolve_embedder_type(known_encoding, embedder_type)
    embedder = embedder_factory(resolved_type)
    expected_dim = embedder.get_vector_dimension()
    if isinstance(expected_dim, int) and expected_dim > 0 and len(known_encoding) != expected_dim:
        return {
            "status": "INVALID_INPUT",
            "match": False,
            "is_real": True,
            "error": f"Invalid known_encoding length {len(known_encoding)} for embedder (expected {expected_dim})",
            "early_break": True,
            "early_break_reason": "INVALID_INPUT",
            "per_frame": per_frame,
        }

    known_vec = np.array(known_encoding, dtype=np.float64)
    tol = float(embedder.get_tolerance())
    used_embedder_name = "arcface" if len(known_encoding) == 512 else "dlib"

    def _run_batch(batch: list[_Stage1Candidate]) -> list[tuple[_Stage1Candidate, float, bool]]:
        embed_started = time.perf_counter()
        if hasattr(embedder, "embed_batch"):
            vecs = embedder.embed_batch([(c.image_np, c.location, c.landmarks) for c in batch])
        else:
            vecs = [embedder.embed(c.image_np, c.location, landmarks=c.landmarks) for c in batch]
        embed_ms = int((time.perf_counter() - embed_started) * 1000)
        distance_started = time.perf_counter()
        out = []
        for cand, vec in zip(batch, vecs):
            dist = float(embedder.compute_distance(known_vec, vec))
            matched = bool(dist <= tol)
            out.append((cand, dist, matched))
        logger.info(
            "[PIPELINE_TIMING] job=%s stage=face_match frame_count=%d embed_ms=%d distance_ms=%d",
            job_uuid, len(batch), embed_ms, int((time.perf_counter() - distance_started) * 1000),
        )
        return out

    primary_batch = ranked[:required_matches]
    evaluated = _run_batch(primary_batch)
    match_count = sum(1 for _, _, ok in evaluated if ok)
    evaluated_map = {cand.index: (dist, ok) for (cand, dist, ok) in evaluated}

    early_break = False
    early_break_reason = None

    if match_count >= required_matches:
        if len(ranked) > len(primary_batch):
            early_break = True
            early_break_reason = "EARLY_ACCEPT_2_OF_2"
    elif len(ranked) <= len(primary_batch) or (match_count + (len(ranked) - len(primary_batch))) < required_matches:
        if len(ranked) > len(primary_batch):
            early_break = True
            early_break_reason = "EARLY_REJECT_0_OF_2"
    else:
        for cand in ranked[len(primary_batch):]:
            extra = _run_batch([cand])
            evaluated.extend(extra)
            _, dist, ok = extra[0]
            evaluated_map[cand.index] = (dist, ok)
            if ok:
                match_count += 1
            if match_count >= required_matches:
                break

    for item in per_frame:
        idx = item["index"]
        if idx in evaluated_map:
            dist, ok = evaluated_map[idx]
            item["status"] = "MATCH" if ok else "MISMATCH"
            item["distance"] = round(dist, 4)
        elif item["status"] == "PAD_OK":
            item["status"] = "SKIPPED_FR"

    is_match = match_count >= required_matches
    if is_match:
        best_cand, best_dist, _ = min(
            [e for e in evaluated if e[2]],
            key=lambda e: (1 if e[0].occluded else 0, round(abs(e[0].yaw_ratio), 2), e[1], -e[0].sharpness, e[0].index),
        )
        return {
            "status": "MATCH",
            "match": True,
            "is_real": True,
            "best_frame_index": best_cand.index,
            "min_rf_proba": min_rf_proba,
            "distance": float(best_dist),
            "tolerance": tol,
            "embedder_type": used_embedder_name,
            "early_break": early_break,
            "early_break_reason": early_break_reason,
            "message": "Face matched successfully",
            "per_frame": per_frame,
        }

    best_any_dist = min((d for _, d, _ in evaluated), default=None)
    any_eval_occluded = any(c.occluded for (c, _, _) in evaluated)
    fail_status = OCCLUDED if any_eval_occluded else "MISMATCH"
    return {
        "status": fail_status,
        "match": False,
        "is_real": True,
        "best_frame_index": None,
        "min_rf_proba": min_rf_proba,
        "distance": float(best_any_dist) if best_any_dist is not None else None,
        "tolerance": tol,
        "embedder_type": used_embedder_name,
        "early_break": early_break,
        "early_break_reason": early_break_reason,
        "message": (
            "Face could not be matched while partly covered. Please remove your mask or glasses and retry"
            if any_eval_occluded
            else "Face did not match"
        ),
        "per_frame": per_frame,
    }
