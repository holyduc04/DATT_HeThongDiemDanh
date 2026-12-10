"""Standalone RabbitMQ AI verification worker (Single Responsibility).

Consumes light Claim-Check messages from verify.request.q, downloads 3 frames from MinIO,
runs verify_pipeline.verify_frames_batch (2-stage + Early Breaker), publishes results to
verify.result.q, and ACKs only after durable result publish succeeds.
"""
from __future__ import annotations

import io
import json
import logging
import os
import signal
import socket
import sys
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlparse

import numpy as np
from PIL import Image, ImageOps

from detector import detect_faces, get_scrfd_detector
from embedder import FACE_VECTOR_DIMENSION, create_embedder
from liveness import get_session as get_liveness_session
from verify_pipeline import verify_frames_batch

logging.basicConfig(
    level=os.getenv("AI_SERVICE_LOG_LEVEL", "INFO"),
    format="%(asctime)s %(levelname)s [ai-verify-worker] %(message)s",
)
logger = logging.getLogger("ai-verify-worker")

RABBITMQ_HOST = os.getenv("RABBITMQ_HOST", "rabbitmq")
RABBITMQ_PORT = int(os.getenv("RABBITMQ_PORT", "5672"))
RABBITMQ_USER = os.getenv("RABBITMQ_USER", "attendance")
RABBITMQ_PASS = os.getenv("RABBITMQ_PASS", "attendance123")
RABBITMQ_VHOST = os.getenv("RABBITMQ_VHOST", "/")

QUEUE_REQUEST = os.getenv("AI_QUEUE_REQUEST", "verify.request.q")
QUEUE_RESULT = os.getenv("AI_QUEUE_RESULT", "verify.result.q")
QUEUE_DLQ = os.getenv("AI_QUEUE_DLQ", "verify.dlq.q")

MINIO_ENDPOINT = os.getenv("MINIO_ENDPOINT", "http://minio:9000")
MINIO_ACCESS_KEY = os.getenv("MINIO_ACCESS_KEY", "minioadmin")
MINIO_SECRET_KEY = os.getenv("MINIO_SECRET_KEY", "minioadmin")
MINIO_BUCKET = os.getenv("MINIO_BUCKET_NAME", "attendance")

WORKER_ID = os.getenv("AI_WORKER_ID", socket.gethostname())
_running = True


def _stop_handler(_signum, _frame):
    global _running
    _running = False


def _build_minio_client():
    from minio import Minio

    parsed = urlparse(MINIO_ENDPOINT)
    endpoint = parsed.netloc or parsed.path
    secure = parsed.scheme.lower() == "https"
    return Minio(
        endpoint,
        access_key=MINIO_ACCESS_KEY,
        secret_key=MINIO_SECRET_KEY,
        secure=secure,
    )


def _download_frame_rgb(minio_client, object_key: str) -> np.ndarray:
    response = minio_client.get_object(MINIO_BUCKET, object_key)
    try:
        raw = response.read()
    finally:
        response.close()
        response.release_conn()
    img = ImageOps.exif_transpose(Image.open(io.BytesIO(raw))).convert("RGB")
    return np.array(img)


def _warmup_face_models() -> None:
    logger.info("Pre-warming Face AI models for worker %s...", WORKER_ID)
    get_scrfd_detector()
    get_liveness_session()
    default_emb = create_embedder()
    dummy = np.zeros((160, 160, 3), dtype=np.uint8)
    try:
        detect_faces(dummy)
    except Exception:
        pass
    try:
        default_emb.embed(dummy, (20, 140, 140, 20))
    except Exception:
        pass
    logger.info("Worker %s ready (face_vector_dimension=%s)", WORKER_ID, FACE_VECTOR_DIMENSION)


