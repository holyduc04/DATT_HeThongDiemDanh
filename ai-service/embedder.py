"""Interface FaceEmbedder va cac implementation ho tro da mo hinh sinh trac hoc (Milestone 2).

Kien truc Abstract Base Class giup cam rut linh hoat giua:
- Baseline Engine: dlib ResNet-34 128-D (hien tai).
- SOTA Engine: MobileFaceNet / ArcFace 512-D ONNX (chay inference CPU sieu toc).
Phuc vu thuc nghiem doi chuan A/B testing trong Chuong 4 Luan van.
"""
from __future__ import annotations

import abc
import logging
import os
from typing import Dict, Optional, Tuple

import numpy as np
from PIL import Image

logger = logging.getLogger("ai-face-service")

# Standard ArcFace 112x112 5-point destination template (InsightFace norm_crop)
ARCFACE_DST_112 = np.array(
    [
        [38.2946, 51.6963],
        [73.5318, 51.5014],
        [56.0252, 71.7366],
        [41.5493, 92.3655],
        [70.7299, 92.2041],
    ],
    dtype=np.float64,
)

DEFAULT_ARCFACE_MODEL_PATH = os.getenv("AI_ARCFACE_MODEL_PATH", "models/arcface_mobilefacenet.onnx")
DEFAULT_ARCFACE_TOLERANCE = float(os.getenv("AI_ARCFACE_TOLERANCE", "0.70"))

_embedder_cache: Dict[tuple[str, float, str], "FaceEmbedder"] = {}


def estimate_similarity_matrix(src_pts: np.ndarray, dst_pts: np.ndarray) -> np.ndarray:
    """Compute 2x3 Umeyama 2D similarity matrix mapping src_pts (5,2) -> dst_pts (5,2)."""
    src = np.asarray(src_pts, dtype=np.float64)
    dst = np.asarray(dst_pts, dtype=np.float64)
    src_mean = src.mean(axis=0)
    dst_mean = dst.mean(axis=0)
    src_centered = src - src_mean
    dst_centered = dst - dst_mean

    src_var = np.mean(np.sum(src_centered ** 2, axis=1))
    if src_var < 1e-8:
        raise ValueError("Degenerate landmarks for similarity alignment")

    cov = (dst_centered.T @ src_centered) / float(src.shape[0])
    u, singular_vals, vt = np.linalg.svd(cov)
    d = np.ones(2, dtype=np.float64)
    if np.linalg.det(cov) < 0:
        d[-1] = -1.0
    rot = u @ np.diag(d) @ vt
    scale = float(np.sum(singular_vals * d) / src_var)
    trans = dst_mean - scale * (rot @ src_mean)

    mat = np.zeros((2, 3), dtype=np.float64)
    mat[:, :2] = scale * rot
    mat[:, 2] = trans
    return mat


def align_face_112(
    image_np: np.ndarray,
    location: Tuple[int, int, int, int],
    landmarks: Optional[np.ndarray] = None,
) -> Image.Image:
    """Align face to 112x112 using 5 landmarks when available, else clamped bbox resize."""
    if landmarks is not None:
        pts = np.asarray(landmarks, dtype=np.float64)
        if pts.shape == (5, 2):
            try:
                fwd = estimate_similarity_matrix(pts, ARCFACE_DST_112)
                fwd_3x3 = np.vstack([fwd, [0.0, 0.0, 1.0]])
                inv = np.linalg.inv(fwd_3x3)
                coeffs = (
                    float(inv[0, 0]), float(inv[0, 1]), float(inv[0, 2]),
                    float(inv[1, 0]), float(inv[1, 1]), float(inv[1, 2]),
                )
                return Image.fromarray(image_np).transform(
                    (112, 112),
                    Image.Transform.AFFINE,
                    coeffs,
                    resample=Image.Resampling.BILINEAR,
                )
            except Exception as exc:
                logger.warning("5-point alignment failed, falling back to bbox crop: %s", exc)

    src_h, src_w = image_np.shape[:2]
    top, right, bottom, left = (int(v) for v in location)
    top = max(0, min(src_h - 1, top))
    left = max(0, min(src_w - 1, left))
    bottom = max(top + 1, min(src_h, bottom))
    right = max(left + 1, min(src_w, right))
    crop = image_np[top:bottom, left:right]
    return Image.fromarray(crop).resize((112, 112), Image.Resampling.BILINEAR)


