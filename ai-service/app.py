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
from PIL import Image, ImageOps, UnidentifiedImageError
from werkzeug.exceptions import RequestEntityTooLarge

from detector import detect_faces, get_scrfd_detector
from liveness import laplacian_variance, occlusion_scores, predict_live
from rf_liveness import predict_rf
from embedder import create_embedder


MAX_IMAGE_BYTES = int(os.getenv("AI_SERVICE_MAX_IMAGE_BYTES", str(4 * 1024 * 1024)))
IS_PRODUCTION = os.getenv("FLASK_ENV", "").lower() == "production"
ALLOW_DEFAULT_KEY = os.getenv("AI_SERVICE_ALLOW_DEFAULT_KEY", "false").lower() == "true"
API_KEY = os.getenv("AI_SERVICE_API_KEY")
if not API_KEY:
    if IS_PRODUCTION and not ALLOW_DEFAULT_KEY:
        raise RuntimeError("AI_SERVICE_API_KEY is required. Set AI_SERVICE_ALLOW_DEFAULT_KEY=true only for local dev.")
    API_KEY = "attendance-local-dev-key"
FACE_TOLERANCE = float(os.getenv("AI_FACE_TOLERANCE", "0.45"))
# Chế độ test verify độc lập (không cần camera/detect): bật qua env AI_TEST_MODE=true.
# CHỈ dùng dev/test — production luôn để false (mặc định) để route test trả 404.
TEST_MODE = os.getenv("AI_TEST_MODE", "false").lower() == "true"
# Ngưỡng che mặt (case C8): tỉ lệ mất texture vùng miệng/mắt so với vùng còn lại.
# 0.60 chốt từ dữ liệu thật 2026-09-12: mặt thường 0.00-0.29, mask thật 0.7991.
OCCLUSION_THRESHOLD = float(os.getenv("AI_OCCLUSION_THRESHOLD", "0.60"))


def _parse_allowed_dimensions(raw: str | None) -> set[int]:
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


ALLOWED_FACE_DIMENSIONS = _parse_allowed_dimensions(os.getenv("AI_FACE_ALLOWED_DIMENSIONS", "128,512"))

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

    image = preprocess_pil_image(Image.open(io.BytesIO(img_data)))
    return np.array(image)


def load_upload_image(file_storage) -> np.ndarray:
    raw_bytes = file_storage.read()
    size_error = validate_image_bytes(raw_bytes)
    if size_error is not None:
        raise ValueError("IMAGE_TOO_LARGE")

    image = preprocess_pil_image(Image.open(io.BytesIO(raw_bytes)))
    return np.array(image)


# Mã lỗi face dùng chung cho mọi route (mục A1/A2 tài liệu edge-cases).
NO_FACE = "NO_FACE"
MULTI_FACE = "MULTI_FACE"
OCCLUDED = "OCCLUDED"


class FaceError(ValueError):
    """Lỗi detect-face có mã máy-đọc-được để backend map message cho đúng."""

    def __init__(self, code: str, message: str, http_status: int = 400):
        super().__init__(message)
        self.code = code
        self.http_status = http_status


def preprocess_pil_image(image: Image.Image) -> Image.Image:
    """Chuẩn hóa ảnh trước detect — BẮT BUỘC dùng chung cho mọi route (mục A3).

    Mọi route detect (extract/verify/...) phải đi qua đây để không lệch domain
    enroll (ảnh upload nét) vs verify (webcam mờ). Hiện làm: xoay EXIF + RGB.
    TODO: thêm check mờ (Laplacian, cần opencv) khi bổ sung dependency.
    """
    return ImageOps.exif_transpose(image).convert("RGB")


