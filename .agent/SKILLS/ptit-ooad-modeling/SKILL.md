---
name: ptit-ooad-modeling
description: Phương pháp xác định và mô hình hóa hướng đối tượng theo chuẩn giáo trình Nhập môn Công nghệ phần mềm (PTIT): xác định Actor & kế thừa, trích xuất Use Case & chọn quan hệ include/extend/kế thừa, trích rút lớp Thực thể (Noun Extraction, bẻ gãy n-n, lớp Thống kê), xác định Thuộc tính, phân tích BCE (Boundary–Control–Entity), gán Phương thức & vẽ Sequence Diagram, đặc tả 5 quan hệ Class Diagram và đối soát Ma trận ánh xạ 4 tầng (Use Case → Sequence → Class → CSDL). Dùng khi cần xác định, phân rã hoặc xây dựng mô hình phân tích thiết kế cho đồ án hoặc hệ thống.
---

# PTIT OOAD Modeling — Xác định và Mô hình hóa Hướng đối tượng

Quy trình chuẩn xác định và xây dựng bộ mô hình phân tích thiết kế hướng đối tượng theo giáo trình *Nhập môn Công nghệ phần mềm* (PTIT — Trần Đình Quế, Nguyễn Mạnh Hùng).

## Cấu trúc skill & Tài liệu tham chiếu gốc

```text
ptit-ooad-modeling/
├── SKILL.md                             (quy trình 7 kỹ năng & ma trận ánh xạ 4 tầng)
└── references/
    ├── usecase-and-actor.md             Kỹ năng 1–2: Actor, Use Case, thuật toán chọn quan hệ
    └── ooad-bce-class-sequence.md       Kỹ năng 3–7: Entity, Thuộc tính, BCE, Sequence, Class
```

- **Giáo trình gốc (ưu tiên đối chiếu):** `.agent/skills/se-doc-audit/references/Nhập môn công nghệ phần mềm.pdf`
- **Audit sau khi mô hình hóa (bắt buộc):** `.agent/skills/se-doc-audit/SKILL.md`

## Quy trình 7 kỹ năng theo trình tự

Thực hiện lần lượt từ Kỹ năng 1 đến Kỹ năng 7; mỗi bước chỉ hoàn thành khi đạt đủ **tiêu chí hoàn thành** tương ứng:

1. **Kỹ năng 1 — Xác định và mô hình hóa Actor (Chương 6 - Mục 6.2.3):**
   - Quét đủ 3 nguồn: Tác nhân trực tiếp, Tác nhân gián tiếp, Tác nhân hệ thống ngoài / thiết bị.
   - Chống *nạp chồng tác nhân* bằng quan hệ kế thừa `--|>` (ví dụ PTIT: `Manager`, `Admin`, `Seller`, `Receptionist` `--|>` `Employee`).
   - *Lưu ý với hệ thống phân quyền theo miền:* Chỉ tạo Actor là vai trò nghiệp vụ thật của hệ thống; khi một tác nhân chung như `Nhân viên` được cấp quyền động theo miền phòng ban, giữ đúng tác nhân thật và ràng buộc điều kiện phân quyền miền bằng `<<include>>` thay vì tự tạo thêm Actor ảo.
   - Đọc chi tiết tại `references/usecase-and-actor.md`.
   - *Hoàn thành khi:* Mọi Actor đều là thực thể bên ngoài hệ thống, có vai trò phân quyền rõ ràng và không còn đường nối lặp lại ở các Actor cùng cấp cơ sở.

2. **Kỹ năng 2 — Xác định Use Case và mối quan hệ (Chương 6 - Mục 6.2.3):**
   - Trích xuất mục tiêu nghiệp vụ hoàn chỉnh theo công thức **Động từ + Bổ ngữ** (tránh tách nút bấm/thao tác vụn hoặc đặt tên elip theo menu `"Quản lý X"`).
   - Chọn đúng quan hệ theo cây quyết định: cùng mục tiêu khác kênh/đối tượng dùng `--|>`; bắt buộc 100% đi qua dùng `<<include>>`; tùy chọn hoặc ngoại lệ có điều kiện dùng `<<extend>>`. Đăng nhập là tiền điều kiện, tuyệt đối không vẽ `<<include>>`.
   - Đọc chi tiết, cây quyết định và ví dụ tại `references/usecase-and-actor.md`.
   - *Hoàn thành khi:* Tất cả UC trên biểu đồ tổng quát và biểu đồ phân rã mang mục tiêu nghiệp vụ hoàn chỉnh, không có `<<include>>` Đăng nhập và không dùng `<<extend>>` cho CRUD.

3. **Kỹ năng 3 — Xác định lớp Thực thể (Chương 7 - Mục 7.1 & 7.5.1):**
   - Tóm lược bài toán bằng **1 đoạn văn duy nhất**, gạch chân toàn bộ danh từ rồi sàng lọc qua **5 danh mục PTIT** (loại danh từ chung chung / ngoài biên; chuyển danh từ trừu tượng thành thuộc tính; giữ danh từ nghiệp vụ làm Entity; gộp các vai trò người dùng thành `User`/`Account`).
   - Bẻ gãy mọi quan hệ `n-n` bằng thực thể liên kết trung gian (ví dụ `Booking`, `BookedRoom`, `UsedService`) và tách các lớp Thống kê (`RoomStat --|> Room`) theo Mục 7.8.2.
   - Đọc bảng sàng lọc 5 nhóm và ví dụ chi tiết tại `references/ooad-bce-class-sequence.md`.
   - *Hoàn thành khi:* Mọi danh từ trong đoạn văn mô tả đều được phân loại rõ ràng, không còn quan hệ `n-n` trực tiếp giữa hai Entity.

