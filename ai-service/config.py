"""
Tập trung Static Config (đọc từ config.json) và Constants cố định của ai-service.
Chỉ các Secrets / Credentials (API key, mật khẩu RabbitMQ/MinIO) mới đọc từ biến môi trường (.env).
"""

import json
import os
from pathlib import Path

_CONFIG_PATH = Path(__file__).resolve().parent / "config.json"


def _load_static_config() -> dict:
    if _CONFIG_PATH.exists():
        with _CONFIG_PATH.open("r", encoding="utf-8") as f:
            return json.load(f)
    return {}


_STATIC = _load_static_config()


def _cfg(key: str, default, env_override: str | None = None, cast=None):
    val = _STATIC.get(key, default)
    if env_override:
        env_val = os.getenv(env_override)
        if env_val is not None and env_val != "":
            val = env_val
    return cast(val) if cast is not None else val


# --- Constants (Hằng số hợp đồng hệ thống — không thay đổi qua .env vận hành) ---
DETECTOR_TYPE: str = os.getenv("AI_DETECTOR_TYPE", "scrfd").lower().strip()
DETECTOR_INPUT_SIZE: int = int(os.getenv("AI_DETECTOR_INPUT_SIZE", "320"))
MAX_IMAGE_BYTES: int = 4 * 1024 * 1024
LOCAL_EMBEDDING_MODEL: str = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
QUEUE_REQUEST: str = "verify.request.q"
QUEUE_RESULT: str = "verify.result.q"
QUEUE_DLQ: str = "verify.dlq.q"
MINIO_BUCKET_NAME: str = "attendance"

# --- Static Config (Đọc từ ai-service/config.json, hỗ trợ env override cho unit test) ---
ONNX_INTRA_THREADS: int = _cfg("onnx_intra_threads", 2, "AI_ONNX_INTRA_THREADS", int)
ONNX_INTER_THREADS: int = _cfg("onnx_inter_threads", 1, "AI_ONNX_INTER_THREADS", int)
LOG_LEVEL: str = _cfg("log_level", "INFO", "AI_SERVICE_LOG_LEVEL", str)
ARCFACE_TOLERANCE: float = _cfg("arcface_tolerance", 0.70, "AI_ARCFACE_TOLERANCE", float)
LIVENESS_THRESHOLD: float = _cfg("liveness_threshold", 0.5, "LIVENESS_THRESHOLD", float)
RF_LIVENESS_THRESHOLD: float = _cfg("rf_liveness_threshold", 0.70, "RF_LIVENESS_THRESHOLD", float)
OCCLUSION_THRESHOLD: float = _cfg("occlusion_threshold", 0.75, "AI_OCCLUSION_THRESHOLD", float)
