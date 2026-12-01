# Bộ Biểu đồ Use Case (Chương II – Mục 2.1.3 & 2.1.4)

Toàn bộ sơ đồ được đồng bộ từ tệp nguồn `UCTongQuat.puml` đã chốt, viết theo chuẩn **PlantUML (UML 2.5)**, tương thích trực tiếp với PlantText (`PlantUML v1.2026+`) và VS Code PlantUML.

## 1. Hệ thống Tác nhân (Actors)

| STT | Tác nhân | Loại | Kế thừa | Mô tả vai trò & phạm vi |
| :---: | :--- | :---: | :---: | :--- |
| 1 | **Người dùng** | Cha trừu tượng | — | Tác nhân chung thực hiện đăng nhập, đổi/khôi phục mật khẩu, đăng xuất và điểm danh khuôn mặt. |
| 2 | **Nhân viên** | Chính | Người dùng | Sử dụng các chức năng tự phục vụ (đơn từ, lịch cá nhân, hồ sơ, thu nhập, tạm ứng, Trợ lý Chatbot) và các quyền chuyên môn theo phòng ban trực thuộc. |
| 3 | **Trưởng phòng** | Chính | Nhân viên | Quản lý nhân sự phòng ban, phân công ca, theo dõi chấm công, phê duyệt đơn từ, xác nhận bảng công kỳ và quản lý nghiệp vụ chuyên môn phòng ban. |
| 4 | **Giám đốc** | Chính | Trưởng phòng | Điều hành và phê duyệt cấp công ty: khóa bảng công, phê duyệt bảng lương, ký duyệt lệnh chi, phê duyệt chính sách/cơ cấu và xem báo cáo điều hành, kiểm toán. |
| 5 | **Quản trị viên** | Chính | Người dùng | Quản trị kỹ thuật hệ thống: quản lý cơ cấu chi nhánh – phòng ban, vai trò và phân quyền, cấu hình danh mục – tham số, giám sát hệ thống và kiểm toán. |

## 2. Danh mục 10 Biểu đồ Use Case

| Ký hiệu | Tên biểu đồ | Tệp nguồn |
| :---: | :--- | :--- |
| **Hình 2.1** | Biểu đồ Use Case Tổng quát hệ thống | [hinh-2-1-usecase-tong-quat.puml](hinh-2-1-usecase-tong-quat.puml) |
| **Hình 2.2** | Biểu đồ Use Case Đăng nhập - Đổi / Khôi phục mật khẩu | [hinh-2-2-dang-nhap-tai-khoan.puml](hinh-2-2-dang-nhap-tai-khoan.puml) |
| **Hình 2.3** | Biểu đồ Use Case Điểm danh khuôn mặt | [hinh-2-3-diem-danh-khuon-mat.puml](hinh-2-3-diem-danh-khuon-mat.puml) |
| **Hình 2.4** | Biểu đồ Use Case Quản lý đơn từ và lịch cá nhân | [hinh-2-4-don-tu-lich-ca-nhan.puml](hinh-2-4-don-tu-lich-ca-nhan.puml) |
| **Hình 2.5** | Biểu đồ Use Case Quản lý hồ sơ và thu nhập cá nhân | [hinh-2-5-ho-so-thu-nhap-ca-nhan.puml](hinh-2-5-ho-so-thu-nhap-ca-nhan.puml) |
| **Hình 2.6** | Biểu đồ Use Case Tra cứu qua Trợ lý Chatbot | [hinh-2-6-tro-ly-chatbot.puml](hinh-2-6-tro-ly-chatbot.puml) |
| **Hình 2.7** | Biểu đồ Use Case Quản lý nhân sự phòng ban | [hinh-2-7-quan-ly-nhan-su-phong-ban.puml](hinh-2-7-quan-ly-nhan-su-phong-ban.puml) |
| **Hình 2.8** | Biểu đồ Use Case Quản lý tiền lương và lệnh chi | [hinh-2-8-tien-luong-lenh-chi.puml](hinh-2-8-tien-luong-lenh-chi.puml) |
| **Hình 2.9** | Biểu đồ Use Case Điều hành và phê duyệt | [hinh-2-9-dieu-hanh-phe-duyet.puml](hinh-2-9-dieu-hanh-phe-duyet.puml) |
| **Hình 2.10** | Biểu đồ Use Case Quản trị hệ thống | [hinh-2-10-quan-tri-he-thong.puml](hinh-2-10-quan-tri-he-thong.puml) |

## 3. Hướng dẫn xuất ảnh chèn Word

- **Cách 1 (Online qua PlantText):** Mở file `.puml` bất kỳ → sao chép toàn bộ nội dung → truy cập `planttext.com` → `Ctrl+A` xóa mẫu cũ và dán vào → bấm **Save & Refresh** → tải về **PNG** hoặc **SVG**.
- **Cách 2 (VS Code):** Cài extension *PlantUML* (`jebbs.plantuml`) → mở file `.puml` → nhấn `Alt + D` để xem trước và xuất ảnh hàng loạt.
