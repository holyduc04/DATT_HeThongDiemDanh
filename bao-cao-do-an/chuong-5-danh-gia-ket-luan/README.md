# Chương V. Đánh giá kết quả và hướng phát triển

Thư mục lưu nội dung biên soạn **Chương V** theo [Dàn ý báo cáo](../dan-y-bao-cao.md).

## Cấu trúc dự kiến

1. **5.1 Đánh giá kết quả đạt được**
2. **5.2 Ưu điểm của hệ thống**
3. **5.3 Hạn chế của hệ thống:**
   - Giới hạn chống tấn công deepfake tinh vi trên camera RGB phổ thông; cần tập dữ liệu vận hành lớn hơn để hiệu chuẩn ngưỡng FAR/FRR.
   - Ghi nhận nợ kỹ thuật về schema cơ sở dữ liệu thực tế (`IL-096` / `IL-121`): qua 91 bản migration Flyway, CSDL cài đặt tích lũy lên **85 bảng** do tách nhỏ ở phân hệ Scope, Đơn từ, Lệnh chi và Quy tắc lương (trong khi mô hình thiết kế tinh gọn ở Chương II gồm **39 bảng lõi**).
4. **5.4 Hướng phát triển trong tương lai:**
   - Thực thi lộ trình tái cấu trúc CSDL theo `IL-096` và `IL-121` (hợp nhất bảng đơn từ, tinh gọn bảng Scope về `permission_grants`, tách `attendance_logs`, hợp nhất cụm lệnh chi & chứng từ ngân hàng, dọn cột di sản).
   - Tích hợp camera chuyên dụng / 3D liveness, ứng dụng di động native, kết nối cổng thanh toán ngân hàng tự động và quy trình CI/CD.
5. **Kết luận chương**

## Trạng thái

- **Chưa biên soạn nội dung chi tiết**.
