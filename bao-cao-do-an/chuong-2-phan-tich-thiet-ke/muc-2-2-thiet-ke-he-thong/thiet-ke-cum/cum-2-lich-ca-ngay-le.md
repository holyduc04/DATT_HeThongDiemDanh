# Hồ sơ thiết kế Cụm 2: Lịch làm việc, Ca kíp và Ngày lễ

> **Mục đích tài liệu:** Hồ sơ này rà soát, chuẩn hóa và chốt toàn bộ các lớp thực thể, thuộc tính, phương thức, quan hệ lớp (`Phụ lục Cụm 2 (Biểu đồ lớp)`) và lược đồ bảng cơ sở dữ liệu MySQL 8 (`Phụ lục Cụm 2 (Lược đồ ERD)`) của **Cụm 2**, phục vụ trực tiếp cho việc tổng hợp **Mục 2.2.1 (Biểu đồ lớp)** và **Mục 2.2.2 (Cơ sở dữ liệu)** của Chương II báo cáo đồ án.

---

## 1. Trích rút lớp thực thể và tinh gọn cấu trúc (5 bảng → 4 bảng)

### 1.1 Đoạn văn mô tả nghiệp vụ Cụm 2 *(theo Bước 3.1 PTIT)*

Nhân viên thuộc miền Nhân sự thiết lập danh mục **khung giờ ca làm việc** áp dụng thống nhất trong toàn doanh nghiệp, gồm thời gian vào ca, tan ca, nghỉ giữa ca, phụ cấp ca đêm và tùy chọn ca gãy. Để kiểm soát nhân lực phân bổ, mỗi phòng ban đặt **định biên nhân sự** tối đa cho từng khung giờ ca. Trưởng phòng trực tiếp phân công **lịch làm việc theo ngày và ca** cho từng nhân viên thuộc phòng mình phụ trách, cho phép một nhân viên đảm nhiệm nhiều ca khác nhau trong cùng một ngày và chụp cố định thông tin phòng ban tại thời điểm phân công. Bên cạnh lịch tuần chuẩn, bộ phận Nhân sự ban hành các **ngày ngoại lệ lịch làm việc** (ngày nghỉ lễ chính thức, ngày nghỉ bù và ngày đi làm bù Thứ Bảy/Chủ Nhật) theo từng đợt hoặc trích xuất từ văn bản thông báo quy chế nội bộ.

### 1.2 Bảng sàng lọc danh từ chuẩn PTIT

| Danh từ trích xuất | Nhóm theo quy tắc PTIT | Xử lý thiết kế | Kết quả lớp / bảng |
| :--- | :--- | :--- | :--- |
| *Thời gian vào/tan ca, Nghỉ giữa ca, Phụ cấp ca đêm, Số suất tối đa* | Danh từ giá trị / thông số gắn liền thực thể | **Chuyển thành thuộc tính** | Thuộc tính của `Shift`, `DepartmentShiftCapacity` |
| *Nhân viên, Trưởng phòng, Phòng ban, Văn bản quy chế* | Thực thể đã xác định ở Cụm 1 / Cụm 6 | **Tham chiếu liên cụm** | `User`, `Department`, `Policy` |
| *Khung giờ ca làm việc* | Đối tượng nghiệp vụ có định danh và vòng đời | **Giữ làm Thực thể** | `Shift` (`shifts`) |
| *Định biên phòng ban × ca* | Quan hệ `n-n` có thuộc tính giới hạn số lượng giữa `Department` và `Shift` | **Bẻ `n-n` qua thực thể liên kết** | `DepartmentShiftCapacity` (`department_shift_capacities`) |
| *Lịch phân công ca theo ngày* | Quan hệ `n-n` giữa `User`, `Shift` và `Ngày làm việc` kèm phòng ban chụp | **Bẻ `n-n` qua thực thể liên kết** | `UserShiftSchedule` (`user_shift_schedules`) |
| *Ngày nghỉ lễ, Ngày nghỉ bù, Ngày đi làm bù* | Cùng bản chất là ngày ngoại lệ so với lịch chuẩn và cùng liên kết tới văn bản thông báo | **Gộp chung thành 1 thực thể phân loại bằng `dayType`** | `CalendarException` (`calendar_exceptions`) |

