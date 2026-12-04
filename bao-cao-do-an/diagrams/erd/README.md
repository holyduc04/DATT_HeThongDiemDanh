# Bộ Lược đồ Cơ sở dữ liệu ERD (Chương II – Mục 2.2.2)

Bộ lược đồ quan hệ chuẩn hóa cho hệ quản trị cơ sở dữ liệu **MySQL 8.0** theo mô hình một doanh nghiệp đa chi nhánh, tinh gọn từ 85 bảng cài đặt thực tế về **39 bảng nghiệp vụ cốt lõi** chia theo 7 cụm.

## Lược đồ cơ sở dữ liệu tổng thể (`Hình 2.10`)

| Ký hiệu | Tên lược đồ | Phạm vi | Số bảng | Số FK | Tệp nguồn | Trạng thái |
| :---: | :--- | :--- | :---: | :---: | :--- | :---: |
| **Hình 2.10** | Lược đồ cơ sở dữ liệu hệ thống | Toàn hệ thống (7 phân hệ) | 39 | 83 | [hinh-2-10-luoc-do-csdl-tong-the.puml](hinh-2-10-luoc-do-csdl-tong-the.puml) / [SQL DDL](hinh-2-10-luoc-do-csdl-tong-the.sql) | Hoàn thành |

## Phụ lục 7 lược đồ ERD theo phân hệ (`theo-cum/`)

| Phụ lục | Cụm nghiệp vụ | Số bảng | Tệp nguồn |
| :---: | :--- | :---: | :--- |
| **Cụm 1** | Tổ chức, Nhân sự và Phân quyền | 11 | [cum-1-erd-to-chuc-phan-quyen.puml](theo-cum/cum-1-erd-to-chuc-phan-quyen.puml) |
| **Cụm 2** | Lịch làm việc, Ca kíp và Ngày lễ | 4 | [cum-2-erd-lich-ca-ngay-le.puml](theo-cum/cum-2-erd-lich-ca-ngay-le.puml) |
| **Cụm 3** | Chấm công và Bảng công kỳ | 5 | [cum-3-erd-cham-cong-bang-cong.puml](theo-cum/cum-3-erd-cham-cong-bang-cong.puml) |
| **Cụm 4** | Đơn từ, Phê duyệt và Quỹ phép năm | 5 | [cum-4-erd-don-tu-phe-duyet-phep.puml](theo-cum/cum-4-erd-don-tu-phe-duyet-phep.puml) |
| **Cụm 5** | Tiền lương, Bảo hiểm và Lệnh chi | 7 | [cum-5-erd-tien-luong-lenh-chi.puml](theo-cum/cum-5-erd-tien-luong-lenh-chi.puml) |
| **Cụm 6** | Quy chế nội bộ và Trợ lý ảo | 5 | [cum-6-erd-quy-che-tro-ly-ao.puml](theo-cum/cum-6-erd-quy-che-tro-ly-ao.puml) |
| **Cụm 7** | Cấu hình hệ thống và Kiểm toán | 2 | [cum-7-erd-cau-hinh-kiem-toan.puml](theo-cum/cum-7-erd-cau-hinh-kiem-toan.puml) |

## Hướng dẫn xuất ảnh & nạp vào Visual Paradigm

- **Xuất ảnh PlantUML:** Truy cập `planttext.com` hoặc dùng extension *PlantUML* trong VS Code (`Alt + D`), dán nội dung tệp `.puml` và xuất **PNG/SVG**.
- **Nạp ERD gốc vào Visual Paradigm:** Tính năng Import PlantUML của Visual Paradigm không hỗ trợ trực tiếp cú pháp ERD (`entity`/`||--o{`). Thay vào đó, mở Visual Paradigm chọn **`Tools → DB → Reverse DDL`** (hoặc tạo ERD rồi **Import DDL**) và trỏ tới tệp MySQL 8 DDL [hinh-2-10-luoc-do-csdl-tong-the.sql](hinh-2-10-luoc-do-csdl-tong-the.sql) (đủ 39 bảng và 83 khóa ngoại).
