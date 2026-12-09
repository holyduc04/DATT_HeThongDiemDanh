# Dàn ý chi tiết Mục 2.2 — Thiết kế hệ thống

Tài liệu này định hình cấu trúc chuẩn của **Mục 2.2** trong **Chương II** theo phương pháp mô hình hóa hướng đối tượng PTIT (`ptit-ooad-modeling` – Chương 7 & 8 giáo trình *Nhập môn Công nghệ phần mềm*) và bộ tiêu chí kiểm định `se-doc-audit`. Các hồ sơ trong thư mục [`thiet-ke-cum/`](thiet-ke-cum/cum-1-to-chuc-nhan-su-phan-quyen.md) là phần chuẩn bị chi tiết từng cụm để rà soát, chốt thiết kế trước khi ghép thành văn bản hoàn chỉnh của Mục 2.2.

---

## 1. Nguyên tắc thiết kế & Tinh gọn cấu trúc dữ liệu (85 bảng → 39 thực thể lõi)

1. **Vấn đề thực tế của mã nguồn hiện hành (`IL-096`):** Qua 91 tệp Flyway migration (`V1` → `V92`), cơ sở dữ liệu cài đặt thực tế của `core-backend` phát triển lên **85 bảng** do tách nhỏ quá mức ở phân hệ phạm vi phân quyền (Scope), chia lẻ nhiều bảng đơn từ cùng cấu trúc (>80% cột giống nhau), nhân bản 3 cụm bảng lệnh chi – chứng từ ngân hàng (lương kỳ, tạm ứng, điều chỉnh) và giữ song song một số bảng di sản cũ.
2. **Định hướng thiết kế cho Mục 2.2:** Chuẩn hóa kiến trúc đối tượng và lược đồ dữ liệu về **39 lớp thực thể / 39 bảng lõi** chia theo **7 cụm nghiệp vụ**, bảo đảm:
   - Phủ **100% nghiệp vụ** của **14 Use Case (`UC-01` → `UC-14`)** đã chốt ở [Mục 2.1](../muc-2-1-phan-tich-usecase.md).
   - Tuân thủ triệt để quy tắc chuẩn hóa PTIT: loại bỏ danh từ mơ hồ/ngoài biên, bẻ gãy quan hệ `n-n` bằng lớp liên kết, tách đúng **Hợp thành (`◆`)** vs **Thu nạp (`◇`)**, toàn bộ thuộc tính `private (-)` định kiểu tường minh và phương thức `public (+)` có kiểu trả về rõ ràng (`CD-B1/B2`, `CD-C1/C2`).
   - Giữ sự minh bạch với cài đặt thực tế: Mục 2.2 trình bày mô hình thiết kế chuẩn hóa và có đối chiếu với mở rộng tầng cài đặt (và lộ trình tái cấu trúc `IL-096` ở Chương V).

---

## 2. Cấu trúc nội dung chính của Mục 2.2 *(dùng để ghép vào Chương II)*

- **2.2 Thiết kế hệ thống**
  - **2.2.1 Xây dựng biểu đồ lớp**
    - **a) Trích rút danh từ và lựa chọn lớp thực thể:** Viết đoạn tóm lược luồng xử lý toàn hệ thống, sàng lọc danh từ qua 5 nhóm chuẩn PTIT (loại danh từ mơ hồ & phần cứng ngoài biên, chuyển danh từ giá trị thành thuộc tính, gộp vai trò người dùng về thực thể tài khoản, bẻ gãy quan hệ `n-n` thành thực thể liên kết) để chốt danh sách **39 lớp thực thể** theo 7 cụm.
    - **b) Xác định thuộc tính và phương thức cho các lớp:** Chuẩn hóa khóa chính định danh (`id`), tính bao đóng `private (-)` kèm kiểu dữ liệu tường minh, và gán phương thức nghiệp vụ `public (+)` xuất phát từ các Use Case (`UC-01` → `UC-14`).
    - **c) Xác định mối quan hệ giữa các lớp:** Đặc tả rõ Kết hợp (Association + bội số hai đầu), Thu nạp (`◇`), Hợp thành (`◆`), Kế thừa (`--|>`) và Phụ thuộc (`..>`).
    - **d) Biểu đồ lớp:** Trình bày **1 biểu đồ lớp tổng thể toàn hệ thống (`Hình 2.9`)** gồm 39 lớp thực thể và 65 mối quan hệ; bộ 7 sơ đồ tách theo cụm nằm tại thư mục phụ lục `diagrams/class/theo-cum/`.
  - **2.2.2 Xây dựng cơ sở dữ liệu**
    - **a) Lược đồ cơ sở dữ liệu (ERD):** Trình bày **1 lược đồ cơ sở dữ liệu tổng thể (`Hình 2.10`)** chuẩn hóa trên MySQL 8 gồm 39 bảng và 84 khóa ngoại; bộ 7 lược đồ phóng to theo cụm nằm tại thư mục phụ lục `diagrams/erd/theo-cum/`.
    - **b) Đặc tả chi tiết các bảng dữ liệu:** Lập bảng đặc tả đầy đủ toàn bộ **39 bảng dữ liệu (`Bảng 2.15` → `Bảng 2.53`)** ngay trong `muc-2-2-thiet-ke-he-thong.md` (tên cột, kiểu dữ liệu MySQL, khóa chính `PK`, khóa ngoại `FK`, khóa duy nhất `UK`, giá trị mặc định `DEFAULT`, ý nghĩa nghiệp vụ) cùng các quy tắc toàn vẹn dữ liệu trọng tâm.
  - **2.2.3 Ma trận truy vết chéo (`UC ↔ Lớp thực thể ↔ Bảng CSDL`):** Bảo đảm mọi dữ liệu vào/ra trong 14 kịch bản Use Case ở Mục 2.1 đều có thuộc tính và cột lưu trữ tương ứng trong Mục 2.2 (tiêu chí `XA-3`).