### 1.3 Giải trình tinh gọn từ 5 bảng cài đặt thực tế xuống 4 bảng thiết kế

| Thành phần ở CSDL cài đặt | Hiện trạng phân mảnh / di sản | Phương án co gọn trong thiết kế |
| :--- | :--- | :--- |
| `public_holidays` (`V4`, `V90`) & `working_day_overrides` (`V91`) | Tách 2 bảng riêng cho ngày nghỉ lễ và ngày làm bù/nghỉ bù, dù cả hai đều mô tả ngày ngoại lệ của lịch làm việc và đều có cùng khóa ngoại tùy chọn `source_policy_id -> policies(id)`. | **Gộp thành 1 bảng `calendar_exceptions`** với trường `day_type ENUM('PUBLIC_HOLIDAY','COMPENSATORY_OFF','COMPENSATORY_WORKDAY')` *(ngày làm bù đơn lẻ đặt `start_date = end_date`, `total_days = 1`, `pay_multiplier = 1.00`)*. |
| Cột di sản `users.shift_id` | Thuộc tính gán ca tĩnh gắn trực tiếp lên bảng nhân viên từ giai đoạn đầu, không thể hiện được lịch theo ngày hay nhiều ca/ngày. | **Loại bỏ hoàn toàn**; mọi phân công ca theo ngày tập trung tại `user_shift_schedules`. |
| Cột `shifts.branch_id` (`V1`) | Cột di sản không được sử dụng trong nghiệp vụ xếp ca; danh mục khung ca dùng chung toàn công ty và gắn định biên ở cấp phòng ban. | **Loại bỏ hoàn toàn** khỏi `Shift` / `shifts`. |
| Cột `user_shift_schedules.branch_id` | Dư thừa bắc cầu vì lịch phân ca đã chụp `department_id`, mà mỗi phòng ban thuộc một chi nhánh xác định. | **Loại bỏ** khỏi `UserShiftSchedule` / `user_shift_schedules` để bảo đảm chuẩn 3NF. |

---

## 2. Thiết kế Biểu đồ lớp Cụm 2 (`Phụ lục Cụm 2 (Biểu đồ lớp)`)

*(Chèn `Phụ lục Cụm 2 (Biểu đồ lớp): Biểu đồ lớp Lịch làm việc, Ca kíp và Ngày lễ` từ tệp [cum-2-lop-lich-ca-ngay-le.puml](../../../diagrams/class/theo-cum/cum-2-lop-lich-ca-ngay-le.puml))*

### Bảng tổng hợp 4 lớp thực thể cốt lõi

| STT | Tên lớp | Vai trò chính | Thuộc tính trọng tâm | Phương thức nghiệp vụ tiêu biểu |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `Shift` | Danh mục khung giờ ca chuẩn hoặc ca riêng chi nhánh | `id`, `shiftCode`, `shiftName`, `startTime`, `endTime`, `breakStartTime`, `breakEndTime`, `breakDurationMinutes`, `isOvernight`, `nightAllowancePercent`, `isSplitShift`, `status` | `+ getStandardWorkMinutes(): Integer`<br>`+ isOvernightShift(): Boolean`<br>`+ isActive(): Boolean` |
| 2 | `DepartmentShiftCapacity` | Định biên nhân sự tối đa theo từng cặp phòng ban – khung ca | `id`, `maxSlots` | `+ isUnlimited(): Boolean`<br>`+ canAcceptMore(currentAssigned: Integer): Boolean` |
| 3 | `UserShiftSchedule` | Lịch phân công ca làm việc cụ thể theo ngày cho nhân viên | `id`, `scheduleDate`, `note`, `assignedBy` | `+ isOnDate(targetDate: LocalDate): Boolean`<br>`+ belongsToDepartment(deptId: Long): Boolean` |
| 4 | `CalendarException` | Danh mục ngày nghỉ lễ, nghỉ bù và ngày đi làm bù đặc biệt | `id`, `title`, `dayType`, `startDate`, `endDate`, `totalDays`, `payMultiplier`, `isRecurringYearly`, `description`, `status` | `+ coversDate(date: LocalDate): Boolean`<br>`+ isCompensatoryWorkday(): Boolean`<br>`+ isPublicHoliday(): Boolean` |

