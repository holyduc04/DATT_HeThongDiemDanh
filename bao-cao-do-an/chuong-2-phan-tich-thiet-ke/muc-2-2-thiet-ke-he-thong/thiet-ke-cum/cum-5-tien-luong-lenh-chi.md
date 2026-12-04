# Hồ sơ thiết kế Cụm 5: Tiền lương, Bảo hiểm, Tạm ứng và Lệnh chi ngân hàng

> **Mục đích tài liệu:** Hồ sơ này rà soát, chuẩn hóa và chốt toàn bộ các lớp thực thể, thuộc tính, phương thức, quan hệ lớp (`Phụ lục Cụm 5 (Biểu đồ lớp)`) và lược đồ bảng cơ sở dữ liệu MySQL 8 (`Phụ lục Cụm 5 (Lược đồ ERD)`) của **Cụm 5**, phục vụ trực tiếp cho việc tổng hợp **Mục 2.2.1 (Biểu đồ lớp)** và **Mục 2.2.2 (Cơ sở dữ liệu)** của Chương II báo cáo đồ án.

---

## 1. Trích rút lớp thực thể và tinh gọn cấu trúc (32 bảng → 7 bảng)

### 1.1 Đoạn văn mô tả nghiệp vụ Cụm 5 *(theo Bước 3.1 PTIT)*

Miền Tiền lương và Phúc lợi cấu hình các **quy tắc chế độ đãi ngộ** có ngày hiệu lực và số quyết định (lương tối thiểu vùng theo chi nhánh, phụ cấp theo chức danh, tỷ lệ đóng bảo hiểm, hệ số làm thêm giờ và hạn mức tạm ứng lương), trình Giám đốc phê duyệt trước khi áp dụng. Dựa trên **hồ sơ tham gia bảo hiểm** (kèm tờ khai thay đổi căn cứ đóng theo tháng) và phiên bản lương hợp đồng của nhân viên, khi bộ phận Nhân sự đã khóa kỳ bảng công, kế toán tiền lương khởi tạo **đợt tính lương** (kỳ chính hoặc đợt điều chỉnh sau kỳ khi phát sinh đơn muộn) để sinh ra các **phiếu lương nhân viên** và khấu trừ các **đề nghị tạm ứng lương** đã thực chi thành công qua ngân hàng. Đợt tính lương bắt buộc đi qua bốn vòng kiểm soát (*Tính toán → Kiểm tra chéo → Xác nhận Nhân sự → Giám đốc phê duyệt*), sau đó kế toán lập **lệnh chi ngân hàng** gồm các **khoản chi hoặc thu hồi chênh lệch** chụp cố định thông tin tài khoản thụ hưởng tại thời điểm lập lệnh, trình Giám đốc ký duyệt điện tử, xuất ủy nhiệm chi và đối soát kết quả thực tế từ ngân hàng.

### 1.2 Bảng sàng lọc danh từ chuẩn PTIT

