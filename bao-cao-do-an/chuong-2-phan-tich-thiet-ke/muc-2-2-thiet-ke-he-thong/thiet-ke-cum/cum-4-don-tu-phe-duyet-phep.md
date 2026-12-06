# Hồ sơ thiết kế Cụm 4: Đơn từ, Phê duyệt và Quỹ phép năm

> **Mục đích tài liệu:** Hồ sơ này rà soát, chuẩn hóa và chốt toàn bộ các lớp thực thể, thuộc tính, phương thức, quan hệ lớp (`Phụ lục Cụm 4 (Biểu đồ lớp)`) và lược đồ bảng cơ sở dữ liệu MySQL 8 (`Phụ lục Cụm 4 (Lược đồ ERD)`) của **Cụm 4**, phục vụ trực tiếp cho việc tổng hợp **Mục 2.2.1 (Biểu đồ lớp)** và **Mục 2.2.2 (Cơ sở dữ liệu)** của Chương II báo cáo đồ án.

---

## 1. Trích rút lớp thực thể và tinh gọn cấu trúc (11 bảng → 5 bảng)

### 1.1 Đoạn văn mô tả nghiệp vụ Cụm 4 *(theo Bước 3.1 PTIT)*

Nhân viên được cấp **kỳ quỹ phép năm** theo từng năm dương lịch kèm số ngày phép được hưởng theo thâm niên, ngày chuyển năm trước và điều chỉnh được miền Nhân sự xác nhận. Khi có nhu cầu cá nhân, nhân viên gửi các **đơn từ** gồm đơn xin nghỉ theo danh mục **loại nghỉ và chế độ**, đơn làm thêm giờ, đơn giải trình công gắn với bản ghi chấm công liên quan, đề nghị đổi ca với đồng nghiệp hoặc đơn bổ sung sau khi kỳ công đã khóa. Đối với đơn xin nghỉ dài ngày, hệ thống thực hiện **phân bổ từng ngày nghỉ** nhằm loại trừ ngày nghỉ lễ hoặc ngày không có ca (tránh trừ oan quỹ phép), cho phép tách đơn hỗn hợp vừa dùng phép năm vừa nghỉ không hưởng lương và ghi nhận chính xác vào đúng kỳ quỹ phép của từng năm. Khi Trưởng phòng hoặc Giám đốc xét duyệt, hệ thống lưu vết **quyết định phê duyệt** theo đúng thứ bậc cấp duyệt và phạm vi thẩm quyền.

### 1.2 Bảng sàng lọc danh từ chuẩn PTIT

| Danh từ trích xuất | Nhóm theo quy tắc PTIT | Xử lý thiết kế | Kết quả lớp / bảng |
| :--- | :--- | :--- | :--- |
| *Số ngày được hưởng, Số ngày chuyển năm, Lý do, Tệp đính kèm, Trạng thái duyệt* | Danh từ giá trị / thông số gắn liền thực thể | **Chuyển thành thuộc tính** | Thuộc tính của `AnnualLeavePeriod`, `EmployeeRequest`, `ApprovalDecision` |
| *Nhân viên, Trưởng phòng, Giám đốc, Bản ghi chấm công* | Thực thể đã xác định ở Cụm 1 và Cụm 3 | **Tham chiếu liên cụm** | `User`, `Attendance` |
| *Loại nghỉ và chế độ hưởng* | Danh mục đối tượng nghiệp vụ có quy tắc hưởng lương và tỷ lệ | **Giữ làm Thực thể** | `LeaveType` (`leave_types`) |
| *Kỳ quỹ phép năm* | Thực thể quản lý hạn mức phép theo từng nhân viên và từng năm | **Giữ làm Thực thể** | `AnnualLeavePeriod` (`annual_leave_periods`) |
| *Đơn từ (Nghỉ phép, Làm thêm giờ, Giải trình, Đổi ca, Đơn muộn)* | Các loại đơn chia sẻ >80% thuộc tính lõi và chung quy trình phê duyệt | **Hợp nhất thành 1 Thực thể chung** | `EmployeeRequest` (`employee_requests`) |
| *Chi tiết từng ngày nghỉ* | Thực thể con hợp thành (`1–n`) xử lý đục lỗ ngày lễ/không ca và bóc tách năm phép | **Giữ làm Thực thể hợp thành** | `LeaveRequestDay` (`leave_request_days`) |
| *Quyết định phê duyệt* | Đối tượng ghi nhận lịch sử duyệt nhiều cấp gắn chặt với đơn từ | **Giữ làm Thực thể hợp thành** | `ApprovalDecision` (`approval_decisions`) |

### 1.3 Giải trình tinh gọn từ 11 bảng cài đặt thực tế xuống 5 bảng thiết kế