---

## 3. Thiết kế Lược đồ và Đặc tả 4 bảng CSDL MySQL 8 (`Phụ lục Cụm 2 (Lược đồ ERD)`)

*(Chèn `Phụ lục Cụm 2 (Lược đồ ERD): Lược đồ ERD Lịch làm việc, Ca kíp và Ngày lễ` từ tệp [cum-2-erd-lich-ca-ngay-le.puml](../../../diagrams/erd/theo-cum/cum-2-erd-lich-ca-ngay-le.puml))*

### Quy tắc toàn vẹn nghiệp vụ trọng tâm

1. **Cho phép nhiều ca khác nhau trong cùng một ngày:** Khóa duy nhất `UNIQUE(user_id, schedule_date, shift_id)` ngăn trùng ca trong ngày nhưng cho phép nhân viên làm nhiều khung ca tách biệt trong cùng ngày. Khi điểm danh hoặc đổi ca vào ngày có nhiều lịch, nhân viên bắt buộc chỉ rõ ca làm việc.
2. **Bảo toàn định biên lịch sử khi điều chuyển phòng ban:** Bảng `user_shift_schedules` lưu `department_id` tại thời điểm phân công (không đọc động từ `users.department_id`) và khi phân công phải khóa hàng `departments` tương ứng trong cùng giao dịch trước khi đếm suất; các đơn đổi ca đang chờ duyệt không giữ suất định biên.

### Đặc tả chi tiết 4 bảng dữ liệu

**Bảng 2.26: Đặc tả bảng `shifts` (Khung giờ ca làm việc)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính khung ca |
| `shift_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã khung ca duy nhất |
| `shift_name` | `VARCHAR(255)` | `NOT NULL` | Tên khung ca làm việc |
| `start_time` | `TIME` | `NOT NULL` | Giờ bắt đầu ca |
| `end_time` | `TIME` | `NOT NULL` | Giờ kết thúc ca |
| `break_start_time` | `TIME` | `NULL` | Giờ bắt đầu nghỉ giữa ca |
| `break_end_time` | `TIME` | `NULL` | Giờ kết thúc nghỉ giữa ca |
| `break_duration_minutes` | `INT` | `NULL` | Tổng thời lượng nghỉ giữa ca (phút) |
| `is_overnight` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu ca làm qua nửa đêm |
| `night_allowance_percent` | `DOUBLE` | `NULL` | Tỷ lệ phụ cấp ca đêm (%) |
| `is_split_shift` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu ca gãy |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái sử dụng khung ca |

**Bảng 2.27: Đặc tả bảng `department_shift_capacities` (Định biên phòng ban theo ca)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi định biên |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id), UK(department_id, shift_id)` | Phòng ban đặt định biên |
| `shift_id` | `BIGINT` | `NOT NULL, FK -> shifts(id), UK(department_id, shift_id)` | Khung ca được giới hạn nhân sự |
| `max_slots` | `INT` | `NOT NULL, DEFAULT 0` | Số lượng nhân sự tối đa trong ca *(0 là không giới hạn)* |

