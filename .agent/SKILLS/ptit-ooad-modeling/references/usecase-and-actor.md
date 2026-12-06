# Kỹ năng 1 & 2: Xác định Actor, Use Case và Quan hệ (Chương 6 - Mục 6.2.3)

Tài liệu tham chiếu chi tiết cho **Bước 1** và **Bước 2** của skill `ptit-ooad-modeling`, đối chiếu chuẩn giáo trình *Nhập môn Công nghệ phần mềm* (PTIT).

---

## KỸ NĂNG 1: XÁC ĐỊNH VÀ MÔ HÌNH HÓA ACTOR (TÁC NHÂN)

**Định nghĩa (Chương 6 - Mục 6.2.3):** Tác nhân là một thành viên của thế giới bên ngoài tương tác với sản phẩm phần mềm. Một tác nhân đóng một vai trò nhất định đối với hệ thống.

### 1.1 Các nguồn xác định Actor

1. **Tác nhân trực tiếp (Direct Actors):** Người trực tiếp ngồi trước màn hình thao tác trên giao diện phần mềm.
   - *Ví dụ:* Nhân viên lễ tân, Kế toán, Quản trị viên, Quản lý.
2. **Tác nhân gián tiếp (Indirect Actors):** Người không chạm vào máy tính nhưng sự hiện diện của họ kích hoạt giao dịch nghiệp vụ tại quầy hoặc qua điện thoại.
   - *Ví dụ:* Khách hàng mua vé tại quầy, Bạn đọc mượn sách.
3. **Tác nhân hệ thống ngoài (External Systems / Devices):** Hệ thống hoặc thiết bị phần cứng trao đổi dữ liệu với phần mềm.
   - *Ví dụ:* Cổng thanh toán ngân hàng, Hệ thống xác thực thẻ tín dụng, Camera / Thiết bị nhận diện khuôn mặt.

> **Lưu ý khi áp dụng cho hệ thống phân quyền theo miền / vai trò thực tế:** Actor phải phản ánh đúng vai trò thật được định nghĩa trong hệ thống, không tự đặt thêm Actor ảo nếu bản chất chỉ là một vai trò `Nhân viên` được gán quyền động theo miền nghiệp vụ của phòng ban. Khi tách quyền chuyên môn theo miền (ví dụ miền Nhân sự, miền Tiền lương), giữ đúng Actor thật (ví dụ `Nhân viên`, `Trưởng phòng`) và thể hiện điều kiện phân quyền bằng `<<include>> Kiểm tra phân quyền theo miền`.

### 1.2 Kỹ thuật chống "Nạp chồng tác nhân" (Actor Generalization `--|>`)

Khi có nhiều tác nhân cùng thực hiện một tập các chức năng cơ bản, giáo trình yêu cầu tạo một Actor cha mang tính tổng quát để các Actor con kế thừa, tránh vẽ chằng chịt các đường liên kết:

- **Công thức PTIT:** `Manager`, `Admin`, `Seller`, `Receptionist` đều là nhân viên công ty → tạo Actor cha là `Employee`, các vai trò cụ thể kế thừa (`--|>`) từ `Employee`.
- **Ví dụ trong doanh nghiệp:** `Giám đốc --|> Trưởng phòng --|> Nhân viên` (chỉ vẽ quan hệ kế thừa này khi vai trò cấp cao thực sự kế thừa toàn bộ quyền nghiệp vụ của cấp dưới; nếu cấp cao không thực hiện một số tác vụ tác nghiệp riêng của cấp dưới thì cho cả hai cùng kế thừa từ `Nhân viên`).

---

## KỸ NĂNG 2: XÁC ĐỊNH USE CASE VÀ MỐI QUAN HỆ TRONG BIỂU ĐỒ USE CASE

**Định nghĩa (Chương 6 - Mục 6.2.3):** Use Case mô hình hóa tương tác giữa hệ thống và tác nhân để đạt được một kết quả có giá trị cho người dùng.

