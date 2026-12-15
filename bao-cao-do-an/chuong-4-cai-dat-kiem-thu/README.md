# Chương IV. Cài đặt và kiểm thử

Thư mục lưu nội dung biên soạn **Chương IV** theo [Dàn ý báo cáo](../dan-y-bao-cao.md).

## Cấu trúc đã chốt

1. **4.1 Môi trường phát triển và triển khai ứng dụng**
   - **4.1.1** Môi trường phần cứng, phần mềm và công cụ phát triển.
   - **4.1.2** Mô hình triển khai hệ thống bằng Docker Compose gồm **7 dịch vụ cốt lõi** (`db`, `minio`, `rabbitmq`, `ai-service`, `ai-verify-worker`, `backend`, `frontend`).
2. **4.2 Kiến trúc triển khai và giao diện hệ thống**
   - **4.2.1** Tổ chức mã nguồn hệ thống (`core-backend`, `frontend`, `ai-service`).
   - **4.2.2** Kiến trúc triển khai bất đồng bộ cho phân hệ nhận diện khuôn mặt.
   - **4.2.3** Kết quả xây dựng giao diện hệ thống theo vai trò người dùng (Nhân viên, Trưởng phòng & Nhân sự/Tiền lương, Giám đốc, Quản trị viên).
3. **4.3 Kiểm thử hệ thống**
   - **4.3.1** Kiểm thử chức năng nghiệp vụ cốt lõi.
   - **4.3.2** Kiểm thử bảo mật và phân quyền RBAC theo phạm vi đơn vị.
   - **4.3.3** Kiểm thử phân hệ Nhận diện khuôn mặt, Chống giả mạo và Trợ lý ảo.
   - **4.3.4** Thực nghiệm kiểm thử tải và đánh giá hiệu năng: Đồng bộ (Sync) và Bất đồng bộ (Async).
4. **Kết luận chương**

## Trạng thái

- **Đã hoàn thiện nội dung toàn bộ Chương IV** tại [chuong-4-cai-dat-va-kiem-thu.md](chuong-4-cai-dat-va-kiem-thu.md) (`4.1` → `4.3` và Kết luận chương, gồm `Bảng 4.1 – 4.9`, `Hình 4.8` thực nghiệm đo tải và khung chèn `Hình 4.1 – 4.7` cho ảnh chụp giao diện).