class FaceEmbedder(abc.ABC):
    """Lop co so truu tuong cho cac bo trich xuat dac trung khuon mat."""

    @abc.abstractmethod
    def embed(
        self,
        image_np: np.ndarray,
        location: Tuple[int, int, int, int],
        landmarks: Optional[np.ndarray] = None,
    ) -> np.ndarray:
        """Trich xuat vector dac trung khuon mat tu anh RGB va toa do Bounding Box.

        Args:
            image_np: Anh mang RGB (uint8) dang ndarray (H, W, 3).
            location: Toa do mat dang (top, right, bottom, left).

        Returns:
            Vector dac trung dang 1D numpy array (128-D hoac 512-D), da L2-normalized.
        """
        pass

    @abc.abstractmethod
    def compute_distance(self, embedding1: np.ndarray, embedding2: np.ndarray) -> float:
        """Tinh khoang cach giua 2 vector dac trung khuon mat.

        Returns:
            Gia tri khoang cach (cang nho cang giong nhau).
        """
        pass

    @abc.abstractmethod
    def get_tolerance(self) -> float:
        """Nguong cat quyet dinh MATCH/MISMATCH mac dinh cua mo hinh."""
        pass

    @abc.abstractmethod
    def get_vector_dimension(self) -> int:
        """Do dai chieu cua vector embedding (128 hoac 512)."""
        pass

    def embed_batch(
        self,
        items: list[Tuple[np.ndarray, Tuple[int, int, int, int], Optional[np.ndarray]]],
    ) -> list[np.ndarray]:
        """Trich xuat nhieu khuon mat; mac dinh fallback tuan tu tung anh."""
        return [self.embed(img, loc, landmarks=lm) for (img, loc, lm) in items]


class DlibEmbedder(FaceEmbedder):
    """Baseline Engine: Su dung mo hinh dlib ResNet-34 sinh vector 128 chieu."""

    def __init__(self, tolerance: float = 0.45):
        import face_recognition
        self._fr = face_recognition
        self._tolerance = tolerance
        logger.info("Initialized DlibEmbedder (128-D, tolerance=%.2f)", self._tolerance)

    def embed(
        self,
        image_np: np.ndarray,
        location: Tuple[int, int, int, int],
        landmarks: Optional[np.ndarray] = None,
    ) -> np.ndarray:
        # face_recognition.face_encodings nhan vao danh sach locations [(top, right, bottom, left)]
        encodings = self._fr.face_encodings(image_np, known_face_locations=[location])
        if not encodings:
            raise ValueError("Khong the trich xuat vector tu vi tri mat da cho")
        return encodings[0]

    def compute_distance(self, embedding1: np.ndarray, embedding2: np.ndarray) -> float:
        # Khoang cach Euclidean theo chuan dlib
        dist = self._fr.face_distance([embedding1], embedding2)[0]
        return float(dist)

    def get_tolerance(self) -> float:
        return self._tolerance

    def get_vector_dimension(self) -> int:
        return 128


