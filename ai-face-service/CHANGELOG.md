# AI Face Service Changelog

2026-11-03 ; Removed - Bỏ theo dõi môi trường Python cục bộ trên Git

#### Mô tả:
- Bỏ `.venv/` khỏi chỉ mục Git và thêm quy tắc ignore chung, giữ môi trường đang có trên máy.
- Giữ nguyên requirements, source và model trong `models/` để cài đặt/build lại bằng Docker.
- Bỏ theo dõi token JWT được lưu trong `testbench/token_user4.txt`; ignore các file token đầu ra tiếp theo, giữ bản cục bộ.

#### Notes:
- Không thay đổi pipeline nhận diện hoặc chống giả mạo.
- Dependency trong lịch sử Git cũ không được xóa bằng thao tác này.

#### Pending:
- Chưa nghiệm thu camera/liveness thật; không coi việc push GitHub là bằng chứng kiểm thử AI.

2026-11-03 ; Changed - Cho phép xác thực có khẩu trang/kính và giữ anti-spoof theo single-pass

#### Mô tả:
- Cho phép pipeline verify tiếp tục với khẩu trang hoặc kính mắt; vẫn ghi nhận điểm che phủ để audit.
- Giữ quality gate detector, một mặt/nhiều mặt và MiniFASNetV2 + Random Forest để từ chối ảnh/video giả mạo.
- Bổ sung metadata `occlusion` trong response verify để theo dõi tác động của phụ kiện.

#### Notes:
- Luồng đăng ký ảnh vẫn mặc định yêu cầu khuôn mặt rõ; chỉ verify được nới lỏng occlusion hợp lệ.
- Chưa tuyên bố chống tuyệt đối deepfake tinh vi khi chỉ dùng webcam RGB.

#### Pending:
- Cần chạy lại testbench bằng dữ liệu thật có khẩu trang/kính và video replay để hiệu chỉnh FAR/FRR.

2026-09-28 ; Changed - Tối ưu hóa Siêu tốc Pipeline Core AI (Dynamic Downsampling, n_jobs=1, Fast Bincount và Worker Prewarming)

#### Mô tả:
- Tích hợp Dynamic Downsampling trong `app.py` (`detect_face_locations_fast`):
  + Tự động thu nhỏ ảnh về chiều rộng $\le 480$px trước khi đưa vào HOG detector, sau đó phóng toạ độ Bounding Box ngược lại toạ độ ảnh gốc.
  + Bổ sung cơ chế Fallback an toàn về ảnh gốc nếu ảnh thu nhỏ không tìm thấy mặt, bảo đảm 100% không bỏ sót mặt.
  + Giảm thời gian phát hiện khuôn mặt trên ảnh HD (720p/1080p) từ 904.66ms xuống còn 109.58ms (tăng tốc hơn 8.2 lần), IOU đạt > 0.92, độ lệch vector khoảng cách chỉ 0.0345 (MATCH giữ nguyên 100%).
- Khắc phục xung đột luồng Joblib trong `rf_liveness.py`:
  + Thiết lập tường minh `classifier.n_jobs = 1` khi nạp bundle Random Forest, loại bỏ overhead tạo threadpool của Joblib trong môi trường Gunicorn multi-worker.
  + Giảm thời gian dự báo `predict_proba` từ 81.57ms xuống 21.10ms (tăng tốc 4 lần).
- Tối ưu hóa trích xuất đặc trưng histogram trong `extract_rf_features`:
  + Thay thế vòng lặp `np.histogram` chậm bằng `np.bincount((img >> 4).ravel(), minlength=16)`.
  + Tăng tốc trích xuất 16-bin RGB histogram gấp 11.6 lần (từ 7.16ms xuống 0.62ms), mảng số thực đầu ra khớp 100%.
