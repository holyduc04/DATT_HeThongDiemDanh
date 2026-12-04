# Hồ sơ thiết kế Cụm 3: Chấm công và Bảng công kỳ

> **Mục đích tài liệu:** Hồ sơ này rà soát, chuẩn hóa và chốt toàn bộ các lớp thực thể, thuộc tính, phương thức, quan hệ lớp (`Phụ lục Cụm 3 (Biểu đồ lớp)`) và lược đồ bảng cơ sở dữ liệu MySQL 8 (`Phụ lục Cụm 3 (Lược đồ ERD)`) của **Cụm 3**, phục vụ trực tiếp cho việc tổng hợp **Mục 2.2.1 (Biểu đồ lớp)** và **Mục 2.2.2 (Cơ sở dữ liệu)** của Chương II báo cáo đồ án.

---

## 1. Trích rút lớp thực thể và tinh gọn cấu trúc (10 bảng → 5 bảng)

### 1.1 Đoạn văn mô tả nghiệp vụ Cụm 3 *(theo Bước 3.1 PTIT)*

Hằng ngày theo ca đã phân công, **nhân viên** thực hiện **điểm danh** theo ca làm việc; mỗi lượt quẹt vào ca hoặc ra ca sinh ra một **nhật ký lượt chấm công** ghi nhận thời điểm, **chi nhánh** thực tế (hỗ trợ chấm công chéo chi nhánh), ảnh khuôn mặt đối soát, tọa độ vị trí địa lý, khoảng cách và địa chỉ mạng. Từ các lượt quẹt trong ca, hệ thống tổng hợp lên bản ghi điểm danh của ca gồm giờ vào/ra, số phút làm việc thực tế, làm thêm giờ, làm đêm và trạng thái (đúng giờ, đi muộn, về sớm, chờ duyệt chấm công từ xa); đồng thời cho phép Trưởng phòng hỗ trợ chốt ra ca thủ công khi nhân viên quên. Cuối mỗi tháng, bộ phận Nhân sự khởi tạo **kỳ bảng công**; Trưởng phòng kiểm tra và lập **xác nhận bảng công phòng ban** để chuyển Nhân sự rà soát, trả lại phòng nếu có sai lệch hoặc khóa kỳ công toàn công ty. Sau khi khóa kỳ, hệ thống tổng hợp **dòng bảng công kỳ** cố định theo từng nhân viên làm đầu vào bất biến cho khâu tính lương, và chỉ mở điều chỉnh phiên bản mới có kiểm soát khi phát sinh đơn bổ sung muộn được thẩm định.

### 1.2 Bảng sàng lọc danh từ chuẩn PTIT

| Danh từ trích xuất | Nhóm theo quy tắc PTIT | Xử lý thiết kế | Kết quả lớp / bảng |
| :--- | :--- | :--- | :--- |
| *Thời điểm quẹt, Tọa độ, Khoảng cách, Địa chỉ IP, Ảnh đối soát, Số phút làm việc, Số giờ chuẩn, Băm nội dung* | Danh từ giá trị / thông số gắn liền thực thể | **Chuyển thành thuộc tính** | Thuộc tính của `AttendanceLog`, `Attendance`, `TimesheetPeriod`, `TimesheetLine` |
| *Nhân viên, Chi nhánh, Phòng ban, Ca làm việc* | Thực thể đã xác định ở Cụm 1 và Cụm 2 | **Tham chiếu liên cụm** | `User`, `Branch`, `Department`, `Shift` |
| *Bản ghi chấm công theo ca* | Đối tượng tổng hợp công phát sinh hàng ngày theo nhân viên và ca | **Giữ làm Thực thể** | `Attendance` (`attendances`) |
| *Nhật ký lượt chấm công (Check-in / Check-out)* | Đối tượng bằng chứng gắn chặt (`1–n`) với bản ghi chấm công ca, tránh lặp đôi cột và hỗ trợ ca gãy | **Tách thành Thực thể hợp thành** | `AttendanceLog` (`attendance_logs`) |
| *Kỳ bảng công* | Đối tượng nghiệp vụ quản lý vòng đời mở/khóa và phiên bản công tháng | **Giữ làm Thực thể** | `TimesheetPeriod` (`timesheet_periods`) |
| *Xác nhận bảng công phòng ban* | Đối tượng liên kết giữa `TimesheetPeriod` và `Department` theo từng phiên bản | **Bẻ `n-n` qua thực thể hợp thành** | `TimesheetDeptConfirmation` (`timesheet_dept_confirmations`) |
| *Dòng tổng hợp công kỳ* | Đối tượng liên kết giữa `TimesheetPeriod` và `User` theo từng phiên bản | **Bẻ `n-n` qua thực thể hợp thành** | `TimesheetLine` (`timesheet_lines`) |

