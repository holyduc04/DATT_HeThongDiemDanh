# Kỹ năng 3–7: Thực thể, Thuộc tính, BCE, Sequence và Class Diagram (Chương 7 & 8)

Tài liệu tham chiếu chi tiết cho các **Bước 3 đến 7** của skill `ptit-ooad-modeling`, đối chiếu chuẩn giáo trình *Nhập môn Công nghệ phần mềm* (PTIT).

---

## KỸ NĂNG 3: XÁC ĐỊNH LỚP THỰC THỂ (ENTITY CLASSES) TỪ BÀI TOÁN

**Định nghĩa (Chương 7 - Mục 7.1 & 7.5.1):** Lớp thực thể mô hình hóa các thông tin được lưu trữ lâu dài trong hệ thống.

Áp dụng phương pháp phân tích ngữ pháp **trích rút danh từ (Noun Extraction)** qua các bước chặt chẽ:

### Bước 3.1: Viết đoạn văn mô tả súc tích bài toán (1 đoạn văn duy nhất)
Tóm lược toàn bộ luồng luân chuyển dữ liệu và xử lý của hệ thống trong 1 đoạn văn duy nhất (như mẫu bài toán thang máy hoặc quản lý khách sạn trong giáo trình PTIT).

### Bước 3.2: Liệt kê danh từ và áp dụng bộ quy tắc sàng lọc
Gạch chân tất cả các danh từ xuất hiện trong đoạn văn và đưa vào bảng sàng lọc 5 nhóm:

| Danh mục danh từ | Tiêu chí đánh giá theo PTIT | Kết luận xử lý |
|---|---|---|
| 1. Danh từ chung chung / mơ hồ | Không đại diện cho đối tượng cụ thể nào cần lưu trữ (*Hệ thống, Dữ liệu, Thông tin*) | **LOẠI BỎ** |
| 2. Danh từ ngoài biên (Boundary) | Thiết bị phần cứng, môi trường vật lý (*Điện thoại, Bàn phím, Quầy, Tòa nhà, Cửa*) | **LOẠI BỎ** |
| 3. Danh từ trừu tượng / Giá trị | Biểu thị một đại lượng đo lường, không có hành vi riêng (*Phí, Lệ phí, Tiền, Sự di chuyển*) | **CHUYỂN THÀNH THUỘC TÍNH** của thực thể khác |
| 4. Danh từ chỉ đối tượng nghiệp vụ | Chứa nhiều thuộc tính, phát sinh vòng đời và cần lưu vết (*Phòng, Khách sạn, Khách hàng, Hóa đơn, Dịch vụ*) | **GIỮ LẠI LÀM LỚP THỰC THỂ (ENTITY)** |
| 5. Danh từ chỉ các vai trò người dùng | *Quản lý, Bán hàng, Lễ tân* đều cùng bản chất là tài khoản đăng nhập vào phần mềm | **GỘP CHUNG THÀNH LỚP** `User` (hoặc `Account`) |

### Bước 3.3: Kỹ thuật bẻ gãy quan hệ Nhiều - Nhiều (`n-n`) để tìm Thực thể liên kết
Trong phân tích hướng đối tượng, nếu hai thực thể có quan hệ `n-n`, bắt buộc phải xuất hiện một lớp thực thể trung gian (**Associative Entity**) làm cầu nối:

- **Ví dụ PTIT (Trang 107):**
  - `Client` đặt nhiều `Room`, 1 `Room` được đặt bởi nhiều `Client` → xuất hiện lớp trung gian `Booking`.
  - 1 `Booking` có thể đặt nhiều phòng (khách đoàn), 1 `Room` xuất hiện trong nhiều `Booking` → xuất hiện lớp trung gian `BookedRoom` (chứa ngày checkin, checkout thực tế).
  - 1 `BookedRoom` dùng nhiều `Service`, 1 `Service` dùng ở nhiều phòng → xuất hiện lớp trung gian `UsedService` (chứa số lượng dùng).

### Bước 3.4: Trích rút các lớp Thống kê (Statistics Classes)
Giáo trình PTIT (Mục 7.8.2 - Trang 108) hướng dẫn: các thực thể phục vụ báo cáo thống kê sẽ **kế thừa từ thực thể gốc** để tái sử dụng thuộc tính:
- `RoomStat` kế thừa `Room` (bổ sung: `fillday`, `revenue`, `fillrate`).
- `ClientStat` kế thừa `Client` (bổ sung: `day`, `payment`).
- `ServiceStat` kế thừa `Service`.

---

## KỸ NĂNG 4: XÁC ĐỊNH THUỘC TÍNH (ATTRIBUTES) CỦA LỚP

**Định nghĩa (Chương 7 & 8):** Thuộc tính là các biến trạng thái phản ánh đặc trưng của thực thể.