def check_occlusion(
    image_np: np.ndarray,
    location,
    tolerate_mouth: bool = False,
    tolerate_eyes: bool = False,
) -> tuple[float, float, bool]:
    """Kiểm tra che mặt trước khi encode (case C8).

    Raise FaceError(OCCLUDED) kèm region + score để backend/FE báo đúng bệnh.
    Chạy TRƯỚC face_encodings để ảnh che không tốn công encode và không sinh
    vector rác lúc enroll.
    Ở verify, một vùng bị che vẫn được thử PAD và so khớp. Nếu cả vùng mắt và
    miệng đều bị che thì không còn đủ vùng quan sát: yêu cầu tháo phụ kiện.
    Enroll mặc định vẫn từ chối vùng bị che. Trả về (mouth_score, eyes_score,
    occluded).
    """
    top, right, bottom, left = location
    if bottom - top < 60 or right - left < 60:
        return 0.0, 0.0, False  # mặt quá nhỏ, heuristic không đáng tin -> bỏ qua
    chip = image_np[top:bottom, left:right]
    gray = (
        chip.astype(np.float32)[:, :, 0] * 0.299
        + chip.astype(np.float32)[:, :, 1] * 0.587
        + chip.astype(np.float32)[:, :, 2] * 0.114
    )
    mouth_score, eyes_score = occlusion_scores(gray)
    logger.info(
        "Occlusion check: mouth_score=%.4f eyes_score=%.4f threshold=%.2f tolerate_mouth=%s tolerate_eyes=%s",
        mouth_score, eyes_score, OCCLUSION_THRESHOLD, tolerate_mouth, tolerate_eyes,
    )
    if (
        tolerate_mouth
        and tolerate_eyes
        and mouth_score >= OCCLUSION_THRESHOLD
        and eyes_score >= OCCLUSION_THRESHOLD
    ):
        raise FaceError(
            OCCLUDED,
            "Not enough visible facial detail. Please remove your mask or glasses and retry",
            400,
        )
    if eyes_score >= OCCLUSION_THRESHOLD and not tolerate_eyes:
        raise FaceError(
            OCCLUDED,
            "Face is occluded (sunglasses/covered eyes). Please remove them and retry",
            400,
        )
    if mouth_score >= OCCLUSION_THRESHOLD:
        if tolerate_mouth:
            return mouth_score, eyes_score, True
        raise FaceError(
            OCCLUDED,
            "Face is occluded (mask/hand over mouth). Please remove it and retry",
            400,
        )
    return mouth_score, eyes_score, bool(
        mouth_score >= OCCLUSION_THRESHOLD or eyes_score >= OCCLUSION_THRESHOLD
    )


def skin_ratio(image_np: np.ndarray) -> float:
    """Tỉ lệ pixel màu da trong ảnh (YCbCr theo Chai & Ngan, numpy thuần).

    Dùng cho nhánh NO_FACE: detector mù nhưng vẫn thấy da người -> nhiều khả năng
    mặt bị che tới mức detector không nhận ra (mask kín) -> gợi ý OCCLUDED
    thay vì báo nhầm NO_FACE.
    """
    rgb = image_np.astype(np.float32)
    r, g, b = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]
    y = 0.299 * r + 0.587 * g + 0.114 * b
    cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b
    cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b
    skin = (y > 80) & (cb >= 77) & (cb <= 127) & (cr >= 133) & (cr <= 173)
    return float(skin.mean())


# Ngưỡng da tối thiểu để nghi là "có người nhưng detector mù" (thấp = nhạy,
# tune dần bằng log; mặt người thật thường chiếm >5% khung khi chụp check-in).
SKIN_HINT_THRESHOLD = float(os.getenv("AI_SKIN_HINT_THRESHOLD", "0.03"))
MAX_DETECTION_WIDTH = int(os.getenv("AI_MAX_DETECTION_WIDTH", "480"))


def detect_face_locations_fast(image_np: np.ndarray, model: str = "hog") -> list[tuple[int, int, int, int]]:
    """Phát hiện khuôn mặt (SCRFD ONNX hoặc fallback dlib HOG qua detector.py)."""
    return [det[0] for det in detect_faces(image_np)]


_DEFAULT_DETECT_LOCATIONS_FN = detect_face_locations_fast