4. **Kỹ năng 4 — Xác định thuộc tính của lớp (Chương 7 & 8):**
   - Trích xuất thuộc tính từ trường nhập/xuất trong kịch bản UC và các danh từ trừu tượng đã chuyển hóa ở Kỹ năng 3.
   - Chuẩn hóa đủ 3 nguyên tắc: có khóa chính định danh (`id`), mọi thuộc tính dùng phạm vi `private (-)` và khai báo kiểu dữ liệu tường minh (`int`, `double`, `String`, `Date`, `Boolean`).
   - Đọc quy tắc chi tiết tại `references/ooad-bce-class-sequence.md`.
   - *Hoàn thành khi:* Mọi Entity cơ sở đều có khóa chính, `private (-)`, kiểu dữ liệu cụ thể và phủ hết dữ liệu vào/ra của kịch bản.

5. **Kỹ năng 5 — Phân tích 3 loại lớp BCE (Chương 7 - Mục 7.1):**
   - Tách rõ trách nhiệm theo chuỗi **Boundary (`View`/`Frm`) → Control (`Service`/`DAO`) → Entity (`Model`)**.
   - Đọc quy ước đặt tên và sơ đồ tại `references/ooad-bce-class-sequence.md`.
   - *Hoàn thành khi:* Giao diện, xử lý logic và dữ liệu lưu trữ tách biệt thành 3 lớp riêng, không gọi tắt từ Boundary sang dữ liệu thuần.

6. **Kỹ năng 6 — Xác định phương thức và xây dựng Sequence Diagram (Chương 7 Mục 7.4, 7.8.1 & Chương 8 Mục 8.4):**
   - Viết đủ kịch bản chuẩn (Normal Flow) và kịch bản ngoại lệ/thay thế (Alternative / Exception Flow) cho từng UC chính.
   - Gán phương thức theo 3 nguyên lý: **Ẩn giấu thông tin**, **Thiết kế hướng trách nhiệm** và **Nguyên lý Client**, sau đó ánh xạ theo 5 bước chuẩn `Actor → Boundary → Control → Entity → return → display`.
   - Đọc quy trình, 3 nguyên lý và mẫu PlantUML tại `references/ooad-bce-class-sequence.md`.
   - *Hoàn thành khi:* Mỗi UC chính có Sequence Diagram đủ luồng chuẩn/ngoại lệ, mọi thông điệp tương ứng với phương thức công khai trên lớp nhận và có giá trị trả về.

7. **Kỹ năng 7 — Tổng hợp và đặc tả quan hệ trên Class Diagram:**
   - Gắn đúng 5 loại quan hệ UML kèm bội số (Multiplicity): Kết hợp (`Association`), Kế thừa (`Generalization --|>`), Phụ thuộc (`Dependency ..>`), Thu nạp (`Aggregation ◇──`), Hợp thành (`Composition ◆──`).
   - Đọc chi tiết cách phân biệt và ví dụ PTIT tại `references/ooad-bce-class-sequence.md`.
   - *Hoàn thành khi:* Mọi liên kết đều đúng ngữ nghĩa vòng đời (đặc biệt phân biệt `◇` và `◆`), đủ bội số 2 đầu và khớp tên phương thức/thuộc tính với Sequence Diagram.

## Bảng tổng kết ánh xạ xuyên suốt (Cross-Traceability Matrix)

Đối soát toàn bộ tài liệu qua 4 tầng mô hình trước khi bàn giao để tránh đứt gãy giữa các chương:

| Thành phần ở Use Case (Chương 6) | Thành phần ở Sequence Diagram (Chương 7) | Thành phần ở Class Diagram (Chương 8) | Thành phần trong CSDL (Chương 8) |
|---|---|---|---|
| Actor | Đối tượng kích hoạt đầu tiên (Lifeline ngoài cùng) | Được mô hình hóa thành lớp `User` (nếu có tài khoản) | Bảng `tblUser` |
| Use Case chính | Một biểu đồ Sequence Diagram tương ứng | Tên hàm xử lý chính trong lớp Control / Service | Các giao tác nghiệp vụ |
| Dữ liệu vào/ra kịch bản | Tham số truyền trong thông điệp và giá trị `return` | Thuộc tính của lớp (`attributes`) | Cột / Trường dữ liệu (`columns`) |
| Đối tượng xử lý | Lifeline đại diện cho Model / Entity | Khối lớp Entity (`Room`, `Booking`, `Bill`…) | Bảng dữ liệu tương ứng (`tbl...`) |
| Quan hệ `<<include>>` | Một khối lệnh bắt buộc hoặc thông điệp gọi sang DAO/Service khác | Quan hệ phụ thuộc / gọi hàm giữa các Service / DAO | Ràng buộc khóa ngoại / Trigger |
| Quan hệ `<<extend>>` | Khối điều kiện `opt` hoặc nhánh `alt` | Hàm xử lý phụ phát sinh khi thỏa mãn điều kiện | Trạng thái cờ (`status` / `flag`) |

## Kiểm chứng & Audit bắt buộc trước bàn giao

Sau khi hoàn thiện mô hình hoặc tài liệu từ 7 kỹ năng trên, bắt buộc chạy vòng audit độc lập bằng skill `.agent/skills/se-doc-audit/SKILL.md` (đối chiếu trực tiếp `.agent/skills/se-doc-audit/references/Nhập môn công nghệ phần mềm.pdf`) để kiểm tra chéo trước khi bàn giao.
