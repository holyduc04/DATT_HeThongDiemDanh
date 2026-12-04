# Hồ sơ thiết kế Cụm 7: Cấu hình hệ thống và Nhật ký kiểm toán

> **Mục đích tài liệu:** Hồ sơ này rà soát, chuẩn hóa và chốt toàn bộ các lớp thực thể, thuộc tính, phương thức, quan hệ lớp (`Phụ lục Cụm 7 (Biểu đồ lớp)`) và lược đồ bảng cơ sở dữ liệu MySQL 8 (`Phụ lục Cụm 7 (Lược đồ ERD)`) của **Cụm 7**, phục vụ trực tiếp cho việc tổng hợp **Mục 2.2.1 (Biểu đồ lớp)** và **Mục 2.2.2 (Cơ sở dữ liệu)** của Chương II báo cáo đồ án.

---

## 1. Trích rút lớp thực thể và tinh gọn cấu trúc (2 bảng lõi)

### 1.1 Đoạn văn mô tả nghiệp vụ Cụm 7 *(theo Bước 3.1 PTIT)*

Quản trị viên thuộc miền Kỹ thuật và Công nghệ thiết lập các **tham số cấu hình hệ thống** dùng chung theo từng nhóm chức năng như ngưỡng so khớp và chống giả mạo khuôn mặt, tham số vận hành hoặc thông tin kết nối cổng chi trả ngân hàng, đồng thời cho phép khôi phục cấu hình nhận diện khuôn mặt về giá trị mặc định an toàn khi tinh chỉnh sai lệch. Song song đó, mọi tác vụ nhạy cảm xuyên suốt các phân hệ (đăng nhập, thay đổi phân quyền, điều chỉnh hồ sơ, mở khóa kỳ công, phê duyệt và chi trả bảng lương) đều được hệ thống ghi nhận bất biến vào **nhật ký kiểm toán** gồm hành động, đối tượng tác động, giá trị trước – sau dạng cấu trúc và người thực hiện để phục vụ giám sát và đối soát.

### 1.2 Bảng sàng lọc danh từ chuẩn PTIT & giải trình chuẩn hóa

| Danh từ trích xuất / Cải tiến | Nhóm theo quy tắc PTIT / Hiện trạng | Xử lý chuẩn hóa trong thiết kế | Kết quả lớp / bảng |
| :--- | :--- | :--- | :--- |
| *Ngưỡng nhận diện, Nhóm cấu hình, Hành động, Giá trị cũ/mới* | Danh từ giá trị / thông số gắn liền thực thể | **Chuyển thành thuộc tính** | Thuộc tính của `SystemMetadata`, `AuditLog` |
| *Tài khoản thực hiện thao tác* | Thực thể đã xác định ở Cụm 1 | **Tham chiếu liên cụm** | `User` |
| *Tham số cấu hình hệ thống* | Thực thể lưu cặp khóa–giá trị cấu hình hệ thống đơn nhất | **Giữ làm Thực thể** *(tiếp nhận thêm cấu hình ngân hàng từ `tenant_bank_configs` ở Cụm 5)* | `SystemMetadata` (`system_metadata`) |
| *Nhật ký kiểm toán* | Thực thể lưu vết mọi thao tác quan trọng; hiện tại `AuditLog.java` lưu `performed_by` bằng chuỗi rời rạc | **Chuẩn hóa khóa ngoại `performed_by_user_id -> users(id)`** (kèm `performed_by_label`) và nâng cấp `old_values`, `new_values` sang `JSON` *(lộ trình `IL-121`)* | `AuditLog` (`audit_logs`) |

---

## 2. Thiết kế Biểu đồ lớp Cụm 7 (`Phụ lục Cụm 7 (Biểu đồ lớp)`)

*(Chèn `Phụ lục Cụm 7 (Biểu đồ lớp): Biểu đồ lớp Cấu hình hệ thống và Nhật ký kiểm toán` từ tệp [cum-7-lop-cau-hinh-kiem-toan.puml](../../../diagrams/class/theo-cum/cum-7-lop-cau-hinh-kiem-toan.puml))*

### Bảng tổng hợp 2 lớp thực thể cốt lõi