def _detect_faces_and_landmarks(image_np: np.ndarray) -> list[tuple[tuple[int, int, int, int], np.ndarray | None]]:
    """Detect bboxes (+ 5-pt landmarks khi dung SCRFD); van tuong thich mock detect_face_locations_fast."""
    if detect_face_locations_fast is _DEFAULT_DETECT_LOCATIONS_FN:
        return [(loc, lm) for (loc, lm, _score) in detect_faces(image_np)]
    return [(loc, None) for loc in detect_face_locations_fast(image_np)]


def _resolve_embedder_type(known_encoding, requested_type: str | None = None) -> str | None:
    """Tu dong chon ArcFace (512-D) hoac dlib (128-D) theo vector da luu neu client khong chi dinh."""
    if requested_type and str(requested_type).strip():
        return str(requested_type).strip().lower()
    if isinstance(known_encoding, list):
        if len(known_encoding) == 512:
            return "arcface"
        if len(known_encoding) == 128:
            return "dlib"
    return None


def get_single_face_encoding(image_np: np.ndarray, allow_masked: bool = False, embedder_type: str | None = None):
    """Detect + encode, đối xứng cho mọi route.

    0 mặt -> NO_FACE (hoặc OCCLUDED nếu vẫn thấy da người: mask kín tới mức
    detector mù); >1 mặt -> MULTI_FACE; che mặt -> OCCLUDED (case C8).
    allow_masked=True (chỉ enroll): miệng che + mắt rõ thì cho qua, gắn cờ masked.
    Trả về (encoding, (top, right, bottom, left), masked, embedder_used).
    """
    detections = _detect_faces_and_landmarks(image_np)
    if len(detections) == 0:
        ratio = skin_ratio(image_np)
        logger.info("No face detected, skin_ratio=%.4f threshold=%.3f", ratio, SKIN_HINT_THRESHOLD)
        if ratio >= SKIN_HINT_THRESHOLD:
            raise FaceError(
                OCCLUDED,
                "Face may be covered (mask too opaque for detector). Please remove it and retry",
                400,
            )
        raise FaceError(NO_FACE, "No face found", 400)
    if len(detections) > 1:
        raise FaceError(
            MULTI_FACE,
            "Multiple faces found. Please ensure only one face is in frame",
            400,
        )
    face_loc, face_lm = detections[0]
    _, _, masked = check_occlusion(
        image_np,
        face_loc,
        tolerate_mouth=allow_masked,
        tolerate_eyes=allow_masked,
    )
    embedder = create_embedder(embedder_type=embedder_type)
    encoding = embedder.embed(image_np, face_loc, landmarks=face_lm)
    return encoding, face_loc, masked, embedder


