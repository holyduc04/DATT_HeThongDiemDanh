# Chương III. Công nghệ sử dụng trong hệ thống

Thư mục lưu nội dung biên soạn **Chương III** theo [Dàn ý báo cáo](../dan-y-bao-cao.md).

## Tài liệu

- [chuong-3-cong-nghe-su-dung.md](chuong-3-cong-nghe-su-dung.md) — Toàn văn Chương III (`3.1` – `3.4`, `Bảng 3.1 – 3.2` và Kết luận chương).

## Cấu trúc nội dung

1. **3.1 Ngôn ngữ lập trình:** Java (`21` LTS & Spring Boot `3.2.5`), JavaScript/TypeScript (React `19.2.8`, Vite `8.3.0`, Ant Design `6.6.4`, Tailwind CSS `4.3.3`, Chart.js, Leaflet, STOMP/SockJS, WebRTC/Geolocation API), Python (`3.11`, Flask `3.0.0`, Gunicorn, Pika `1.3.2`) và đóng gói triển khai qua Docker & Docker Compose.
2. **3.2 Cơ sở dữ liệu:** MySQL `8.0` (InnoDB ACID + `JSON` + Flyway), lưu trữ đối tượng MinIO (chuẩn S3, tùy chọn Cloudinary) và hàng đợi thông điệp RabbitMQ `3.13`.
3. **3.3 Công nghệ nhận diện khuôn mặt:** ONNX Runtime (CPU), `SCRFD-500M` (kèm `dlib` HOG dự phòng), `ArcFace MobileFaceNet` 512-D, chống giả mạo thụ động 2 lớp (`MiniFASNetV2` + `scikit-learn 1.9.1 HistGradientBoostingClassifier`), NumPy & Pillow (`Bảng 3.1`).
4. **3.4 Công nghệ Chatbot hỗ trợ:** `FastEmbed 0.4.2` + ONNX `paraphrase-multilingual-MiniLM-L12-v2` (tìm kiếm lai & dự phòng ngoại tuyến), LLM đa nhà cung cấp (Google Gemini / OpenAI / Anthropic Claude + Circuit Breaker), Apache PDFBox `3.0.2` & Apache POI `5.2.3` (`Bảng 3.2`).
5. **Kết luận chương**

## Trạng thái

- **Hoàn thành (đã audit)**.