### 1.3 Giải trình tinh gọn từ 10 bảng cài đặt thực tế xuống 5 bảng thiết kế

| Thành phần ở CSDL cài đặt | Hiện trạng phân mảnh / dư thừa cột | Phương án chuẩn hóa trong thiết kế |
| :--- | :--- | :--- |
| Cặp 10 cột vào/ra và 3 cột suy diễn trên `attendances` (`V1`) | CSDL cài đặt gộp phẳng check-in/out gây lặp đôi 5 cặp cột (tọa độ, độ chính xác, khoảng cách, IP, ảnh) và lưu thêm cột suy diễn được (`is_cross_branch`, `distance_meters`, `verification_mode`). | **Tách bảng con `attendance_logs` (`1 *-- 0..*`)** gồm 10 cột sạch 3NF (`verify_method ENUM('FACE_GPS','FACE_IP','REMOTE','MANUAL')`, `branch_id`, tọa độ, IP, ảnh đối soát); bỏ `is_cross_branch` (suy từ `branch_id != users.branch_id`) và `distance_meters` (tính từ tọa độ) *(theo dõi refactor ở `IL-121`)*. |
| `attendances.total_hours` & `night_hours` (`V1`) | Cột lưu giá trị theo phút nhưng lại đặt tên `*_hours` dễ gây nhầm lẫn đơn vị tính. | **Chuẩn hóa tên** thành `worked_minutes` và `night_minutes` *(lộ trình sửa tên trong `IL-121`)*. |
| `timesheet_revisions` (`V23`) & `timesheet_adjustment_openings` (`V64`) | Tách bảng quản lý từng phiên bản khóa công và bảng mở điều chỉnh kỳ công sau chi lương ra khỏi `timesheet_periods`. | **Gộp vào `timesheet_periods`** qua các thuộc tính `current_revision`, `content_hash`, `status` (`OPEN`/`LOCKED`/`REOPENED_FOR_ADJUSTMENT`) và `reopen_reason`. |
| `timesheet_request_gates` (`V45`) | Bảng khóa đồng thời mức giao dịch CSDL nhằm chặn đơn lọt khe khi chốt công phòng / khóa kỳ công. | **Lược khỏi mô hình thực thể nghiệp vụ** *(giữ ở tầng cài đặt kỹ thuật MySQL)*. |
| `timesheet_daily_lines` (`V36`), `timesheet_overtime_segments` (`V58`), `timesheet_attendance_inputs` (`V62`) | Ba bảng snapshot chi tiết từng ngày, từng khung giờ tăng ca và dấu vân tay băm đầu vào phục vụ đối chiếu kỳ điều chỉnh lương. | **Tinh gọn ở mô hình lõi** bằng tổng hợp trực tiếp từ `attendances` + đơn duyệt lên `timesheet_lines` *(ghi chú kiến trúc mở rộng truy vết tầng cài đặt tại Chương IV)*. |

---

## 2. Thiết kế Biểu đồ lớp Cụm 3 (`Phụ lục Cụm 3 (Biểu đồ lớp)`)

*(Chèn `Phụ lục Cụm 3 (Biểu đồ lớp): Biểu đồ lớp Chấm công và Bảng công kỳ` từ tệp [cum-3-lop-cham-cong-bang-cong.puml](../../../diagrams/class/theo-cum/cum-3-lop-cham-cong-bang-cong.puml))*

### Bảng tổng hợp 5 lớp thực thể cốt lõi

