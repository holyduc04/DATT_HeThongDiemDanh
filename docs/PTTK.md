cat > docs/phan-tich-thiet-ke-he-thong.md <<'EOF'
# TÀI LIỆU PHÂN TÍCH VÀ THIẾT KẾ HỆ THỐNG

## Hệ thống Chấm công Thông minh & Tính lương Tự động
### (Smart Attendance & Payroll System)

| | |
|---|---|
| **Mã dự án** | DATT-HeThongDiemDanh |
| **Loại tài liệu** | Software Analysis & Design Document (SAD) |
| **Phiên bản** | 1.0 |
| **Ngày lập** | 10/09/2026 |
| **Nhóm thực hiện** | Nhóm 2 thành viên — Đồ án tốt nghiệp |
| **Trạng thái** | Mô tả hệ thống đã hiện thực (as-built) + phần thiết kế mở rộng |

---

## MỤC LỤC

**PHẦN I — TỔNG QUAN**
1. [Mục đích và phạm vi tài liệu](#1-mục-đích-và-phạm-vi-tài-liệu)
2. [Thuật ngữ và từ viết tắt](#2-thuật-ngữ-và-từ-viết-tắt)

**PHẦN II — PHÂN TÍCH HỆ THỐNG**

3. [Khảo sát hiện trạng và phát biểu bài toán](#3-khảo-sát-hiện-trạng-và-phát-biểu-bài-toán)
4. [Tác nhân của hệ thống](#4-tác-nhân-của-hệ-thống)
5. [Yêu cầu chức năng](#5-yêu-cầu-chức-năng)
6. [Yêu cầu phi chức năng](#6-yêu-cầu-phi-chức-năng)
7. [Mô hình ca sử dụng (Use Case)](#7-mô-hình-ca-sử-dụng-use-case)
8. [Đặc tả chi tiết các ca sử dụng trọng tâm](#8-đặc-tả-chi-tiết-các-ca-sử-dụng-trọng-tâm)
9. [Biểu đồ hoạt động](#9-biểu-đồ-hoạt-động)
10. [Biểu đồ tuần tự](#10-biểu-đồ-tuần-tự)
11. [Mô hình lớp miền nghiệp vụ](#11-mô-hình-lớp-miền-nghiệp-vụ)

**PHẦN III — THIẾT KẾ HỆ THỐNG**

12. [Thiết kế kiến trúc](#12-thiết-kế-kiến-trúc)
13. [Thiết kế cơ sở dữ liệu](#13-thiết-kế-cơ-sở-dữ-liệu)
14. [Thiết kế giao diện lập trình (API)](#14-thiết-kế-giao-diện-lập-trình-api)
15. [Thiết kế bảo mật và phân quyền](#15-thiết-kế-bảo-mật-và-phân-quyền)
16. [Thiết kế các thuật toán nghiệp vụ cốt lõi](#16-thiết-kế-các-thuật-toán-nghiệp-vụ-cốt-lõi)
17. [Thiết kế giao diện người dùng](#17-thiết-kế-giao-diện-người-dùng)
18. [Thiết kế tác vụ nền và thông báo](#18-thiết-kế-tác-vụ-nền-và-thông-báo)

**PHẦN IV — TRIỂN KHAI, KIỂM THỬ, ĐÁNH GIÁ**

19. [Thiết kế triển khai](#19-thiết-kế-triển-khai)
20. [Kế hoạch kiểm thử](#20-kế-hoạch-kiểm-thử)
21. [Đánh giá, hạn chế và hướng phát triển](#21-đánh-giá-hạn-chế-và-hướng-phát-triển)

---
---

# PHẦN I — TỔNG QUAN

## 1. Mục đích và phạm vi tài liệu

### 1.1. Mục đích

Tài liệu mô tả đầy đủ quá trình **phân tích** và **thiết kế** hệ thống chấm công thông minh, làm cơ sở cho:

- Hội đồng chấm đồ án đánh giá mức độ hoàn chỉnh về mặt kỹ nghệ phần mềm.
- Nhóm phát triển thống nhất mô hình nghiệp vụ, cấu trúc dữ liệu và giao diện lập trình trước khi viết mã.
- Người bảo trì sau này hiểu được *vì sao* hệ thống có hình dạng hiện tại.

### 1.2. Phạm vi hệ thống

Hệ thống **bao gồm**:

- Điểm danh vào/ra bằng nhận diện khuôn mặt kết hợp hàng rào địa lý GPS.
- Quản lý ca làm việc (kể cả ca đêm xuyên ngày) và lịch phân ca theo từng ngày.
- Quy trình đơn từ trực tuyến: nghỉ phép, tăng ca, làm việc từ xa, đổi ca, giải trình chấm công.
- Chốt công tự động hằng đêm và gửi email cảnh báo.
- Tổng hợp báo cáo, bảng lương và xuất Excel.
- Phân quyền ba vai trò và nhật ký kiểm toán.

Hệ thống **không bao gồm** (nằm ngoài phạm vi đồ án):

- Tích hợp thiết bị phần cứng chuyên dụng (máy chấm công vân tay, thẻ từ, camera IP).
- Kết nối phần mềm kế toán / bảo hiểm xã hội / thuế TNCN.
- Quản lý tuyển dụng, đào tạo, đánh giá KPI.
- Tính lương theo quy định pháp luật đầy đủ (BHXH, thuế lũy tiến) — hiện chỉ là mô hình lương giản lược.

### 1.3. Tài liệu liên quan

| Tài liệu | Nội dung |
|---|---|
| `README.md` | Mô tả tính năng, hướng dẫn cài đặt (tiếng Việt, là tài liệu gốc) |
| `docs/attendance-edge-cases.md` | Các trường hợp biên của nghiệp vụ chấm công |
| `docs/danh-gia-datt-va-huong-do-an.md` | Đánh giá hiện trạng và định hướng phát triển đồ án |
| `CLAUDE.md` | Quy ước kỹ thuật nội bộ cho công cụ hỗ trợ phát triển |

---

## 2. Thuật ngữ và từ viết tắt

| Thuật ngữ | Giải thích |
|---|---|
| **Face Encoding** | Vector đặc trưng khuôn mặt 128 chiều, sinh bởi mạng ResNet của thư viện `dlib`/`face_recognition` |
| **Euclidean Distance** | Khoảng cách Euclid giữa hai vector 128D; càng nhỏ càng giống nhau |
| **Tolerance** | Ngưỡng chấp nhận khớp mặt; hệ thống dùng `0.45` |
| **Geofencing** | Hàng rào địa lý — chỉ cho phép thao tác khi thiết bị nằm trong bán kính cho phép |
| **Haversine** | Công thức tính khoảng cách giữa hai điểm trên mặt cầu theo kinh/vĩ độ |
| **JWT** | JSON Web Token — chuỗi token tự chứa dùng xác thực không trạng thái |
| **RBAC** | Role-Based Access Control — phân quyền theo vai trò |
| **STOMP / SockJS** | Giao thức nhắn tin trên WebSocket, dùng đẩy thông báo thời gian thực |
| **Ca đêm xuyên ngày** | Ca có `giờ kết thúc < giờ bắt đầu`, ví dụ 22:00 → 06:00 |
| **Chốt công** | Tác vụ nền chạy cuối ngày để kết sổ trạng thái điểm danh |
| **PWA** | Progressive Web App — web có thể cài đặt như ứng dụng di động |
| **OT** | Overtime — tăng ca |
| **Audit Log** | Nhật ký kiểm toán, lưu vết mọi thay đổi nhạy cảm |

---
---

# PHẦN II — PHÂN TÍCH HỆ THỐNG

## 3. Khảo sát hiện trạng và phát biểu bài toán

### 3.1. Hiện trạng nghiệp vụ chấm công thủ công

Qua khảo sát các doanh nghiệp vừa và nhỏ, quy trình chấm công phổ biến hiện nay tồn tại dưới ba dạng:

| Hình thức | Cách làm | Nhược điểm |
|---|---|---|
| **Ký sổ giấy** | Nhân viên ký tên vào sổ đầu giờ | Ký hộ, ký lùi giờ, tổng hợp cuối tháng thủ công, dễ sai sót |
| **Thẻ từ / vân tay** | Quẹt thẻ tại cửa | Mượn thẻ; chi phí thiết bị; vân tay bẩn/ướt không nhận; không hỗ trợ làm việc từ xa |
| **Excel thủ công** | Trưởng phòng tổng hợp file | Mất 1–3 ngày công/tháng, không có nguồn dữ liệu gốc để đối soát |

### 3.2. Các vấn đề cần giải quyết

| Mã | Vấn đề | Hệ quả |
|---|---|---|
| P1 | Điểm danh hộ (buddy punching) | Sai lệch dữ liệu công, thất thoát chi phí lương |
| P2 | Gian lận vị trí — chấm công khi chưa đến nơi làm việc | Không phản ánh đúng thời gian có mặt |
| P3 | Không có bằng chứng đối soát khi tranh chấp công | Khó xử lý khiếu nại |
| P4 | Ca làm việc thay đổi linh hoạt, ca đêm xuyên ngày | Công thức tính công thủ công sai |
| P5 | Quy trình đơn từ chạy qua giấy/chat, không lưu vết | Duyệt chậm, thất lạc, không truy được trách nhiệm |
| P6 | Tổng hợp công và tính lương thủ công | Tốn công, sai số |
| P7 | Nhân viên không biết công của mình cho đến cuối tháng | Phát hiện sai sót quá muộn |

### 3.3. Mục tiêu của hệ thống

| Mã | Mục tiêu | Giải pháp tương ứng | Giải quyết |
|---|---|---|---|
| M1 | Xác thực đúng người | Nhận diện khuôn mặt 128D, ngưỡng 0.45 | P1 |
| M2 | Xác thực đúng nơi | Geofencing Haversine, bán kính 100 m | P2 |
| M3 | Lưu bằng chứng | Ảnh chụp khoảnh khắc check-in/out lưu trên Cloudinary | P3 |
| M4 | Tính công chính xác theo ca | `getEffectiveShift` theo từng ngày + nhánh xử lý ca đêm riêng | P4 |
| M5 | Số hóa đơn từ | 5 loại đơn + duyệt trực tuyến + thông báo WebSocket + audit log | P5 |
| M6 | Tự động hóa tổng hợp | Chốt công 23:00 hằng ngày + bảng lương + xuất Excel | P6 |
| M7 | Minh bạch với nhân viên | Dashboard cá nhân, lịch sử điểm danh, đơn giải trình | P7 |

---

## 4. Tác nhân của hệ thống

```mermaid
flowchart LR
    NV["👤 Nhân viên<br/>ROLE_EMPLOYEE"]
    QL["👔 Quản lý<br/>ROLE_MANAGER"]
    AD["🛡️ Quản trị viên<br/>ROLE_ADMIN"]
    SC["⏰ Bộ hẹn giờ<br/>(tác nhân hệ thống)"]
    AI["🤖 Dịch vụ AI<br/>(hệ thống ngoài)"]
    MAIL["✉️ SMTP Gmail<br/>(hệ thống ngoài)"]
    CLD["☁️ Cloudinary<br/>(hệ thống ngoài)"]

    NV --> HT[["HỆ THỐNG CHẤM CÔNG"]]
    QL --> HT
    AD --> HT
    SC --> HT
    HT --> AI
    HT --> MAIL
    HT --> CLD
```

| Tác nhân | Mô tả | Quyền hạn chính |
|---|---|---|
| **Nhân viên** (`ROLE_EMPLOYEE`) | Người lao động thực hiện chấm công hằng ngày | Check-in/out, xem công cá nhân, gửi 5 loại đơn |
| **Quản lý** (`ROLE_MANAGER`) | Trưởng bộ phận | Toàn quyền nhân viên + duyệt đơn + xem dashboard + xuất báo cáo + chốt công thủ công |
| **Quản trị viên** (`ROLE_ADMIN`) | Quản trị hệ thống | Toàn quyền quản lý + CRUD người dùng, ca làm việc, đăng ký khuôn mặt, xem audit log, bảng lương |
| **Bộ hẹn giờ** | Tác nhân hệ thống, kích hoạt theo cron `0 0 23 * * *` | Chốt công, đánh dấu vắng mặt / quên check-out, gửi email |
| **Dịch vụ AI** | Hệ thống ngoài (Flask, cổng 5000) | Trích xuất và so khớp vector khuôn mặt |
| **SMTP / Cloudinary** | Hệ thống ngoài | Gửi email; lưu trữ ảnh |

> **Lưu ý thiết kế:** vai trò trong hệ thống là **phân cấp bao hàm** — Quản lý có mọi quyền của Nhân viên, Quản trị viên có gần như mọi quyền của Quản lý. Riêng dashboard tổng hợp mở cho cả Admin và Manager (`/api/v1/admin/dashboard/**`), còn các thao tác CRUD người dùng và ca chỉ dành cho Admin.

---

## 5. Yêu cầu chức năng

### 5.1. Nhóm F1 — Xác thực và quản lý tài khoản

| Mã | Yêu cầu | Tác nhân | Trạng thái |
|---|---|---|---|
| F1.1 | Đăng nhập bằng email + mật khẩu, trả về JWT chứa `id`, `role`, `status`, `mustChangePassword` | Tất cả | ✅ Đã có |
| F1.2 | Bắt buộc đổi mật khẩu ở lần đăng nhập đầu tiên (tài khoản do Admin tạo) | Tất cả | ✅ Đã có |
| F1.3 | Quên mật khẩu — gửi token đặt lại qua email, token có hạn | Tất cả | ✅ Đã có |
| F1.4 | Đặt lại mật khẩu bằng token | Tất cả | ✅ Đã có |
| F1.5 | Chặn đăng nhập / chặn truy cập tài khoản trạng thái `INACTIVE` | Hệ thống | ✅ Đã có |

### 5.2. Nhóm F2 — Điểm danh

| Mã | Yêu cầu | Tác nhân | Trạng thái |
|---|---|---|---|
| F2.1 | Check-in bằng khuôn mặt: kiểm tra GPS → nhận diện mặt → lưu ảnh → tính trạng thái | Nhân viên | ✅ Đã có |
| F2.2 | Check-out bằng khuôn mặt: tương tự, tính số phút làm việc thực tế | Nhân viên | ✅ Đã có |
| F2.3 | Tra cứu trạng thái điểm danh trong ngày | Nhân viên | ✅ Đã có |
| F2.4 | Chặn check-in trùng trong cùng một ngày | Hệ thống | ✅ Đã có |
| F2.5 | Chấm công từ xa: gửi yêu cầu kèm lý do, chờ duyệt | Nhân viên | ✅ Đã có |
| F2.6 | Duyệt / từ chối yêu cầu chấm công từ xa | Quản lý, Admin | ✅ Đã có |
| F2.7 | Check-out thủ công cho nhân viên quên check-out | Quản lý, Admin | ✅ Đã có |
| F2.8 | Phát hiện giả mạo khuôn mặt (ảnh chụp lại màn hình, video) | Hệ thống | ⏳ Đề xuất mở rộng |

### 5.3. Nhóm F3 — Ca làm việc và lịch phân ca

| Mã | Yêu cầu | Tác nhân | Trạng thái |
|---|---|---|---|
| F3.1 | CRUD danh mục ca làm việc (tên ca, giờ bắt đầu, giờ kết thúc) | Admin | ✅ Đã có |
| F3.2 | Gán ca mặc định cho từng nhân viên | Admin | ✅ Đã có |
| F3.3 | Phân ca theo ngày cụ thể, ghi đè ca mặc định | Admin, Quản lý | ✅ Đã có |
| F3.4 | Hỗ trợ ca đêm xuyên ngày trong mọi công thức tính | Hệ thống | ✅ Đã có |
| F3.5 | Nhân viên gửi đơn xin đổi ca cho một ngày | Nhân viên | ✅ Đã có |
| F3.6 | Duyệt đơn đổi ca → tự sinh bản ghi phân ca ngày đó | Quản lý, Admin | ✅ Đã có |

### 5.4. Nhóm F4 — Đơn từ và phê duyệt

| Mã | Yêu cầu | Tác nhân | Trạng thái |
|---|---|---|---|
| F4.1 | Gửi đơn nghỉ phép (`NGHI_PHEP`) theo khoảng ngày, kèm lý do | Nhân viên | ✅ Đã có |
| F4.2 | Gửi đơn tăng ca (`OT`) | Nhân viên | ✅ Đã có |
| F4.3 | Duyệt / từ chối đơn, tự động trừ quỹ phép năm khi duyệt nghỉ phép | Quản lý, Admin | ✅ Đã có |
| F4.4 | Gửi đơn giải trình chấm công kèm giờ vào/ra đề nghị | Nhân viên | ✅ Đã có |
| F4.5 | Duyệt đơn giải trình → ghi đè giờ điểm danh + ghi audit log | Quản lý, Admin | ✅ Đã có |
| F4.6 | Đẩy thông báo thời gian thực tới màn hình duyệt khi có đơn mới | Hệ thống | ✅ Đã có |
| F4.7 | Xem danh sách đơn của bản thân / đơn chờ duyệt | Tất cả | ✅ Đã có |

### 5.5. Nhóm F5 — Báo cáo và tính lương

| Mã | Yêu cầu | Tác nhân | Trạng thái |
|---|---|---|---|
| F5.1 | Xem lịch sử điểm danh cá nhân theo khoảng thời gian | Nhân viên | ✅ Đã có |
| F5.2 | Thống kê cá nhân theo tháng (đúng giờ / muộn / vắng) | Nhân viên | ✅ Đã có |
| F5.3 | Xem bản ghi điểm danh toàn công ty theo ngày, lọc theo phòng ban | Quản lý, Admin | ✅ Đã có |
| F5.4 | Thống kê tổng hợp theo tháng | Quản lý, Admin | ✅ Đã có |
| F5.5 | Xuất báo cáo điểm danh ra Excel (Apache POI) | Quản lý, Admin | ✅ Đã có |
| F5.6 | Tính bảng lương tháng: ngày công, phạt muộn/về sớm, lương thực nhận | Admin | ✅ Đã có |
| F5.7 | Xuất bảng lương ra Excel | Admin | ✅ Đã có |
| F5.8 | Dashboard tổng quan (số nhân sự, đi làm hôm nay, đơn chờ duyệt) | Quản lý, Admin | ✅ Đã có |

### 5.6. Nhóm F6 — Quản trị hệ thống

| Mã | Yêu cầu | Tác nhân | Trạng thái |
|---|---|---|---|
| F6.1 | Tạo tài khoản nhân viên, sinh mật khẩu tạm, gửi email kích hoạt | Admin | ✅ Đã có |
| F6.2 | Đăng ký khuôn mặt: tải ảnh → trích xuất vector 128D → lưu vào hồ sơ | Admin | ✅ Đã có |
| F6.3 | Sửa / vô hiệu hóa / xóa tài khoản | Admin | ✅ Đã có |
| F6.4 | Xem nhật ký kiểm toán | Admin | ✅ Đã có |

### 5.7. Nhóm F7 — Tự động hóa

| Mã | Yêu cầu | Tác nhân | Trạng thái |
|---|---|---|---|
| F7.1 | Chốt công lúc 23:00: đánh dấu `VẮNG MẶT` cho người không check-in | Bộ hẹn giờ | ✅ Đã có |
| F7.2 | Đánh dấu `QUÊN CHECK-OUT` cho người mở ca mà không đóng | Bộ hẹn giờ | ✅ Đã có |
| F7.3 | Bỏ qua ngày nghỉ (theo cấu hình `attendance.working-days`), bỏ qua Admin và tài khoản không `ACTIVE` | Bộ hẹn giờ | ✅ Đã có |
| F7.4 | Gửi email cảnh báo tới từng nhân viên vi phạm | Bộ hẹn giờ | ✅ Đã có |

---

## 6. Yêu cầu phi chức năng

| Mã | Loại | Yêu cầu | Cách hiện thực / đo lường |
|---|---|---|---|
| NF1 | **Hiệu năng** | Một lượt check-in hoàn tất < 5 giây | Timeout gọi AI: kết nối 3 s, đọc 15 s; nhận diện 1:1 nên độ phức tạp O(1) theo số nhân viên |
| NF2 | **Hiệu năng** | Tác vụ chốt công không truy vấn theo từng người | Nạp toàn bộ user + attendance của ngày vào bộ nhớ, join trong luồng — độ phức tạp O(n) thay vì O(n) truy vấn |
| NF3 | **Bảo mật** | Mật khẩu không lưu dạng rõ | BCrypt qua `PasswordEncoder` |
| NF4 | **Bảo mật** | Mọi API nghiệp vụ yêu cầu xác thực | Chuỗi matcher trong `SecurityConfig`, `anyRequest().permitAll()` chỉ áp dụng cho trang tĩnh |
| NF5 | **Bảo mật** | Gọi dịch vụ AI phải có khóa | Header `X-API-Key`, dịch vụ từ chối khởi động nếu thiếu khóa ở môi trường production |
| NF6 | **Bảo mật** | Vector khuôn mặt và mật khẩu không lộ ra API | `@JsonIgnore` trên `password`, `resetToken`; `faceEncoding` chỉ dùng nội bộ |
| NF7 | **Khả dụng** | Dịch vụ AI chết không làm sập backend | `FaceAiClient` nuốt ngoại lệ, trả `false`; `FileStorageService` trả `null` |
| NF8 | **Toàn vẹn** | Mỗi nhân viên chỉ có một bản ghi điểm danh/ngày | Kiểm tra `findByUserIdAndDate` trước khi tạo |
| NF9 | **Toàn vẹn** | Không phân ca trùng cho cùng người cùng ngày | `@UniqueConstraint(user_id, schedule_date)` |
| NF10 | **Truy vết** | Mọi thao tác sửa dữ liệu điểm danh phải lưu vết | Bảng `audit_logs` ghi `oldValues` / `newValues` |
| NF11 | **Khả chuyển** | Chạy được trên mọi máy có Docker | `docker compose up --build`, biến môi trường qua `.env` |
| NF12 | **Đa nền tảng** | Dùng được trên điện thoại | PWA (`manifest.json` + `sw.js`), truy cập camera và GPS qua Web API |
| NF13 | **Quốc tế hóa** | Hỗ trợ tiếng Việt có dấu | `useUnicode=true&characterEncoding=UTF-8`, `TZ=Asia/Ho_Chi_Minh` |
| NF14 | **Kích thước tải lên** | Ảnh ≤ 4 MB | `spring.servlet.multipart.max-file-size` và `AI_SERVICE_MAX_IMAGE_BYTES` phải đặt bằng nhau |

---

## 7. Mô hình ca sử dụng (Use Case)

### 7.1. Biểu đồ ca sử dụng tổng quát

```mermaid
flowchart LR
    NV(["👤 Nhân viên"])
    QL(["👔 Quản lý"])
    AD(["🛡️ Admin"])
    SC(["⏰ Bộ hẹn giờ"])

    subgraph SYS["HỆ THỐNG CHẤM CÔNG"]
        direction TB
        subgraph G1["Xác thực"]
            UC01["UC01 Đăng nhập"]
            UC02["UC02 Đổi mật khẩu"]
            UC03["UC03 Quên / đặt lại mật khẩu"]
        end
        subgraph G2["Điểm danh"]
            UC04["UC04 Check-in khuôn mặt"]
            UC05["UC05 Check-out khuôn mặt"]
            UC06["UC06 Xem trạng thái hôm nay"]
            UC07["UC07 Xin chấm công từ xa"]
            UC08["UC08 Duyệt chấm công từ xa"]
            UC09["UC09 Check-out thủ công"]
        end
        subgraph G3["Đơn từ"]
            UC10["UC10 Gửi đơn nghỉ phép / OT"]
            UC11["UC11 Duyệt đơn nghỉ phép / OT"]
            UC12["UC12 Gửi đơn giải trình"]
            UC13["UC13 Duyệt đơn giải trình"]
            UC14["UC14 Gửi đơn đổi ca"]
            UC15["UC15 Duyệt đơn đổi ca"]
        end
        subgraph G4["Báo cáo"]
            UC16["UC16 Xem lịch sử cá nhân"]
            UC17["UC17 Xem báo cáo công ty"]
            UC18["UC18 Xuất Excel"]
            UC19["UC19 Tính bảng lương"]
        end
        subgraph G5["Quản trị"]
            UC20["UC20 Quản lý người dùng"]
            UC21["UC21 Đăng ký khuôn mặt"]
            UC22["UC22 Quản lý ca làm việc"]
            UC23["UC23 Phân ca theo ngày"]
            UC24["UC24 Xem nhật ký kiểm toán"]
        end
        UC25["UC25 Chốt công tự động"]
    end

    NV --> UC01 & UC02 & UC03
    NV --> UC04 & UC05 & UC06 & UC07
    NV --> UC10 & UC12 & UC14 & UC16
    QL --> UC08 & UC09 & UC11 & UC13 & UC15
    QL --> UC17 & UC18 & UC23
    AD --> UC19 & UC20 & UC21 & UC22 & UC24
    SC --> UC25
```

### 7.2. Quan hệ giữa các ca sử dụng

| Ca sử dụng | Quan hệ | Ca liên quan | Ghi chú |
|---|---|---|---|
| UC04, UC05 | `«include»` | Kiểm tra GPS | Bắt buộc, chạy trước mọi bước khác |
| UC04, UC05 | `«include»` | So khớp khuôn mặt | Gọi dịch vụ AI |
| UC04, UC05 | `«include»` | Lưu ảnh bằng chứng | Tải lên Cloudinary |
| UC07 | `«extend»` | UC04 | Chỉ dùng khi nhân viên không thể đến nơi làm việc |
| UC08 (từ chối) | `«extend»` | UC04 | Nhân viên buộc phải check-in lại bằng camera |
| UC11, UC13, UC15 | `«include»` | Ghi nhật ký kiểm toán | Mọi quyết định duyệt đều lưu vết |
| UC11, UC13, UC15 | `«include»` | Đẩy thông báo WebSocket | Cập nhật màn hình duyệt |
| UC15 | `«include»` | UC23 | Duyệt đổi ca sinh ra bản ghi phân ca |
| UC19 | `«include»` | UC17 | Bảng lương đọc lại dữ liệu điểm danh đã chốt |

---

## 8. Đặc tả chi tiết các ca sử dụng trọng tâm

### 8.1. UC04 — Check-in bằng khuôn mặt

| Mục | Nội dung |
|---|---|
| **Mã / Tên** | UC04 — Điểm danh vào ca bằng nhận diện khuôn mặt |
| **Tác nhân chính** | Nhân viên |
| **Tác nhân phụ** | Dịch vụ AI, Cloudinary |
| **Mô tả** | Nhân viên chụp ảnh khuôn mặt tại nơi làm việc để ghi nhận giờ vào ca |
| **Tiền điều kiện** | Đã đăng nhập; đã đổi mật khẩu lần đầu; hồ sơ đã có `faceEncoding`; trình duyệt cho phép camera và định vị |
| **Hậu điều kiện thành công** | Tạo một bản ghi `attendances` cho ngày hiện tại với `checkInTime`, `status` ∈ {`ON_TIME`, `LATE`, `OUT_TIME`} và ảnh bằng chứng |
| **Điểm kích hoạt** | Nhấn nút "Check-in" trên `employee_dashboard.html` |

**Luồng sự kiện chính:**

| # | Tác nhân | Hệ thống |
|---|---|---|
| 1 | Mở màn hình điểm danh | Bật camera, xin quyền định vị |
| 2 | Nhấn "Check-in" | Lấy `lat`, `lng`; chụp khung hình sang base64 |
| 3 | — | Gửi `POST /api/v1/attendance/face-check-in` |
| 4 | — | `LocationService.validateGps` — tính khoảng cách Haversine tới tọa độ công ty |
| 5 | — | `AuthenticatedUserService.getCurrentUser` — lấy `User` từ id trong JWT |
| 6 | — | Kiểm tra `user.faceEncoding` khác null |
| 7 | — | Giải mã JSON 128 số → gửi `FaceAiClient.verifyFace` kèm `X-API-Key` |
| 8 | — | Dịch vụ AI phát hiện mặt, tính khoảng cách Euclid, so với ngưỡng 0.45 |
| 9 | — | `FileStorageService.saveSnapshot` → Cloudinary trả `secure_url` |
| 10 | — | `AttendanceService.saveCheckIn` — xác định ca hiệu lực, tính trạng thái, lưu DB |
| 11 | Nhận thông báo | Trả HTTP 200 kèm trạng thái và giờ vào |

**Luồng thay thế / ngoại lệ:**

| Mã | Điều kiện | Xử lý |
|---|---|---|
| E1 | Không lấy được GPS | HTTP 400 — "Không lấy được vị trí GPS. Vui lòng bật định vị" |
| E2 | Khoảng cách > 100 m | HTTP 400 — nêu rõ đang cách bao nhiêu mét |
| E3 | Chưa đăng ký khuôn mặt | HTTP 400 — yêu cầu liên hệ Admin |
| E4 | Ảnh không có mặt / có nhiều mặt | Dịch vụ AI trả mã `NO_FACE` / `MULTI_FACE`, HTTP 400 |
| E5 | Khoảng cách vector > 0.45 | HTTP 400 — "Khuôn mặt không khớp" |
| E6 | Dịch vụ AI chết | `FaceAiClient` trả `false` → hiển thị như E5 ⚠️ *(hạn chế đã biết, xem mục 21)* |
| E7 | Đã check-in hôm nay | HTTP 400 — "Bạn đã điểm danh trong ngày hôm nay rồi!" |
| E8 | Có đơn từ xa đang chờ / bị từ chối | Cập nhật lại bản ghi hiện có thay vì tạo mới (`reCheckIn`) |
| E9 | Cloudinary lỗi | `snapshotPath` = null, bản ghi vẫn được tạo ⚠️ |

**Quy tắc nghiệp vụ áp dụng:** BR01, BR02, BR03, BR04 (xem mục 16).

---

### 8.2. UC05 — Check-out bằng khuôn mặt

| Mục | Nội dung |
|---|---|
| **Tác nhân chính** | Nhân viên |
| **Tiền điều kiện** | Đã có bản ghi check-in đang mở (`checkOutTime` = null) |
| **Hậu điều kiện** | `checkOutTime` được ghi; `totalHours` (đơn vị **phút**) được tính; trạng thái có thể nâng cấp thành `EARLY_LEAVE` hoặc `LATE_AND_EARLY_LEAVE` |

**Luồng chính:** giống UC04 các bước 1–9, sau đó:

| # | Hệ thống |
|---|---|
| 10 | `findActiveCheckInForCheckOut` — tìm ca đang mở |
| 11 | Xác định ca hiệu lực của ngày |
| 12 | `calculateActualWorkingMinutes` — kẹp khoảng thời gian vào cửa sổ ca, trừ 60 phút nghỉ trưa nếu ≥ 240 phút, nới trần cuối ca nếu có đơn OT đã duyệt |
| 13 | `calculateAndSetCheckOutStatus` — xác định về sớm |
| 14 | Trả về chuỗi "Tổng thời gian: X giờ Y phút" |

**Ngoại lệ bổ sung:**

| Mã | Điều kiện | Xử lý |
|---|---|---|
| E10 | Chưa check-in | "Bạn chưa Check-in cho ca làm việc mới" |
| E11 | Đã check-out rồi | Từ chối, thông báo đã kết thúc ca |

---

### 8.3. UC11 — Duyệt đơn nghỉ phép

| Mục | Nội dung |
|---|---|
| **Tác nhân chính** | Quản lý hoặc Admin |
| **Tiền điều kiện** | Tồn tại đơn ở trạng thái `PENDING` |
| **Hậu điều kiện thành công** | `status` = `APPROVED`; quỹ phép `leaveBalance` bị trừ số ngày tương ứng; audit log được ghi; thông báo đẩy tới topic `/topic/leaves` |

**Luồng chính:**

1. Quản lý mở `admin_manage_leaves.html`, màn hình đăng ký STOMP tại `/ws-attendance`, kênh `/topic/leaves`.
2. Hệ thống trả danh sách đơn qua `GET /api/v1/leaves/all`.
3. Quản lý chọn đơn, bấm "Duyệt".
4. Gửi `PUT /api/v1/leaves/{id}/status`.
5. Hệ thống kiểm tra đơn còn ở `PENDING`; nếu là `NGHI_PHEP` thì trừ `leaveBalance`.
6. Ghi `audit_logs` với `action`, `oldValues`, `newValues`, `performedBy`.
7. Phát bản tin WebSocket để mọi màn hình duyệt đang mở cùng cập nhật.

**Ngoại lệ:**

| Mã | Điều kiện | Xử lý |
|---|---|---|
| E1 | Đơn đã được xử lý bởi người khác | Từ chối, yêu cầu tải lại danh sách |
| E2 | Quỹ phép không đủ | Từ chối duyệt, thông báo số ngày phép còn lại |

---

### 8.4. UC13 — Duyệt đơn giải trình chấm công

| Mục | Nội dung |
|---|---|
| **Tác nhân chính** | Quản lý, Admin |
| **Ý nghĩa** | Đây là ca sử dụng **nhạy cảm nhất** vì cho phép ghi đè dữ liệu gốc |
| **Hậu điều kiện** | `attendances.checkInTime` / `checkOutTime` bị thay bằng giờ đề nghị; `totalHours` và `status` được tính lại; **bắt buộc** ghi audit log kèm giá trị cũ |

**Luồng chính:**

1. `GET /api/v1/corrections/pending` — lấy danh sách đơn chờ.
2. Quản lý đối chiếu ảnh bằng chứng và lý do.
3. `POST /api/v1/corrections/{id}/approve`.
4. Hệ thống chụp lại giá trị cũ của bản ghi điểm danh vào chuỗi JSON.
5. Ghi đè giờ theo đơn, gọi lại `calculateAndSetCheckInStatus` và `calculateActualWorkingMinutes`.
6. Lưu `AuditLog{action:"APPROVE_TIME_CORRECTION", entityName:"Attendance", oldValues, newValues}`.
7. Đổi `status` của đơn thành `APPROVED`.

---

### 8.5. UC25 — Chốt công tự động

| Mục | Nội dung |
|---|---|
| **Tác nhân chính** | Bộ hẹn giờ (`@Scheduled(cron = "${attendance.scheduler.cron:0 0 23 * * *}")`) |
| **Tần suất** | Mỗi ngày lúc 23:00 giờ Việt Nam |
| **Hậu điều kiện** | Mọi nhân viên đủ điều kiện đều có một bản ghi điểm danh cho ngày hôm đó |

**Luồng chính:**

1. Kiểm tra hôm nay có phải ngày làm việc không (`WorkingDayService.isWorkingDay`). Nếu không → kết thúc.
2. Nạp **toàn bộ** người dùng và **toàn bộ** bản ghi điểm danh của ngày vào bộ nhớ.
3. Với mỗi người dùng:
   - Bỏ qua nếu `role == ROLE_ADMIN` hoặc `status != ACTIVE`.
   - Nếu **không có** bản ghi → tạo bản ghi `VẮNG MẶT`, đưa vào danh sách gửi mail.
   - Nếu có bản ghi nhưng `checkOutTime == null` → đặt trạng thái `QUÊN CHECK-OUT`, đưa vào danh sách gửi mail.
4. Gửi email cảnh báo qua `EmailService`.

> **Quyết định thiết kế:** cố tình nạp tất cả vào bộ nhớ rồi ghép trong luồng (in-stream join) thay vì truy vấn theo từng người, tránh vấn đề N+1 query. Với quy mô doanh nghiệp vừa (< 5.000 nhân sự) đây là lựa chọn tối ưu.

---

## 9. Biểu đồ hoạt động

### 9.1. Hoạt động điểm danh vào ca

```mermaid
flowchart TD
    A([Bắt đầu]) --> B[/Nhận ảnh base64 + lat/lng/]
    B --> C{Có tọa độ GPS?}
    C -- Không --> E1[Báo lỗi: bật định vị] --> Z([Kết thúc])
    C -- Có --> D[Tính khoảng cách Haversine<br/>tới tọa độ công ty]
    D --> E{Khoảng cách ≤ 100 m?}
    E -- Không --> E2[Báo lỗi: cách công ty N mét] --> Z
    E -- Có --> F[Lấy User từ id trong JWT]
    F --> G{Đã đăng ký khuôn mặt?}
    G -- Chưa --> E3[Báo lỗi: liên hệ Admin] --> Z
    G -- Rồi --> H[Gọi dịch vụ AI verify-face]
    H --> I{Kết quả khớp?}
    I -- Không --> E4[Báo lỗi: khuôn mặt không khớp] --> Z
    I -- Có --> J[Tải ảnh lên Cloudinary]
    J --> K{Đã có bản ghi hôm nay?}
    K -- Có, đơn từ xa bị từ chối --> L[reCheckIn: cập nhật bản ghi cũ]
    K -- Có, bình thường --> E5[Báo lỗi: đã điểm danh] --> Z
    K -- Chưa --> M[Tạo bản ghi mới]
    L --> N
    M --> N[Xác định ca hiệu lực của ngày]
    N --> O{Ca đêm xuyên ngày?}
    O -- Không --> P[Nhánh ca ngày:<br/>so giờ vào với giờ bắt đầu + 5 phút]
    O -- Có --> Q[Nhánh ca đêm:<br/>xử lý mốc thời gian vòng qua nửa đêm]
    P --> R[Gán ON_TIME / LATE / OUT_TIME]
    Q --> R
    R --> S[(Lưu vào bảng attendances)]
    S --> T[Trả kết quả cho người dùng] --> Z
```

### 9.2. Hoạt động tính lương tháng

```mermaid
flowchart TD
    A([Bắt đầu]) --> B[/Nhận tháng, năm/]
    B --> C[Đếm số ngày công chuẩn<br/>theo cấu hình working-days]
    C --> D{standardDays = 0?}
    D -- Có --> E[Gán = 1 để tránh chia 0]
    D -- Không --> F
    E --> F[Nạp toàn bộ điểm danh trong tháng<br/>gom nhóm theo user_id]
    F --> G[Duyệt từng nhân viên]
    G --> H[Duyệt từng bản ghi điểm danh]
    H --> I{Phân loại trạng thái}
    I -- ON_TIME / CÓ PHÉP / LÀM TỪ XA --> I1[paidDays += 1.0]
    I -- LATE --> I2[paidDays += 1.0<br/>lateDays++]
    I -- EARLY_LEAVE --> I3[paidDays += 1.0<br/>earlyLeaveDays++]
    I -- LATE_AND_EARLY_LEAVE --> I4[paidDays += 1.0<br/>lateDays++, earlyLeaveDays++]
    I -- QUÊN CHECK-OUT --> I5[paidDays += 0.5<br/>lateDays++]
    I -- VẮNG MẶT --> I6[absentDays++]
    I1 & I2 & I3 & I4 & I5 & I6 --> J{Còn bản ghi?}
    J -- Còn --> H
    J -- Hết --> K["dailyRate = baseSalary / standardDays"]
    K --> L["penalty = (lateDays + earlyLeaveDays) × 50.000"]
    L --> M["finalSalary = dailyRate × paidDays − penalty"]
    M --> N{finalSalary < 0?}
    N -- Có --> O[finalSalary = 0]
    N -- Không --> P
    O --> P[Thêm vào danh sách bảng lương]
    P --> Q{Còn nhân viên?}
    Q -- Còn --> G
    Q -- Hết --> R[Trả bảng lương / xuất Excel] --> Z([Kết thúc])
```

### 9.3. Vòng đời trạng thái bản ghi điểm danh

```mermaid
stateDiagram-v2
    [*] --> CHUA_DIEM_DANH: Đầu ngày
    CHUA_DIEM_DANH --> ON_TIME: Check-in trong<br/>giờ bắt đầu + 5 phút
    CHUA_DIEM_DANH --> LATE: Check-in sau<br/>giờ cho phép
    CHUA_DIEM_DANH --> OUT_TIME: Check-in ngoài<br/>khung giờ ca
    CHUA_DIEM_DANH --> CHO_DUYET_TU_XA: Gửi đơn làm từ xa
    CHUA_DIEM_DANH --> VANG_MAT: Bộ hẹn giờ 23:00<br/>không thấy check-in
    CHUA_DIEM_DANH --> CO_PHEP: Có đơn nghỉ phép<br/>đã duyệt

    CHO_DUYET_TU_XA --> LAM_TU_XA: Quản lý duyệt
    CHO_DUYET_TU_XA --> TU_CHOI: Quản lý từ chối
    TU_CHOI --> ON_TIME: Nhân viên check-in lại<br/>bằng camera
    TU_CHOI --> LATE: Check-in lại nhưng muộn

    ON_TIME --> EARLY_LEAVE: Check-out<br/>trước giờ tan ca
    LATE --> LATE_AND_EARLY_LEAVE: Check-out<br/>trước giờ tan ca
    ON_TIME --> QUEN_CHECKOUT: Bộ hẹn giờ 23:00<br/>không thấy check-out
    LATE --> QUEN_CHECKOUT: Bộ hẹn giờ 23:00

    QUEN_CHECKOUT --> ON_TIME: Quản lý check-out thủ công<br/>hoặc duyệt đơn giải trình

    ON_TIME --> [*]
    LATE --> [*]
    EARLY_LEAVE --> [*]
    LATE_AND_EARLY_LEAVE --> [*]
    VANG_MAT --> [*]
    LAM_TU_XA --> [*]
    CO_PHEP --> [*]
    OUT_TIME --> [*]
```

---

## 10. Biểu đồ tuần tự

### 10.1. Check-in bằng khuôn mặt (luồng đầy đủ)

```mermaid
sequenceDiagram
    autonumber
    actor NV as Nhân viên
    participant FE as Trình duyệt (PWA)
    participant JF as JwtAuthenticationFilter
    participant CT as CheckInController
    participant LS as LocationService
    participant AU as AuthenticatedUserService
    participant FC as FaceAiClient
    participant AI as AI Face Service (Flask)
    participant FS as FileStorageService
    participant CL as Cloudinary
    participant AS as AttendanceService
    participant DB as MySQL

    NV->>FE: Nhấn "Check-in"
    FE->>FE: getCurrentPosition() + chụp khung hình → base64
    FE->>JF: POST /api/v1/attendance/face-check-in<br/>Bearer token, {image, lat, lng}
    JF->>JF: Giải mã JWT, kiểm tra status ≠ INACTIVE<br/>và mustChangePassword = false
    JF->>CT: Chuyển tiếp, principal = userId (Long)

    CT->>LS: validateGps(payload, "Check-in")
    LS->>LS: Haversine(công ty, thiết bị)
    alt Khoảng cách > 100 m
        LS-->>CT: chuỗi lỗi
        CT-->>FE: 400 Bad Request
    else Hợp lệ
        LS-->>CT: null

        CT->>AU: getCurrentUser()
        AU->>DB: SELECT * FROM users WHERE id = ?
        DB-->>AU: User
        AU-->>CT: User

        CT->>CT: Jackson đọc faceEncoding (JSON 128 số)
        CT->>FC: verifyFace(imageBase64, knownEncoding)
        FC->>AI: POST /api/v1/verify-face<br/>X-API-Key
        AI->>AI: exif_transpose → RGB<br/>face_locations → face_encodings
        AI->>AI: face_distance vs FACE_TOLERANCE = 0.45
        AI-->>FC: {match, distance}
        FC-->>CT: boolean

        alt Không khớp
            CT-->>FE: 400 "Khuôn mặt không khớp"
        else Khớp
            CT->>FS: saveSnapshot(imageBase64)
            FS->>CL: upload
            CL-->>FS: secure_url
            FS-->>CT: url

            CT->>AS: saveCheckIn(user, url)
            AS->>DB: findByUserIdAndDate(userId, today)
            AS->>AS: getEffectiveShift(user, today)
            AS->>AS: calculateAndSetCheckInStatus(...)
            AS->>DB: INSERT INTO attendances
            AS-->>CT: OK
            CT-->>FE: 200 {status, checkInTime}
            FE-->>NV: Hiển thị "Check-in thành công — ĐÚNG GIỜ"
        end
    end
```

### 10.2. Gửi và duyệt đơn nghỉ phép (có WebSocket)

```mermaid
sequenceDiagram
    autonumber
    actor NV as Nhân viên
    actor QL as Quản lý
    participant FE1 as Màn hình nhân viên
    participant FE2 as Màn hình duyệt đơn
    participant LC as LeaveController
    participant WS as SimpMessagingTemplate
    participant AL as AuditLogService
    participant DB as MySQL

    QL->>FE2: Mở admin_manage_leaves.html
    FE2->>WS: SockJS connect /ws-attendance
    FE2->>WS: SUBSCRIBE /topic/leaves

    NV->>FE1: Điền đơn nghỉ phép
    FE1->>LC: POST /api/v1/leaves/submit
    LC->>DB: INSERT leave_requests (status = PENDING)
    LC->>WS: convertAndSend("/topic/leaves", payload)
    WS-->>FE2: Bản tin đơn mới
    FE2-->>QL: Hiện thông báo + thêm dòng vào bảng
    LC-->>FE1: 200 OK

    QL->>FE2: Bấm "Duyệt"
    FE2->>LC: PUT /api/v1/leaves/{id}/status
    LC->>DB: Kiểm tra đơn còn PENDING
    alt Loại đơn = NGHI_PHEP
        LC->>DB: UPDATE users SET leave_balance = leave_balance − n
    end
    LC->>DB: UPDATE leave_requests SET status = APPROVED
    LC->>AL: ghi AuditLog(oldValues, newValues, performedBy)
    AL->>DB: INSERT audit_logs
    LC->>WS: convertAndSend("/topic/leaves", cập nhật)
    WS-->>FE2: Đồng bộ mọi màn hình đang mở
    LC-->>FE2: 200 OK
```

### 10.3. Chốt công tự động lúc 23:00

```mermaid
sequenceDiagram
    autonumber
    participant SC as Spring Scheduler
    participant AS as AttendanceScheduler
    participant WD as WorkingDayService
    participant UR as UserRepository
    participant AR as AttendanceRepository
    participant ES as EmailService
    participant SMTP as Gmail SMTP

    SC->>AS: Kích hoạt cron 0 0 23 * * *
    AS->>WD: isWorkingDay(hôm nay)
    alt Không phải ngày làm việc
        WD-->>AS: false
        AS-->>SC: Kết thúc sớm
    else Ngày làm việc
        WD-->>AS: true
        AS->>UR: findAll()
        UR-->>AS: Danh sách toàn bộ người dùng
        AS->>AR: findAllByDate(hôm nay)
        AR-->>AS: Danh sách điểm danh hôm nay

        loop Mỗi người dùng
            alt role = ROLE_ADMIN hoặc status ≠ ACTIVE
                AS->>AS: Bỏ qua
            else Không có bản ghi
                AS->>AR: INSERT status = "VẮNG MẶT"
                AS->>AS: Thêm vào danh sách gửi mail
            else Có bản ghi, checkOutTime = null
                AS->>AR: UPDATE status = "QUÊN CHECK-OUT"
                AS->>AS: Thêm vào danh sách gửi mail
            end
        end

        loop Mỗi người vi phạm
            AS->>ES: sendWarningEmail(user, lý do)
            ES->>SMTP: Gửi mail
        end
    end
```

---

## 11. Mô hình lớp miền nghiệp vụ

### 11.1. Biểu đồ lớp — tầng thực thể

```mermaid
classDiagram
    class User {
        +Long id
        +String fullName
        +String email
        -String password
        +String employeeCode
        +String department
        +String role
        +String status
        +Boolean mustChangePassword
        +Integer leaveBalance
        -String faceEncoding
        +String avatarPath
        +Long baseSalary
        +Timestamp passwordUpdatedAt
        -String resetToken
        +Timestamp resetTokenExpiry
    }

    class Shift {
        +Long id
        +String shiftName
        +LocalTime startTime
        +LocalTime endTime
        +boolean isOvernight()
    }

    class Attendance {
        +Long id
        +Date date
        +Timestamp checkInTime
        +Timestamp checkOutTime
        +String status
        +String note
        +Integer totalHours
        +String snapshotPath
        +String snapshotOutPath
    }

    class UserShiftSchedule {
        +Long id
        +Date scheduleDate
        +String note
    }

    class LeaveRequest {
        +Long id
        +String type
        +Date startDate
        +Date endDate
        +String reason
        +String status
        +String attachmentPath
        +Timestamp createdAt
    }

    class ShiftChangeRequest {
        +Long id
        +Date targetDate
        +String reason
        +String status
        +String rejectionReason
        +Timestamp createdAt
    }

    class AttendanceCorrection {
        +Long id
        +Timestamp requestedCheckInTime
        +Timestamp requestedCheckOutTime
        +String reason
        +String status
        +Timestamp createdAt
    }

    class AuditLog {
        +Long id
        +String action
        +String entityName
        +Long entityId
        +String performedBy
        +String oldValues
        +String newValues
        +Timestamp timestamp
    }

    User "1" --> "0..1" Shift : ca mặc định
    User "1" --> "0..*" Attendance : có
    User "1" --> "0..*" UserShiftSchedule : được phân ca
    Shift "1" --> "0..*" UserShiftSchedule : dùng trong
    User "1" --> "0..*" LeaveRequest : gửi
    User "1" --> "0..*" ShiftChangeRequest : gửi
    User "1" --> "0..*" AttendanceCorrection : gửi
    User "1" --> "0..*" AttendanceCorrection : duyệt
    User "1" --> "0..*" ShiftChangeRequest : duyệt
    Attendance "1" --> "0..*" AttendanceCorrection : bị giải trình
    ShiftChangeRequest --> Shift : ca hiện tại
    ShiftChangeRequest --> Shift : ca mong muốn
```

### 11.2. Biểu đồ lớp — tầng dịch vụ

```mermaid
classDiagram
    direction LR

    class CheckInController {
        +faceCheckIn(payload) ResponseEntity
        +faceCheckOut(payload) ResponseEntity
        +checkStatus() ResponseEntity
        +manualCheckout(id) ResponseEntity
    }

    class AttendanceService {
        +getEffectiveShift(user, date) Shift
        +saveCheckIn(user, snapshotPath) void
        +saveCheckOut(user, snapshotPath) String
        +reCheckIn(attendance, user, path) void
        +calculateAndSetCheckInStatus(...) void
        +calculateAndSetCheckOutStatus(...) void
        +calculateActualWorkingMinutes(...) int
        +getTodayAttendance(user) Optional
    }

    class LocationService {
        -double COMPANY_LAT
        -double COMPANY_LNG
        -double ALLOWED_RADIUS_METERS
        +calculateDistance(...) double
        +validateGps(payload, action) String
    }

    class FaceAiClient {
        +verifyFace(imageBase64, knownEncoding) boolean
        +extractFace(file) FaceResult
    }

    class FileStorageService {
        +saveSnapshot(base64) String
        +saveAvatar(file) String
    }

    class AuthenticatedUserService {
        +getCurrentUser() User
    }

    class ReportService {
        +getPayroll(month, year) List~PayrollResponseDTO~
        +exportAttendanceExcel(...) byte[]
        +exportPayrollExcel(...) byte[]
        +getMonthlyStats(...) Map
    }

    class WorkingDayService {
        -List~DayOfWeek~ workingDays
        +isWorkingDay(date) boolean
    }

    class AttendanceScheduler {
        +closeDailyAttendance() void
    }

    class AuditLogService {
        +log(action, entity, id, old, new) void
    }

    CheckInController --> LocationService
    CheckInController --> AuthenticatedUserService
    CheckInController --> FaceAiClient
    CheckInController --> FileStorageService
    CheckInController --> AttendanceService
    AttendanceService --> WorkingDayService
    AttendanceScheduler --> WorkingDayService
    AttendanceScheduler --> AttendanceService
    ReportService --> WorkingDayService
```

---
---

# PHẦN III — THIẾT KẾ HỆ THỐNG

## 12. Thiết kế kiến trúc

### 12.1. Lựa chọn kiến trúc và lý do

Hệ thống dùng kiến trúc **hai dịch vụ tách rời (loosely-coupled services)** thay vì gộp thành một khối:

| Tiêu chí | Lý do tách dịch vụ AI |
|---|---|
| **Ngôn ngữ** | `dlib` / `face_recognition` là thư viện Python/C++; không có bản Java tương đương chất lượng |
| **Tài nguyên** | Nhận diện khuôn mặt ngốn CPU/RAM; tách ra cho phép scale riêng hoặc chuyển sang máy có GPU |
| **Vòng đời triển khai** | Nâng cấp mô hình nhận diện không cần build lại backend nghiệp vụ |
| **Khả năng suy giảm mềm** | Dịch vụ AI chết chỉ vô hiệu hóa chức năng điểm danh khuôn mặt, các chức năng còn lại vẫn chạy |

Bên trong `core-backend`, áp dụng **kiến trúc phân tầng (layered architecture)** cổ điển:

```
Controller  →  Service  →  Repository  →  Database
    ↑            ↑
   DTO       Client ngoài (FaceAiClient, FileStorageService, EmailService)
```

### 12.2. Sơ đồ kiến trúc tổng thể

```mermaid
flowchart TB
    subgraph CLIENT["TẦNG NGƯỜI DÙNG"]
        B1["🖥️ Trình duyệt desktop"]
        B2["📱 PWA trên điện thoại<br/>(camera + GPS)"]
    end

    subgraph CORE["CORE-BACKEND — Spring Boot 3.2.5 / Java 21 — cổng 8080"]
        direction TB
        subgraph L0["Tầng trình bày (static)"]
            ST["19 trang HTML tự chứa<br/>inline CSS + vanilla JS<br/>manifest.json + sw.js"]
        end
        subgraph L1["Tầng điều khiển"]
            C1["AuthController"]
            C2["CheckInController"]
            C3["RemoteCheckInController"]
            C4["LeaveController"]
            C5["CorrectionController"]
            C6["ShiftChangeRequestController"]
            C7["ShiftController / ScheduleController"]
            C8["ReportController"]
            C9["AdminController"]
        end
        subgraph L2["Tầng bảo mật"]
            S1["JwtAuthenticationFilter"]
            S2["SecurityConfig<br/>(chuỗi matcher RBAC)"]
            S3["JwtUtils"]
        end
        subgraph L3["Tầng nghiệp vụ"]
            V1["AttendanceService"]
            V2["ReportService"]
            V3["LocationService"]
            V4["WorkingDayService"]
            V5["AuditLogService"]
            V6["EmailService"]
            V7["AuthenticatedUserService"]
            V8["PasswordResetTokenService"]
        end
        subgraph L4["Tầng tích hợp"]
            I1["FaceAiClient"]
            I2["FileStorageService"]
        end
        subgraph L5["Tầng truy cập dữ liệu"]
            R1["8 JPA Repository"]
        end
        subgraph L6["Tác vụ nền & thời gian thực"]
            X1["AttendanceScheduler<br/>cron 23:00"]
            X2["WebSocketConfig<br/>STOMP /ws-attendance"]
        end
    end

    subgraph AI["AI-FACE-SERVICE — Flask + dlib — cổng 5000"]
        A1["GET / — health check"]
        A2["POST /api/v1/extract-face"]
        A3["POST /api/v1/verify-face"]
        A4["preprocess_pil_image<br/>get_single_face_encoding"]
    end

    subgraph EXT["DỊCH VỤ NGOÀI"]
        DB[("MySQL 8<br/>attendance_sys")]
        CLD["☁️ Cloudinary"]
        MAIL["✉️ Gmail SMTP"]
    end

    B1 & B2 -->|HTTPS + JWT| L1
    B1 & B2 -->|WebSocket STOMP| X2
    L1 --> L2
    L2 --> L3
    L3 --> L4
    L3 --> L5
    L4 -->|REST + X-API-Key| AI
    L4 -->|Upload API| CLD
    L3 -->|SMTP 587| MAIL
    L5 -->|JPA / Hibernate| DB
    X1 --> L3
```

### 12.3. Trách nhiệm từng tầng

| Tầng | Trách nhiệm | Không được làm |
|---|---|---|
| **Trình bày** | Hiển thị, thu thập đầu vào, gọi API, hiển thị lỗi | Không chứa logic tính công |
| **Điều khiển** | Nhận request, xác thực đầu vào thô, điều phối service, trả HTTP status | Không truy vấn repository trực tiếp cho logic nghiệp vụ phức tạp |
| **Bảo mật** | Giải mã JWT, gán principal, chặn theo trạng thái và cờ đổi mật khẩu | Không chứa logic nghiệp vụ |
| **Nghiệp vụ** | Toàn bộ quy tắc tính công, tính lương, phê duyệt | Không phụ thuộc vào lớp HTTP |
| **Tích hợp** | Bọc mọi lời gọi ra ngoài, xử lý timeout và lỗi mạng | Không để ngoại lệ mạng rò lên tầng trên |
| **Truy cập dữ liệu** | Truy vấn JPA, đặc tả truy vấn tùy chỉnh | Không chứa logic nghiệp vụ |

### 12.4. Quyết định thiết kế quan trọng (ADR rút gọn)

| # | Quyết định | Phương án bị loại | Lý do chọn |
|---|---|---|---|
| ADR-1 | Nhận diện 1:1 (so ảnh với vector của chính người đăng nhập) | 1:N (quét toàn bộ nhân viên) | Độ chính xác cao hơn, thời gian không đổi theo quy mô, đơn giản hóa bảo mật |
| ADR-2 | Lưu vector khuôn mặt dạng chuỗi JSON trong cột TEXT | Bảng riêng 128 dòng / vector-database | Đơn giản, đủ dùng cho 1:1; đánh đổi là không truy vấn theo vector được |
| ADR-3 | JWT không trạng thái | Session trên server | Hạ tầng đơn giản, dễ scale ngang, phù hợp PWA |
| ADR-4 | Phân quyền tập trung tại `SecurityConfig` | `@PreAuthorize` rải rác | Nhìn được toàn bộ chính sách ở một chỗ; đánh đổi là dễ quên khi thêm endpoint mới |
| ADR-5 | Frontend HTML thuần, không framework | React/Vue SPA | Nhóm 2 người, ưu tiên chiều sâu nghiệp vụ hơn công nghệ frontend; không cần bước build |
| ADR-6 | Lưu ảnh trên Cloudinary | Lưu trên đĩa server | Không lo dung lượng đĩa, có CDN, sống sót qua việc dựng lại container |
| ADR-7 | Cột `total_hours` lưu **số phút** | Lưu giờ dạng số thực | Tránh sai số dấu phẩy động khi cộng dồn; ⚠️ tên cột gây hiểu nhầm, cần đổi tên |
| ADR-8 | `ddl-auto=update` | Flyway/Liquibase migration | Nhanh cho giai đoạn phát triển; ⚠️ rủi ro khi lên production, nên chuyển sang migration |

---

## 13. Thiết kế cơ sở dữ liệu

### 13.1. Sơ đồ quan hệ thực thể (ERD)

```mermaid
erDiagram
    USERS ||--o{ ATTENDANCES : "có"
    USERS ||--o{ LEAVE_REQUESTS : "gửi"
    USERS ||--o{ SHIFT_CHANGE_REQUESTS : "gửi"
    USERS ||--o{ ATTENDANCE_CORRECTIONS : "gửi"
    USERS ||--o{ USER_SHIFT_SCHEDULES : "được phân ca"
    USERS }o--|| SHIFTS : "ca mặc định"
    SHIFTS ||--o{ USER_SHIFT_SCHEDULES : "áp dụng"
    SHIFTS ||--o{ SHIFT_CHANGE_REQUESTS : "ca hiện tại / ca yêu cầu"
    ATTENDANCES ||--o{ ATTENDANCE_CORRECTIONS : "bị giải trình"
    USERS ||--o{ ATTENDANCE_CORRECTIONS : "duyệt"
    USERS ||--o{ SHIFT_CHANGE_REQUESTS : "duyệt"

    USERS {
        BIGINT id PK
        VARCHAR full_name
        VARCHAR email
        VARCHAR password
        VARCHAR employee_code UK
        VARCHAR department
        VARCHAR role
        VARCHAR status
        BOOLEAN must_change_password
        INT leave_balance
        TEXT face_encoding
        VARCHAR avatar_path
        BIGINT base_salary
        BIGINT shift_id FK
        TIMESTAMP password_updated_at
        VARCHAR reset_token
        TIMESTAMP reset_token_expiry
    }

    SHIFTS {
        BIGINT id PK
        VARCHAR shift_name
        TIME start_time
        TIME end_time
    }

    ATTENDANCES {
        BIGINT id PK
        BIGINT user_id FK
        DATE date
        TIMESTAMP check_in_time
        TIMESTAMP check_out_time
        VARCHAR status
        VARCHAR note
        INT total_hours
        VARCHAR snapshot_path
        VARCHAR snapshot_out_path
    }

    USER_SHIFT_SCHEDULES {
        BIGINT id PK
        BIGINT user_id FK
        BIGINT shift_id FK
        DATE schedule_date
        VARCHAR note
    }

    LEAVE_REQUESTS {
        BIGINT id PK
        BIGINT user_id FK
        VARCHAR type
        DATE start_date
        DATE end_date
        VARCHAR reason
        VARCHAR status
        VARCHAR attachment_path
        TIMESTAMP created_at
    }

    SHIFT_CHANGE_REQUESTS {
        BIGINT id PK
        BIGINT user_id FK
        DATE target_date
        BIGINT current_shift_id FK
        BIGINT requested_shift_id FK
        VARCHAR reason
        VARCHAR status
        BIGINT approver_id FK
        VARCHAR rejection_reason
        TIMESTAMP created_at
    }

    ATTENDANCE_CORRECTIONS {
        BIGINT id PK
        BIGINT user_id FK
        BIGINT attendance_id FK
        TIMESTAMP requested_check_in_time
        TIMESTAMP requested_check_out_time
        TEXT reason
        VARCHAR status
        BIGINT approver_id FK
        TIMESTAMP created_at
    }

    AUDIT_LOGS {
        BIGINT id PK
        VARCHAR action
        VARCHAR entity_name
        BIGINT entity_id
        VARCHAR performed_by
        TEXT old_values
        TEXT new_values
        TIMESTAMP timestamp
    }
```

> `audit_logs` cố ý **không có khóa ngoại** tới `users` hay các bảng nghiệp vụ: nhật ký phải sống sót ngay cả khi bản ghi gốc bị xóa. Đây là mẫu thiết kế chuẩn cho bảng kiểm toán.

### 13.2. Đặc tả chi tiết các bảng

#### 13.2.1. Bảng `users` — Người dùng

| Cột | Kiểu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | BIGINT | PK, AUTO_INCREMENT | Định danh |
| `full_name` | VARCHAR(255) | | Họ và tên |
| `email` | VARCHAR(255) | Dùng làm tên đăng nhập | Email liên hệ |
| `password` | VARCHAR(255) | Băm BCrypt, `@JsonIgnore` | Mật khẩu |
| `employee_code` | VARCHAR(20) | UNIQUE | Mã nhân viên |
| `department` | VARCHAR(255) | | Phòng ban |
| `role` | VARCHAR(255) | ∈ {`ROLE_ADMIN`, `ROLE_MANAGER`, `ROLE_EMPLOYEE`} | Vai trò |
| `status` | VARCHAR(255) | ∈ {`ACTIVE`, `INACTIVE`} | Trạng thái tài khoản |
| `must_change_password` | BOOLEAN | mặc định `false` | Cờ bắt buộc đổi mật khẩu |
| `leave_balance` | INT | mặc định `12` | Quỹ phép năm còn lại (ngày) |
| `face_encoding` | TEXT | | Chuỗi JSON 128 số thực |
| `avatar_path` | VARCHAR(255) | | URL Cloudinary ảnh đại diện |
| `base_salary` | BIGINT | mặc định `10.000.000` | Lương cơ bản (VNĐ) |
| `shift_id` | BIGINT | FK → `shifts.id` | Ca mặc định |
| `password_updated_at` | TIMESTAMP | | Lần đổi mật khẩu gần nhất |
| `reset_token` | VARCHAR(128) | `@JsonIgnore` | Token đặt lại mật khẩu |
| `reset_token_expiry` | TIMESTAMP | | Hạn của token |

#### 13.2.2. Bảng `attendances` — Bản ghi điểm danh

| Cột | Kiểu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `user_id` | BIGINT | FK, NOT NULL | Nhân viên |
| `date` | DATE | | Ngày làm việc |
| `check_in_time` | TIMESTAMP | | Thời điểm vào ca |
| `check_out_time` | TIMESTAMP | | Thời điểm ra ca |
| `status` | VARCHAR(255) | | Trạng thái, xem bảng 13.3 |
| `note` | VARCHAR(255) | | Ghi chú (lý do làm từ xa, ghi chú hệ thống) |
| `total_hours` | INT | | ⚠️ **Lưu số PHÚT**, không phải giờ |
| `snapshot_path` | VARCHAR(255) | | URL ảnh bằng chứng lúc vào |
| `snapshot_out_path` | VARCHAR(255) | | URL ảnh bằng chứng lúc ra |

**Chỉ mục đề xuất:**

```sql
CREATE UNIQUE INDEX uk_attendance_user_date ON attendances(user_id, date);
CREATE INDEX idx_attendance_date ON attendances(date);
CREATE INDEX idx_attendance_status ON attendances(status);
```

> Ràng buộc duy nhất `(user_id, date)` hiện **chưa có ở tầng CSDL**, mới chỉ kiểm tra ở tầng ứng dụng. Đây là điểm cần bổ sung — xem mục 21.

#### 13.2.3. Bảng `shifts` — Danh mục ca làm việc

| Cột | Kiểu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `shift_name` | VARCHAR(255) | NOT NULL | Tên ca (Hành chính, Ca đêm…) |
| `start_time` | TIME | NOT NULL | Giờ bắt đầu |
| `end_time` | TIME | NOT NULL | Giờ kết thúc; nếu `< start_time` thì là ca đêm xuyên ngày |

#### 13.2.4. Bảng `user_shift_schedules` — Phân ca theo ngày

| Cột | Kiểu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `user_id` | BIGINT | FK, NOT NULL | |
| `shift_id` | BIGINT | FK, NOT NULL | |
| `schedule_date` | DATE | NOT NULL | Ngày áp dụng |
| `note` | VARCHAR(255) | | Ghi chú |

**Ràng buộc:** `UNIQUE(user_id, schedule_date)` — mỗi người chỉ có một ca cho một ngày.

#### 13.2.5. Bảng `leave_requests` — Đơn nghỉ phép / tăng ca

| Cột | Kiểu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `user_id` | BIGINT | FK, NOT NULL | Người gửi |
| `type` | VARCHAR(255) | NOT NULL, ∈ {`NGHI_PHEP`, `OT`} | Loại đơn |
| `start_date` / `end_date` | DATE | NOT NULL | Khoảng áp dụng |
| `reason` | VARCHAR(500) | | Lý do |
| `status` | VARCHAR(255) | NOT NULL, mặc định `PENDING` | `PENDING` / `APPROVED` / `REJECTED` |
| `attachment_path` | VARCHAR(255) | | File đính kèm |
| `created_at` | TIMESTAMP | tự gán bởi `@PrePersist` | |

#### 13.2.6. Bảng `shift_change_requests` — Đơn đổi ca

| Cột | Kiểu | Mô tả |
|---|---|---|
| `id` | BIGINT | PK |
| `user_id` | BIGINT | Người xin đổi |
| `target_date` | DATE | Ngày muốn đổi |
| `current_shift_id` | BIGINT | Ca đang áp dụng |
| `requested_shift_id` | BIGINT | Ca mong muốn (NOT NULL) |
| `reason` | VARCHAR(500) | Lý do |
| `status` | VARCHAR(255) | `PENDING` / `APPROVED` / `REJECTED` |
| `approver_id` | BIGINT | Người duyệt |
| `rejection_reason` | VARCHAR(500) | Lý do từ chối |
| `created_at` | TIMESTAMP | |

#### 13.2.7. Bảng `attendance_corrections` — Đơn giải trình

| Cột | Kiểu | Mô tả |
|---|---|---|
| `id` | BIGINT | PK |
| `user_id` | BIGINT | Người làm đơn |
| `attendance_id` | BIGINT | Bản ghi điểm danh bị sai |
| `requested_check_in_time` | TIMESTAMP | Giờ vào đề nghị |
| `requested_check_out_time` | TIMESTAMP | Giờ ra đề nghị |
| `reason` | TEXT | Lý do giải trình |
| `status` | VARCHAR(255) | `PENDING` / `APPROVED` / `REJECTED` |
| `approver_id` | BIGINT | Người duyệt |
| `created_at` | TIMESTAMP | |

#### 13.2.8. Bảng `audit_logs` — Nhật ký kiểm toán

| Cột | Kiểu | Mô tả |
|---|---|---|
| `id` | BIGINT | PK |
| `action` | VARCHAR(255) | Ví dụ `APPROVE_TIME_CORRECTION` |
| `entity_name` | VARCHAR(255) | Tên bảng bị tác động |
| `entity_id` | BIGINT | Khóa của bản ghi bị tác động |
| `performed_by` | VARCHAR(255) | Email/tên người thực hiện |
| `old_values` | TEXT | JSON giá trị trước khi sửa |
| `new_values` | TEXT | JSON giá trị sau khi sửa |
| `timestamp` | TIMESTAMP | Thời điểm |

### 13.3. Từ điển trạng thái điểm danh

Trường `attendances.status` là chuỗi tự do (không dùng `enum`), pha trộn hằng tiếng Anh và tiếng Việt:

| Giá trị | Nguồn sinh ra | Ý nghĩa | Ảnh hưởng lương |
|---|---|---|---|
| `ON_TIME` | Check-in trong `giờ bắt đầu + 5 phút` | Đúng giờ | +1.0 ngày công |
| `LATE` | Check-in sau giờ cho phép | Đi muộn | +1.0 ngày công, phạt 50.000 |
| `EARLY_LEAVE` | Check-out trước giờ tan ca (từ `ON_TIME`) | Về sớm | +1.0 ngày công, phạt 50.000 |
| `LATE_AND_EARLY_LEAVE` | Vừa muộn vừa về sớm | | +1.0 ngày công, phạt 100.000 |
| `OUT_TIME` | Check-in ngoài hoàn toàn khung giờ ca | Ngoài giờ ca | Không tính công |
| `VẮNG MẶT` | Bộ hẹn giờ 23:00 | Không đi làm | Đếm vào `absentDays` |
| `QUÊN CHECK-OUT` | Bộ hẹn giờ 23:00 | Mở ca nhưng không đóng | +0.5 ngày công, phạt 50.000 |
| `CÓ PHÉP` | Có đơn nghỉ phép đã duyệt | Nghỉ có phép | +1.0 ngày công |
| `LÀM TỪ XA` | Đơn từ xa được duyệt | Làm việc từ xa | +1.0 ngày công |
| `CHỜ DUYỆT TỪ XA` | Gửi đơn từ xa | Chờ quyết định | Chưa tính |
| `TỪ CHỐI` | Đơn từ xa bị từ chối | Phải check-in lại | Chưa tính |

**Biến thể cũ vẫn được `ReportService` chấp nhận:** `ĐÚNG GIỜ`, `ĐI MUỘN`, `REMOTE`, `NGHI_PHEP`, `NỬA NGÀY`.

> ⚠️ **Rủi ro thiết kế đã nhận diện:** so khớp bằng `status.contains(...)` trên chuỗi tự do là điểm yếu lớn nhất của mô hình dữ liệu. Cụ thể, `LATE_AND_EARLY_LEAVE` chứa chuỗi con `LATE` nên nhánh `contains("LATE")` bắt trước, khiến nhánh `LATE_AND_EARLY_LEAVE` phía dưới **không bao giờ chạy** — người vừa muộn vừa về sớm chỉ bị phạt một lần. Xem đề xuất khắc phục ở mục 21.

### 13.4. Ước lượng khối lượng dữ liệu

Giả định doanh nghiệp 200 nhân sự, 26 ngày công/tháng:

| Bảng | Tăng trưởng/tháng | Sau 3 năm | Ghi chú |
|---|---|---|---|
| `attendances` | 5.200 dòng | ~187.000 dòng | Nhẹ, MySQL xử lý tốt với chỉ mục theo `date` |
| `leave_requests` | ~200 dòng | ~7.200 dòng | |
| `audit_logs` | ~500 dòng | ~18.000 dòng | Nên có chính sách lưu trữ/lưu kho sau 2 năm |
| Ảnh trên Cloudinary | 10.400 ảnh (~50 KB/ảnh ≈ 520 MB) | ~19 GB | ⚠️ Cần chính sách xóa ảnh cũ hoặc nén |

---

## 14. Thiết kế giao diện lập trình (API)

### 14.1. Quy ước chung

| Khía cạnh | Quy ước |
|---|---|
| Tiền tố | `/api/v1` |
| Xác thực | Header `Authorization: Bearer <JWT>` |
| Định dạng | JSON UTF-8; ảnh truyền dạng base64 trong body hoặc `multipart/form-data` khi tải file |
| Mã lỗi | `400` sai dữ liệu / vi phạm nghiệp vụ, `401` chưa xác thực hoặc tài khoản khóa, `403` sai quyền hoặc chưa đổi mật khẩu, `413` ảnh quá lớn, `500` lỗi hệ thống |
| Múi giờ | Toàn bộ thời gian theo `Asia/Ho_Chi_Minh` |

### 14.2. Bảng đặc tả endpoint

#### Nhóm xác thực — `/api/v1/auth`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| POST | `/login` | Công khai | Đăng nhập, trả JWT |
| POST | `/change-password` | Đã xác thực | Đổi mật khẩu (hạ cờ `mustChangePassword`) |
| POST | `/forgot-password` | Công khai | Gửi email chứa token đặt lại |
| POST | `/reset-password` | Công khai | Đặt lại mật khẩu bằng token |

#### Nhóm điểm danh — `/api/v1/attendance`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| POST | `/face-check-in` | Đã xác thực | Điểm danh vào ca bằng khuôn mặt + GPS |
| POST | `/face-check-out` | Đã xác thực | Điểm danh ra ca |
| GET | `/check-status` | Đã xác thực | Trạng thái điểm danh hôm nay |
| POST | `/manual-checkout/{id}` | Manager, Admin | Check-out thủ công hộ nhân viên |
| POST | `/remote-check-in` | Đã xác thực | Gửi yêu cầu chấm công từ xa |
| GET | `/pending-remote` | Manager, Admin | Danh sách yêu cầu từ xa chờ duyệt |
| POST | `/approve-remote/{id}` | Manager, Admin | Duyệt / từ chối yêu cầu từ xa |

#### Nhóm đơn nghỉ phép — `/api/v1/leaves`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| POST | `/submit` | Đã xác thực | Gửi đơn nghỉ phép hoặc OT |
| GET | `/my-requests` | Đã xác thực | Đơn của bản thân |
| GET | `/all` | Manager, Admin | Toàn bộ đơn |
| PUT | `/{id}/status` | Manager, Admin | Duyệt / từ chối |

#### Nhóm giải trình — `/api/v1/corrections`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| POST | `/submit` | Đã xác thực | Gửi đơn giải trình |
| GET | `/my-requests` | Đã xác thực | Đơn của bản thân |
| GET | `/pending` | Manager, Admin | Đơn chờ duyệt |
| POST | `/{id}/approve` | Manager, Admin | Duyệt, ghi đè giờ, ghi audit log |
| POST | `/{id}/reject` | Manager, Admin | Từ chối |

#### Nhóm đổi ca — `/api/v1/shift-requests`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| POST | `/submit` | Đã xác thực | Gửi đơn đổi ca |
| GET | `/my-requests` | Đã xác thực | Đơn của bản thân |
| GET | `/pending` | Manager, Admin | Đơn chờ duyệt |
| POST | `/{id}/approve` | Manager, Admin | Duyệt, sinh bản ghi phân ca |
| POST | `/{id}/reject` | Manager, Admin | Từ chối kèm lý do |

#### Nhóm ca làm việc & lịch — `/api/v1/shifts`, `/api/v1/schedules`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| GET | `/shifts/all` | Đã xác thực | Danh mục ca |
| POST | `/shifts/add` | Admin | Thêm ca |
| PUT | `/shifts/update/{id}` | Admin | Sửa ca |
| DELETE | `/shifts/delete/{id}` | Admin | Xóa ca |
| GET | `/schedules` | Đã xác thực | Lịch phân ca |
| POST | `/schedules` | Admin, Manager | Phân ca cho ngày cụ thể |
| DELETE | `/schedules` | Admin, Manager | Hủy phân ca |

#### Nhóm báo cáo — `/api/v1/reports`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| GET | `/personal-history` | Đã xác thực | Lịch sử điểm danh cá nhân |
| GET | `/my-stats` | Đã xác thực | Thống kê cá nhân theo tháng |
| GET | `/daily-records` | Manager, Admin | Bản ghi toàn công ty theo ngày |
| GET | `/monthly-stats` | Manager, Admin | Thống kê tháng |
| GET | `/download` | Manager, Admin | Xuất Excel báo cáo điểm danh |
| GET | `/payroll` | Admin | Bảng lương tháng |
| GET | `/payroll/export` | Admin | Xuất Excel bảng lương |

#### Nhóm quản trị — `/api/v1/admin`

| Phương thức | Đường dẫn | Quyền | Mô tả |
|---|---|---|---|
| POST | `/users` | Admin | Tạo tài khoản, gửi mật khẩu tạm qua email |
| GET | `/users/all` | Admin | Danh sách người dùng |
| PUT | `/users/{id}` | Admin | Cập nhật thông tin |
| DELETE | `/users/{id}` | Admin | Xóa / vô hiệu hóa |
| POST | `/face/extract` | Admin | Tải ảnh, trích xuất vector 128D |
| GET | `/audit-logs` | Admin | Nhật ký kiểm toán |
| GET | `/dashboard/summary` | Admin, **Manager** | Số liệu tổng quan |

#### Dịch vụ AI — cổng 5000

| Phương thức | Đường dẫn | Xác thực | Mô tả |
|---|---|---|---|
| GET | `/` | Không | Kiểm tra sống |
| POST | `/api/v1/extract-face` | `X-API-Key` | Nhận `multipart` ảnh → trả vector 128D + ảnh mặt đã cắt |
| POST | `/api/v1/verify-face` | `X-API-Key` | Nhận `{image_base64, known_encoding}` → trả `{match, distance}` |

**Mã lỗi riêng của dịch vụ AI:**

| Mã | HTTP | Ý nghĩa |
|---|---|---|
| `NO_FACE` | 400 | Không phát hiện khuôn mặt nào |
| `MULTI_FACE` | 400 | Phát hiện nhiều hơn một khuôn mặt |
| — | 413 | Ảnh vượt quá 4 MB |
| — | 401 | Sai hoặc thiếu `X-API-Key` |

### 14.3. Ví dụ yêu cầu / phản hồi

**Check-in:**

```http
POST /api/v1/attendance/face-check-in
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...
Content-Type: application/json

{
  "image": "data:image/jpeg;base64,/9j/4AAQSkZJRg...",
  "lat": "21.018396",
  "lng": "105.809570"
}
```

```json
HTTP/1.1 200 OK
{
  "message": "Check-in thành công!",
  "status": "ON_TIME",
  "checkInTime": "2026-09-10T07:58:12",
  "shiftName": "Ca hành chính"
}
```

**Lỗi ngoài vùng cho phép:**

```json
HTTP/1.1 400 Bad Request
{
  "error": "Check-in thất bại: Bạn đang cách công ty 1247m. Bán kính cho phép là 100.0m."
}
```

---

## 15. Thiết kế bảo mật và phân quyền

### 15.1. Luồng xác thực

```mermaid
sequenceDiagram
    autonumber
    actor U as Người dùng
    participant FE as Trình duyệt
    participant AC as AuthController
    participant PE as BCryptPasswordEncoder
    participant JU as JwtUtils
    participant JF as JwtAuthenticationFilter
    participant API as API nghiệp vụ

    U->>FE: Nhập email + mật khẩu
    FE->>AC: POST /api/v1/auth/login
    AC->>PE: matches(raw, hash)
    alt Sai mật khẩu
        AC-->>FE: 401 Unauthorized
    else Đúng
        AC->>JU: generateToken(id, role, status, mustChangePassword)
        JU-->>AC: JWT (hạn 24 giờ)
        AC-->>FE: {token, role, fullName, userId, mustChangePassword}
        FE->>FE: Lưu vào localStorage
    end

    Note over FE,API: Mọi request sau đó

    FE->>JF: GET /api/v1/... + Bearer token
    JF->>JU: validate + parse claims
    alt status = INACTIVE
        JF-->>FE: 401 — tài khoản bị khóa
    else mustChangePassword = true và không phải /auth/**
        JF-->>FE: 403 — phải đổi mật khẩu trước
    else Hợp lệ
        JF->>JF: SecurityContext.principal = userId (Long)
        JF->>API: Chuyển tiếp
        API-->>FE: Kết quả
    end
```

> **Chi tiết cài đặt quan trọng:** principal trong `SecurityContext` là một `Long` (id người dùng) **chứ không phải** `UserDetails`. Mọi nơi cần thực thể `User` phải đi qua `AuthenticatedUserService.getCurrentUser()`.

### 15.2. Ma trận phân quyền

| Chức năng | Employee | Manager | Admin | Ẩn danh |
|---|:---:|:---:|:---:|:---:|
| Đăng nhập, quên mật khẩu | ✅ | ✅ | ✅ | ✅ |
| Đổi mật khẩu | ✅ | ✅ | ✅ | ❌ |
| Check-in / Check-out khuôn mặt | ✅ | ✅ | ✅ | ❌ |
| Xem công cá nhân | ✅ | ✅ | ✅ | ❌ |
| Gửi 5 loại đơn | ✅ | ✅ | ✅ | ❌ |
| Duyệt đơn (nghỉ phép, giải trình, đổi ca, từ xa) | ❌ | ✅ | ✅ | ❌ |
| Check-out thủ công hộ nhân viên | ❌ | ✅ | ✅ | ❌ |
| Xem báo cáo toàn công ty, xuất Excel | ❌ | ✅ | ✅ | ❌ |
| Dashboard tổng quan | ❌ | ✅ | ✅ | ❌ |
| Phân ca theo ngày | ❌ | ✅ | ✅ | ❌ |
| CRUD người dùng | ❌ | ❌ | ✅ | ❌ |
| Đăng ký khuôn mặt | ❌ | ❌ | ✅ | ❌ |
| CRUD ca làm việc | ❌ | ❌ | ✅ | ❌ |
| Bảng lương | ❌ | ❌ | ✅ | ❌ |
| Nhật ký kiểm toán | ❌ | ❌ | ✅ | ❌ |
| Xem trang HTML tĩnh | ✅ | ✅ | ✅ | ✅ ⚠️ |

### 15.3. Chuỗi matcher phân quyền

Toàn bộ chính sách nằm tập trung trong `SecurityConfig`. **Thứ tự khai báo quyết định kết quả** — quy tắc cụ thể phải đứng trước quy tắc bao trùm:

```
1.  OPTIONS /**                                  → permitAll   (CORS preflight)
2.  POST /api/v1/auth/change-password            → authenticated
3.  /api/v1/auth/**                              → permitAll
4.  /uploads/**                                  → permitAll
5.  POST   /api/v1/admin/face/**                 → ROLE_ADMIN
6.  POST   /api/v1/admin/users                   → ROLE_ADMIN
7.  PUT    /api/v1/admin/users/**                → ROLE_ADMIN
8.  DELETE /api/v1/admin/users/**                → ROLE_ADMIN
9.  GET    /api/v1/admin/audit-logs              → ROLE_ADMIN
10. /api/v1/admin/dashboard/**                   → ROLE_ADMIN, ROLE_MANAGER   ← phải đứng TRƯỚC dòng 11
11. /api/v1/admin/**                             → ROLE_ADMIN
12. POST/PUT/DELETE /api/v1/shifts/**            → ROLE_ADMIN
13. GET  /api/v1/leaves/all                      → ROLE_ADMIN, ROLE_MANAGER
14. PUT  /api/v1/leaves/*/status                 → ROLE_ADMIN, ROLE_MANAGER
15. GET  /api/v1/corrections/pending             → ROLE_ADMIN, ROLE_MANAGER
16. POST /api/v1/corrections/*/approve           → ROLE_ADMIN, ROLE_MANAGER
17. POST /api/v1/attendance/manual-checkout/**   → ROLE_ADMIN, ROLE_MANAGER
18. GET  /api/v1/attendance/pending-remote       → ROLE_ADMIN, ROLE_MANAGER
19. POST /api/v1/attendance/approve-remote/**    → ROLE_ADMIN, ROLE_MANAGER
20. /api/v1/**                                   → authenticated
21. anyRequest()                                 → permitAll   (trang HTML tĩnh)
```

> **Hệ quả cần lưu ý:** vì không dùng `@PreAuthorize` ở đâu cả, **thêm một endpoint quản trị mới mà quên thêm matcher** thì endpoint đó chỉ rơi vào dòng 20 (`authenticated`) — nghĩa là **mọi nhân viên đều gọi được**. Đây là rủi ro thiết kế cần ghi vào quy trình review mã.

### 15.4. Các biện pháp bảo mật

| Lớp | Biện pháp | Cài đặt |
|---|---|---|
| Mật khẩu | Băm một chiều | BCrypt |
| Mật khẩu | Bắt buộc đổi lần đầu | Cờ `mustChangePassword` trong JWT, chặn tại filter |
| Đặt lại mật khẩu | Token ngẫu nhiên có hạn | `reset_token` + `reset_token_expiry` |
| Phiên | Không trạng thái, hạn 24 giờ | JWT HS256, khóa từ `JWT_SECRET` |
| Khóa tài khoản | Chặn ngay tại filter | `status = INACTIVE` → 401 |
| Dịch vụ AI | Khóa chia sẻ | Header `X-API-Key`; từ chối khởi động nếu thiếu khóa ở production |
| Dữ liệu nhạy cảm | Không lộ qua JSON | `@JsonIgnore` trên `password`, `resetToken` |
| Tải lên | Giới hạn kích thước | 4 MB ở cả hai dịch vụ |
| Truy vết | Nhật ký bất biến | Bảng `audit_logs` không có FK, không bị xóa theo bản ghi gốc |
| Chống điểm danh hộ | Sinh trắc học + vị trí | Hai lớp độc lập, phải qua cả hai |
| Bằng chứng | Ảnh khoảnh khắc | Lưu URL vào `snapshot_path` / `snapshot_out_path` |

---

## 16. Thiết kế các thuật toán nghiệp vụ cốt lõi

### BR01 — Xác thực vị trí bằng công thức Haversine

**Đầu vào:** vĩ độ, kinh độ của thiết bị.
**Hằng số:** `COMPANY_LAT = 21.01839650660064`, `COMPANY_LNG = 105.80957065556404`, `ALLOWED_RADIUS = 100 m`, `R = 6371 km`.

```
a = sin²(Δφ/2) + cos(φ₁)·cos(φ₂)·sin²(Δλ/2)
c = 2·atan2(√a, √(1−a))
d = R · c · 1000        (mét)

Hợp lệ  ⟺  d ≤ 100
```

Trong đó `φ` là vĩ độ (radian), `λ` là kinh độ (radian).

> ⚠️ **Hạn chế thiết kế:** ba hằng số này được **viết cứng trong mã** `LocationService`, không phải cấu hình. Triển khai cho doanh nghiệp khác bắt buộc phải sửa mã và build lại. Đề xuất đưa vào `application.yml` — xem mục 21.

### BR02 — Xác thực khuôn mặt

```
1. Chuẩn hóa ảnh:  exif_transpose(ảnh) → convert("RGB")
2. locations = face_locations(ảnh)
   - len == 0  →  lỗi NO_FACE
   - len > 1   →  lỗi MULTI_FACE
3. unknown = face_encodings(ảnh, locations)[0]        → vector 128 chiều
4. known   = JSON.parse(user.faceEncoding)            → vector 128 chiều
5. d = ‖known − unknown‖₂                             (khoảng cách Euclid)
6. match = (d ≤ 0.45)
```

Bước 1 **bắt buộc dùng chung cho cả `extract-face` và `verify-face`**, để ảnh lúc đăng ký (ảnh chụp rõ nét) và ảnh lúc xác thực (ảnh webcam) không bị lệch miền xử lý.

**Về ngưỡng 0.45:** thư viện `face_recognition` khuyến nghị mặc định 0.6. Hệ thống hạ xuống 0.45 để **ưu tiên giảm sai chấp nhận (false accept)** — chấp nhận việc thỉnh thoảng phải chụp lại còn hơn để người khác điểm danh hộ. Ngưỡng có thể chỉnh qua biến `AI_FACE_TOLERANCE`.

### BR03 — Xác định ca làm việc hiệu lực

```
getEffectiveShift(user, date):
    schedule = user_shift_schedules WHERE user_id = user.id AND schedule_date = date
    if schedule tồn tại:   return schedule.shift      ← ưu tiên cao nhất
    if user.shift != null: return user.shift          ← ca mặc định
    return null                                        ← nơi gọi tự dùng 08:00–17:00
```

Đây là **điểm truy cập duy nhất** để lấy ca của một người trong một ngày. Mọi nơi tính công đều phải gọi qua hàm này, không được đọc thẳng `user.shift`.

### BR04 — Xác định trạng thái lúc check-in

```
shiftStart, shiftEnd  = ca hiệu lực (mặc định 08:00–17:00)
allowedLate           = shiftStart + 5 phút
isOvernight           = shiftEnd < shiftStart

NHÁNH CA NGÀY (không xuyên đêm):
    if giờVào > shiftEnd            →  OUT_TIME
    elif giờVào > allowedLate       →  LATE
    else                            →  ON_TIME

NHÁNH CA ĐÊM (xuyên đêm, ví dụ 22:00 → 06:00):
    if shiftEnd < giờVào < shiftStart   →  OUT_TIME    (khoảng "chết" giữa ban ngày)
    elif giờVào > allowedLate
         hoặc giờVào ≤ shiftEnd         →  LATE
    else                                →  ON_TIME
```

### BR05 — Xác định về sớm lúc check-out

```
NHÁNH CA NGÀY:  isEarly = (giờRa < shiftEnd)
NHÁNH CA ĐÊM:   isEarly = (giờRa > shiftStart)

Nâng cấp trạng thái:
    ON_TIME  +  isEarly  →  EARLY_LEAVE
    LATE     +  isEarly  →  LATE_AND_EARLY_LEAVE
```

### BR06 — Tính số phút làm việc thực tế

```
Nếu inTime hoặc outTime null, hoặc inTime > outTime  →  0

TRƯỜNG HỢP KHÔNG CÓ CA:
    minutes = outTime − inTime
    if minutes ≥ 240: minutes −= 60          (trừ nghỉ trưa)
    return max(minutes, 0)

TRƯỜNG HỢP CÓ CA:
    startCap = ngày(inTime) tại shiftStart
    endCap   = ngày(inTime) tại shiftEnd

    if ca đêm:
        endCap += 1 ngày
        if giờ(inTime) < shiftEnd:            (vào ca sau nửa đêm)
            startCap −= 1 ngày
            endCap   −= 1 ngày

    validIn  = max(inTime, startCap)          ← kẹp đầu vào
    validOut = min(outTime, endCap)           ← kẹp đầu ra

    if có đơn OT đã duyệt cho ngày này:
        validOut = max(outTime, validIn)      ← gỡ trần cuối ca

    if validIn > validOut: return 0

    totalMinutes = validOut − validIn
    if totalMinutes ≥ 240: totalMinutes −= 60 (trừ nghỉ trưa)
    return totalMinutes
```

**Ý nghĩa của việc "kẹp" (clamping):** nhân viên đến sớm 30 phút hay ở lại muộn 1 tiếng đều **không** được tính thêm công, trừ khi có đơn tăng ca được duyệt. Đây là quy tắc chống lạm dụng chấm công.

### BR07 — Tính bảng lương tháng

```
standardDays = số ngày trong tháng thỏa isWorkingDay()      (mặc định T2–T7)
if standardDays == 0: standardDays = 1                       (chống chia 0)

Với mỗi nhân viên:
    paidDays = 0; lateDays = 0; earlyLeaveDays = 0; absentDays = 0

    Với mỗi bản ghi điểm danh trong tháng, phân loại theo status:
        ON_TIME | ĐÚNG GIỜ | LÀM TỪ XA | REMOTE | CÓ PHÉP  →  paidDays += 1.0
        NỬA NGÀY                                            →  paidDays += 0.5
        LATE | ĐI MUỘN                                      →  paidDays += 1.0; lateDays++
        EARLY_LEAVE                                         →  paidDays += 1.0; earlyLeaveDays++
        LATE_AND_EARLY_LEAVE                                →  paidDays += 1.0; cả hai++
        QUÊN CHECK-OUT                                      →  paidDays += 0.5; lateDays++
        VẮNG MẶT                                            →  absentDays++

    dailyRate    = baseSalary / standardDays                (chia nguyên)
    penalty      = (lateDays + earlyLeaveDays) × 50.000 VNĐ
    actualSalary = dailyRate × paidDays
    finalSalary  = max(actualSalary − penalty, 0)
```

**Ví dụ minh họa** — nhân viên lương cơ bản 12.000.000 VNĐ, tháng có 26 ngày công chuẩn, đi làm 24 ngày trong đó 3 ngày muộn, 1 ngày về sớm, 2 ngày vắng:

```
dailyRate    = 12.000.000 / 26          = 461.538 VNĐ/ngày
paidDays     = 24
penalty      = (3 + 1) × 50.000         = 200.000 VNĐ
actualSalary = 461.538 × 24             = 11.076.912 VNĐ
finalSalary  = 11.076.912 − 200.000     = 10.876.912 VNĐ
```

### BR08 — Xác định ngày làm việc

```
workingDays = phân tích cấu hình attendance.working-days   (mặc định "1,2,3,4,5,6" = T2→T7)
isWorkingDay(date) = date.dayOfWeek ∈ workingDays
```

Hàm này được dùng ở hai chỗ: chặn chốt công vào ngày nghỉ, và đếm số ngày công chuẩn khi tính lương.

---

## 17. Thiết kế giao diện người dùng

### 17.1. Nguyên tắc thiết kế frontend

- Mỗi trang là **một file HTML tự chứa**: CSS trong `<style>`, JS trong `<script>` — không bundler, không framework, không bước build.
- Trạng thái phiên lưu trong `localStorage`: `jwt_token`, `user_role`, `user_name`, `user_id`, `must_change_password`.
- Mọi lời gọi dùng `fetch` kèm header `Authorization: Bearer <token>`.
- Cổng phân quyền phía frontend **chỉ để trải nghiệm** — bảo mật thật nằm ở `SecurityConfig`.
- PWA: `manifest.json` + `sw.js`. **Khi thay đổi tài nguyên được cache, bắt buộc phải tăng tên cache trong `sw.js`**, nếu không người dùng sẽ thấy bản cũ.

### 17.2. Danh sách màn hình

| Trang | Vai trò | Chức năng chính |
|---|---|---|
| `login.html` | Công khai | Đăng nhập, liên kết quên mật khẩu |
| `forgot_password.html` | Công khai | Nhập email nhận link đặt lại |
| `reset_password.html` | Công khai | Đặt mật khẩu mới bằng token |
| `change_password.html` | Đã đăng nhập | Đổi mật khẩu bắt buộc lần đầu |
| `employee_dashboard.html` | Nhân viên | Camera check-in/out, trạng thái hôm nay, lịch sử, thống kê tháng |
| `employee_leaves.html` | Nhân viên | Gửi và theo dõi đơn nghỉ phép / OT / đổi ca / giải trình |
| `admin_dashboard.html` | Manager, Admin | Số liệu tổng quan, bản ghi điểm danh theo ngày, xuất Excel |
| `admin_manage_leaves.html` | Manager, Admin | Duyệt đơn, đăng ký STOMP `/topic/leaves` |
| `admin_manage_users.html` | Admin | Danh sách, sửa, khóa, xóa người dùng |
| `admin_add_user.html` | Admin | Tạo tài khoản + tải ảnh đăng ký khuôn mặt |
| `admin_manage_shifts.html` | Admin | CRUD ca làm việc |
| `admin_manage_schedules.html` | Admin, Manager | Phân ca theo ngày |
| `admin_payroll.html` | Admin | Xem và xuất bảng lương |
| `admin_audit_logs.html` | Admin | Tra cứu nhật ký kiểm toán |

### 17.3. Sơ đồ điều hướng

```mermaid
flowchart TD
    L["login.html"] --> CK{Kiểm tra<br/>must_change_password}
    CK -- true --> CP["change_password.html"]
    CP --> RL{Kiểm tra user_role}
    CK -- false --> RL
    RL -- ROLE_EMPLOYEE --> ED["employee_dashboard.html"]
    RL -- ROLE_MANAGER --> AD["admin_dashboard.html"]
    RL -- ROLE_ADMIN --> AD

    ED <--> EL["employee_leaves.html"]

    AD <--> AML["admin_manage_leaves.html"]
    AD <--> AMS["admin_manage_schedules.html"]
    AD --> AMU["admin_manage_users.html"]
    AMU <--> AAU["admin_add_user.html"]
    AD --> ASH["admin_manage_shifts.html"]
    AD --> APR["admin_payroll.html"]
    AD --> AAL["admin_audit_logs.html"]

    L -.-> FP["forgot_password.html"]
    FP -.-> RP["reset_password.html"]
    RP --> L
```

---

## 18. Thiết kế tác vụ nền và thông báo

### 18.1. Bộ hẹn giờ chốt công

| Thuộc tính | Giá trị |
|---|---|
| Lớp | `AttendanceScheduler` |
| Biểu thức cron | `${attendance.scheduler.cron:0 0 23 * * *}` |
| Múi giờ | `Asia/Ho_Chi_Minh` (đặt qua biến `TZ` của container) |
| Điều kiện chạy | `WorkingDayService.isWorkingDay(hôm nay) == true` |
| Đối tượng bỏ qua | `role == ROLE_ADMIN`; `status != ACTIVE` |
| Chiến lược truy vấn | Nạp toàn bộ user + attendance của ngày, ghép trong luồng (tránh N+1) |

**Rủi ro cần lưu ý:** ca đêm bắt đầu lúc 22:00 sẽ **bị bộ hẹn giờ 23:00 đánh dấu `QUÊN CHECK-OUT`** dù nhân viên vẫn đang trong ca. Đây là lỗi nghiệp vụ đã nhận diện — xem mục 21.

### 18.2. Thông báo thời gian thực

```mermaid
flowchart LR
    subgraph BE["Backend"]
        C["Controller duyệt đơn"] --> SMT["SimpMessagingTemplate"]
        SMT --> BROKER["Simple Broker<br/>/topic"]
    end
    subgraph FE["Các màn hình duyệt đang mở"]
        M1["Trình duyệt Manager A"]
        M2["Trình duyệt Manager B"]
        M3["Trình duyệt Admin"]
    end
    BROKER -->|"/topic/leaves"| M1 & M2 & M3
    M1 & M2 & M3 -.->|"SockJS connect /ws-attendance"| BROKER
```

| Thuộc tính | Giá trị |
|---|---|
| Điểm kết nối | `/ws-attendance` (SockJS fallback) |
| Giao thức | STOMP over WebSocket |
| Kênh phát | `/topic/leaves` |
| Sự kiện phát | Đơn mới được gửi; đơn được duyệt / từ chối |
| Bên đăng ký | `admin_manage_leaves.html` và các màn hình duyệt khác |

### 18.3. Email tự động

| Loại email | Kích hoạt bởi | Nội dung |
|---|---|---|
| Kích hoạt tài khoản | Admin tạo người dùng | Mật khẩu tạm + liên kết đăng nhập |
| Đặt lại mật khẩu | Người dùng bấm "Quên mật khẩu" | Liên kết chứa token có hạn |
| Cảnh báo vắng mặt | Bộ hẹn giờ 23:00 | Thông báo bị ghi nhận `VẮNG MẶT` |
| Cảnh báo quên check-out | Bộ hẹn giờ 23:00 | Nhắc gửi đơn giải trình |

Liên kết trong email được dựng bởi `AppUrlService` từ biến `APP_BASE_URL`.

---
---

# PHẦN IV — TRIỂN KHAI, KIỂM THỬ, ĐÁNH GIÁ

## 19. Thiết kế triển khai

### 19.1. Sơ đồ triển khai

```mermaid
flowchart TB
    subgraph DEV["Thiết bị người dùng"]
        PC["💻 Trình duyệt Chrome/Edge"]
        MB["📱 Trình duyệt di động<br/>(bắt buộc HTTPS để dùng camera + GPS)"]
    end

    subgraph HOST["Máy chủ / Máy phát triển"]
        subgraph DC["Docker Compose network"]
            CB["🐳 core-backend<br/>Java 21 · Spring Boot 3.2.5<br/>cổng 8080"]
            AIS["🐳 ai-face-service<br/>Python · Flask · dlib<br/>cổng 5000"]
            DBC["🐳 mysql:8<br/>cổng 3306<br/>(profile docker-db)"]
        end
    end

    subgraph CLOUD["Dịch vụ đám mây"]
        CLD["☁️ Cloudinary<br/>lưu trữ ảnh + CDN"]
        SMTP["✉️ smtp.gmail.com:587"]
    end

    PC & MB -->|HTTPS| CB
    CB -->|"HTTP nội bộ + X-API-Key"| AIS
    CB -->|"JDBC MySQL"| DBC
    CB -->|"HTTPS Upload API"| CLD
    CB -->|"SMTP STARTTLS"| SMTP
```

### 19.2. Yêu cầu môi trường

| Thành phần | Yêu cầu |
|---|---|
| Java | JDK 21 (⚠️ README ghi 17 — sai, `pom.xml` và cả hai Dockerfile đều dùng 21) |
| Maven | 3.9+ |
| Python | 3.10+ |
| `dlib` | Cần CMake + Visual C++ Build Tools nếu cài ngoài Docker |
| MySQL | 8.0 |
| Docker | Docker Desktop + Compose v2 |
| HTTPS | Bắt buộc khi dùng camera/GPS trên thiết bị thật (dùng ngrok hoặc reverse proxy khi demo) |

### 19.3. Lệnh triển khai

```bash
# Chuẩn bị cấu hình
cp .env.example .env

# Chạy toàn bộ (dùng MySQL của máy chủ ở cổng 3306)
docker compose up --build

# Chạy kèm container MySQL
docker compose --profile docker-db up --build

# Chỉ chạy backend
cd core-backend && mvn spring-boot:run

# Chỉ chạy dịch vụ AI
cd ai-face-service
python -m venv .venv && .venv\Scripts\activate
pip install -r requirements.txt && python app.py
```

### 19.4. Bảng biến môi trường

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://localhost:3306/attendance_sys?...&serverTimezone=Asia/Ho_Chi_Minh` | Chuỗi kết nối CSDL |
| `SPRING_DATASOURCE_USERNAME` / `PASSWORD` | `root` / `123456` | Tài khoản CSDL |
| `HIBERNATE_DDL_AUTO` | `update` | Sinh schema từ entity |
| `JWT_SECRET` | chuỗi dev, **phải đổi** | Khóa ký JWT |
| `JWT_EXPIRATION_MS` | `86400000` (24 giờ) | Hạn token |
| `AI_SERVICE_BASE_URL` | `http://localhost:5000` | Địa chỉ dịch vụ AI |
| `AI_SERVICE_API_KEY` | bắt buộc ở production | Khóa gọi dịch vụ AI |
| `AI_SERVICE_CONNECT_TIMEOUT_MS` | `3000` | Timeout kết nối |
| `AI_SERVICE_READ_TIMEOUT_MS` | `15000` | Timeout đọc |
| `AI_FACE_TOLERANCE` | `0.45` | Ngưỡng khớp mặt |
| `AI_SERVICE_MAX_IMAGE_BYTES` | `4194304` (4 MB) | Giới hạn ảnh, **phải khớp** `MAX_UPLOAD_FILE_SIZE` |
| `MAX_UPLOAD_FILE_SIZE` | `4MB` | Giới hạn tải lên phía Spring |
| `CLOUDINARY_URL` | rỗng | ⚠️ Nếu trống, **mọi lần tải ảnh lên đều trả `null` một cách âm thầm** |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | rỗng | Tài khoản SMTP Gmail (dùng App Password) |
| `APP_BASE_URL` | rỗng | Địa chỉ gốc dựng liên kết trong email |
| `SEED_ADMIN_ENABLED` | `true` | Bật tạo tài khoản admin đầu tiên |
| `SEED_ADMIN_EMAIL` | `admin@congty.com` | Email admin khởi tạo |
| `SEED_ADMIN_PASSWORD` | rỗng | ⚠️ Nếu trống thì **bỏ qua** việc tạo admin |
| `attendance.working-days` | `1,2,3,4,5,6` | Thứ 2 → Thứ 7 |
| `attendance.scheduler.cron` | `0 0 23 * * *` | Lịch chốt công |
| `TZ` | `Asia/Ho_Chi_Minh` | Múi giờ container |

### 19.5. Khởi tạo dữ liệu

`DataSeeder` chỉ chạy khi bảng `users` **rỗng** và `SEED_ADMIN_ENABLED=true`:

- Tạo một tài khoản `ROLE_ADMIN` với email và mật khẩu lấy từ biến môi trường.
- Nếu `SEED_ADMIN_PASSWORD` trống, seeder ghi cảnh báo và **không tạo gì cả** — đây là hành vi an toàn có chủ đích, tránh để lại mật khẩu mặc định trên hệ thống thật.

---

## 20. Kế hoạch kiểm thử

### 20.1. Hiện trạng

> ⚠️ Dự án hiện **không có thư mục `src/test/`** và **không khai báo thư viện kiểm thử trong `pom.xml`** — nghĩa là **không có bất kỳ kiểm thử tự động nào**. Toàn bộ xác minh đang thực hiện thủ công. Đây là thiếu sót lớn nhất về mặt kỹ nghệ phần mềm và là hạng mục **ưu tiên số một** cần bổ sung trước khi bảo vệ.

### 20.2. Kịch bản kiểm thử thủ công

| Mã | Ca kiểm thử | Dữ liệu đầu vào | Kết quả mong đợi |
|---|---|---|---|
| TC01 | Đăng nhập đúng | admin + mật khẩu đúng | 200, nhận JWT, chuyển tới dashboard |
| TC02 | Đăng nhập sai mật khẩu | mật khẩu sai | 401, không có token |
| TC03 | Đăng nhập tài khoản `INACTIVE` | tài khoản bị khóa | 401 tại filter |
| TC04 | Chặn khi chưa đổi mật khẩu | `mustChangePassword=true`, gọi `/api/v1/reports/my-stats` | 403 |
| TC05 | Check-in ngoài vùng | GPS cách 1 km | 400 kèm số mét cụ thể |
| TC06 | Check-in không có mặt trong ảnh | ảnh chụp tường | 400 `NO_FACE` |
| TC07 | Check-in có 2 mặt trong khung | ảnh 2 người | 400 `MULTI_FACE` |
| TC08 | Check-in sai người | ảnh người khác | 400, không tạo bản ghi |
| TC09 | Check-in đúng, đúng giờ | 07:58, ca 08:00–17:00 | 200, `status = ON_TIME` |
| TC10 | Check-in muộn | 08:06 | `status = LATE` |
| TC11 | Check-in đúng biên | 08:05:00 | `status = ON_TIME` (biên chấp nhận) |
| TC12 | Check-in trùng | check-in lần 2 trong ngày | 400 "đã điểm danh" |
| TC13 | Check-out về sớm | 16:30 sau khi `ON_TIME` | `status = EARLY_LEAVE` |
| TC14 | Check-out vừa muộn vừa sớm | vào 08:10, ra 16:30 | `status = LATE_AND_EARLY_LEAVE` |
| TC15 | Tính công đủ ngày | 08:00 → 17:00 | `total_hours = 480` (540 − 60 nghỉ trưa) |
| TC16 | Tính công ngắn | 08:00 → 11:00 | `total_hours = 180` (không trừ nghỉ trưa vì < 240) |
| TC17 | Đến sớm về muộn không OT | 07:00 → 18:00 | `total_hours = 480` (bị kẹp) |
| TC18 | Có OT đã duyệt | 08:00 → 20:00, có đơn OT | Không bị kẹp trần cuối ca |
| TC19 | Ca đêm vào ca | 22:05, ca 22:00–06:00 | `status = LATE` (sau biên 22:05) |
| TC20 | Ca đêm ra ca | 06:00 hôm sau | `total_hours` tính đúng qua nửa đêm |
| TC21 | Ca đêm bị chốt công 23:00 | ca 22:00–06:00, chạy scheduler | ❌ **Sai: bị đánh `QUÊN CHECK-OUT`** |
| TC22 | Phân ca ghi đè ca mặc định | phân ca đêm cho ngày X | `getEffectiveShift` trả ca đêm |
| TC23 | Duyệt nghỉ phép | đơn 2 ngày, quỹ 12 | quỹ còn 10, có audit log |
| TC24 | Duyệt đơn giải trình | đề nghị giờ vào 08:00 | Giờ bị ghi đè, audit log lưu giá trị cũ |
| TC25 | Chốt công vắng mặt | không check-in cả ngày | Bản ghi `VẮNG MẶT`, có email |
| TC26 | Chốt công ngày nghỉ | chạy vào Chủ nhật | Không tạo bản ghi nào |
| TC27 | Tính lương | dữ liệu TC09–TC14 | Khớp công thức BR07 |
| TC28 | Xuất Excel | chọn khoảng ngày | File `.xlsx` tải về, mở được, đúng dữ liệu |
| TC29 | Nhân viên gọi API admin | token employee → `/api/v1/admin/users/all` | 403 |
| TC30 | Dịch vụ AI chết | tắt container Flask, check-in | ❌ **Báo "không khớp mặt" thay vì "dịch vụ lỗi"** |
| TC31 | Cloudinary chưa cấu hình | `CLOUDINARY_URL` trống | ❌ **Bản ghi tạo thành công nhưng không có ảnh bằng chứng** |
| TC32 | WebSocket thông báo | 2 trình duyệt cùng mở màn duyệt | Cả hai cùng nhận đơn mới |

### 20.3. Đề xuất bổ sung kiểm thử tự động

| Mức | Phạm vi | Công cụ | Ưu tiên |
|---|---|---|---|
| **Unit** | `AttendanceService.calculateActualWorkingMinutes` — ca ngày, ca đêm, OT, biên 240 phút | JUnit 5 + AssertJ | 🔴 Cao nhất |
| **Unit** | `calculateAndSetCheckInStatus` / `CheckOutStatus` — cả hai nhánh ca | JUnit 5 | 🔴 Cao nhất |
| **Unit** | `LocationService.calculateDistance` — so với giá trị tham chiếu | JUnit 5 | 🟡 Trung bình |
| **Unit** | `ReportService` phân loại trạng thái và công thức lương | JUnit 5 | 🔴 Cao |
| **Integration** | Repository với CSDL thật | Testcontainers MySQL | 🟡 Trung bình |
| **Integration** | Luồng API có xác thực và phân quyền | `@SpringBootTest` + MockMvc | 🟡 Trung bình |
| **Contract** | Giả lập dịch vụ AI, kiểm tra xử lý lỗi | WireMock | 🟡 Trung bình |
| **E2E** | Đăng nhập → check-in → check-out → xem báo cáo | Playwright | 🟢 Thấp |

**Lý do ưu tiên:** ba hàm tính công và tính lương là nơi tập trung gần như toàn bộ giá trị nghiệp vụ của hệ thống, đồng thời là nơi có nhiều nhánh điều kiện nhất (ca ngày/ca đêm × có/không OT × trên/dưới 240 phút). Đây chính là chỗ kiểm thử tự động cho lợi ích cao nhất trên mỗi dòng mã viết ra.

---

## 21. Đánh giá, hạn chế và hướng phát triển

### 21.1. Đánh giá mức độ hoàn thành

| Nhóm chức năng | Mức độ hoàn thành | Ghi chú |
|---|:---:|---|
| Xác thực và phân quyền | 95% | Đầy đủ, thiếu khóa tài khoản sau N lần sai mật khẩu |
| Điểm danh khuôn mặt + GPS | 90% | Hoạt động tốt; thiếu chống giả mạo (liveness) |
| Quản lý ca, kể cả ca đêm | 85% | Logic đầy đủ; xung đột với bộ hẹn giờ 23:00 |
| Đơn từ và phê duyệt | 95% | 5 loại đơn, có WebSocket, có audit log |
| Chốt công tự động | 80% | Chạy đúng cho ca ngày; sai với ca đêm |
| Báo cáo và Excel | 90% | Đầy đủ |
| Tính lương | 60% | Mô hình giản lược, có lỗi logic phân loại trạng thái |
| Kiểm thử tự động | 0% | ❌ Chưa có |
| Tài liệu | 85% | README + 3 tài liệu phân tích |

### 21.2. Hạn chế đã nhận diện

#### A · Lỗi tính đúng đắn nghiệp vụ

| # | Hạn chế | Ảnh hưởng | Đề xuất khắc phục |
|---|---|---|---|
| A1 | Nhánh `LATE_AND_EARLY_LEAVE` trong `ReportService` **không bao giờ chạy** vì `contains("LATE")` bắt trước | Người vừa muộn vừa về sớm chỉ bị phạt một nửa | Đảo thứ tự nhánh, hoặc chuyển sang so khớp chính xác bằng `enum` |
| A2 | Ca đêm bị bộ hẹn giờ 23:00 đánh `QUÊN CHECK-OUT` khi đang trong ca | Nhân viên ca đêm bị mất công oan mỗi ngày | Bộ hẹn giờ phải kiểm tra ca hiệu lực; chỉ chốt khi ca đã kết thúc |
| A3 | `status` là chuỗi tự do, pha trộn hai ngôn ngữ, có biến thể cũ | Rất dễ sinh lỗi khi thêm trạng thái mới | Chuyển sang `enum AttendanceStatus` + `@Enumerated(EnumType.STRING)` + migration dữ liệu cũ |
| A4 | Cột `total_hours` lưu số **phút** | Gây hiểu nhầm cho người bảo trì | Đổi tên thành `total_minutes` kèm migration |
| A5 | Không có ràng buộc UNIQUE `(user_id, date)` ở tầng CSDL | Hai request đồng thời có thể tạo hai bản ghi | Thêm unique index |
| A6 | Trừ 60 phút nghỉ trưa áp dụng cả cho ca đêm | Ca đêm không có "nghỉ trưa" | Đưa thời gian nghỉ giữa ca vào cấu hình của từng ca |
| A7 | Chia nguyên `baseSalary / standardDays` làm mất phần lẻ | Sai lệch tới vài nghìn đồng/tháng | Dùng `BigDecimal` với chế độ làm tròn rõ ràng |

#### B · Bảo mật và chống gian lận

| # | Hạn chế | Ảnh hưởng | Đề xuất |
|---|---|---|---|
| B1 | **Không có phát hiện giả mạo** — giơ ảnh in hoặc video trên điện thoại vẫn qua được | Vô hiệu hóa toàn bộ mục tiêu chống điểm danh hộ | Bổ sung liveness: nháy mắt, quay đầu, hoặc phân tích texture/moiré |
| B2 | Tọa độ GPS trình duyệt có thể bị giả bằng DevTools hoặc ứng dụng fake GPS | Vô hiệu hóa geofencing | Kết hợp thêm tín hiệu: IP nội bộ, SSID WiFi, hoặc chấp nhận và bù bằng ảnh bằng chứng |
| B3 | `FaceAiClient` nuốt mọi ngoại lệ, trả `false` | Không phân biệt "sai mặt" với "dịch vụ chết" | Trả về kiểu kết quả có phân biệt (`MATCH` / `NO_MATCH` / `SERVICE_ERROR`) |
| B4 | `FileStorageService` trả `null` khi lỗi, vẫn cho tạo bản ghi | Mất bằng chứng mà không ai biết | Ghi log cảnh báo rõ ràng, hoặc từ chối check-in nếu không lưu được ảnh |
| B5 | Không dùng `@PreAuthorize` — quên matcher là lộ endpoint | Rủi ro leo thang đặc quyền | Thêm checklist review; hoặc đổi sang mặc định `denyAll` rồi mở dần |
| B6 | `docker-compose.yml` chứa credential Cloudinary và hostname ngrok trông như thật | Rò rỉ bí mật nếu đẩy lên public repo | Xóa khỏi mã, chỉ để trong `.env` |
| B7 | Không giới hạn số lần đăng nhập sai | Dò mật khẩu bằng vét cạn | Thêm rate limit hoặc khóa tạm thời |

#### C · Chất lượng mã và vận hành

| # | Hạn chế | Đề xuất |
|---|---|---|
| C1 | Không có kiểm thử tự động | Bổ sung JUnit cho tầng service (ưu tiên cao nhất) |
| C2 | `ddl-auto=update`, không có migration | Chuyển sang Flyway trước khi lên production |
| C3 | Tọa độ công ty và bán kính viết cứng trong mã | Đưa vào `application.yml` |
| C4 | Mức phạt 50.000 VNĐ viết cứng | Đưa vào cấu hình hoặc bảng tham số |
| C5 | README ghi Java 17, thực tế là Java 21 | Sửa README |
| C6 | Không có logging có cấu trúc, không có metric | Thêm log JSON + Actuator |

### 21.3. Hướng phát triển

Sắp xếp theo mức độ phù hợp với một đồ án tốt nghiệp nhóm 2 người:

| Ưu tiên | Hướng phát triển | Giá trị học thuật | Khối lượng |
|:---:|---|---|---|
| 🥇 **1** | **Phát hiện giả mạo khuôn mặt (anti-spoofing)** — nháy mắt chủ động hoặc phân tích texture | Rất cao: giải quyết đúng lỗ hổng chí mạng B1, có phần thực nghiệm và số liệu để trình bày trước hội đồng | Trung bình |
| 🥈 **2** | **Phát hiện gian lận từ hành vi điểm danh** — phân tích bất thường về thời gian, vị trí, tần suất | Cao: có mô hình, có dữ liệu, có chỉ số đánh giá | Trung bình |
| 🥉 **3** | **Sửa toàn bộ lỗi nhóm A + bổ sung kiểm thử tự động** | Không hào nhoáng nhưng là thứ hội đồng đánh giá cao nhất về kỹ nghệ | Thấp–Trung bình |
| 4 | Nâng nhận diện lên 1:N (không cần đăng nhập trước khi chấm công) | Cao nhưng cần cấu trúc tìm kiếm vector và đánh đổi độ chính xác | Cao |
| 5 | Máy tính lương theo quy định thật (BHXH, thuế TNCN lũy tiến) | Cao về nghiệp vụ, thấp về kỹ thuật | Trung bình |
| ❌ | Viết lại frontend thành SPA | Không tăng điểm học thuật, tốn nhiều công | Cao |

### 21.4. Kết luận

Hệ thống đã hiện thực **đầy đủ vòng đời nghiệp vụ chấm công** — từ xác thực sinh trắc học tại chỗ, qua quản lý ca linh hoạt và quy trình đơn từ có phê duyệt, đến chốt công tự động và tính lương xuất Excel. Kiến trúc hai dịch vụ tách rời, phân tầng rõ ràng, phân quyền tập trung và có nhật ký kiểm toán — đây là những đặc điểm của một hệ thống được thiết kế nghiêm túc chứ không phải bài tập lớn.

Điểm yếu tập trung ở ba chỗ, và đều khắc phục được trong phạm vi thời gian còn lại của đồ án:

1. **Chống giả mạo khuôn mặt** — lỗ hổng làm suy giảm giá trị của toàn bộ lớp sinh trắc học.
2. **Một số lỗi logic tính công và tính lương** — đặc biệt là nhánh chết `LATE_AND_EARLY_LEAVE` và xung đột giữa ca đêm với bộ hẹn giờ 23:00.
3. **Thiếu hoàn toàn kiểm thử tự động** — hạng mục dễ bổ sung nhất nhưng cho ấn tượng tốt nhất trước hội đồng.

Kiến nghị: dành phần chiều sâu của đồ án cho **hướng phát triển số 1 (anti-spoofing)**, đồng thời hoàn thành **hạng mục 3 (sửa lỗi nhóm A + kiểm thử)** như phần nền bắt buộc. Hai việc này bổ trợ nhau — anti-spoofing tạo ra đóng góp mới để bảo vệ, còn kiểm thử chứng minh năng lực kỹ nghệ phần mềm.

---

*Tài liệu được lập trên cơ sở khảo sát trực tiếp mã nguồn tại nhánh `main`, ngày 10/09/2026.*
EOF
wc -l docs/phan-tich-thiet-ke-he-thong.md