| Danh từ trích xuất | Nhóm theo quy tắc PTIT | Xử lý thiết kế | Kết quả lớp / bảng |
| :--- | :--- | :--- | :--- |
| *Lương cơ bản, Phụ cấp, Tiền OT, Thuế TNCN, Thực nhận, Chênh lệch, Chữ ký số, Mã băm, Số tiền* | Danh từ giá trị / thông số tính toán hoặc bằng chứng | **Chuyển thành thuộc tính** | Thuộc tính của `PayrollLine`, `SalaryAdvance`, `BankDisbursementOrder`, `DisbursementItem` |
| *Chi nhánh, Chức danh, Nhân viên, Phiên bản lương hợp đồng, Kỳ bảng công* | Thực thể đã xác định ở Cụm 1 và Cụm 3 | **Tham chiếu liên cụm** | `Branch`, `JobTitle`, `User`, `ContractSalaryVersion`, `TimesheetPeriod` |
| *Quy tắc lương vùng, Phụ cấp chức danh, Tỷ lệ bảo hiểm, Hệ số OT, Hạn mức tạm ứng* | Các bảng quy tắc chính sách cùng chung cấu trúc hiệu lực và quy trình duyệt | **Gộp thành 1 Thực thể chung phân loại bằng `ruleType`** | `CompensationRule` (`compensation_rules`) |
| *Hồ sơ tham gia bảo hiểm & Tờ khai thay đổi căn cứ tháng* | Thực thể quản lý nghĩa vụ BHXH/BHYT/BHTN gắn chặt với hợp đồng nhân viên | **Gộp thành 1 Thực thể** | `InsuranceEnrollment` (`insurance_enrollments`) |
| *Đợt tính lương & Đợt điều chỉnh lương sau kỳ* | Đối tượng quản lý vòng đời 4 bước của cả bảng lương chính và điều chỉnh chênh lệch | **Gộp thành 1 Thực thể** | `PayrollRun` (`payroll_runs`) |
| *Phiếu lương nhân viên* | Thực thể con hợp thành (`1–n`) giữa `PayrollRun` và `User` | **Bẻ `n-n` qua thực thể hợp thành** | `PayrollLine` (`payroll_lines`) |
| *Đề nghị tạm ứng lương* | Đối tượng nghiệp vụ đề nghị, duyệt theo hạn mức và khấu trừ một lần vào lương | **Giữ làm Thực thể** | `SalaryAdvance` (`salary_advances`) |
| *Lệnh chi ngân hàng* | Đối tượng chứng từ tổng ký duyệt điện tử cho lương kỳ, tạm ứng và điều chỉnh | **Hợp nhất làm 1 Thực thể** | `BankDisbursementOrder` (`bank_disbursement_orders`) |
| *Khoản chi / Thu hồi chênh lệch & Bằng chứng ngân hàng* | Thực thể con hợp thành (`1–n`) chụp tài khoản thụ hưởng và lưu kết quả đối soát từng người | **Hợp nhất thành 1 Thực thể hợp thành** | `DisbursementItem` (`disbursement_items`) |

### 1.3 Giải trình tinh gọn từ 32 bảng cài đặt thực tế xuống 7 bảng thiết kế