| STT | Tên lớp | Vai trò chính | Thuộc tính trọng tâm | Phương thức nghiệp vụ tiêu biểu |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `Attendance` | Bản ghi tổng hợp chấm công theo ca làm việc trong ngày | `id`, `workDate`, `checkInTime`, `checkOutTime`, `status`, `workedMinutes`, `overtimeMinutes`, `nightMinutes`, `note` | `+ calculateWorkedMinutes(): Integer`<br>`+ isLate(): Boolean`<br>`+ isRemotePending(): Boolean` |
| 2 | `AttendanceLog` | Nhật ký bằng chứng từng lượt chấm công vào/ra ca | `id`, `eventType`, `eventTime`, `verifyMethod`, `latitude`, `longitude`, `ipAddress`, `snapshotPath` | `+ isCheckIn(): Boolean`<br>`+ isVerifiedAtBranch(): Boolean` |
| 3 | `TimesheetPeriod` | Kỳ bảng công tháng, phiên bản hiện hành và trạng thái khóa | `id`, `year`, `month`, `currentRevision`, `status`, `contentHash`, `lockedAt`, `lockedBy`, `reopenReason` | `+ isLocked(): Boolean`<br>`+ lock(lockerId: Long, hash: String): void`<br>`+ reopenForAdjustment(reason: String): void` |
| 4 | `TimesheetDeptConfirmation` | Phiếu xác nhận bảng công cấp phòng ban theo phiên bản kỳ | `id`, `revisionNumber`, `status`, `confirmedBy`, `confirmedAt`, `note` | `+ confirm(managerId: Long): void`<br>`+ rejectByHr(reason: String): void`<br>`+ isConfirmed(): Boolean` |
| 5 | `TimesheetLine` | Dòng tổng hợp công kỳ của từng nhân viên làm đầu vào tính lương | `id`, `revisionNumber`, `nominalWorkdays`, `standardHours`, `actualHours`, `paidHours`, `unpaidHours`, `unpaidLeaveWorkdays`, `leaveDays`, `overtimeHours`, `lateMinutes`, `earlyMinutes` | `+ getPaidWorkRatio(): BigDecimal`<br>`+ hasUnpaidAbsence(): Boolean` |

---

## 3. Thiết kế Lược đồ và Đặc tả 5 bảng CSDL MySQL 8 (`Phụ lục Cụm 3 (Lược đồ ERD)`)

*(Chèn `Phụ lục Cụm 3 (Lược đồ ERD): Lược đồ ERD Chấm công và Bảng công kỳ` từ tệp [cum-3-erd-cham-cong-bang-cong.puml](../../../diagrams/erd/theo-cum/cum-3-erd-cham-cong-bang-cong.puml))*

### Quy tắc toàn vẹn nghiệp vụ trọng tâm

1. **Khóa kỳ công chỉ thực hiện khi toàn bộ phòng ban đã xác nhận:** Trong `timesheet_periods`, thao tác chuyển sang `LOCKED` chỉ hợp lệ khi tất cả bản ghi phòng ban đang hoạt động trong `timesheet_dept_confirmations` của `revision_number` hiện tại đều ở trạng thái `CONFIRMED` và không còn đơn từ chờ duyệt trong kỳ; khi khóa sẽ tính `content_hash` để bảo đảm tính bất biến.
2. **Kiểm soát mở điều chỉnh kỳ công sau khi đã chi lương:** Khi bảng lương kỳ đã chi trả, không được mở khóa kỳ công thông thường; chỉ người có quyền khóa/mở kỳ công đúng phạm vi mới được chuyển kỳ công sang `REOPENED_FOR_ADJUSTMENT` kèm `reopen_reason` và tăng `current_revision` cho đợt điều chỉnh, tuyệt đối giữ nguyên số liệu gốc của phiên bản cũ.

### Đặc tả chi tiết 5 bảng dữ liệu