### 4.1 Nguồn trích xuất thuộc tính
1. **Từ bản mô tả nghiệp vụ và kịch bản (Scenario):** Tìm các thông tin chi tiết được người dùng nhập vào màn hình hoặc hệ thống hiển thị ra bảng.
   - *Ví dụ:* Khi sửa phòng, quản lý thấy `id`, `name`, `type`, `price`, `description` → đây là các thuộc tính của lớp `Room`.
2. **Từ danh từ trừu tượng đã chuyển hóa ở Kỹ năng 3:** *Giá phòng, Số ngày ở, Tiền phạt, Chiết khấu* → chuyển thành thuộc tính của lớp tương ứng.

### 4.2 Quy tắc chuẩn hóa thuộc tính cho Class Diagram
- **Khóa chính (ID):** Mọi lớp thực thể cơ sở (không kế thừa) đều phải có thuộc tính định danh duy nhất (ví dụ: `id: int` hoặc `ID: String`).
- **Tính bao đóng (Encapsulation):** Toàn bộ thuộc tính phải mang phạm vi truy cập `private` (dấu `-`).
- **Gán kiểu dữ liệu cụ thể (Strong Typing):** Trong pha thiết kế (Chương 8), mọi thuộc tính bắt buộc phải gắn kiểu dữ liệu tường minh: `int`, `float`/`double`, `String`, `Date`, `Boolean`.

---

## KỸ NĂNG 5: PHÂN TÍCH 3 LOẠI LỚP BCE (BOUNDARY - CONTROL - ENTITY)

**Định nghĩa (Chương 7 - Mục 7.1 - Trang 91):** Phân tách hệ thống theo 3 kiểu lớp để đảm bảo tính mềm dẻo, dễ bảo trì và phân công lập trình:

```text
┌─────────────────────────┐       ┌─────────────────────────┐       ┌─────────────────────────┐
│  Lớp Biên (Boundary)    │ ───>  │ Lớp Điều khiển (Control)│ ───>  │  Lớp Thực thể (Entity)  │
│    (Ký hiệu: ─||)       │       │     (Ký hiệu: ─○>)      │       │     (Ký hiệu: ─○─)      │
└─────────────────────────┘       └─────────────────────────┘       └─────────────────────────┘
  Màn hình, Form, API               Xử lý logic, Tính toán            Dữ liệu lâu bền, Database
```

- **Lớp biên (`Boundary Class` — `View`/`Frm`):** Đại diện cho giao diện tương tác với Actor.
  - *Quy tắc đặt tên:* Tên chức năng/màn hình + `View` (mức Phân tích) hoặc `Frm` (mức Thiết kế GUI). Ví dụ: `LoginFrm`, `SearchRoomFrm`, `EditRoomFrm`, `ConfirmFrm`.
- **Lớp điều khiển (`Control Class` — `Service`/`DAO`):** Đảm nhận các tính toán phức tạp, giải thuật và điều phối dữ liệu.
  - Trong mô hình dữ liệu (Chương 8 & 9), Control thường được hiện thực hóa bằng các lớp `DAO` / `Service` tương ứng với từng thực thể (`UserDAO`, `RoomDAO`, `BookingDAO`).
- **Lớp thực thể (`Entity Class` — `Model`):** Các đối tượng chứa dữ liệu thuần túy đã trích xuất từ Kỹ năng 3 (`User`, `Room`, `Client`, `Booking`).

---

## KỸ NĂNG 6: XÁC ĐỊNH PHƯƠNG THỨC (METHODS) VÀ XÂY DỰNG BIỂU ĐỒ TUẦN TỰ (SEQUENCE DIAGRAM)

### 6.1 Quy trình viết kịch bản (Scenario) — Tiền đề vẽ Sequence Diagram
Mỗi Use Case cần được mô tả thành các bước tương tác dạng hội thoại giữa Actor và Hệ thống (Chương 7 - Mục 7.4 & 7.8.1):
- **Kịch bản chuẩn (Normal Flow):** Mô tả các bước chạy thành công từ đầu đến cuối.
- **Kịch bản ngoại lệ / thay thế (Alternative / Exception Flow):** Mô tả khi phát sinh lỗi, dữ liệu trống hoặc hủy giao dịch.

### 6.2 Ba nguyên lý gán Phương thức (Methods) cho các Lớp (Chương 8 - Mục 8.4)
1. **Nguyên lý 1 — Ẩn giấu thông tin (Information Hiding):** Dữ liệu của thực thể nào thì chính thực thể đó chịu trách nhiệm thao tác.
2. **Nguyên lý 2 — Thiết kế hướng trách nhiệm (Responsibility-Driven Design):** Trách nhiệm thực hiện thuộc về đối tượng sở hữu thông tin để làm việc đó.
   - *Ví dụ bài toán thang máy (Trang 131):* Bộ điều khiển không tự bật nút thang máy, mà gửi thông điệp yêu cầu lớp `NutThangMay` tự gọi hàm `turnOnButton()`.
