# Bộ Biểu đồ lớp (Chương II – Mục 2.2.1)

Toàn bộ biểu đồ lớp được mô hình hóa theo chuẩn **PTIT (`ptit-ooad-modeling`)** và kiểm định theo **`se-doc-audit`** (`CD-B1`, `CD-B2`, `CD-C1`, `CD-C2`): mọi thuộc tính để `private (-)` kèm kiểu dữ liệu tường minh, mọi phương thức để `public (+)` có kiểu trả về cụ thể, bẻ gãy hoàn toàn quan hệ `n-n` qua lớp liên kết, phân biệt rõ Thu nạp (`o--`) và Hợp thành (`*--`).

## Biểu đồ lớp tổng thể (`Hình 2.9`)

| Ký hiệu | Tên biểu đồ | Phạm vi | Số lớp | Số quan hệ | Tệp nguồn | Trạng thái |
| :---: | :--- | :--- | :---: | :---: | :--- | :---: |
| **Hình 2.9** | Biểu đồ lớp hệ thống | Toàn hệ thống (7 phân hệ) | 39 | 65 | [hinh-2-9-bieu-do-lop-tong-the.puml](hinh-2-9-bieu-do-lop-tong-the.puml) | Hoàn thành |

## Phụ lục 7 sơ đồ chi tiết theo phân hệ (`theo-cum/`)

| Phụ lục | Cụm nghiệp vụ | Số lớp | Số quan hệ | Tệp nguồn |
| :---: | :--- | :---: | :---: | :--- |
| **Cụm 1** | Tổ chức, Nhân sự và Phân quyền | 11 | 16 | [cum-1-lop-to-chuc-phan-quyen.puml](theo-cum/cum-1-lop-to-chuc-phan-quyen.puml) |
| **Cụm 2** | Lịch làm việc, Ca kíp và Ngày lễ | 4 | 6 | [cum-2-lop-lich-ca-ngay-le.puml](theo-cum/cum-2-lop-lich-ca-ngay-le.puml) |
| **Cụm 3** | Chấm công và Bảng công kỳ | 5 | 9 | [cum-3-lop-cham-cong-bang-cong.puml](theo-cum/cum-3-lop-cham-cong-bang-cong.puml) |
| **Cụm 4** | Đơn từ, Phê duyệt và Quỹ phép năm | 5 | 8 | [cum-4-lop-don-tu-phe-duyet-phep.puml](theo-cum/cum-4-lop-don-tu-phe-duyet-phep.puml) |
| **Cụm 5** | Tiền lương, Bảo hiểm và Lệnh chi | 7 | 16 | [cum-5-lop-tien-luong-lenh-chi.puml](theo-cum/cum-5-lop-tien-luong-lenh-chi.puml) |
| **Cụm 6** | Quy chế nội bộ và Trợ lý ảo | 5 | 9 | [cum-6-lop-quy-che-tro-ly-ao.puml](theo-cum/cum-6-lop-quy-che-tro-ly-ao.puml) |
| **Cụm 7** | Cấu hình hệ thống và Kiểm toán | 2 | 1 | [cum-7-lop-cau-hinh-kiem-toan.puml](theo-cum/cum-7-lop-cau-hinh-kiem-toan.puml) |

## Hướng dẫn xuất ảnh & nạp vào Visual Paradigm

- **Xuất ảnh PlantUML trực tiếp:** Truy cập `planttext.com` hoặc dùng extension *PlantUML* trong VS Code (`Alt + D`), dán nội dung tệp `.puml` và xuất định dạng **PNG** hoặc **SVG**.
- **Nạp vào Visual Paradigm:** Tệp [hinh-2-9-bieu-do-lop-tong-the.puml](hinh-2-9-bieu-do-lop-tong-the.puml) đã được làm phẳng (không bọc khối `package <<Rectangle>>` và các khối `skinparam` phức tạp) để tương thích tính năng **Import PlantUML → Class Diagram** của Visual Paradigm; có thể bật tạo **Class Diagram** trống rồi nạp mã nguồn PlantUML vào.