class ArcFaceEmbedder(FaceEmbedder):
    """SOTA Engine: Su dung MobileFaceNet / ArcFace ONNX sinh vector 512 chieu."""

    def __init__(
        self,
        model_path: str = DEFAULT_ARCFACE_MODEL_PATH,
        tolerance: float = DEFAULT_ARCFACE_TOLERANCE,
    ):
        self._model_path = model_path
        self._tolerance = tolerance
        self._session = None
        self._input_name = None
        self._output_name = None

        if os.path.exists(self._model_path):
            from liveness import build_onnx_session
            self._session = build_onnx_session(self._model_path)
            self._input_name = self._session.get_inputs()[0].name
            self._output_name = self._session.get_outputs()[0].name
            logger.info("Initialized ArcFaceEmbedder from %s (512-D, tolerance=%.2f)", self._model_path, self._tolerance)
        else:
            logger.warning("ArcFace model not found at %s. ArcFaceEmbedder will fallback or raise on embed().", self._model_path)

    def _preprocess_aligned(
        self,
        image_np: np.ndarray,
        location: Tuple[int, int, int, int],
        landmarks: Optional[np.ndarray] = None,
    ) -> np.ndarray:
        pil_img = align_face_112(image_np, location, landmarks=landmarks)
        img_data = np.asarray(pil_img, dtype=np.float32)
        img_data = (img_data - 127.5) / 127.5
        return np.transpose(img_data, (2, 0, 1))

    def embed(
        self,
        image_np: np.ndarray,
        location: Tuple[int, int, int, int],
        landmarks: Optional[np.ndarray] = None,
    ) -> np.ndarray:
        if self._session is None:
            raise FileNotFoundError(f"Chua nap duoc mo hinh ArcFace tai: {self._model_path}")

        img_data = np.expand_dims(self._preprocess_aligned(image_np, location, landmarks=landmarks), axis=0)
        outputs = self._session.run([self._output_name], {self._input_name: img_data})
        embedding = outputs[0][0].astype(np.float64)

        norm = np.linalg.norm(embedding)
        if norm > 0:
            embedding = embedding / norm

        return embedding

    def embed_batch(
        self,
        items: list[Tuple[np.ndarray, Tuple[int, int, int, int], Optional[np.ndarray]]],
    ) -> list[np.ndarray]:
        if not items:
            return []
        if self._session is None:
            raise FileNotFoundError(f"Chua nap duoc mo hinh ArcFace tai: {self._model_path}")
        if len(items) == 1:
            return [self.embed(items[0][0], items[0][1], landmarks=items[0][2])]

        batch_dim = self._session.get_inputs()[0].shape[0]
        if isinstance(batch_dim, int) and batch_dim == 1:
            return [self.embed(img, loc, landmarks=lm) for (img, loc, lm) in items]

        tensors = np.stack(
            [self._preprocess_aligned(img, loc, landmarks=lm) for (img, loc, lm) in items],
            axis=0,
        ).astype(np.float32)
        outputs = self._session.run([self._output_name], {self._input_name: tensors})[0]
        result: list[np.ndarray] = []
        for row in outputs:
            vec = row.astype(np.float64)
            norm = np.linalg.norm(vec)
            if norm > 0:
                vec = vec / norm
            result.append(vec)
        return result

    def compute_distance(self, embedding1: np.ndarray, embedding2: np.ndarray) -> float:
        # Khoang cach Cosine: d = 1.0 - cos_sim
        cos_sim = float(np.dot(embedding1, embedding2) / (np.linalg.norm(embedding1) * np.linalg.norm(embedding2) + 1e-10))
        # Chuyen doi tuong duong khoang cach Euclidean tren vector da L2 norm: d_sq = 2 * (1 - cos_sim)
        dist = np.clip(1.0 - cos_sim, 0.0, 2.0)
        return float(dist)

    def get_tolerance(self) -> float:
        return self._tolerance

    def get_vector_dimension(self) -> int:
        return 512


def create_embedder(embedder_type: str | None = None, tolerance: float | None = None) -> FaceEmbedder:
    """Factory method khoi tao va cache FaceEmbedder theo bien moi truong hoac tham so."""
    default_type = "arcface" if os.path.exists(DEFAULT_ARCFACE_MODEL_PATH) else "dlib"
    selected_type = (embedder_type or os.getenv("AI_EMBEDDER_TYPE", default_type)).lower().strip()

    if selected_type == "arcface":
        tol = float(tolerance if tolerance is not None else os.getenv("AI_ARCFACE_TOLERANCE", str(DEFAULT_ARCFACE_TOLERANCE)))
        model_path = os.getenv("AI_ARCFACE_MODEL_PATH", DEFAULT_ARCFACE_MODEL_PATH)
        cache_key = ("arcface", tol, model_path)
        cached = _embedder_cache.get(cache_key)
        if cached is not None:
            return cached
        inst = ArcFaceEmbedder(model_path=model_path, tolerance=tol)
        _embedder_cache[cache_key] = inst
        return inst

    tol = float(tolerance if tolerance is not None else os.getenv("AI_FACE_TOLERANCE", "0.45"))
    cache_key = ("dlib", tol, "")
    cached = _embedder_cache.get(cache_key)
    if cached is not None:
        return cached
    inst = DlibEmbedder(tolerance=tol)
    _embedder_cache[cache_key] = inst
    return inst