| Thành phần ở CSDL cài đặt (32 bảng) | Hiện trạng phân mảnh / di sản | Phương án chuẩn hóa trong thiết kế (7 bảng) |
| :--- | :--- | :--- |
| `payroll_adjustments` (`V1`), `leave_policy_migration_audit` (`V68`), `tenant_bank_configs` (`V17`) | Hai bảng đầu có **0 tệp Java** sử dụng; bảng cấu hình ngân hàng đơn vị tách lẻ dù thuộc cấu hình hệ thống đơn nhất. | **Loại bỏ 2 bảng chết**; cấu hình kết nối ngân hàng đưa về bảng tham số hệ thống (Cụm 7). |
| `payroll_periods`, `payroll_snapshots` (`V13`), `payroll_revision_cutover` (`V35`) | Cụm bảng lương thế hệ cũ trước `V24` tồn tại song song với luồng `payroll_runs`/`payroll_revisions`. | **Loại bỏ**; thống nhất dùng luồng tính lương có phiên bản `payroll_runs` + `payroll_lines`. |
| `compensation_policy_locks` (`V35`), `payroll_line_segments` (`V37`), `payroll_overtime_segments` (`V43`) | Một bảng khóa giao dịch kỹ thuật và hai bảng phân rã vi mô chi tiết từng ngày/khung giờ của dòng lương. | **Lược khỏi mô hình lõi** *(giữ trong chi tiết cài đặt ở Chương IV)*. |
| 5 bảng quy tắc rời rạc (`branch_wage_rules`, `job_title_allowance_rules`, `statutory_insurance_rules`, `overtime_rate_policies`, `salary_advance_policies`) | Cùng bản chất quy tắc chính sách có `effective_from`, `decision_reference`, trạng thái phê duyệt nhưng tách thành 5 bảng nhỏ. | **Gộp thành 1 bảng `compensation_rules`** phân loại qua `rule_type` ENUM và cấu hình chi tiết trong `rule_payload`. |
| `employee_insurance_enrollments` (`V35`) & `insurance_monthly_declarations` (`V38`) | Tách riêng hồ sơ tham gia và tờ khai tháng dù cùng gắn nhân viên và phục vụ trực tiếp căn cứ đóng bảo hiểm kỳ lương. | **Gộp thành `insurance_enrollments`**. |
| 4 bảng chạy lương & điều chỉnh (`payroll_runs`, `payroll_revisions`, `payroll_adjustment_cases`, `payroll_adjustment_runs`) | Vừa tách `runs`–`revisions` cho kỳ chính, vừa nhân bản thêm cặp `cases`–`runs` riêng cho đợt điều chỉnh sau kỳ. | **Hợp nhất thành `payroll_runs`** (`run_type ENUM('REGULAR','ADJUSTMENT')`, `base_run_id` tự tham chiếu). |
| 10 bảng lệnh chi, nghĩa vụ, lịch sử thử lại và chứng từ ngân hàng (`payment_obligations`, `bank_disbursement_orders`, `disbursement_items`, `disbursement_attempt_history`, `bank_disbursement_result_evidence`, `salary_advance_bank_result_evidence`, `payroll_adjustment_obligations`, `payroll_adjustment_bank_orders`, `payroll_adjustment_bank_evidence`, `payroll_adjustment_recovery_evidence`) | Nhân bản thành 3 bộ bảng gần giống hệt nhau cho 3 luồng chi trả (lương kỳ, tạm ứng, điều chỉnh) và lặp 17 cột chứng từ ngân hàng trên `salary_advances`. | **Hợp nhất thành 2 bảng `bank_disbursement_orders` + `disbursement_items`** *(gỡ 17 cột ngân hàng khỏi `salary_advances`, giữ nguyên snapshot tài khoản, số lần thử `attempt_no`, khóa chống trùng `bank_event_id` và hướng `PAY`/`RECOVER`)*. |

---

## 2. Thiết kế Biểu đồ lớp Cụm 5 (`Phụ lục Cụm 5 (Biểu đồ lớp)`)

*(Chèn `Phụ lục Cụm 5 (Biểu đồ lớp): Biểu đồ lớp Tiền lương, Bảo hiểm, Tạm ứng và Lệnh chi` từ tệp [cum-5-lop-tien-luong-lenh-chi.puml](../../../diagrams/class/theo-cum/cum-5-lop-tien-luong-lenh-chi.puml))*

### Bảng tổng hợp 7 lớp thực thể cốt lõi