| Thành phần ở CSDL cài đặt | Hiện trạng phân mảnh / dư thừa | Phương án chuẩn hóa trong thiết kế |
| :--- | :--- | :--- |
| `business_trip_requests` (`V1`) | Bảng dư thừa hoàn toàn từ phiên bản đầu; kiểm tra mã nguồn `core-backend` có **0 tệp Java** sử dụng. | **Loại bỏ hoàn toàn**. |
| 5 bảng đơn rời rạc (`leave_requests`, `shift_change_requests`, `attendance_corrections`, `timesheet_late_request_intakes`, `permission_approval_requests`) | Phân mảnh thành 5 bảng dù chia sẻ >80% cột lõi (`user_id`, `status`, `reason`, `created_at`), gây khó cho hộp thư phê duyệt tập trung và khiến `approval_decisions` phải dùng khóa đa hình rời rạc *(nêu trong `IL-096`)*. | **Hợp nhất thành 1 bảng `employee_requests`** phân loại qua `request_type` ENUM; các trường đặc thù theo loại đơn lưu gọn trong `payload_json` *(xem lộ trình refactor `IL-121`)*. |
| `leave_approval_attendance_effects` (`V54`) | Bảng lưu dấu vết kỹ thuật phục vụ đối chiếu tính lương vi sai sau kỳ. | **Lược khỏi mô hình thực thể lõi** *(ghi chú tầng cài đặt ở Chương IV)*. |
| `approval_decisions.delegated_from_user_id` & cột legacy `V42` trên `annual_leave_periods` | Hệ thống không cài đặt ủy quyền duyệt hộ; `legacy_unverified_opening_days` và `legacy_opening_verified` chỉ dùng cho chuyển đổi dữ liệu cũ. | **Loại bỏ** các cột chuyển đổi lịch sử và trường ủy quyền không sử dụng khỏi thiết kế lõi. |

---

## 2. Thiết kế Biểu đồ lớp Cụm 4 (`Phụ lục Cụm 4 (Biểu đồ lớp)`)

*(Chèn `Phụ lục Cụm 4 (Biểu đồ lớp): Biểu đồ lớp Đơn từ, Phê duyệt và Quỹ phép năm` từ tệp [cum-4-lop-don-tu-phe-duyet-phep.puml](../../../diagrams/class/theo-cum/cum-4-lop-don-tu-phe-duyet-phep.puml))*

### Bảng tổng hợp 5 lớp thực thể cốt lõi

| STT | Tên lớp | Vai trò chính | Thuộc tính trọng tâm | Phương thức nghiệp vụ tiêu biểu |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `LeaveType` | Danh mục loại nghỉ và chính sách hưởng lương / trừ phép | `id`, `typeCode`, `typeName`, `isPaid`, `salaryRate`, `deductAnnualLeave`, `requiresAttachment`, `maxDaysAllowed`, `approvalTiers`, `status` | `+ deductsFromAnnualQuota(): Boolean`<br>`+ isActive(): Boolean` |
| 2 | `AnnualLeavePeriod` | Kỳ quỹ phép năm theo nhân viên và năm tài chính | `id`, `leaveYear`, `grantedDays`, `carryoverDays`, `adjustmentDays`, `entitlementBasis`, `certifiedBy`, `certifiedAt`, `sourceNote` | `+ getTotalEntitlement(): Integer`<br>`+ isCertified(): Boolean` |
| 3 | `EmployeeRequest` | Thực thể đơn từ hợp nhất 5 loại đơn tác nghiệp cá nhân | `id`, `requestType`, `startDate`, `endDate`, `reason`, `attachmentPath`, `isPostPayroll`, `payloadJson`, `status`, `createdAt`, `updatedAt` | `+ isPending(): Boolean`<br>`+ canBeCancelled(): Boolean`<br>`+ cancel(): void` |
| 4 | `LeaveRequestDay` | Chi tiết phân bổ từng ngày của đơn nghỉ phép | `id`, `leaveDate`, `payType`, `countsAgainstPeriod` | `+ isDeductingQuota(): Boolean`<br>`+ isUnpaid(): Boolean` |
| 5 | `ApprovalDecision` | Nhật ký quyết định phê duyệt / từ chối gắn khóa ngoại cứng tới đơn từ | `id`, `decision`, `reason`, `createdAt` | `+ isApproved(): Boolean` |

---

## 3. Thiết kế Lược đồ và Đặc tả 5 bảng CSDL MySQL 8 (`Phụ lục Cụm 4 (Lược đồ ERD)`)