def process_request_payload(payload: dict, minio_client, queued_at_ms: int | None = None) -> dict:
    """Xử lý 1 job verify bất đồng bộ (tách khỏi pika để unit test dễ dàng)."""
    t0 = time.perf_counter()
    worker_started_epoch_ms = int(time.time() * 1000)
    job_uuid = payload.get("jobUuid")
    req_msg_id = payload.get("messageId")
    frame_keys = payload.get("frameKeys") or []
    known_encoding = payload.get("knownEncoding") or []
    queue_wait_ms = max(0, worker_started_epoch_ms - queued_at_ms) if queued_at_ms else None

    if not isinstance(known_encoding, list) or len(known_encoding) != FACE_VECTOR_DIMENSION:
        return {
            "messageId": str(uuid.uuid4()),
            "requestMessageId": req_msg_id,
            "jobUuid": job_uuid,
            "workerId": WORKER_ID,
            "resultCode": "INVALID_INPUT",
            "bestFrameKey": None,
            "minRfProba": None,
            "distance": None,
            "tolerance": None,
            "embedderType": "arcface",
            "processedMs": int((time.perf_counter() - t0) * 1000),
            "perFrame": [],
            "errorMessage": "Invalid known face encoding; expected 512-D ArcFace",
        }

    download_started = time.perf_counter()

    if not job_uuid or not isinstance(frame_keys, list) or len(frame_keys) == 0:
        return {
            "messageId": str(uuid.uuid4()),
            "requestMessageId": req_msg_id,
            "jobUuid": job_uuid,
            "workerId": WORKER_ID,
            "resultCode": "INVALID_INPUT",
            "bestFrameKey": None,
            "minRfProba": None,
            "distance": None,
            "tolerance": None,
            "embedderType": "arcface",
            "processedMs": int((time.perf_counter() - t0) * 1000),
            "perFrame": [],
            "errorMessage": "Missing jobUuid or frameKeys",
        }

    if len(frame_keys) > 1:
        with ThreadPoolExecutor(max_workers=min(3, len(frame_keys))) as pool:
            images = list(pool.map(lambda key: _download_frame_rgb(minio_client, key), frame_keys))
    else:
        images = [_download_frame_rgb(minio_client, key) for key in frame_keys]
    frame_download_ms = int((time.perf_counter() - download_started) * 1000)
    verify_started = time.perf_counter()
    outcome = verify_frames_batch(
        images,
        known_encoding,
        job_uuid=job_uuid,
    )
    verify_pipeline_ms = int((time.perf_counter() - verify_started) * 1000)

    best_idx = outcome.get("best_frame_index")
    best_key = frame_keys[best_idx] if isinstance(best_idx, int) and 0 <= best_idx < len(frame_keys) else None
    raw_status = outcome.get("status", "AI_ERROR")
    result_code = "SPOOF" if raw_status in ("SPOOF", "SPOOF_SUSPECTED") else raw_status

    result = {
        "messageId": str(uuid.uuid4()),
        "requestMessageId": req_msg_id,
        "jobUuid": job_uuid,
        "workerId": WORKER_ID,
        "resultCode": result_code,
        "bestFrameKey": best_key,
        "minRfProba": outcome.get("min_rf_proba"),
        "distance": outcome.get("distance"),
        "tolerance": outcome.get("tolerance"),
        "embedderType": outcome.get("embedder_type"),
        "earlyBreak": bool(outcome.get("early_break")),
        "earlyBreakReason": outcome.get("early_break_reason"),
        "processedMs": int((time.perf_counter() - t0) * 1000),
        "perFrame": outcome.get("per_frame") or [],
        "errorMessage": None if result_code == "MATCH" else outcome.get("message") or outcome.get("error"),
    }
    logger.info(
        "[PIPELINE_TIMING] job=%s stage=worker queue_wait_ms=%s frame_download_ms=%s "
        "verify_pipeline_ms=%s worker_total_ms=%s frame_count=%d result=%s",
        job_uuid, queue_wait_ms, frame_download_ms, verify_pipeline_ms, result["processedMs"], len(frame_keys), result_code,
    )
    return result


def _declare_queues(channel) -> None:
    channel.queue_declare(queue=QUEUE_DLQ, durable=True)
    channel.queue_declare(
        queue=QUEUE_REQUEST,
        durable=True,
        arguments={
            "x-dead-letter-exchange": "",
            "x-dead-letter-routing-key": QUEUE_DLQ,
        },
    )
    channel.queue_declare(queue=QUEUE_RESULT, durable=True)


def run_worker() -> None:
    import pika

    signal.signal(signal.SIGTERM, _stop_handler)
    signal.signal(signal.SIGINT, _stop_handler)

    _warmup_face_models()
    minio_client = _build_minio_client()

    credentials = pika.PlainCredentials(RABBITMQ_USER, RABBITMQ_PASS)
    params = pika.ConnectionParameters(
        host=RABBITMQ_HOST,
        port=RABBITMQ_PORT,
        virtual_host=RABBITMQ_VHOST,
        credentials=credentials,
        heartbeat=60,
        blocked_connection_timeout=300,
    )

    while _running:
        connection = None
        try:
            connection = pika.BlockingConnection(params)
            channel = connection.channel()
            _declare_queues(channel)
            channel.basic_qos(prefetch_count=1)
            logger.info("Connected to RabbitMQ %s:%d queue=%s", RABBITMQ_HOST, RABBITMQ_PORT, QUEUE_REQUEST)

            def on_message(ch, method, properties, body):
                callback_started = time.perf_counter()
                job_uuid = None
                try:
                    payload = json.loads(body.decode("utf-8"))
                    job_uuid = payload.get("jobUuid")
                    request_headers = properties.headers or {}
                    result = process_request_payload(payload, minio_client, request_headers.get("x-published-at-ms"))
                    result_publish_started = time.perf_counter()
                    ch.basic_publish(
                        exchange="",
                        routing_key=QUEUE_RESULT,
                        body=json.dumps(result, ensure_ascii=False).encode("utf-8"),
                        properties=pika.BasicProperties(
                            delivery_mode=2,
                            content_type="application/json",
                            correlation_id=str(job_uuid or ""),
                            message_id=result["messageId"],
                            timestamp=int(time.time()),
                            headers={"x-published-at-ms": int(time.time() * 1000)},
                        ),
                    )
                    result_publish_ms = int((time.perf_counter() - result_publish_started) * 1000)
                    ch.basic_ack(delivery_tag=method.delivery_tag)
                    logger.info(
                        "[PIPELINE_TIMING] job=%s stage=worker_delivery result_publish_ms=%d callback_total_ms=%d",
                        job_uuid, result_publish_ms, int((time.perf_counter() - callback_started) * 1000),
                    )
                    logger.info(
                        "Processed job=%s result=%s ms=%s early_break=%s",
                        job_uuid, result.get("resultCode"), result.get("processedMs"), result.get("earlyBreakReason"),
                    )
                except Exception as exc:
                    logger.exception("Fatal worker failure on job=%s; routing to DLQ: %s", job_uuid, exc)
                    ch.basic_nack(delivery_tag=method.delivery_tag, requeue=False)

            channel.basic_consume(queue=QUEUE_REQUEST, on_message_callback=on_message, auto_ack=False)
            while _running and connection.is_open:
                connection.process_data_events(time_limit=1.0)
        except Exception as conn_err:
            logger.warning("RabbitMQ connection loop interrupted: %s", conn_err)
            if _running:
                time.sleep(3)
        finally:
            if connection is not None and connection.is_open:
                try:
                    connection.close()
                except Exception:
                    pass


if __name__ == "__main__":
    run_worker()