### 2.1 Quy tắc trích xuất Use Case: Động từ + Bổ ngữ (`Verb + Noun`)

Quét mô tả bài toán, trích xuất các hành động thể hiện **mục tiêu nghiệp vụ hoàn chỉnh (Goal-driven)**:

- **Đúng mục tiêu:** *Đặt phòng khách sạn*, *Tra cứu phiếu lương*, *Gửi đơn nghỉ phép*, *Điểm danh khuôn mặt*.
- **Sai (bước thao tác vụn / nút bấm):** *Bấm nút tìm kiếm*, *Nhập mật khẩu*, *Hiển thị bảng*.
- **Sai (menu gom nhóm):** *Quản lý đơn từ*, *Quản lý hồ sơ* (đây là ranh giới phân hệ, vẽ bằng khung chữ nhật `rectangle` hoặc `package`, không vẽ bằng hình elip Use Case).

### 2.2 Thuật toán chọn quan hệ giữa các Use Case

```text
                       [Khi thực hiện Use Case A]
                                   │
          ┌────────────────────────┴────────────────────────┐
          ▼                                                 ▼
[Bắt buộc 100% phải qua B?]                      [Chỉ thực hiện B khi có điều kiện
          │                                        phát sinh hoặc tùy chọn thêm?]
          ▼                                                 │
 Dùng <<include>>                                           ▼
(Ví dụ: A ..> B : <<include>>)                       Dùng <<extend>>
                                                (Ví dụ: B ..> A : <<extend>>)
```

#### A. Kế thừa Use Case (`--|>`)
Áp dụng khi hai hoặc nhiều Use Case có cùng mục tiêu bản chất nhưng khác kênh thực hiện hoặc khác đối tượng cụ thể:
- **Ví dụ PTIT:** *Đặt phòng tại quầy* và *Đặt phòng qua điện thoại* `--|>` *Đặt phòng*.
- **Hệ thống chấm công:** *Điểm danh vào ca* và *Điểm danh ra ca* `--|>` *Điểm danh khuôn mặt*.

#### B. Quan hệ `<<include>>` (Bắt buộc)
Dùng để bóc tách các khâu kiểm tra, xác thực tiên quyết hoặc logic chia sẻ chung luôn xảy ra (100%) mỗi khi ca cơ sở chạy:
- **Ví dụ PTIT:** *Đặt phòng* `<<include>>` *Tìm phòng trống*, *Tìm khách hàng*.
- **Hệ thống chấm công:** *Điểm danh khuôn mặt* `<<include>>` *Kiểm tra tọa độ GPS*, *Quét khuôn mặt chống giả mạo*; các nghiệp vụ theo miền `<<include>>` *Kiểm tra phân quyền theo miền*.
- **Lưu ý tuyệt đối:** Không `<<include>>` *Đăng nhập* vào các Use Case nghiệp vụ (*Đăng nhập* là tiền điều kiện — Precondition).

#### C. Quan hệ `<<extend>>` (Mở rộng / Ngoại lệ)
Ca cơ sở (Base UC) phải độc lập hoàn chỉnh; ca mở rộng là luồng rẽ nhánh có điều kiện hoặc tùy chọn thêm (không dùng `<<extend>>` để gom CRUD Thêm–Sửa–Xóa):
- **Ví dụ PTIT:**
  - Khi *Nhận phòng*, nếu khách có nhu cầu trả trước mới kích hoạt *Thanh toán trước* (`Pre-payment ..> Checkin : <<extend>>`).
  - Khi *Đặt phòng*, nếu khách chưa có thông tin mới gọi *Thêm khách hàng mới* (`Add client ..> Book room : <<extend>>`).
- **Ví dụ doanh nghiệp:** Khi *Xem phiếu lương*, nếu có sai lệch mới gọi *Gửi phản hồi khiếu nại lương* (`Gửi phản hồi khiếu nại lương ..> Xem phiếu lương : <<extend>>`).