---

## 3. Lộ trình 7 cụm thiết kế phục vụ cho Mục 2.2 (`thiet-ke-cum/`)

| Cụm | Phạm vi nghiệp vụ | Tinh gọn bảng *(Thực tế → Thiết kế)* | Phụ lục Biểu đồ lớp | Phụ lục ERD | Hồ sơ chi tiết | Trạng thái |
| :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| **1** | Tổ chức, Nhân sự & Phân quyền MDO-RBAC | 18 → **11** *(5 Tổ chức/Hồ sơ + 6 Phân quyền)* | [Cụm 1](../../diagrams/class/theo-cum/cum-1-lop-to-chuc-phan-quyen.puml) | [Cụm 1](../../diagrams/erd/theo-cum/cum-1-erd-to-chuc-phan-quyen.puml) | [cum-1-to-chuc-nhan-su-phan-quyen.md](thiet-ke-cum/cum-1-to-chuc-nhan-su-phan-quyen.md) | **Đã gộp Mục 2.2** |
| **2** | Lịch làm việc, Ca kíp & Ngày lễ | 5 → **4** | [Cụm 2](../../diagrams/class/theo-cum/cum-2-lop-lich-ca-ngay-le.puml) | [Cụm 2](../../diagrams/erd/theo-cum/cum-2-erd-lich-ca-ngay-le.puml) | [cum-2-lich-ca-ngay-le.md](thiet-ke-cum/cum-2-lich-ca-ngay-le.md) | **Đã gộp Mục 2.2** |
| **3** | Chấm công & Bảng công kỳ | 10 → **5** *(gồm `attendance_logs` tách mới)* | [Cụm 3](../../diagrams/class/theo-cum/cum-3-lop-cham-cong-bang-cong.puml) | [Cụm 3](../../diagrams/erd/theo-cum/cum-3-erd-cham-cong-bang-cong.puml) | [cum-3-cham-cong-bang-cong.md](thiet-ke-cum/cum-3-cham-cong-bang-cong.md) | **Đã gộp Mục 2.2** |
| **4** | Đơn từ, Phê duyệt & Quỹ phép năm | 11 → **5** *(gồm `employee_requests` hợp nhất)* | [Cụm 4](../../diagrams/class/theo-cum/cum-4-lop-don-tu-phe-duyet-phep.puml) | [Cụm 4](../../diagrams/erd/theo-cum/cum-4-erd-don-tu-phe-duyet-phep.puml) | [cum-4-don-tu-phe-duyet-phep.md](thiet-ke-cum/cum-4-don-tu-phe-duyet-phep.md) | **Đã gộp Mục 2.2** |
| **5** | Tiền lương, Bảo hiểm, Tạm ứng & Lệnh chi | 32 → **7** *(hợp nhất quy tắc, kỳ lương & 3 luồng chi)* | [Cụm 5](../../diagrams/class/theo-cum/cum-5-lop-tien-luong-lenh-chi.puml) | [Cụm 5](../../diagrams/erd/theo-cum/cum-5-erd-tien-luong-lenh-chi.puml) | [cum-5-tien-luong-lenh-chi.md](thiet-ke-cum/cum-5-tien-luong-lenh-chi.md) | **Đã gộp Mục 2.2** |
| **6** | Quy chế nội bộ & Trợ lý ảo Chatbot | 7 → **5** *(chuẩn hóa FK tác vụ nền)* | [Cụm 6](../../diagrams/class/theo-cum/cum-6-lop-quy-che-tro-ly-ao.puml) | [Cụm 6](../../diagrams/erd/theo-cum/cum-6-erd-quy-che-tro-ly-ao.puml) | [cum-6-quy-che-tro-ly-ao.md](thiet-ke-cum/cum-6-quy-che-tro-ly-ao.md) | **Đã gộp Mục 2.2** |
| **7** | Cấu hình hệ thống & Nhật ký kiểm toán | 2 → **2** *(chuẩn hóa FK kiểm toán)* | [Cụm 7](../../diagrams/class/theo-cum/cum-7-lop-cau-hinh-kiem-toan.puml) | [Cụm 7](../../diagrams/erd/theo-cum/cum-7-erd-cau-hinh-kiem-toan.puml) | [cum-7-cau-hinh-kiem-toan.md](thiet-ke-cum/cum-7-cau-hinh-kiem-toan.md) | **Đã gộp Mục 2.2** |

> *Hoàn thành tổng hợp:* Toàn bộ 7 cụm (**85 bảng thực tế → 39 bảng lõi**) đã được tổng hợp vào văn bản chính thức của Chương II tại [muc-2-2-thiet-ke-he-thong.md](../muc-2-2-thiet-ke-he-thong.md).
