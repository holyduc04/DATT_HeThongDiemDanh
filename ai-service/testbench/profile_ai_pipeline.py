import time
import json
import base64
import numpy as np
from PIL import Image
import io
import sys
import os

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from app import base64_to_image, check_occlusion, skin_ratio
from liveness import predict_live
from rf_liveness import predict_rf
from embedder import create_embedder
import face_recognition

with open("testbench/test_user4_avatar.jpg", "rb") as f:
    img_bytes = f.read()
    b64_str = base64.b64encode(img_bytes).decode("utf-8")

with open("testbench/user4_encoding.json", "r", encoding="utf-8") as f:
    known_encoding = json.load(f)

print("=== PROFILING AI PIPELINE STEP BY STEP ===")

# 1. Base64 decode
t0 = time.perf_counter()
img_np = base64_to_image(b64_str)
t1 = time.perf_counter()
print(f"1. Base64 Decode & PIL Load: {(t1 - t0)*1000:.2f} ms | Shape: {img_np.shape}")

# 2. Face Detection (dlib HOG on original resolution)
t0 = time.perf_counter()
locations = face_recognition.face_locations(img_np, model="hog")
t1 = time.perf_counter()
print(f"2. Face Detection (Original {img_np.shape[1]}x{img_np.shape[0]}): {(t1 - t0)*1000:.2f} ms | Found: {len(locations)} face(s)")

# 2b. Face Detection with Downsampling (e.g. 50% scale or fixed 480px width)
h, w = img_np.shape[:2]
target_w = 480
if w > target_w:
    scale = target_w / w
    new_h = int(h * scale)
    t0 = time.perf_counter()
    small_img = np.array(Image.fromarray(img_np).resize((target_w, new_h), Image.Resampling.BILINEAR))
    small_locations = face_recognition.face_locations(small_img, model="hog")
    # scale back locations
    if small_locations:
        scaled_loc = (
            int(small_locations[0][0] / scale),
            int(small_locations[0][1] / scale),
            int(small_locations[0][2] / scale),
            int(small_locations[0][3] / scale)
        )
    t1 = time.perf_counter()
    print(f"2b. Face Detection with Downsampling (to {target_w}x{new_h}): {(t1 - t0)*1000:.2f} ms | Scaled Loc: {scaled_loc if small_locations else None}")

face_loc = locations[0]

# 3. Occlusion Check
t0 = time.perf_counter()
m_score, e_score, _ = check_occlusion(img_np, face_loc, tolerate_mouth=False)
t1 = time.perf_counter()
print(f"3. Occlusion Check: {(t1 - t0)*1000:.2f} ms | Mouth={m_score:.4f}, Eyes={e_score:.4f}")

# 4. MiniFASNetV2 Liveness ONNX
t0 = time.perf_counter()
live_res = predict_live(img_np, face_loc)
t1 = time.perf_counter()
print(f"4. MiniFASNetV2 ONNX Inference: {(t1 - t0)*1000:.2f} ms | Score={live_res['score']:.4f}")

# 5. Random Forest Liveness
t0 = time.perf_counter()
rf_res = predict_rf(img_np, face_loc, live_res['score'], live_res['live'])
t1 = time.perf_counter()
print(f"5. Random Forest Liveness: {(t1 - t0)*1000:.2f} ms | Proba={rf_res['rf_proba']:.4f}")

# 6. Dlib ResNet-34 Face Embedding
embedder = create_embedder("dlib")
t0 = time.perf_counter()
vec = embedder.embed(img_np, face_loc)
t1 = time.perf_counter()
print(f"6. Dlib ResNet-34 Embedding (128-D): {(t1 - t0)*1000:.2f} ms")

# 7. Distance Computation
known_vec = np.array(known_encoding, dtype=np.float64)
t0 = time.perf_counter()
dist = embedder.compute_distance(known_vec, vec)
t1 = time.perf_counter()
print(f"7. Vector Distance Computation: {(t1 - t0)*1000:.4f} ms | Distance: {dist:.4f}")