*(Chèn `Phụ lục Cụm 4 (Lược đồ ERD): Lược đồ ERD Đơn từ, Phê duyệt và Quỹ phép năm` từ tệp [cum-4-erd-don-tu-phe-duyet-phep.puml](../../../diagrams/erd/theo-cum/cum-4-erd-don-tu-phe-duyet-phep.puml))*

### Quy tắc toàn vẹn nghiệp vụ trọng tâm

1. **Quản lý `payload_json` theo loại đơn (`request_type`) trên `employee_requests`:**
   - `LEAVE`: lưu `accept_unpaid_excess` (xác nhận vượt quỹ), `accept_unpaid_leave` (xác nhận nghỉ không lương toàn phần), `pay_policy`.
   - `OVERTIME`: lưu `ot_shift_id`, `ot_start_at`, `ot_end_at`.
   - `ATTENDANCE_CORRECTION`: lưu `requested_check_in_time`, `requested_check_out_time` (đối chiếu với `attendance_id`).
   - `SHIFT_CHANGE`: lưu `target_user_id`, `current_shift_id`, `requested_shift_id`, `target_schedule_id`, `peer_accepted`, `peer_accepted_at`.
   - `LATE_INTAKE`: lưu `target_period_id`, `attempt_no`, `intake_kind` gắn cờ `is_post_payroll = TRUE`.
2. **Đục lỗ ngày nghỉ và kiểm soát thứ bậc duyệt:** Hệ thống không lưu `leave_balance` trên `users` mà đối chiếu `annual_leave_periods` với tổng `leave_request_days` có `counts_against_period = TRUE`; các ngày nghỉ lễ hoặc ngày không có ca trên `user_shift_schedules` được miễn trừ khi phân bổ ngày nghỉ; nghiêm cấm tự duyệt đơn cá nhân, duyệt ngang cấp hoặc nộp đơn thường vào kỳ công đã khóa.

### Đặc tả chi tiết 5 bảng dữ liệu