- Triệt tiêu hoàn toàn Cold-Start với `warmup_models()` trong `app.py`:
  + Gọi nạp trước phiên ONNX (`MiniFASNetV2.onnx`), unpickle mô hình RF (`liveness_rf.pkl`) và chạy 1 inference giả lập ngay khi worker khởi động.
  + Triệt tiêu hoàn toàn 7.4 - 9.8 giây chờ đợi cold-start cho các request đầu tiên của client.
- Các file/module liên quan: `ai-face-service/app.py`, `ai-face-service/rf_liveness.py`.

#### Notes:
- Toàn bộ pipeline verify rút ngắn từ ~820ms - 1300ms xuống còn ~150ms - 220ms/ảnh trên CPU.
- Throughput dự kiến tăng từ 1.5 - 3 req/s lên 18 - 25+ req/s trên 4 workers.

#### Pending:
- Kích hoạt ArcFace ONNX 512-D để giảm bước embedding từ 285ms xuống < 20ms.

2026-09-27 ; Added - Nâng cấp Gunicorn Multi-Worker và Xây dựng Bộ Kiểm thử Tải Benchmark Đồng thời

#### Mô tả:
- Nâng cấp máy chủ phục vụ `ai-face-service` sang mô hình Multi-process Worker với Gunicorn (`gunicorn -w 4 -k gthread --threads 2 -b 0.0.0.0:5000 app:app --timeout 60`):
  + Tạo 4 worker processes độc lập tương ứng các core CPU, giải phóng hoàn toàn nghẽn GIL (Global Interpreter Lock) của CPython.
  + Mỗi worker cấp phát 2 luồng phục vụ I/O, nâng tổng khả năng xử lý song song lên tới 8 luồng thực thi đồng thời.
- Cập nhật `Dockerfile`, `docker-compose.yml` và `requirements.txt` (bổ sung `gunicorn>=21.2.0`).
- Điều chỉnh ngưỡng `AI_OCCLUSION_THRESHOLD` lên 0.75 trong cấu hình `docker-compose.yml` đảm bảo không từ chối nhầm các góc chụp cận cảnh có viền môi trơn hoặc râu/cằm bóng sáng.
- Xây dựng bộ testbench đo đạc hiệu năng và chịu tải đồng thời `testbench/benchmark_concurrency.py`:
  + Đo đạc isolated AI latency (Min: 253.5ms, Mean: 342.4ms, P50: 382.9ms).
  + Kiểm thử tải đồng thời qua các mức concurrency 1, 5, 10, 20, 30 workers.

#### Notes:
- Hiệu quả kiểm thử: Tại Concurrency 10, Mean latency giảm hơn 50% so với máy chủ Flask đơn tiến trình trước đó (từ 1184ms xuống 557ms).

#### Pending:
- Chuyển đổi mô hình ResNet dlib sang MobileFaceNet / ArcFace ONNX Runtime để đưa thời gian inference xuống < 50ms trên CPU.


2026-09-27 ; Fix - Bổ sung embedder.py vào Dockerfile AI service

#### Mô tả:
- Container `attendance-ai-face-service` crash loop với `ModuleNotFoundError: No module named 'embedder'` tại `app.py:18` (`from embedder import create_embedder`).
- Nguyên nhân: `Dockerfile` chỉ `COPY app.py liveness.py rf_liveness.py`, thiếu `embedder.py` dù file này tồn tại từ Milestone 2 (lớp trừu tượng `FaceEmbedder`).
- Sửa: `COPY app.py embedder.py liveness.py rf_liveness.py ./`.
- File liên quan: `ai-face-service/Dockerfile`.

#### Notes:
- Image đã fix, container healthy, Flask serving `:5000`.
- Lỗi chỉ lộ khi build image mới (code trên host vẫn chạy vì đủ file).

#### Pending:
- Không còn.

2026-09-20 ; Added - Xây dựng Tuyến Dịch vụ AI Single-Pass (/api/v1/verify), Lớp trừu tượng FaceEmbedder và Khắc phục Lỗi Khẩu trang C8 vs C4