3. **Nguyên lý 3 — Nguyên lý Client:** Nếu một phương thức xử lý được gọi bởi nhiều client/màn hình khác nhau thì gán phương thức đó cho đối tượng dịch vụ (`Service`/`DAO`/`Entity`) xử lý chứ không viết tại giao diện.

### 6.3 Quy tắc ánh xạ 5 bước luồng thông điệp trên Sequence Diagram
1. **Bước 1:** Actor tương tác (click / nhập liệu) lên `Boundary` (`Frm`/`View`).
2. **Bước 2:** `Boundary` bắt sự kiện và gọi hàm xử lý của tầng `Control` (`DAO`/`Service`).
3. **Bước 3:** `Control` gọi `Entity` để đóng gói dữ liệu (`set...`, `get...`) hoặc kiểm tra quy tắc nghiệp vụ.
4. **Bước 4:** `Control` trả kết quả (`return`) về cho `Boundary`.
5. **Bước 5:** `Boundary` hiển thị (`display`) kết quả cho Actor.

```plantuml
@startuml
autonumber
actor "Actor" as User
boundary "Boundary (View/Frm)" as View
control "Control (Service/DAO)" as Ctrl
entity "Entity (Model)" as Model

User -> View : 1. Thao tác / Click chức năng
activate View
View -> Ctrl : 2. Gọi hàm nghiệp vụ (methodName)
activate Ctrl
Ctrl -> Model : 3. Đóng gói / Lấy dữ liệu (getter/setter)
activate Model
Model --> Ctrl : 4. Trả về đối tượng dữ liệu
deactivate Model
Ctrl --> View : 5. Trả về kết quả (boolean / DataDTO)
deactivate Ctrl
View --> User : 6. Hiển thị thông báo / Bảng dữ liệu
deactivate View
@enduml
```

---

## KỸ NĂNG 7: TỔNG HỢP VÀ ĐẶC TẢ CÁC MỐI QUAN HỆ TRÊN CLASS DIAGRAM

Khi nối các lớp trong biểu đồ lớp thiết kế chi tiết (`Detailed Class Diagram`), cần phân biệt chính xác 5 loại quan hệ theo chuẩn UML:

```text
1. Kết hợp (Association)       : ─────────────
2. Kế thừa (Generalization)    : ───────────▷
3. Phụ thuộc (Dependency)      : - - - - - - >
4. Thu nạp (Aggregation)       : ◇──────────── (Hình thoi rỗng)
5. Hợp thành (Composition)     : ◆──────────── (Hình thoi đặc)
```

1. **Association (Kết hợp thông thường) & Bội số (`Multiplicity`):**
   - Thể hiện mối liên kết giữa 2 đối tượng độc lập. Luôn ghi rõ chỉ số số lượng ở 2 đầu: `1 - 1..*` (1 khách sạn có nhiều phòng); `1 - 0..*` (1 khách hàng có thể có hoặc chưa có hóa đơn).
2. **Generalization (Kế thừa `--|>`):**
   - Quan hệ *"Là một loại của"* (`is-a-kind-of`). Lớp con kế thừa toàn bộ thuộc tính và phương thức của lớp cha.
   - *Ví dụ PTIT:* `RoomStat` kế thừa `Room`; `UserDAO` kế thừa `DAO`.
3. **Aggregation (Thu nạp `◇`):**
   - Quan hệ *"Sở hữu lỏng lẻo"* (Toàn thể - Bộ phận). Nếu đối tượng cha bị hủy, đối tượng con vẫn tồn tại độc lập.
   - *Ví dụ:* `Phòng ban ◇── Nhân viên` (xóa phòng ban thì nhân viên vẫn tồn tại trong công ty).
4. **Composition (Hợp thành `◆`):**
   - Quan hệ *"Sở hữu sống chết"* (Ràng buộc chặt chẽ). Nếu đối tượng cha bị xóa thì đối tượng con bị hủy theo.
   - *Ví dụ PTIT (Trang 133):* `Booking ◆── BookedRoom` (hủy đơn đặt phòng thì các dòng chi tiết phòng đặt trong đơn đó không còn ý nghĩa).
5. **Dependency (Phụ thuộc `..>`):**
   - Lớp này sử dụng lớp kia làm tham số truyền vào hoặc giá trị trả về trong một phương thức ngắn hạn.
   - *Ví dụ:* `RoomDAO ..> Room` qua chữ ký hàm `+ updateRoom(r: Room): boolean`.