| STT | Tên lớp | Vai trò chính | Thuộc tính trọng tâm | Phương thức nghiệp vụ tiêu biểu |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `SystemMetadata` | Tham số cấu hình kỹ thuật và danh mục dùng chung hệ thống | `id`, `configGroup`, `configKey`, `configName`, `configValue`, `dataType`, `description`, `isSystem`, `updatedAt` | `+ getNumericValue(): Double`<br>`+ restoreDefault(defaultValue: String): void` |
| 2 | `AuditLog` | Bản ghi nhật ký kiểm toán bất biến theo dõi thao tác nhạy cảm | `id`, `action`, `entityName`, `entityId`, `performedByLabel`, `oldValues`, `newValues`, `createdAt` | `+ matchesEntity(name: String, id: Long): Boolean` |

---

## 3. Thiết kế Lược đồ và Đặc tả 2 bảng CSDL MySQL 8 (`Phụ lục Cụm 7 (Lược đồ ERD)`)

*(Chèn `Phụ lục Cụm 7 (Lược đồ ERD): Lược đồ ERD Cấu hình hệ thống và Nhật ký kiểm toán` từ tệp [cum-7-erd-cau-hinh-kiem-toan.puml](../../../diagrams/erd/theo-cum/cum-7-erd-cau-hinh-kiem-toan.puml))*

### Đặc tả chi tiết 2 bảng dữ liệu

**Bảng 2.52: Đặc tả bảng `system_metadata` (Tham số cấu hình hệ thống)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính tham số cấu hình |
| `config_group` | `VARCHAR(50)` | `NOT NULL` | Nhóm cấu hình *(Nhận diện khuôn mặt, Ngân hàng, Danh mục...)* |
| `config_key` | `VARCHAR(100)` | `NOT NULL, UK` | Mã khóa tham số duy nhất |
| `config_name` | `VARCHAR(255)` | `NOT NULL` | Tên tham số hiển thị |
| `config_value` | `TEXT` | `NOT NULL` | Giá trị cấu hình hiện hành |
| `data_type` | `VARCHAR(30)` | `NOT NULL` | Kiểu dữ liệu (`NUMBER`, `BOOLEAN`, `STRING`, `JSON`) |
| `description` | `VARCHAR(500)` | `NULL` | Diễn giải phạm vi ảnh hưởng và giá trị mặc định an toàn |
| `is_system` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu tham số lõi hệ thống |
| `updated_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | Thời điểm cập nhật gần nhất |

**Bảng 2.53: Đặc tả bảng `audit_logs` (Nhật ký kiểm toán)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi kiểm toán |
| `action` | `VARCHAR(100)` | `NOT NULL` | Hành động thực hiện |
| `entity_name` | `VARCHAR(100)` | `NOT NULL` | Tên thực thể hoặc bảng bị tác động |
| `entity_id` | `BIGINT` | `NULL` | Mã định danh bản ghi bị tác động |
| `performed_by_user_id` | `BIGINT` | `FK -> users(id), NULL` | Khóa ngoại trỏ tới người thực hiện *(NULL nếu tác vụ hệ thống)* |
| `performed_by_label` | `VARCHAR(255)` | `NOT NULL` | Nhãn tài khoản chụp tại thời điểm ghi log |
| `old_values` | `JSON` | `NULL` | Dữ liệu trạng thái trước thay đổi *(tuyệt đối không lưu mật khẩu hay dữ liệu khuôn mặt)* |
| `new_values` | `JSON` | `NULL` | Dữ liệu trạng thái sau thay đổi |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm ghi nhận bất biến |

---

## 4. Ma trận truy vết chéo Cụm 7 (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)

| Use Case liên quan (`Mục 2.1`) | Lớp thực thể sử dụng (`Phụ lục Cụm 7 (Biểu đồ lớp)`) | Bảng CSDL lưu trữ (`Phụ lục Cụm 7 (Lược đồ ERD)`) | Dữ liệu kiểm chứng (`XA-3`) |
| :--- | :--- | :--- | :--- |
| **UC-01, UC-07, UC-08, UC-11, UC-13:** Ghi dấu vết thao tác nhạy cảm | `AuditLog` | `audit_logs` | Hành động đăng nhập, đổi phân quyền, mở điều chỉnh kỳ công, phê duyệt lương và lệnh chi |
| **UC-14:** Cấu hình tham số hệ thống, khôi phục ngưỡng nhận diện & tra cứu kiểm toán | `SystemMetadata`, `AuditLog` | `system_metadata`, `audit_logs` | Ngưỡng nhận diện khuôn mặt, cấu hình mặc định, bộ lọc nhật ký kiểm toán |
