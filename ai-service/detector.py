"""Face detector module supporting InsightFace SCRFD-500M ONNX and dlib HOG fallback.

Pure numpy + PIL + onnxruntime implementation (no OpenCV dependency in Docker).
Returns bounding boxes in (top, right, bottom, left) order plus 5-point landmarks
(left_eye, right_eye, nose, left_mouth, right_mouth) for ArcFace alignment.
"""
from __future__ import annotations

import logging
import os
from typing import Optional, Tuple

import numpy as np
from PIL import Image

logger = logging.getLogger("ai-face-service")

DETECTOR_TYPE = os.getenv("AI_DETECTOR_TYPE", "scrfd").lower().strip()
DETECTOR_MODEL_PATH = os.getenv("AI_DETECTOR_MODEL_PATH", "models/det_500m.onnx")
DETECTOR_SCORE_THRESHOLD = float(os.getenv("AI_DETECTOR_SCORE_THRESHOLD", "0.45"))
DETECTOR_NMS_THRESHOLD = float(os.getenv("AI_DETECTOR_NMS_THRESHOLD", "0.40"))
DETECTOR_INPUT_SIZE = int(os.getenv("AI_DETECTOR_INPUT_SIZE", "640"))

FaceDetection = Tuple[Tuple[int, int, int, int], Optional[np.ndarray], float]

_scrfd_detector: Optional["SCRFDDetector"] = None


def _nms_greedy(boxes: np.ndarray, scores: np.ndarray, iou_threshold: float) -> list[int]:
    """Run greedy NMS on (N, 4) xyxy boxes sorted by descending score."""
    if len(boxes) == 0:
        return []
    x1 = boxes[:, 0]
    y1 = boxes[:, 1]
    x2 = boxes[:, 2]
    y2 = boxes[:, 3]
    areas = np.maximum(0.0, x2 - x1 + 1.0) * np.maximum(0.0, y2 - y1 + 1.0)
    order = scores.argsort()[::-1]

    keep: list[int] = []
    while order.size > 0:
        i = int(order[0])
        keep.append(i)
        if order.size == 1:
            break
        xx1 = np.maximum(x1[i], x1[order[1:]])
        yy1 = np.maximum(y1[i], y1[order[1:]])
        xx2 = np.minimum(x2[i], x2[order[1:]])
        yy2 = np.minimum(y2[i], y2[order[1:]])
        inter = np.maximum(0.0, xx2 - xx1 + 1.0) * np.maximum(0.0, yy2 - yy1 + 1.0)
        iou = inter / (areas[i] + areas[order[1:]] - inter + 1e-6)
        inds = np.where(iou <= iou_threshold)[0]
        order = order[inds + 1]
    return keep