| STT | Tên lớp | Vai trò chính | Thuộc tính trọng tâm | Phương thức nghiệp vụ tiêu biểu |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `CompensationRule` | Quy tắc chế độ đãi ngộ & hạn mức tạm ứng | `id`, `ruleType`, `ruleName`, `effectiveFrom`, `effectiveTo`, `decisionReference`, `rulePayload`, `status`, `approvedBy`, `approvedAt` | `+ isEffectiveOn(date: LocalDate): Boolean`<br>`+ isApproved(): Boolean` |
| 2 | `InsuranceEnrollment` | Hồ sơ tham gia & căn cứ đóng BHXH/BHYT/BHTN | `id`, `contractType`, `nationality`, `isRetired`, `participatesBhxh`, `participatesBhyt`, `participatesBhtn`, `insuranceBasisOverride`, `declarationYear`, `declarationMonth`, `status` | `+ isEligibleForMandatoryInsurance(): Boolean`<br>`+ isActiveOn(date: LocalDate): Boolean` |
| 3 | `PayrollRun` | Đợt tính lương kỳ hoặc đợt điều chỉnh sau kỳ | `id`, `timesheetRevisionNumber`, `runType`, `runNo`, `state`, `contentHash`, `makerId`, `checkerId`, `hrConfirmerId`, `approverId`, `rejectionReason` | `+ isAdjustmentRun(): Boolean`<br>`+ canApprove(): Boolean`<br>`+ invalidate(reason: String): void` |
| 4 | `PayrollLine` | Phiếu lương chi tiết từng nhân viên theo đợt tính | `id`, `baseSalary`, `allowance`, `otSalary`, `insuranceBasis`, `employeeInsurance`, `employerInsurance`, `personalIncomeTax`, `deductions`, `advanceAmount`, `netSalary`, `deltaAmount` | `+ calculateNetSalary(): BigDecimal`<br>`+ requiresRecovery(): Boolean` |
| 5 | `SalaryAdvance` | Đề nghị và phê duyệt tạm ứng lương giữa kỳ | `id`, `year`, `month`, `amount`, `reason`, `status`, `approvedBy`, `approvedAt`, `rejectionReason` | `+ isDeductibleInPayroll(): Boolean`<br>`+ isApproved(): Boolean` |
| 6 | `BankDisbursementOrder` | Lệnh chi ngân hàng hợp nhất kèm chữ ký số Giám đốc | `id`, `orderCode`, `orderType`, `bankProvider`, `totalAmount`, `totalRecipients`, `payloadHash`, `digitalSignature`, `createdBy`, `signedBy`, `signedAt`, `status` | `+ isSigned(): Boolean`<br>`+ verifySignature(): Boolean` |
| 7 | `DisbursementItem` | Khoản chi / thu hồi từng người kèm snapshot ngân hàng & chứng từ đối soát | `id`, `direction`, `amount`, `currency`, `recipientName`, `recipientAccountName`, `recipientBankName`, `recipientAccountLast4`, `recipientAccountHash`, `attemptNo`, `status`, `bankEventId`, `evidencePayloadHash` | `+ isSettled(): Boolean`<br>`+ isRecoveryItem(): Boolean` |

---

## 3. Thiết kế Lược đồ và Đặc tả 7 bảng CSDL MySQL 8 (`Phụ lục Cụm 5 (Lược đồ ERD)`)

*(Chèn `Phụ lục Cụm 5 (Lược đồ ERD): Lược đồ ERD Tiền lương, Bảo hiểm, Tạm ứng và Lệnh chi` từ tệp [cum-5-erd-tien-luong-lenh-chi.puml](../../../diagrams/erd/theo-cum/cum-5-erd-tien-luong-lenh-chi.puml))*

### Quy tắc toàn vẹn nghiệp vụ trọng tâm

1. **Tách bạch bốn vòng lập – kiểm – xác nhận – duyệt (`payroll_runs`):** Đợt tính lương chỉ được tính từ kỳ công đã `LOCKED`; bắt buộc bốn người khác nhau cho `maker_id` (tính lương), `checker_id` (kiểm tra chéo), `hr_confirmer_id` (xác nhận Nhân sự) và `approver_id` (Giám đốc duyệt). Nếu bị trả lại, bản ghi chuyển sang `REJECTED`/`INVALIDATED` và phải chạy bản mới.
2. **An toàn chi trả & thu hồi chênh lệch (`bank_disbursement_orders` & `disbursement_items`):** Chỉ lập lệnh chi từ bảng lương hoặc tạm ứng đã duyệt; chụp cố định thông tin ngân hàng người hưởng vào `disbursement_items` ngay lúc lập lệnh để đổi tài khoản sau này không làm sai chứng từ cũ. Chỉ ghi nhận `SUCCESS` khi có phản hồi ngân hàng ký số hợp lệ và chặn phát lại qua khóa duy nhất `bank_event_id`; khoản điều chỉnh âm tạo dòng `direction = 'RECOVER'` đòi hỏi người đối soát khác người lập chứng từ xác nhận (`VERIFIED_RECOVERY`).

### Đặc tả chi tiết 7 bảng dữ liệu

