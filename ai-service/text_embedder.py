import os
import time
import logging
import threading
from typing import List, Tuple

logger = logging.getLogger(__name__)

EMBEDDING_MODEL = os.getenv(
    "LOCAL_EMBEDDING_MODEL",
    "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2",
)
CACHE_DIR = os.getenv("FASTEMBED_CACHE_PATH", "/app/model-cache")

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
            logger.info("Loading ONNX text embedding model '%s' (cache=%s)...", EMBEDDING_MODEL, CACHE_DIR)
            inst = TextEmbedding(model_name=EMBEDDING_MODEL, cache_dir=CACHE_DIR)
            sample = next(inst.embed(["warmup"]))
            _dimension = len(sample)
            _model = inst
            _init_error = None
            logger.info(
                "Text embedding model '%s' ready (dim=%d) in %.1fms",
                EMBEDDING_MODEL,
                _dimension,
                (time.perf_counter() - t0) * 1000,
            )
            return _model
        except Exception as exc:
            _init_error = str(exc)
            logger.exception("Failed to load text embedding model '%s': %s", EMBEDDING_MODEL, exc)
            raise


def preload():
    """Preload model on Gunicorn master (--preload) so workers share warm model cache."""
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
