import os
import time
import logging
import threading
from typing import List, Tuple

import config as ai_config

logger = logging.getLogger(__name__)

EMBEDDING_MODEL = ai_config.LOCAL_EMBEDDING_MODEL
CACHE_DIR = os.getenv("FASTEMBED_CACHE_PATH", "/app/model-cache")
EMBEDDING_THREADS = max(1, int(os.getenv("AI_EMBEDDING_THREADS", "1")))

_lock = threading.Lock()
_model = None
_dimension = 384
_init_error = None


def _ensure_model():
    global _model, _dimension, _init_error
    if _model is not None:
        return _model
    with _lock:
        if _model is not None:
            return _model
        try:
            from fastembed import TextEmbedding

            t0 = time.perf_counter()
            logger.info(
                "Loading ONNX text embedding model '%s' (cache=%s, threads=%d)...",
                EMBEDDING_MODEL,
                CACHE_DIR,
                EMBEDDING_THREADS,
            )
            inst = TextEmbedding(
                model_name=EMBEDDING_MODEL,
                cache_dir=CACHE_DIR,
                threads=EMBEDDING_THREADS,
                providers=["CPUExecutionProvider"],
            )
            # Chạy 2 lượt warmup nhỏ ngay trong chính worker process để JIT/allocator sẵn sàng
            sample = next(inst.embed(["warmup query"]))
            _dimension = len(sample)
            _model = inst
            _init_error = None
            logger.info(
                "Text embedding model '%s' ready (dim=%d, threads=%d) in %.1fms",
                EMBEDDING_MODEL,
                _dimension,
                EMBEDDING_THREADS,
                (time.perf_counter() - t0) * 1000,
            )
            return _model
        except Exception as exc:
            _init_error = str(exc)
            logger.exception("Failed to load text embedding model '%s': %s", EMBEDDING_MODEL, exc)
            raise


def preload():
    """Preload & warm text embedding model inside the serving worker process (không dùng --preload fork)."""
    try:
        _ensure_model()
    except Exception:
        pass


def health_status() -> dict:
    try:
        _ensure_model()
        return {
            "status": "UP",
            "model": EMBEDDING_MODEL,
            "dimension": _dimension,
        }
    except Exception as exc:
        return {
            "status": "DOWN",
            "model": EMBEDDING_MODEL,
            "error": str(exc),
        }


def embed_texts(texts: List[str], is_query: bool = True) -> Tuple[List[List[float]], int, float]:
    model = _ensure_model()
    t0 = time.perf_counter()
    cleaned = [t if isinstance(t, str) else "" for t in texts]
    vectors = [vec.tolist() for vec in model.embed(cleaned)]
    latency_ms = round((time.perf_counter() - t0) * 1000, 2)
    return vectors, _dimension, latency_ms
