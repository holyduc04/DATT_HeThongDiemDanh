# Bộ Biểu đồ Use Case (Chương II – Mục 2.1.3 & 2.1.4)

Toàn bộ sơ đồ được thiết kế chuẩn theo **phương pháp PTIT (`ptit-ooad-modeling`)** và **giáo trình Nhập môn Công nghệ phần mềm (Hình 6.3–6.5)**: sử dụng **5 tác nhân thật** và một khung ranh giới hệ thống duy nhất ở tất cả 8 biểu đồ (không vẽ khung chữ nhật cho các khối/gói, không vẽ elip dạng `"Quản lý ..."`). Biểu đồ tổng quát (`Hình 2.1`) không vẽ đường `<<include>>`/`<<extend>>` (chuẩn Hình 6.3); các sơ đồ chi tiết nghiệp vụ (`Hình 2.3`–`Hình 2.8`) thể hiện đầy đủ `<<include>> Đăng nhập hệ thống` và `<<include>> Kiểm tra phân quyền...` (chuẩn Hình 6.4–6.5), tương thích trực tiếp với PlantText (`PlantUML v1.2026+`) và VS Code PlantUML.

## 1. Hệ thống Tác nhân (Actors)

| STT | Tác nhân | Loại | Kế thừa | Mô tả vai trò & phạm vi |
| :---: | :--- | :---: | :---: | :--- |
| 1 | **Người dùng** | Cha trừu tượng | — | Tác nhân chung thực hiện xác thực tài khoản (đăng nhập, đăng xuất, đổi và khôi phục mật khẩu). |
| 2 | **Nhân viên** | Chính | Người dùng | Sử dụng Gói 1 (Nghiệp vụ cá nhân: điểm danh khuôn mặt, gửi đơn từ, tra cứu hồ sơ/thu nhập và hỏi đáp Trợ lý ảo). Khi trực thuộc phòng Nhân sự hoặc Kế toán – Tiền lương, được phân quyền động để thực hiện nghiệp vụ Gói 3 (miền Nhân sự) hoặc Gói 4 (miền Tiền lương và Phúc lợi). |
| 3 | **Trưởng phòng** | Chính | Nhân viên | Quản lý trực tiếp phòng ban (áp dụng cho cả miền Kinh doanh và Vận hành): phân công ca, duyệt đơn từ phòng ban, hỗ trợ chốt ra ca thủ công và xác nhận bảng công phòng ban. |
| 4 | **Giám đốc** | Chính | Nhân viên | Lãnh đạo thuộc miền Điều hành chung (Giám đốc Chi nhánh / Tổng Giám đốc): phê duyệt đơn vượt cấp, bảng lương, đợt điều chỉnh, chế độ/cơ cấu tổ chức, ký duyệt chữ ký số lệnh chi và xem báo cáo điều hành. |
| 5 | **Quản trị viên** | Chính | Người dùng | Quản trị kỹ thuật thuộc miền Kỹ thuật và Công nghệ (tách bạch nhiệm vụ): cấu hình cơ cấu tổ chức, tọa độ chấm công, tài khoản, phân quyền theo miền, tham số hệ thống, giám sát vận hành và tra cứu kiểm toán. |

## 2. Danh mục 8 Biểu đồ Use Case (`Hình 2.1 – Hình 2.8`)

| Ký hiệu | Tên biểu đồ | Use Case chính | Tệp nguồn |
| :---: | :--- | :--- | :--- |
| **Hình 2.1** | Biểu đồ Use Case Tổng quát hệ thống | `UC-01` → `UC-14` | [hinh-2-1-usecase-tong-quat.puml](hinh-2-1-usecase-tong-quat.puml) |
| **Hình 2.2** | Biểu đồ Use Case Xác thực tài khoản *(Gói 0)* | `UC-01` | [hinh-2-2-xac-thuc-tai-khoan.puml](hinh-2-2-xac-thuc-tai-khoan.puml) |
| **Hình 2.3** | Biểu đồ Use Case Nghiệp vụ cá nhân *(Gói 1)* | `UC-02`, `UC-03`, `UC-04` | [hinh-2-3-nghiep-vu-ca-nhan.puml](hinh-2-3-nghiep-vu-ca-nhan.puml) |
| **Hình 2.4** | Biểu đồ Use Case Điều hành phòng ban trực tiếp *(Gói 2)* | `UC-05`, `UC-06` | [hinh-2-4-dieu-hanh-phong-ban.puml](hinh-2-4-dieu-hanh-phong-ban.puml) |
| **Hình 2.5** | Biểu đồ Use Case Nghiệp vụ miền Nhân sự *(Gói 3)* | `UC-07`, `UC-08` | [hinh-2-5-nghiep-vu-mien-nhan-su.puml](hinh-2-5-nghiep-vu-mien-nhan-su.puml) |
| **Hình 2.6** | Biểu đồ Use Case Nghiệp vụ miền Tiền lương và Phúc lợi *(Gói 4)* | `UC-09`, `UC-10` | [hinh-2-6-nghiep-vu-mien-tien-luong.puml](hinh-2-6-nghiep-vu-mien-tien-luong.puml) |
| **Hình 2.7** | Biểu đồ Use Case Nghiệp vụ miền Điều hành chung *(Gói 5)* | `UC-11`, `UC-12` | [hinh-2-7-nghiep-vu-mien-dieu-hanh-chung.puml](hinh-2-7-nghiep-vu-mien-dieu-hanh-chung.puml) |
| **Hình 2.8** | Biểu đồ Use Case Nghiệp vụ miền Kỹ thuật và Công nghệ *(Gói 6)* | `UC-13`, `UC-14` | [hinh-2-8-nghiep-vu-mien-ky-thuat.puml](hinh-2-8-nghiep-vu-mien-ky-thuat.puml) |

## 3. Hướng dẫn xuất ảnh chèn Word

- **Cách 1 (Online qua PlantText):** Mở file `.puml` bất kỳ → sao chép toàn bộ nội dung → truy cập `planttext.com` → `Ctrl+A` xóa mẫu cũ và dán vào → bấm **Save & Refresh** → tải về **PNG** hoặc **SVG**.
- **Cách 2 (VS Code):** Cài extension *PlantUML* (`jebbs.plantuml`) → mở file `.puml` → nhấn `Alt + D` để xem trước và xuất ảnh hàng loạt.