class SCRFDDetector:
    """InsightFace SCRFD-500M face + 5-landmark detector over ONNXRuntime."""

    def __init__(
        self,
        model_path: str = DETECTOR_MODEL_PATH,
        score_threshold: float = DETECTOR_SCORE_THRESHOLD,
        nms_threshold: float = DETECTOR_NMS_THRESHOLD,
        input_size: int = DETECTOR_INPUT_SIZE,
    ):
        import onnxruntime as ort

        self.model_path = model_path
        self.score_threshold = score_threshold
        self.nms_threshold = nms_threshold
        self.input_size = input_size
        self._feat_strides = (8, 16, 32)
        self._num_anchors = 2
        self._center_cache: dict[tuple[int, int, int], np.ndarray] = {}

        if not os.path.exists(self.model_path):
            raise FileNotFoundError(f"SCRFD model not found: {self.model_path}")

        from liveness import build_onnx_session
        self.session = build_onnx_session(self.model_path)
        self.input_name = self.session.get_inputs()[0].name
        self.output_names = [o.name for o in self.session.get_outputs()]
        if len(self.output_names) != 9:
            raise RuntimeError(f"Expected 9 outputs from SCRFD model, got {len(self.output_names)}")
        logger.info(
            "Initialized SCRFDDetector from %s (input=%dx%d, score_thr=%.2f)",
            self.model_path, self.input_size, self.input_size, self.score_threshold,
        )

    def _anchor_centers(self, feat_h: int, feat_w: int, stride: int) -> np.ndarray:
        key = (feat_h, feat_w, stride)
        cached = self._center_cache.get(key)
        if cached is not None:
            return cached
        shift_x = np.arange(feat_w, dtype=np.float32) * stride
        shift_y = np.arange(feat_h, dtype=np.float32) * stride
        grid_x, grid_y = np.meshgrid(shift_x, shift_y)
        centers = np.stack([grid_x, grid_y], axis=-1).reshape((-1, 2))
        centers = np.stack([centers] * self._num_anchors, axis=1).reshape((-1, 2))
        self._center_cache[key] = centers
        return centers

    def _detect_once(self, image_np: np.ndarray) -> list[FaceDetection]:
        """Run single SCRFD pass on an RGB uint8 image."""
        src_h, src_w = image_np.shape[:2]
        if src_h == 0 or src_w == 0:
            return []

        im_ratio = float(src_h) / float(src_w)
        if im_ratio > 1.0:
            new_h = self.input_size
            new_w = max(1, int(round(new_h / im_ratio)))
        else:
            new_w = self.input_size
            new_h = max(1, int(round(new_w * im_ratio)))
        det_scale = float(new_h) / float(src_h)

        resized = np.asarray(
            Image.fromarray(image_np).resize((new_w, new_h), Image.Resampling.BILINEAR),
            dtype=np.float32,
        )
        canvas = np.zeros((self.input_size, self.input_size, 3), dtype=np.float32)
        canvas[:new_h, :new_w, :] = resized

        # InsightFace SCRFD uses RGB (swapRB=True), (x - 127.5) / 128.0, NCHW
        blob = (canvas - 127.5) / 128.0
        blob = np.transpose(blob, (2, 0, 1))[None, ...].astype(np.float32)

        net_outs = self.session.run(self.output_names, {self.input_name: blob})
        fmc = len(self._feat_strides)

        scores_list: list[np.ndarray] = []
        bboxes_list: list[np.ndarray] = []
        kps_list: list[np.ndarray] = []

        for idx, stride in enumerate(self._feat_strides):
            scores = net_outs[idx].reshape(-1)
            bbox_preds = net_outs[idx + fmc].reshape((-1, 4)) * stride
            kps_preds = net_outs[idx + fmc * 2].reshape((-1, 10)) * stride

            feat_h = self.input_size // stride
            feat_w = self.input_size // stride
            centers = self._anchor_centers(feat_h, feat_w, stride)

            pos_inds = np.where(scores >= self.score_threshold)[0]
            if pos_inds.size == 0:
                continue

            pos_centers = centers[pos_inds]
            pos_bbox = bbox_preds[pos_inds]
            pos_kps = kps_preds[pos_inds]

            x1 = pos_centers[:, 0] - pos_bbox[:, 0]
            y1 = pos_centers[:, 1] - pos_bbox[:, 1]
            x2 = pos_centers[:, 0] + pos_bbox[:, 2]
            y2 = pos_centers[:, 1] + pos_bbox[:, 3]
            bboxes = np.stack([x1, y1, x2, y2], axis=-1) / det_scale

            kps = pos_kps.reshape((-1, 5, 2))
            kps[:, :, 0] += pos_centers[:, 0:1]
            kps[:, :, 1] += pos_centers[:, 1:2]
            kps = kps / det_scale

            scores_list.append(scores[pos_inds])
            bboxes_list.append(bboxes)
            kps_list.append(kps)

        if not scores_list:
            return []

        all_scores = np.concatenate(scores_list, axis=0)
        all_bboxes = np.concatenate(bboxes_list, axis=0)
        all_kps = np.concatenate(kps_list, axis=0)

        keep = _nms_greedy(all_bboxes, all_scores, self.nms_threshold)
        detections: list[FaceDetection] = []
        for idx in keep:
            x1, y1, x2, y2 = all_bboxes[idx]
            left = int(max(0, min(src_w - 1, round(float(x1)))))
            top = int(max(0, min(src_h - 1, round(float(y1)))))
            right = int(max(left + 1, min(src_w, round(float(x2)))))
            bottom = int(max(top + 1, min(src_h, round(float(y2)))))
            lm = all_kps[idx].astype(np.float32)
            detections.append(((top, right, bottom, left), lm, float(all_scores[idx])))
        return detections

    def detect(self, image_np: np.ndarray) -> list[FaceDetection]:
        """Detect faces in an RGB uint8 image, with edge-pad fallback for tight crops.

        Returns list of ((top, right, bottom, left), landmarks_5pt, score) sorted by score desc.
        """
        detections = self._detect_once(image_np)
        if detections:
            return detections

        src_h, src_w = image_np.shape[:2]
        if src_h == 0 or src_w == 0:
            return []

        pad = max(16, int(min(src_h, src_w) * 0.25))
        padded = np.pad(image_np, ((pad, pad), (pad, pad), (0, 0)), mode="edge")
        padded_dets = self._detect_once(padded)
        shifted: list[FaceDetection] = []
        for (top, right, bottom, left), lm, score in padded_dets:
            s_left = int(max(0, min(src_w - 1, left - pad)))
            s_top = int(max(0, min(src_h - 1, top - pad)))
            s_right = int(max(s_left + 1, min(src_w, right - pad)))
            s_bottom = int(max(s_top + 1, min(src_h, bottom - pad)))
            s_lm = (lm - float(pad)).astype(np.float32) if lm is not None else None
            shifted.append(((s_top, s_right, s_bottom, s_left), s_lm, score))
        return shifted


