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
from typing import List, Tuple, Union

import numpy as np

logger = logging.getLogger("ai-face-service")


class FaceEmbedder(abc.ABC):
    """Lop co so truu tuong cho cac bo trich xuat dac trung khuon mat."""

    @abc.abstractmethod
    def embed(self, image_np: np.ndarray, location: Tuple[int, int, int, int]) -> np.ndarray:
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


class DlibEmbedder(FaceEmbedder):
    """Baseline Engine: Su dung mo hinh dlib ResNet-34 sinh vector 128 chieu."""

    def __init__(self, tolerance: float = 0.45):
        import face_recognition
        self._fr = face_recognition
        self._tolerance = tolerance
        logger.info("Initialized DlibEmbedder (128-D, tolerance=%.2f)", self._tolerance)

    def embed(self, image_np: np.ndarray, location: Tuple[int, int, int, int]) -> np.ndarray:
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

    def __init__(self, model_path: str = "models/arcface_mobilefacenet.onnx", tolerance: float = 0.40):
        self._model_path = model_path
        self._tolerance = tolerance
        self._session = None
        self._input_name = None
        self._output_name = None

        if os.path.exists(self._model_path):
            import onnxruntime as ort
            self._session = ort.InferenceSession(self._model_path, providers=["CPUExecutionProvider"])
            self._input_name = self._session.get_inputs()[0].name
            self._output_name = self._session.get_outputs()[0].name
            logger.info("Initialized ArcFaceEmbedder from %s (512-D, tolerance=%.2f)", self._model_path, self._tolerance)
        else:
            logger.warning("ArcFace model not found at %s. ArcFaceEmbedder will fallback or raise on embed().", self._model_path)

    def embed(self, image_np: np.ndarray, location: Tuple[int, int, int, int]) -> np.ndarray:
        if self._session is None:
            raise FileNotFoundError(f"Chua nap duoc mo hinh ArcFace tai: {self._model_path}")

        top, right, bottom, left = location
        # Crop khuon mat va resize ve 112x112 chuan ArcFace
        from PIL import Image
        crop = image_np[top:bottom, left:right]
        pil_img = Image.fromarray(crop).resize((112, 112))
        
        # Preprocess chuan ArcFace: (X - 127.5) / 128.0, transpose ve NCHW
        img_data = np.array(pil_img).astype(np.float32)
        img_data = (img_data - 127.5) / 128.0
        img_data = np.transpose(img_data, (2, 0, 1))  # HWC -> CHW
        img_data = np.expand_dims(img_data, axis=0)   # CHW -> NCHW

        # Inference qua ONNX Runtime
        outputs = self._session.run([self._output_name], {self._input_name: img_data})
        embedding = outputs[0][0]

        # L2-normalization
        norm = np.linalg.norm(embedding)
        if norm > 0:
            embedding = embedding / norm

        return embedding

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
    """Factory method khoi tao FaceEmbedder phu hop theo bien moi truong hoac tham so."""
    selected_type = (embedder_type or os.getenv("AI_EMBEDDER_TYPE", "dlib")).lower().strip()
    
    if selected_type == "arcface":
        tol = tolerance if tolerance is not None else float(os.getenv("AI_ARCFACE_TOLERANCE", "0.40"))
        model_path = os.getenv("AI_ARCFACE_MODEL_PATH", "models/arcface_mobilefacenet.onnx")
        return ArcFaceEmbedder(model_path=model_path, tolerance=tol)
    else:
        tol = tolerance if tolerance is not None else float(os.getenv("AI_FACE_TOLERANCE", "0.45"))
        return DlibEmbedder(tolerance=tol)