@app.route("/api/v1/extract-face", methods=["POST"])
@require_api_key
def extract_face():
    if "image" not in request.files:
        return jsonify({"error": "Missing image file"}), 400

    # allow_masked=true: admin cho phep enroll anh deo mask (tam thoi, vd nhan vien om).
    # Template mask la suy giam (thieu nua mat duoi) -> can enroll lai mat tran sau khi khoi.
    # Verify van reject mask nhu cu (allow_masked mac dinh false).
    allow_masked = str(request.form.get("allow_masked", "")).lower() == "true"
    embedder_type = request.form.get("embedder_type") or None

    try:
        image = load_upload_image(request.files["image"])
    except ValueError:
        return jsonify({"error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
    except UnidentifiedImageError:
        return jsonify({"error": "Invalid image file"}), 400

    try:
        face_encoding, (top, right, bottom, left), masked, embedder = get_single_face_encoding(
            image, allow_masked=allow_masked, embedder_type=embedder_type)
    except FaceError as e:
        return jsonify({"error": e.code, "message": str(e)}), e.http_status
    encoding_list = face_encoding.tolist()
    face_image = image[top:bottom, left:right]

    pil_image = Image.fromarray(face_image)
    buffered = io.BytesIO()
    pil_image.save(buffered, format="JPEG")
    cropped_base64 = base64.b64encode(buffered.getvalue()).decode("utf-8")

    vec_dim = len(encoding_list)
    used_type = "arcface" if vec_dim == 512 else "dlib"
    logger.info("Face encoding extracted (dim=%d embedder=%s masked=%s) for request from %s",
                vec_dim, embedder.__class__.__name__, masked, request.remote_addr)
    return jsonify({
        "status": "success",
        "face_encoding": encoding_list,
        "cropped_face": cropped_base64,
        "masked": masked,
        "embedder_type": used_type,
        "vector_dim": vec_dim,
    })


@app.route("/api/v1/verify-face", methods=["POST"])
@require_api_key
def verify_face():
    data = request.get_json(silent=True)
    if not data or "image_base64" not in data or "known_encoding" not in data:
        return jsonify({"error": "Missing input data"}), 400

    known_encoding = data["known_encoding"]
    if not isinstance(known_encoding, list) or len(known_encoding) not in ALLOWED_FACE_DIMENSIONS:
        return jsonify({"error": "Invalid known face encoding"}), 400

    image_b64 = data["image_base64"]
    if not isinstance(image_b64, str) or not image_b64.strip():
        return jsonify({"error": "Missing input data"}), 400

    resolved_type = _resolve_embedder_type(known_encoding, data.get("embedder_type"))

    try:
        unknown_image = base64_to_image(image_b64)
    except ValueError:
        return jsonify({"error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
    except (binascii.Error, UnidentifiedImageError):
        return jsonify({"error": "Invalid image_base64"}), 400

    try:
        # Verify cho phep khau trang/kinh; enroll van mac dinh yeu cau mat ro.
        unknown_encoding, _, _, embedder = get_single_face_encoding(
            unknown_image, allow_masked=True, embedder_type=resolved_type)
    except FaceError as e:
        return jsonify({"match": False, "error": e.code, "message": str(e)}), e.http_status
    known_encoding_array = np.array(known_encoding, dtype=np.float64)
    distance_val = embedder.compute_distance(known_encoding_array, unknown_encoding)
    tol = embedder.get_tolerance()
    is_match = bool(distance_val <= tol)

    logger.info("Face verification completed: match=%s distance=%.4f (tol=%.2f embedder=%s)",
                is_match, distance_val, tol, embedder.__class__.__name__)
    return jsonify({
        "match": is_match,
        "distance": float(distance_val),
        "message": "Face matched" if is_match else "Face did not match",
    })


@app.route("/api/v1/test/verify-face", methods=["POST"])
@require_api_key
def test_verify_face():
    """Route TEST: tách riêng phần verify, bỏ qua detect/camera.

    Body: {"case": "MATCH|MISMATCH|NO_FACE|MULTI_FACE|OCCLUDED",
           "known_encoding": [...128 số...] (bắt buộc cho MATCH/MISMATCH),
           "test_encoding": [...128 số...] (tùy chọn; không gửi thì tự sinh)}.
    - MATCH: test_encoding = known + nhiễu nhỏ -> distance < tolerance.
    - MISMATCH: vector ngẫu nhiên xa -> distance > tolerance.
    - Các case lỗi: trả đúng shape/body như route thật (400 + error code).
    Chỉ sống khi AI_TEST_MODE=true, ngược lại 404.
    """
    if not TEST_MODE:
        return jsonify({"error": "Not found"}), 404

    data = request.get_json(silent=True) or {}
    case = str(data.get("case", "")).upper()

    if case in (NO_FACE, MULTI_FACE, OCCLUDED):
        messages = {
            NO_FACE: "No face found",
            MULTI_FACE: "Multiple faces found. Please ensure only one face is in frame",
            OCCLUDED: "Face may be covered (test mock). Please remove it and retry",
        }
        logger.info("Test mock case: %s", case)
        return jsonify({"match": False, "error": case, "message": messages[case]}), 400

    if case not in ("MATCH", "MISMATCH"):
        return jsonify({"error": "Invalid case. Use MATCH|MISMATCH|NO_FACE|MULTI_FACE|OCCLUDED"}), 400

    known_encoding = data.get("known_encoding")
    if not isinstance(known_encoding, list) or len(known_encoding) not in ALLOWED_FACE_DIMENSIONS:
        return jsonify({"error": "Invalid known face encoding"}), 400
    known = np.array(known_encoding, dtype=np.float64)
    vec_dim = len(known_encoding)

    test_encoding = data.get("test_encoding")
    if test_encoding is not None:
        if not isinstance(test_encoding, list) or len(test_encoding) != vec_dim:
            return jsonify({"error": "Invalid test encoding"}), 400
        unknown = np.array(test_encoding, dtype=np.float64)
    elif case == "MATCH":
        rng = np.random.default_rng(7)
        unknown = known + rng.normal(0, 0.02, vec_dim)  # nhiễu nhỏ -> khớp
    else:
        rng = np.random.default_rng(13)
        unknown = rng.normal(0, 1.0, vec_dim)  # vector ngẫu nhiên -> lệch xa

    distance_val = face_recognition.face_distance([known], unknown)[0]
    is_match = bool(distance_val <= FACE_TOLERANCE)
    logger.info("Test mock verify: case=%s match=%s distance=%.4f", case, is_match, distance_val)
    return jsonify({
        "match": is_match,
        "distance": float(distance_val),
        "message": "Face matched" if is_match else "Face did not match",
    })


@app.route("/api/v1/liveness", methods=["POST"])
@require_api_key
def liveness():
    """Passive liveness: nguoi that vs anh in / video phat lai (case C4).

    Body: {"image_base64": "..."}. Detect 1 mat (NO_FACE/MULTI_FACE nhu cu),
    roi MiniFASNetV2 cho diem live. Tra {"live": bool, "score": p_live}.
    Enroll KHONG goi route nay (admin upload anh the la hop le).
    """
    data = request.get_json(silent=True)
    if not data or "image_base64" not in data:
        return jsonify({"error": "Missing input data"}), 400

    image_b64 = data["image_base64"]
    if not isinstance(image_b64, str) or not image_b64.strip():
        return jsonify({"error": "Missing input data"}), 400

    try:
        unknown_image = base64_to_image(image_b64)
    except ValueError:
        return jsonify({"error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
    except (binascii.Error, UnidentifiedImageError):
        return jsonify({"error": "Invalid image_base64"}), 400

    locations = detect_face_locations_fast(unknown_image)
    if len(locations) == 0:
        return jsonify({"live": False, "error": NO_FACE, "message": "No face found"}), 400
    if len(locations) > 1:
        return jsonify({
            "live": False,
            "error": MULTI_FACE,
            "message": "Multiple faces found. Please ensure only one face is in frame",
        }), 400

    try:
        result = predict_live(unknown_image, locations[0])
    except FileNotFoundError as e:
        logger.error("Liveness model missing: %s", e)
        return jsonify({"error": "Liveness model not loaded"}), 500

    # RF verdict (chinh, case C4/C6): MiniFASNet lui ve feature + log doi soat.
    # Fail-closed: thieu pkl -> 500 (backend map AI_DOWN, chan check-in).
    try:
        rf = predict_rf(
            np.asarray(unknown_image), locations[0],
            result["score"], result["live"],
        )
    except FileNotFoundError as e:
        logger.error("RF liveness model missing: %s", e)
        return jsonify({"error": "RF liveness model not loaded"}), 500
    result["rf_proba"] = rf["rf_proba"]
    result["rf_live"] = rf["rf_live"]
    result["live"] = rf["rf_live"]
    return jsonify(result)


@app.route("/api/v1/verify", methods=["POST"])
@require_api_key
def verify():
    """Tuyen xac thuc hop nhat Single-Pass (Milestone 2).

    Giai quyet triet de:
    1. Giam 50% call mang: gop /liveness + /verify-face lam 1 luot duy nhat.
    2. Giai ma Base64 va chay Face Detector dlib chi 1 lan, tai su dung Bounding Box.
    3. Sua loi nghich dao C8 vs C4: 0 mat -> check da (skin_ratio) -> OCCLUDED (mask kin).
       1 mat -> check occlusion (kinh/khau trang ho) -> check liveness -> embedding.
    """
    data = request.get_json(silent=True)
    if not data or "image_base64" not in data or "known_encoding" not in data:
        return jsonify({"match": False, "status": "INVALID_INPUT", "error": "Missing input data"}), 400

    known_encoding = data["known_encoding"]
    if not isinstance(known_encoding, list) or len(known_encoding) not in ALLOWED_FACE_DIMENSIONS:
        return jsonify({"match": False, "status": "INVALID_INPUT", "error": "Invalid known face encoding"}), 400

    image_b64 = data["image_base64"]
    if not isinstance(image_b64, str) or not image_b64.strip():
        return jsonify({"match": False, "status": "INVALID_INPUT", "error": "Missing image_base64"}), 400

    embedder_type = _resolve_embedder_type(known_encoding, data.get("embedder_type"))

    try:
        image_np = base64_to_image(image_b64)
    except ValueError:
        return jsonify({"match": False, "status": "IMAGE_TOO_LARGE", "error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
    except (binascii.Error, UnidentifiedImageError):
        return jsonify({"match": False, "status": "INVALID_IMAGE", "error": "Invalid image_base64"}), 400

    # 1. Detect mat 1 lan duy nhat (SCRFD + 5 landmarks hoac dlib fallback)
    detections = _detect_faces_and_landmarks(image_np)

    # 2. Xu ly khi khong thay mat (0 mat): check ty le da xem co bi che mat kin khong
    if len(detections) == 0:
        ratio = skin_ratio(image_np)
        logger.info("Single-pass verify: 0 faces detected, skin_ratio=%.4f threshold=%.3f", ratio, SKIN_HINT_THRESHOLD)
        if ratio >= SKIN_HINT_THRESHOLD:
            return jsonify({
                "match": False,
                "status": OCCLUDED,
                "error": OCCLUDED,
                "message": "Face may be covered (mask too opaque for detector). Please remove it and retry",
            }), 400
        return jsonify({
            "match": False,
            "status": NO_FACE,
            "error": NO_FACE,
            "message": "No face found in image",
        }), 400

    # 3. Xu ly khi co nhieu hon 1 mat
    if len(detections) > 1:
        return jsonify({
            "match": False,
            "status": MULTI_FACE,
            "error": MULTI_FACE,
            "message": "Multiple faces found. Please ensure only one face is in frame",
        }), 400

    face_loc, face_lm = detections[0]

    # 4. Kiem tra che khuat (Texture loss: kinh ram, khau trang ho, tay che)
    try:
        mouth_score, eyes_score, occluded = check_occlusion(
            image_np, face_loc, tolerate_mouth=True, tolerate_eyes=True
        )
    except FaceError as e:
        logger.warning("Single-pass verify: Occlusion detected (%s)", e.code)
        return jsonify({
            "match": False,
            "status": e.code,
            "error": e.code,
            "message": str(e),
        }), e.http_status

    # 5. Kiem tra Passive Liveness (MiniFASNetV2 + Random Forest tren Bounding Box)
    try:
        liveness_raw = predict_live(image_np, face_loc)
        rf_result = predict_rf(
            np.asarray(image_np), face_loc,
            liveness_raw["score"], liveness_raw["live"],
        )
        is_live = bool(rf_result["rf_live"])
        liveness_score = float(rf_result["rf_proba"])
    except FileNotFoundError as e:
        logger.error("Liveness model missing in verify route: %s", e)
        return jsonify({"match": False, "status": "AI_ERROR", "error": "Liveness model not loaded"}), 500
    except Exception as e:
        logger.exception("Unexpected error in liveness stage: %s", e)
        return jsonify({"match": False, "status": "AI_ERROR", "error": str(e)}), 500

    if not is_live:
        logger.warning("Single-pass verify: Spoof suspected! liveness_score=%.4f", liveness_score)
        return jsonify({
            "match": False,
            "status": "SPOOF_SUSPECTED",
            "error": "SPOOF_SUSPECTED",
            "is_real": False,
            "liveness_score": liveness_score,
            "occlusion": {"mouth_score": float(mouth_score), "eyes_score": float(eyes_score), "detected": bool(occluded)},
            "message": "Spoof attack suspected (printed photo or screen replay)",
        }), 200

    # 6. Trich xuat vector khuon mat & So khop khoang cach bang FaceEmbedder
    try:
        embedder = create_embedder(embedder_type=embedder_type)
        expected_dim = embedder.get_vector_dimension()
        if isinstance(expected_dim, int) and expected_dim > 0 and len(known_encoding) != expected_dim:
            return jsonify({
                "match": False,
                "status": "INVALID_INPUT",
                "error": f"Invalid known_encoding length {len(known_encoding)} for embedder {embedder.__class__.__name__} (expected {expected_dim})",
            }), 400
        unknown_vec = embedder.embed(image_np, face_loc, landmarks=face_lm)
        known_vec = np.array(known_encoding, dtype=np.float64)

        distance_val = embedder.compute_distance(known_vec, unknown_vec)
        tol = embedder.get_tolerance()
        is_match = bool(distance_val <= tol)

        logger.info("Single-pass verify: completed match=%s distance=%.4f (tol=%.2f) liveness_score=%.4f embedder=%s",
                    is_match, distance_val, tol, liveness_score, embedder.__class__.__name__)

        if not is_match and occluded:
            return jsonify({
                "match": False,
                "status": OCCLUDED,
                "error": OCCLUDED,
                "distance": float(distance_val),
                "tolerance": float(tol),
                "is_real": True,
                "liveness_score": liveness_score,
                "occlusion": {"mouth_score": float(mouth_score), "eyes_score": float(eyes_score), "detected": True},
                "message": "Face could not be matched while partly covered. Please remove your mask or glasses and retry",
            }), 400

        return jsonify({
            "match": is_match,
            "status": "MATCH" if is_match else "MISMATCH",
            "distance": float(distance_val),
            "tolerance": float(tol),
            "is_real": True,
            "liveness_score": liveness_score,
            "occlusion": {"mouth_score": float(mouth_score), "eyes_score": float(eyes_score), "detected": bool(occluded)},
            "message": "Face matched successfully" if is_match else "Face did not match",
        }), 200

    except Exception as e:
        logger.exception("Error extracting or matching face embedding: %s", e)
        return jsonify({"match": False, "status": "AI_ERROR", "error": str(e)}), 500


@app.route("/api/v1/verify-batch", methods=["POST"])
@require_api_key
def verify_batch():
    """Verify gộp chuỗi frame (1 HTTP = N frames) với 2 tầng + Early Breaker."""
    from verify_pipeline import verify_frames_batch

    data = request.get_json(silent=True) or {}
    frames = data.get("frames")
    known_encoding = data.get("known_encoding")
    if not isinstance(frames, list) or len(frames) == 0 or len(frames) > 5 or known_encoding is None:
        return jsonify({"match": False, "status": "INVALID_INPUT", "error": "Missing frames or known_encoding"}), 400
    if not isinstance(known_encoding, list) or len(known_encoding) not in ALLOWED_FACE_DIMENSIONS:
        return jsonify({"match": False, "status": "INVALID_INPUT", "error": "Invalid known face encoding"}), 400

    decoded_images: list[np.ndarray] = []
    for raw_b64 in frames:
        if not isinstance(raw_b64, str) or not raw_b64.strip():
            return jsonify({"match": False, "status": "INVALID_INPUT", "error": "Empty frame payload"}), 400
        try:
            decoded_images.append(base64_to_image(raw_b64))
        except ValueError:
            return jsonify({"match": False, "status": "IMAGE_TOO_LARGE", "error": f"Image is too large. Max size is {MAX_IMAGE_BYTES} bytes"}), 413
        except (binascii.Error, UnidentifiedImageError):
            return jsonify({"match": False, "status": "INVALID_IMAGE", "error": "Invalid frame image_base64"}), 400

    result = verify_frames_batch(
        decoded_images,
        known_encoding,
        allowed_dims=ALLOWED_FACE_DIMENSIONS,
        embedder_type=data.get("embedder_type"),
        detect_fn=_detect_faces_and_landmarks,
        occlusion_fn=lambda img, loc: check_occlusion(img, loc, tolerate_mouth=True, tolerate_eyes=True),
        liveness_fn=predict_live,
        rf_fn=predict_rf,
        skin_ratio_fn=skin_ratio,
        embedder_factory=lambda et: create_embedder(embedder_type=et),
    )
    status_code = 400 if result.get("status") in (NO_FACE, MULTI_FACE, OCCLUDED, "INVALID_INPUT") else 200
    if result.get("status") == "AI_ERROR":
        status_code = 500
    return jsonify(result), status_code


def warmup_models():
    """Pre-warm tất cả mô hình AI (SCRFD, MiniFASNet, HistGB PAD, ArcFace, dlib) ngay khi worker khởi động."""
    try:
        logger.info("Pre-warming AI models on worker startup...")
        from liveness import get_session
        from rf_liveness import get_bundle

        # 1. Warm SCRFD face detector
        try:
            get_scrfd_detector()
        except Exception as det_err:
            logger.warning("SCRFD detector preload deferred: %s", det_err)

        # 2. Warm MiniFASNet ONNX session
        get_session()

        # 3. Warm PAD liveness bundle
        get_bundle()

        # 4. Warm Embedders (default + legacy dlib for 128-D backwards compatibility)
        embedder = create_embedder()
        try:
            create_embedder("dlib")
        except Exception as dlib_err:
            logger.warning("Legacy dlib embedder preload deferred: %s", dlib_err)

        # 5. Dummy inference để JIT/C runtime nạp toàn bộ weights vào RAM
        dummy_img = np.zeros((160, 160, 3), dtype=np.uint8)
        dummy_loc = (20, 140, 140, 20)
        try:
            detect_faces(dummy_img)
        except Exception:
            pass
        try:
            predict_live(dummy_img, dummy_loc)
        except Exception:
            pass
        try:
            predict_rf(dummy_img, dummy_loc, 0.9, True)
        except Exception:
            pass
        try:
            embedder.embed(dummy_img, dummy_loc)
        except Exception:
            pass
        try:
            import text_embedder
            text_embedder.preload()
        except Exception as te:
            logger.warning("Text embedder preload deferred: %s", te)

        logger.info("AI models pre-warmed successfully. Worker ready to serve requests!")
    except Exception as e:
        logger.warning("Warmup deferred: %s", e)


@app.route("/embed/health", methods=["GET"])
def embed_health():
    import text_embedder
    status = text_embedder.health_status()
    code = 200 if status.get("status") == "UP" else 503
    return jsonify(status), code


@app.route("/embed", methods=["POST"])
def embed_text():
    import text_embedder
    data = request.get_json(silent=True) or {}
    texts = data.get("texts")
    if not isinstance(texts, list) or len(texts) == 0 or len(texts) > 256:
        return jsonify({"error": "texts must be a non-empty list (max 256)"}), 400
    is_query = bool(data.get("is_query", True))
    try:
        vectors, dim, latency_ms = text_embedder.embed_texts(texts, is_query=is_query)
        return jsonify({
            "vectors": vectors,
            "dimension": dim,
            "model": text_embedder.EMBEDDING_MODEL,
            "latency_ms": latency_ms,
        })
    except Exception as exc:
        logger.exception("Text embedding failed: %s", exc)
        return jsonify({"error": str(exc)}), 500


warmup_models()


if __name__ == "__main__":
    port = int(os.getenv("AI_SERVICE_PORT", "5000"))
    app.run(host="0.0.0.0", port=port, debug=False)