**Bảng 2.30: Đặc tả bảng `attendances` (Tổng hợp chấm công theo ca)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi chấm công ca |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, work_date, shift_id)` | Nhân viên thực hiện chấm công |
| `shift_id` | `BIGINT` | `FK -> shifts(id), UK(user_id, work_date, shift_id), NULL` | Ca làm việc được chấm công |
| `work_date` | `DATE` | `NOT NULL, UK(user_id, work_date, shift_id)` | Ngày làm việc |
| `check_in_time` | `DATETIME` | `NULL` | Thời điểm điểm danh vào ca đầu tiên |
| `check_out_time` | `DATETIME` | `NULL` | Thời điểm điểm danh ra ca sau cùng |
| `status` | `ENUM('PRESENT','LATE','EARLY_LEAVE','ABSENT','PENDING_REMOTE','REMOTE_APPROVED','REMOTE_REJECTED')` | `NOT NULL` | Trạng thái tổng hợp của ca làm việc |
| `worked_minutes` | `INT` | `NULL` | Tổng số phút làm việc thực tế |
| `overtime_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Số phút tăng ca được ghi nhận |
| `night_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Số phút làm việc trong khung giờ ca đêm |
| `note` | `VARCHAR(500)` | `NULL` | Lý do chấm công từ xa hoặc ghi chú chốt ra ca thủ công |

**Bảng 2.31: Đặc tả bảng `attendance_logs` (Nhật ký lượt chấm công)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lượt quẹt chấm công |
| `attendance_id` | `BIGINT` | `NOT NULL, FK -> attendances(id)` | Bản ghi chấm công ca sở hữu lượt quẹt |
| `event_type` | `ENUM('CHECK_IN','CHECK_OUT')` | `NOT NULL` | Loại lượt chấm công *(Vào ca / Ra ca)* |
| `event_time` | `DATETIME` | `NOT NULL` | Thời điểm hệ thống ghi nhận lượt quẹt |
| `verify_method` | `ENUM('FACE_GPS','FACE_IP','REMOTE','MANUAL')` | `NOT NULL` | Phương thức ghi nhận lượt quẹt *(Khuôn mặt + GPS / Mạng nội bộ / Từ xa / Chốt hộ)* |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh nơi ghi nhận quẹt *(NULL nếu `REMOTE` hoặc `MANUAL`)* |
| `latitude` | `DOUBLE` | `NULL` | Vĩ độ thực tế lúc quẹt |
| `longitude` | `DOUBLE` | `NULL` | Kinh độ thực tế lúc quẹt |
| `ip_address` | `VARCHAR(45)` | `NULL` | Địa chỉ IP thực tế của thiết bị |
| `snapshot_path` | `VARCHAR(500)` | `NULL` | Đường dẫn ảnh khuôn mặt đối soát lưu trên kho đối tượng |

**Bảng 2.32: Đặc tả bảng `timesheet_periods` (Kỳ bảng công tháng)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính kỳ bảng công |
| `year` | `INT` | `NOT NULL, UK(year, month)` | Năm của kỳ bảng công |
| `month` | `INT` | `NOT NULL, UK(year, month)` | Tháng của kỳ bảng công |
| `current_revision` | `INT` | `NOT NULL, DEFAULT 1` | Số hiệu phiên bản bảng công hiện hành |
| `status` | `ENUM('OPEN','LOCKED','REOPENED_FOR_ADJUSTMENT')` | `NOT NULL, DEFAULT 'OPEN'` | Trạng thái kỳ công |
| `content_hash` | `VARCHAR(64)` | `NULL` | Mã băm SHA-256 kiểm chứng toàn vẹn số liệu khi khóa |
| `locked_at` | `DATETIME` | `NULL` | Thời điểm khóa kỳ công |
| `locked_by` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự miền Nhân sự thực hiện khóa kỳ |
| `reopen_reason` | `VARCHAR(500)` | `NULL` | Lý do mở điều chỉnh kỳ công sau khóa |

**Bảng 2.33: Đặc tả bảng `timesheet_dept_confirmations` (Xác nhận bảng công phòng ban)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính phiếu xác nhận phòng ban |
| `period_id` | `BIGINT` | `NOT NULL, FK -> timesheet_periods(id), UK(period_id, revision_number, department_id)` | Kỳ bảng công tương ứng |
| `revision_number` | `INT` | `NOT NULL, UK(period_id, revision_number, department_id)` | Phiên bản bảng công được xác nhận |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id), UK(period_id, revision_number, department_id)` | Phòng ban xác nhận |
| `status` | `ENUM('DRAFT','CONFIRMED','REJECTED_BY_HR')` | `NOT NULL, DEFAULT 'DRAFT'` | Trạng thái xác nhận phòng ban |
| `confirmed_by` | `BIGINT` | `FK -> users(id), NULL` | Trưởng phòng thực hiện xác nhận |
| `confirmed_at` | `DATETIME` | `NULL` | Thời điểm xác nhận |
| `note` | `VARCHAR(500)` | `NULL` | Ghi chú xác nhận hoặc lý do Nhân sự trả lại |