**Bảng 2.35: Đặc tả bảng `leave_types` (Danh mục loại nghỉ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính loại nghỉ |
| `type_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã loại nghỉ duy nhất |
| `type_name` | `VARCHAR(255)` | `NOT NULL` | Tên loại nghỉ tiếng Việt |
| `is_paid` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Có hưởng lương từ doanh nghiệp hay không |
| `salary_rate` | `DECIMAL(5,2)` | `NOT NULL, DEFAULT 1.00` | Tỷ lệ hưởng lương áp dụng |
| `deduct_annual_leave` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Có trừ vào quỹ phép năm hay không |
| `requires_attachment` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Bắt buộc đính kèm minh chứng hay không |
| `max_days_allowed` | `INT` | `NULL` | Số ngày tối đa cho mỗi lần nộp *(NULL nếu không giới hạn cứng)* |
| `approval_tiers` | `INT` | `NOT NULL, DEFAULT 1` | Số cấp phê duyệt yêu cầu |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái sử dụng |

**Bảng 2.36: Đặc tả bảng `annual_leave_periods` (Kỳ quỹ phép năm)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính kỳ phép năm |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, leave_year)` | Nhân viên sở hữu quỹ phép |
| `leave_year` | `INT` | `NOT NULL, UK(user_id, leave_year)` | Năm áp dụng quỹ phép |
| `granted_days` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày phép được cấp trong năm |
| `carryover_days` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày phép chuyển từ năm trước |
| `adjustment_days` | `INT` | `NOT NULL, DEFAULT 0` | Số ngày điều chỉnh tăng/giảm có căn cứ |
| `entitlement_basis` | `VARCHAR(100)` | `NULL` | Căn cứ định mức thâm niên (12/14/16 ngày) |
| `certified_by` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự miền Nhân sự xác nhận định mức |
| `certified_at` | `DATETIME` | `NULL` | Thời điểm xác nhận |
| `source_note` | `VARCHAR(500)` | `NULL` | Ghi chú căn cứ cấp hoặc điều chỉnh phép |

**Bảng 2.37: Đặc tả bảng `employee_requests` (Đơn từ hợp nhất)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính đơn từ |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên gửi đơn |
| `request_type` | `ENUM('LEAVE','OVERTIME','ATTENDANCE_CORRECTION','SHIFT_CHANGE','LATE_INTAKE')` | `NOT NULL` | Loại đơn từ |
| `leave_type_id` | `BIGINT` | `FK -> leave_types(id), NULL` | Loại nghỉ áp dụng *(khi là đơn nghỉ phép)* |
| `attendance_id` | `BIGINT` | `FK -> attendances(id), NULL` | Bản ghi chấm công cần giải trình *(khi là đơn giải trình)* |
| `start_date` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực đơn |
| `end_date` | `DATE` | `NOT NULL` | Ngày kết thúc hiệu lực đơn |
| `reason` | `VARCHAR(500)` | `NOT NULL` | Lý do đề nghị của nhân viên |
| `attachment_path` | `VARCHAR(500)` | `NULL` | Đường dẫn tệp minh chứng đính kèm |
| `is_post_payroll` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu đơn bổ sung sau khi kỳ công/lương đã khóa |
| `payload_json` | `JSON` | `NULL` | Thuộc tính mở rộng đặc thù theo `request_type` |
| `status` | `ENUM('PENDING_PEER','PENDING','APPROVED','REJECTED','CANCELLED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái xử lý đơn |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo đơn |
| `updated_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | Thời điểm cập nhật gần nhất |

**Bảng 2.38: Đặc tả bảng `leave_request_days` (Phân bổ chi tiết từng ngày nghỉ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính chi tiết ngày nghỉ |
| `request_id` | `BIGINT` | `NOT NULL, FK -> employee_requests(id), UK(request_id, leave_date)` | Đơn nghỉ phép gốc |
| `leave_date` | `DATE` | `NOT NULL, UK(request_id, leave_date)` | Ngày nghỉ cụ thể |
| `annual_leave_period_id` | `BIGINT` | `FK -> annual_leave_periods(id), NULL` | Kỳ quỹ phép năm bị khấu trừ *(nếu có)* |
| `pay_type` | `ENUM('PAID_ANNUAL','PAID_STATUTORY','SOCIAL_INSURANCE','UNPAID_EXCESS','UNPAID_FULL')` | `NOT NULL` | Chế độ hưởng công/lương của ngày nghỉ |
| `counts_against_period` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Cờ xác định ngày này có trừ vào số dư phép năm hay không |

**Bảng 2.39: Đặc tả bảng `approval_decisions` (Lịch sử quyết định phê duyệt)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quyết định duyệt |
| `request_id` | `BIGINT` | `NOT NULL, FK -> employee_requests(id)` | Đơn từ được xét duyệt |
| `approver_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Người thực hiện phê duyệt / từ chối |
| `decision` | `ENUM('APPROVED','REJECTED')` | `NOT NULL` | Kết quả quyết định |
| `reason` | `VARCHAR(500)` | `NULL` | Ghi chú hoặc lý do từ chối |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm ra quyết định |

---

## 4. Ma trận truy vết chéo Cụm 4 (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)

| Use Case liên quan (`Mục 2.1`) | Lớp thực thể sử dụng (`Phụ lục Cụm 4 (Biểu đồ lớp)`) | Bảng CSDL lưu trữ (`Phụ lục Cụm 4 (Lược đồ ERD)`) | Dữ liệu kiểm chứng (`XA-3`) |
| :--- | :--- | :--- | :--- |
| **UC-03:** Gửi, theo dõi, hủy đơn cá nhân & đơn bổ sung sau kỳ | `EmployeeRequest`, `LeaveType`, `AnnualLeavePeriod`, `LeaveRequestDay` | `employee_requests`, `leave_types`, `annual_leave_periods`, `leave_request_days` | Nội dung đơn (`LEAVE`/`OVERTIME`/`ATTENDANCE_CORRECTION`/`SHIFT_CHANGE`/`LATE_INTAKE`), quỹ phép, phân bổ ngày nghỉ |
| **UC-04:** Tra cứu quỹ phép năm & hỏi đáp Trợ lý ảo | `AnnualLeavePeriod`, `EmployeeRequest`, `LeaveRequestDay` | `annual_leave_periods`, `employee_requests`, `leave_request_days` | Số ngày được cấp, đã sử dụng, còn lại và trạng thái đơn từ cá nhân |
| **UC-05:** Phê duyệt / từ chối đơn từ phòng ban | `EmployeeRequest`, `ApprovalDecision`, `LeaveRequestDay` | `employee_requests`, `approval_decisions`, `leave_request_days` | Quyết định duyệt phòng ban, lý do từ chối và cập nhật trạng thái đơn |
| **UC-08:** Tiếp nhận đơn bổ sung sau kỳ công *(miền Nhân sự)* & phân loại chế độ | `EmployeeRequest`, `LeaveType`, `AnnualLeavePeriod`, `LeaveRequestDay` | `employee_requests`, `leave_types`, `annual_leave_periods`, `leave_request_days` | Phân loại chế độ nghỉ, xác minh đơn muộn (`is_post_payroll`), cấp/điều chỉnh quỹ phép |
| **UC-12:** Phê duyệt đơn vượt cấp *(Giám đốc)* | `EmployeeRequest`, `ApprovalDecision` | `employee_requests`, `approval_decisions` | Quyết định phê duyệt đơn cấp Trưởng phòng hoặc vượt cấp đúng phạm vi chi nhánh |