def get_scrfd_detector() -> SCRFDDetector:
    """Return cached SCRFDDetector singleton."""
    global _scrfd_detector
    if _scrfd_detector is None:
        _scrfd_detector = SCRFDDetector()
    return _scrfd_detector


def _detect_dlib_locations(image_np: np.ndarray, max_width: int = 480) -> list[FaceDetection]:
    import face_recognition

    h, w = image_np.shape[:2]
    if w <= max_width:
        locs = face_recognition.face_locations(image_np, model="hog")
        return [(loc, None, 1.0) for loc in locs]

    scale = max_width / float(w)
    new_h = max(1, int(h * scale))
    small_img = np.array(Image.fromarray(image_np).resize((max_width, new_h), Image.Resampling.BILINEAR))
    small_locs = face_recognition.face_locations(small_img, model="hog")
    if not small_locs:
        locs = face_recognition.face_locations(image_np, model="hog")
        return [(loc, None, 1.0) for loc in locs]

    inv_scale = 1.0 / scale
    results: list[FaceDetection] = []
    for top, right, bottom, left in small_locs:
        orig_loc = (
            max(0, min(h, int(round(top * inv_scale)))),
            max(0, min(w, int(round(right * inv_scale)))),
            max(0, min(h, int(round(bottom * inv_scale)))),
            max(0, min(w, int(round(left * inv_scale)))),
        )
        results.append((orig_loc, None, 1.0))
    return results


def detect_faces(image_np: np.ndarray, detector_type: str | None = None) -> list[FaceDetection]:
    """Detect faces returning [((top, right, bottom, left), landmarks_5pt_or_None, score)]."""
    selected = (detector_type or DETECTOR_TYPE).lower().strip()
    if selected == "scrfd" and os.path.exists(DETECTOR_MODEL_PATH):
        try:
            return get_scrfd_detector().detect(image_np)
        except Exception as exc:
            logger.warning("SCRFD detection failed, falling back to dlib HOG: %s", exc)
    return _detect_dlib_locations(image_np)