**Bảng 2.34: Đặc tả bảng `timesheet_lines` (Dòng tổng hợp bảng công kỳ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính dòng bảng công |
| `period_id` | `BIGINT` | `NOT NULL, FK -> timesheet_periods(id), UK(period_id, revision_number, user_id)` | Kỳ bảng công |
| `revision_number` | `INT` | `NOT NULL, UK(period_id, revision_number, user_id)` | Phiên bản tổng hợp công |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(period_id, revision_number, user_id)` | Nhân viên |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id)` | Phòng ban tại kỳ bảng công |
| `nominal_workdays` | `INT` | `NOT NULL` | Số ngày công chuẩn của tháng theo lịch làm việc |
| `standard_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ công chuẩn theo phân ca |
| `actual_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ làm việc thực tế |
| `paid_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ được hưởng lương *(gồm công làm + phép hưởng lương + lễ)* |
| `unpaid_hours` | `DECIMAL(10,2)` | `NOT NULL` | Tổng số giờ không hưởng lương |
| `unpaid_leave_workdays` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày làm việc không hưởng lương *(phục vụ xét ngưỡng đóng bảo hiểm 14 ngày)* |
| `leave_days` | `DECIMAL(5,2)` | `NOT NULL, DEFAULT 0.00` | Tổng số ngày nghỉ phép đã duyệt trong kỳ |
| `overtime_hours` | `DECIMAL(10,2)` | `NOT NULL, DEFAULT 0.00` | Tổng số giờ làm thêm đã đối soát |
| `late_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Tổng số phút đi muộn |
| `early_minutes` | `INT` | `NOT NULL, DEFAULT 0` | Tổng số phút về sớm |

---

## 4. Ma trận truy vết chéo Cụm 3 (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)

| Use Case liên quan (`Mục 2.1`) | Lớp thực thể sử dụng (`Phụ lục Cụm 3 (Biểu đồ lớp)`) | Bảng CSDL lưu trữ (`Phụ lục Cụm 3 (Lược đồ ERD)`) | Dữ liệu kiểm chứng (`XA-3`) |
| :--- | :--- | :--- | :--- |
| **UC-02:** Điểm danh khuôn mặt *(và chấm công từ xa)* | `Attendance`, `AttendanceLog` | `attendances`, `attendance_logs` | Thời điểm vào/ra, ảnh đối soát, tọa độ – khoảng cách từng lượt quẹt, trạng thái ca |
| **UC-04:** Tra cứu lịch sử chấm công & hỏi đáp Trợ lý ảo | `Attendance`, `AttendanceLog`, `TimesheetLine` | `attendances`, `attendance_logs`, `timesheet_lines` | Chi tiết lượt quẹt vào/ra, ảnh đối soát, tổng số phút làm việc và số công tháng |
| **UC-05:** Duyệt chấm công từ xa & chốt ra ca thủ công | `Attendance`, `AttendanceLog` | `attendances`, `attendance_logs` | Cập nhật `check_out_time`, nhật ký lượt quẹt ra ca và trạng thái `REMOTE_APPROVED`/`REMOTE_REJECTED` |
| **UC-06:** Xác nhận bảng công phòng ban | `TimesheetPeriod`, `TimesheetDeptConfirmation`, `TimesheetLine` | `timesheet_periods`, `timesheet_dept_confirmations`, `timesheet_lines` | Bảng tổng hợp công phòng ban, trạng thái `CONFIRMED` và thời điểm xác nhận |
| **UC-08:** Khóa kỳ công, trả lại bảng công & mở điều chỉnh kỳ công | `TimesheetPeriod`, `TimesheetDeptConfirmation`, `TimesheetLine` | `timesheet_periods`, `timesheet_dept_confirmations`, `timesheet_lines` | Chuyển `REJECTED_BY_HR`, khóa kỳ `LOCKED` kèm `content_hash`, mở `REOPENED_FOR_ADJUSTMENT` |