**Bảng 2.28: Đặc tả bảng `user_shift_schedules` (Lịch phân công ca làm việc)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lịch phân ca |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, schedule_date, shift_id)` | Nhân viên được phân ca |
| `shift_id` | `BIGINT` | `NOT NULL, FK -> shifts(id), UK(user_id, schedule_date, shift_id)` | Khung ca làm việc |
| `department_id` | `BIGINT` | `NOT NULL, FK -> departments(id)` | Phòng ban chụp tại thời điểm phân ca để kiểm định biên |
| `schedule_date` | `DATE` | `NOT NULL, UK(user_id, schedule_date, shift_id)` | Ngày làm việc |
| `note` | `VARCHAR(500)` | `NULL` | Ghi chú phân công *(ví dụ lịch làm bù)* |
| `assigned_by` | `BIGINT` | `FK -> users(id), NULL` | Người lập lịch phân công |

**Bảng 2.29: Đặc tả bảng `calendar_exceptions` (Lịch ngày nghỉ lễ và ngày làm bù)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính ngày ngoại lệ |
| `title` | `VARCHAR(255)` | `NOT NULL` | Tên dịp nghỉ lễ hoặc lý do làm bù / nghỉ bù |
| `day_type` | `ENUM('PUBLIC_HOLIDAY','COMPENSATORY_OFF','COMPENSATORY_WORKDAY')` | `NOT NULL` | Loại ngày ngoại lệ *(Nghỉ lễ / Nghỉ bù / Làm bù)* |
| `start_date` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực |
| `end_date` | `DATE` | `NOT NULL` | Ngày kết thúc hiệu lực |
| `total_days` | `INT` | `NOT NULL, DEFAULT 1` | Tổng số ngày trong đợt |
| `pay_multiplier` | `DECIMAL(5,2)` | `NOT NULL, DEFAULT 1.00` | Hệ số hưởng lương áp dụng cho ngày ngoại lệ |
| `is_recurring_yearly` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu lặp lại cố định hàng năm |
| `description` | `VARCHAR(500)` | `NULL` | Diễn giải chi tiết |
| `source_policy_id` | `BIGINT` | `FK -> policies(id), NULL` | Văn bản thông báo nguồn *(NULL nếu cấu hình thủ công)* |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hiệu lực |

---

## 4. Ma trận truy vết chéo Cụm 2 (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)

| Use Case liên quan (`Mục 2.1`) | Lớp thực thể sử dụng (`Phụ lục Cụm 2 (Biểu đồ lớp)`) | Bảng CSDL lưu trữ (`Phụ lục Cụm 2 (Lược đồ ERD)`) | Dữ liệu kiểm chứng (`XA-3`) |
| :--- | :--- | :--- | :--- |
| **UC-02:** Điểm danh khuôn mặt | `UserShiftSchedule`, `Shift` | `user_shift_schedules`, `shifts` | Ca làm việc được phân công trong ngày và khung giờ vào/ra ca chuẩn |
| **UC-03:** Gửi và theo dõi đơn từ cá nhân | `UserShiftSchedule`, `Shift`, `CalendarException` | `user_shift_schedules`, `shifts`, `calendar_exceptions` | Lịch ca thực tế để tính ngày công trừ phép, kiểm tra trùng ngày lễ và đề nghị đổi ca |
| **UC-04:** Tra cứu lịch làm việc cá nhân & hỏi đáp Trợ lý ảo | `UserShiftSchedule`, `Shift`, `CalendarException` | `user_shift_schedules`, `shifts`, `calendar_exceptions` | Danh sách ca được giao theo ngày/tuần và lịch nghỉ lễ, ngày làm bù |
| **UC-05:** Phân công ca và phê duyệt đơn từ phòng ban | `UserShiftSchedule`, `DepartmentShiftCapacity`, `Shift`, `CalendarException` | `user_shift_schedules`, `department_shift_capacities`, `shifts`, `calendar_exceptions` | Lịch phân ca (kèm lịch làm bù), kiểm tra giới hạn định biên ca của phòng ban |
| **UC-07:** Thiết lập khung ca và ngày nghỉ lễ / làm bù *(miền Nhân sự)* | `Shift`, `DepartmentShiftCapacity`, `CalendarException` | `shifts`, `department_shift_capacities`, `calendar_exceptions` | Cấu hình khung giờ ca, ngày nghỉ lễ, ngày làm bù gắn văn bản quy chế |