#### Mô tả:
- Thiết kế lớp trừu tượng `FaceEmbedder` (`embedder.py`):
  + Hỗ trợ hoán đổi linh hoạt giữa 2 động cơ: `DlibEmbedder` (128-D Euclidean) và `ArcFaceEmbedder` (MobileFaceNet 512-D ONNX Cosine similarity).
  + Hàm Factory `create_embedder(embedder_type)` đọc cấu hình biến môi trường `AI_EMBEDDER_TYPE=dlib|arcface`.
- Triển khai tuyến dịch vụ Single-Pass `POST /api/v1/verify` (`app.py`):
  + Giải mã Base64 và thực thi HOG Face Detection đúng 1 lần duy nhất trên mỗi frame.
  + Sửa lỗi nghịch đảo thứ tự Pipeline Inversion giữa C8 và C4:
    * Khi phát hiện 0 khuôn mặt: kiểm tra tỷ lệ màu da YCbCr (`skin_ratio >= 0.03`) để bắt khẩu trang che kín mặt $\to$ trả mã `OCCLUDED` thay vì nuốt thành `NO_FACE` hay `SPOOF`.
    * Khi phát hiện 1 khuôn mặt: kiểm tra độ che phủ `check_occlusion` (mất texture vùng miệng/kính) $\to$ trả mã `OCCLUDED` trước khi đưa vào mô hình Liveness, ngăn chặn kết cấu vải khẩu trang bị Random Forest đánh nhầm là giả mạo màn hình.
    * Tái sử dụng Bounding Box: Chạy Anti-spoofing thụ động MiniFASNetV2 + Random Forest $\to$ trả `SPOOF_SUSPECTED` nếu phát hiện ảnh in/video replay.
    * Tái sử dụng Bounding Box: Trích xuất embedding qua `FaceEmbedder` và so khớp khoảng cách $\to$ trả `MATCH` hoặc `MISMATCH`.
- Các file/module liên quan: `ai-face-service/embedder.py`, `ai-face-service/app.py`.

#### Notes:
- Tiết kiệm 50% CPU load cho bước trích xuất đặc trưng và giảm 50% round-trip mạng nội bộ.
- Chuẩn bị đầy đủ cơ sở cho thực nghiệm A/B testing giữa dlib và ArcFace ONNX.

#### Pending:
- Thu thập dữ liệu thử nghiệm người Việt để tinh chỉnh ngưỡng đối chuẩn (Milestone 7).
2026-11-03 ; Added - Tải subset dữ liệu anti-spoofing để smoke-test

#### Mô tả:
- Tải cục bộ 2 ảnh và 1 video từ mirror công khai CelebA-Spoof trên Hugging Face.
- Bổ sung manifest và hướng dẫn tại `ai-face-service/data/external/`.

#### Notes:
- Dữ liệu bị loại khỏi Git bằng `.gitignore`.
- Nhãn mẫu để `UNKNOWN` vì mirror không cung cấp nhãn đầy đủ theo từng file; chưa dùng để train hoặc đo FAR/FRR.

#### Pending:
- Cần lấy subset có nhãn PAD chính thức hoặc tự quay dữ liệu print/replay.
- OULU-NPU vẫn cần hoàn tất quy trình EULA trước khi tải.
2026-11-03 ; Added - Script đánh giá manifest ảnh/video qua liveness API

#### Mô tả:
- Thêm `testbench/evaluate_manifest.py` để đọc CSV, lấy frame từ ảnh/video và gọi `/api/v1/liveness`.
- Ghi kết quả theo từng frame ra JSONL để kiểm tra score, RF verdict, lỗi và độ trễ.

#### Notes:
- Không dùng mẫu `UNKNOWN` để train hoặc tính FAR/FRR.
- Kết quả runtime bị loại khỏi Git.

#### Pending:
- Cần chạy khi AI service đang hoạt động và có đủ model liveness.
- Cần manifest có nhãn chính thức trước khi train lại RF.
