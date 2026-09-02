from __future__ import annotations

import base64
import binascii
import io
import logging
import os
from functools import wraps

import face_recognition
import numpy as np
from flask import Flask, jsonify, request
from PIL import Image, UnidentifiedImageError
from werkzeug.exceptions import RequestEntityTooLarge


MAX_IMAGE_BYTES = int(os.getenv("AI_SERVICE_MAX_IMAGE_BYTES", str(4 * 1024 * 1024)))
IS_PRODUCTION = os.getenv("FLASK_ENV", "").lower() == "production"
ALLOW_DEFAULT_KEY = os.getenv("AI_SERVICE_ALLOW_DEFAULT_KEY", "false").lower() == "true"
API_KEY = os.getenv("AI_SERVICE_API_KEY")
if not API_KEY:
    if IS_PRODUCTION and not ALLOW_DEFAULT_KEY:
        raise RuntimeError("AI_SERVICE_API_KEY is required. Set AI_SERVICE_ALLOW_DEFAULT_KEY=true only for local dev.")
    API_KEY = "attendance-local-dev-key"
FACE_TOLERANCE = float(os.getenv("AI_FACE_TOLERANCE", "0.45"))

logging.basicConfig(
    level=os.getenv("AI_SERVICE_LOG_LEVEL", "INFO"),
    format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
)
logger = logging.getLogger("ai-face-service")

if API_KEY == "attendance-local-dev-key":
    logger.warning("Using default local AI API key. Set AI_SERVICE_API_KEY in production.")

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = MAX_IMAGE_BYTES


def require_api_key(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        provided_key = request.headers.get("X-API-Key", "")
        if provided_key != API_KEY:
            logger.warning("Unauthorized request from %s to %s", request.remote_addr, request.path)
            return jsonify({"error": "Unauthorized"}), 401
        return fn(*args, **kwargs)

    return wrapper


@app.errorhandler(RequestEntityTooLarge)
def handle_large_request(error):
    return jsonify({"error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413


@app.errorhandler(Exception)
def handle_unexpected_error(error):
    logger.exception("Unhandled error")
    return jsonify({"error": "Internal AI service error"}), 500


@app.route("/", methods=["GET"])
def home():
    return jsonify({"status": "ok", "service": "ai-face-service"})


def validate_image_bytes(raw_bytes: bytes):
    if len(raw_bytes) > MAX_IMAGE_BYTES:
        return jsonify({"error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
    return None


def base64_to_image(base64_string: str) -> np.ndarray:
    if "," in base64_string:
        base64_string = base64_string.split(",", 1)[1]

    img_data = base64.b64decode(base64_string, validate=True)
    size_error = validate_image_bytes(img_data)
    if size_error is not None:
        raise ValueError("IMAGE_TOO_LARGE")

    image = Image.open(io.BytesIO(img_data)).convert("RGB")
    return np.array(image)


def load_upload_image(file_storage) -> np.ndarray:
    raw_bytes = file_storage.read()
    size_error = validate_image_bytes(raw_bytes)
    if size_error is not None:
        raise ValueError("IMAGE_TOO_LARGE")

    image = Image.open(io.BytesIO(raw_bytes)).convert("RGB")
    return np.array(image)


@app.route("/api/v1/extract-face", methods=["POST"])
@require_api_key
def extract_face():
    if "image" not in request.files:
        return jsonify({"error": "Missing image file"}), 400

    try:
        image = load_upload_image(request.files["image"])
    except ValueError:
        return jsonify({"error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
    except UnidentifiedImageError:
        return jsonify({"error": "Invalid image file"}), 400

    face_locations = face_recognition.face_locations(image)
    if len(face_locations) == 0:
        return jsonify({"error": "No face found"}), 400
    if len(face_locations) > 1:
        return jsonify({"error": "Multiple faces found. Please upload one clear face"}), 400

    face_encodings = face_recognition.face_encodings(image, face_locations)
    encoding_list = face_encodings[0].tolist()

    top, right, bottom, left = face_locations[0]
    face_image = image[top:bottom, left:right]

    pil_image = Image.fromarray(face_image)
    buffered = io.BytesIO()
    pil_image.save(buffered, format="JPEG")
    cropped_base64 = base64.b64encode(buffered.getvalue()).decode("utf-8")

    logger.info("Face encoding extracted for request from %s", request.remote_addr)
    return jsonify({
        "status": "success",
        "face_encoding": encoding_list,
        "cropped_face": cropped_base64,
    })


@app.route("/api/v1/verify-face", methods=["POST"])
@require_api_key
def verify_face():
    data = request.get_json(silent=True)
    if not data or "image_base64" not in data or "known_encoding" not in data:
        return jsonify({"error": "Missing input data"}), 400

    known_encoding = data["known_encoding"]
    if not isinstance(known_encoding, list) or len(known_encoding) != 128:
        return jsonify({"error": "Invalid known face encoding"}), 400

    try:
        unknown_image = base64_to_image(data["image_base64"])
    except ValueError:
        return jsonify({"error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
    except (binascii.Error, UnidentifiedImageError):
        return jsonify({"error": "Invalid image_base64"}), 400

    unknown_locations = face_recognition.face_locations(unknown_image)
    if len(unknown_locations) == 0:
        return jsonify({"match": False, "message": "No face found"}), 400

    unknown_encoding = face_recognition.face_encodings(unknown_image, unknown_locations)[0]
    known_encoding_array = np.array(known_encoding)
    distance_val = face_recognition.face_distance([known_encoding_array], unknown_encoding)[0]
    is_match = bool(distance_val <= FACE_TOLERANCE)

    logger.info("Face verification completed: match=%s distance=%.4f", is_match, distance_val)
    return jsonify({
        "match": is_match,
        "distance": float(distance_val),
        "message": "Face matched" if is_match else "Face did not match",
    })


if __name__ == "__main__":
    port = int(os.getenv("AI_SERVICE_PORT", "5000"))
    app.run(host="0.0.0.0", port=port, debug=False)