**Bảng 2.40: Đặc tả bảng `compensation_rules` (Quy tắc chính sách đãi ngộ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quy tắc chế độ |
| `rule_type` | `ENUM('ALLOWANCE','INSURANCE_RATE','REGIONAL_MIN_WAGE','OVERTIME_RATE','SALARY_ADVANCE_LIMIT')` | `NOT NULL` | Nhóm quy tắc đãi ngộ |
| `rule_name` | `VARCHAR(255)` | `NOT NULL` | Tên quy tắc hiển thị |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh áp dụng *(với lương tối thiểu vùng)* |
| `job_title_id` | `BIGINT` | `FK -> job_titles(id), NULL` | Chức danh áp dụng *(với phụ cấp chức danh)* |
| `effective_from` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực |
| `effective_to` | `DATE` | `NULL` | Ngày hết hiệu lực *(NULL nếu đang hiệu lực)* |
| `decision_reference` | `VARCHAR(255)` | `NOT NULL` | Số quyết định công ty hoặc văn bản pháp luật |
| `rule_payload` | `JSON` | `NOT NULL` | Tham số định lượng *(mức tiền, tỷ lệ %, hệ số ngày/đêm, trần tạm ứng)* |
| `status` | `ENUM('DRAFT','APPROVED','EXPIRED','REJECTED')` | `NOT NULL, DEFAULT 'DRAFT'` | Trạng thái phê duyệt quy tắc |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc phê duyệt |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm phê duyệt |

**Bảng 2.41: Đặc tả bảng `insurance_enrollments` (Hồ sơ tham gia & khai báo bảo hiểm)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính hồ sơ bảo hiểm |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên |
| `contract_type` | `ENUM('INDEFINITE','FIXED_TERM','PROBATION','SHORT_TERM','RETIREE','FOREIGN')` | `NOT NULL` | Loại hợp đồng lao động |
| `nationality` | `VARCHAR(50)` | `NOT NULL, DEFAULT 'VN'` | Quốc tịch *(xác định nghĩa vụ BHTN)* |
| `is_retired` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu người đang hưởng lương hưu |
| `participates_bhxh` | `BOOLEAN` | `NOT NULL` | Tham gia Bảo hiểm xã hội |
| `participates_bhyt` | `BOOLEAN` | `NOT NULL` | Tham gia Bảo hiểm y tế |
| `participates_bhtn` | `BOOLEAN` | `NOT NULL` | Tham gia Bảo hiểm thất nghiệp |
| `insurance_basis_override` | `DECIMAL(15,2)` | `NULL` | Căn cứ đóng điều chỉnh theo tờ khai tháng |
| `declaration_year` | `INT` | `NULL` | Năm tờ khai biến động bảo hiểm |
| `declaration_month` | `INT` | `NULL` | Tháng tờ khai biến động bảo hiểm |
| `effective_from` | `DATE` | `NOT NULL` | Ngày bắt đầu hiệu lực |
| `effective_to` | `DATE` | `NULL` | Ngày kết thúc |
| `decision_reference` | `VARCHAR(255)` | `NULL` | Số văn bản / phụ lục kê khai |
| `status` | `ENUM('PENDING','ACTIVE','INACTIVE','REJECTED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái hồ sơ |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc duyệt tờ khai |

**Bảng 2.42: Đặc tả bảng `payroll_runs` (Đợt tính lương & điều chỉnh)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính đợt tính lương |
| `timesheet_period_id` | `BIGINT` | `NOT NULL, FK -> timesheet_periods(id), UK(timesheet_period_id, run_type, run_no)` | Kỳ bảng công nguồn |
| `timesheet_revision_number` | `INT` | `NOT NULL` | Phiên bản bảng công đã khóa dùng để tính |
| `run_type` | `ENUM('REGULAR','ADJUSTMENT')` | `NOT NULL, UK(timesheet_period_id, run_type, run_no)` | Loại đợt (*Lương kỳ chính* / *Điều chỉnh sau kỳ*) |
| `run_no` | `INT` | `NOT NULL, UK(timesheet_period_id, run_type, run_no)` | Số thứ tự đợt tính |
| `base_run_id` | `BIGINT` | `FK -> payroll_runs(id), NULL` | Đợt lương gốc đối chiếu *(khi là đợt điều chỉnh)* |
| `state` | `ENUM('CALCULATED','VERIFIED','HR_CONFIRMED','APPROVED','PAID','REJECTED','INVALIDATED')` | `NOT NULL` | Trạng thái phê duyệt 4 vòng và thanh toán |
| `content_hash` | `VARCHAR(64)` | `NULL` | Mã băm SHA-256 niêm phong toàn bộ dòng lương |
| `maker_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Kế toán lập và tính lương |
| `checker_id` | `BIGINT` | `FK -> users(id), NULL` | Kế toán kiểm tra chéo độc lập |
| `hr_confirmer_id` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự xác nhận vòng Nhân sự |
| `approver_id` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc phê duyệt chi trả |
| `verified_at` | `DATETIME` | `NULL` | Thời điểm kiểm tra chéo |
| `hr_confirmed_at` | `DATETIME` | `NULL` | Thời điểm Nhân sự xác nhận |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm Giám đốc phê duyệt |
| `rejection_reason` | `VARCHAR(500)` | `NULL` | Lý do trả lại nếu bị từ chối |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm khởi tạo đợt |

**Bảng 2.43: Đặc tả bảng `payroll_lines` (Phiếu lương chi tiết nhân viên)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính dòng phiếu lương |
| `payroll_run_id` | `BIGINT` | `NOT NULL, FK -> payroll_runs(id), UK(payroll_run_id, user_id)` | Đợt tính lương |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(payroll_run_id, user_id)` | Nhân viên |
| `salary_version_id` | `BIGINT` | `NOT NULL, FK -> contract_salary_versions(id)` | Phiên bản lương hợp đồng làm căn cứ tính |
| `base_salary` | `DECIMAL(15,2)` | `NOT NULL` | Lương cơ bản tính theo ngày công hưởng lương |
| `allowance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Tổng phụ cấp áp dụng |
| `ot_salary` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Lương làm thêm giờ |
| `insurance_basis` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Mức lương căn cứ đóng bảo hiểm |
| `employee_insurance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Bảo hiểm phần người lao động đóng |
| `employer_insurance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Bảo hiểm phần doanh nghiệp đóng |
| `personal_income_tax` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Thuế thu nhập cá nhân khấu trừ |
| `deductions` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Các khoản khấu trừ khác |
| `advance_amount` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Khoản tạm ứng đã giải ngân được trừ vào kỳ lương |
| `net_salary` | `DECIMAL(15,2)` | `NOT NULL` | Lương thực nhận cuối cùng |
| `delta_amount` | `DECIMAL(15,2)` | `NULL` | Số tiền chênh lệch phải trả thêm (`>0`) hoặc thu hồi (`<0`) ở đợt điều chỉnh |
| `currency` | `VARCHAR(10)` | `NOT NULL, DEFAULT 'VND'` | Đơn vị tiền tệ |
| `policy_input_sha256` | `VARCHAR(64)` | `NOT NULL` | Mã băm chuỗi chính sách – công – hợp đồng đầu vào |

**Bảng 2.44: Đặc tả bảng `salary_advances` (Đề nghị tạm ứng lương)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính đơn tạm ứng |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên đề nghị tạm ứng |
| `year` | `INT` | `NOT NULL` | Năm tạm ứng |
| `month` | `INT` | `NOT NULL` | Tháng kỳ lương khấu trừ |
| `amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền đề nghị tạm ứng |
| `rule_id` | `BIGINT` | `NOT NULL, FK -> compensation_rules(id)` | Chính sách hạn mức tạm ứng hiệu lực lúc nộp/duyệt |
| `reason` | `VARCHAR(500)` | `NOT NULL` | Lý do tạm ứng |
| `status` | `ENUM('PENDING','APPROVED','REJECTED','DISBURSED','DEDUCTED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái xử lý & khấu trừ |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Nhân sự Tiền lương duyệt tạm ứng |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm duyệt |
| `rejection_reason` | `VARCHAR(500)` | `NULL` | Lý do từ chối nếu không đạt |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo đề nghị |

**Bảng 2.45: Đặc tả bảng `bank_disbursement_orders` (Lệnh chi ngân hàng hợp nhất)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lệnh chi |
| `order_code` | `VARCHAR(64)` | `NOT NULL, UK` | Mã lệnh chi duy nhất |
| `order_type` | `ENUM('PAYROLL','SALARY_ADVANCE','ADJUSTMENT')` | `NOT NULL` | Loại lệnh chi |
| `payroll_run_id` | `BIGINT` | `FK -> payroll_runs(id), NULL` | Đợt tính lương/điều chỉnh nguồn *(NULL nếu chi đợt tạm ứng)* |
| `bank_provider` | `VARCHAR(50)` | `NOT NULL` | Ngân hàng / cổng chi trả |
| `total_amount` | `DECIMAL(15,2)` | `NOT NULL` | Tổng số tiền của lệnh chi |
| `total_recipients` | `INT` | `NOT NULL` | Tổng số người nhận / khoản xử lý |
| `payload_hash` | `VARCHAR(64)` | `NOT NULL` | Mã băm SHA-256 nội dung lệnh |
| `digital_signature` | `TEXT` | `NULL` | Chữ ký số điện tử của Giám đốc |
| `created_by` | `BIGINT` | `NOT NULL, FK -> users(id)` | Kế toán lập lệnh chi |
| `signed_by` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc ký duyệt lệnh chi |
| `signed_at` | `DATETIME` | `NULL` | Thời điểm ký duyệt |
| `status` | `ENUM('DRAFT','SIGNED','EXPORTED','PARTIALLY_PAID','PAID','FAILED')` | `NOT NULL, DEFAULT 'DRAFT'` | Trạng thái lệnh chi |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm lập lệnh |

**Bảng 2.46: Đặc tả bảng `disbursement_items` (Chi tiết khoản chi / thu hồi & bằng chứng đối soát)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính khoản thanh toán |
| `order_id` | `BIGINT` | `NOT NULL, FK -> bank_disbursement_orders(id)` | Lệnh chi cha |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên thụ hưởng hoặc hoàn trả |
| `payroll_line_id` | `BIGINT` | `FK -> payroll_lines(id), NULL` | Phiếu lương nguồn *(lương kỳ / điều chỉnh)* |
| `salary_advance_id` | `BIGINT` | `FK -> salary_advances(id), NULL` | Đề nghị tạm ứng nguồn |
| `direction` | `ENUM('PAY','RECOVER')` | `NOT NULL, DEFAULT 'PAY'` | Chiều dòng tiền (*Chi trả* / *Thu hồi chênh lệch âm*) |
| `amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền giao dịch *(trị tuyệt đối)* |
| `currency` | `VARCHAR(10)` | `NOT NULL, DEFAULT 'VND'` | Loại tiền tệ |
| `recipient_name` | `VARCHAR(255)` | `NOT NULL` | Họ tên người thụ hưởng chụp tại lúc lập lệnh |
| `recipient_account_name` | `VARCHAR(255)` | `NOT NULL` | Tên chủ tài khoản chụp cố định |
| `recipient_bank_name` | `VARCHAR(255)` | `NOT NULL` | Tên ngân hàng chụp cố định |
| `recipient_account_last4` | `VARCHAR(4)` | `NOT NULL` | 4 số cuối tài khoản phục vụ đối soát hiển thị |
| `recipient_account_hash` | `VARCHAR(64)` | `NOT NULL` | Mã băm số tài khoản đối chiếu phản hồi ngân hàng |
| `attempt_no` | `INT` | `NOT NULL, DEFAULT 1` | Lần thử gửi / đối soát |
| `status` | `ENUM('PENDING','SUCCESS','FAILED','VERIFIED_RECOVERY')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái thanh toán / thu hồi |
| `bank_transaction_id` | `VARCHAR(100)` | `NULL` | Mã giao dịch ngân hàng trả về |
| `bank_event_id` | `VARCHAR(100)` | `UK, NULL` | Mã sự kiện duy nhất chống ghi trùng phản hồi |
| `evidence_reference` | `VARCHAR(255)` | `NULL` | Số chứng từ ngân hàng hoặc biên lai thu hồi |
| `evidence_payload_hash` | `VARCHAR(64)` | `NULL` | Mã băm chứng từ đã ký xác thực |
| `failure_reason` | `VARCHAR(500)` | `NULL` | Lý do thất bại nếu ngân hàng từ chối |
| `reconciled_by` | `BIGINT` | `FK -> users(id), NULL` | Kế toán xác minh đối soát *(bốn mắt với thu hồi)* |
| `reconciled_at` | `DATETIME` | `NULL` | Thời điểm hoàn tất đối soát |

---

## 4. Ma trận truy vết chéo Cụm 5 (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)

| Use Case liên quan (`Mục 2.1`) | Lớp thực thể sử dụng (`Phụ lục Cụm 5 (Biểu đồ lớp)`) | Bảng CSDL lưu trữ (`Phụ lục Cụm 5 (Lược đồ ERD)`) | Dữ liệu kiểm chứng (`XA-3`) |
| :--- | :--- | :--- | :--- |
| **UC-04:** Xem phiếu lương, bảo hiểm & đề nghị tạm ứng cá nhân | `PayrollLine`, `PayrollRun`, `InsuranceEnrollment`, `SalaryAdvance` | `payroll_lines`, `payroll_runs`, `insurance_enrollments`, `salary_advances` | Chi tiết thu nhập, khấu trừ bảo hiểm – thuế – tạm ứng, trạng thái đơn tạm ứng |
| **UC-08:** Xác nhận bảng lương vòng Nhân sự *(miền Nhân sự)* | `PayrollRun`, `PayrollLine` | `payroll_runs`, `payroll_lines` | Dấu xác nhận Nhân sự (`hr_confirmer_id`), `content_hash`, chuyển trạng thái `HR_CONFIRMED` |
| **UC-09:** Tính toán, kiểm tra chéo lương, điều chỉnh, bảo hiểm & tạm ứng | `CompensationRule`, `InsuranceEnrollment`, `PayrollRun`, `PayrollLine`, `SalaryAdvance` | `compensation_rules`, `insurance_enrollments`, `payroll_runs`, `payroll_lines`, `salary_advances` | Công thức chính sách, kết quả tính lương, kiểm tra chéo `checker_id`, đợt điều chỉnh `delta_amount` |
| **UC-10:** Lập lệnh chi, xuất ủy nhiệm chi & đối soát thanh toán / thu hồi | `BankDisbursementOrder`, `DisbursementItem`, `PayrollLine`, `SalaryAdvance` | `bank_disbursement_orders`, `disbursement_items`, `payroll_lines`, `salary_advances` | Mã lệnh chi, snapshot tài khoản thụ hưởng, `bank_event_id`, chứng từ `SUCCESS` / `VERIFIED_RECOVERY` |
| **UC-11:** Phê duyệt bảng lương & ký duyệt lệnh chi ngân hàng *(Giám đốc)* | `PayrollRun`, `BankDisbursementOrder`, `DisbursementItem` | `payroll_runs`, `bank_disbursement_orders`, `disbursement_items` | Phê duyệt `APPROVED` hoặc trả lại, gắn chữ ký số `digital_signature` lên lệnh chi |
| **UC-12:** Phê duyệt chính sách phụ cấp, tạm ứng & tờ khai bảo hiểm *(Giám đốc)* | `CompensationRule`, `InsuranceEnrollment` | `compensation_rules`, `insurance_enrollments` | Quyết định duyệt quy tắc đãi ngộ và tờ khai căn cứ bảo hiểm |
