# Hồ sơ thiết kế Cụm 1: Tổ chức, Nhân sự và Phân quyền theo miền (`MDO-RBAC`)

> **Mục đích tài liệu:** Hồ sơ này rà soát, chuẩn hóa và chốt toàn bộ các lớp thực thể, thuộc tính, phương thức, quan hệ lớp (`Phụ lục Cụm 1 (Biểu đồ lớp)`) và lược đồ bảng cơ sở dữ liệu MySQL 8 (`Phụ lục Cụm 1 (Lược đồ ERD)`) của **Cụm 1**, phục vụ trực tiếp cho việc tổng hợp **Mục 2.2.1 (Biểu đồ lớp)** và **Mục 2.2.2 (Cơ sở dữ liệu)** của Chương II báo cáo đồ án.

---

## 1. Trích rút lớp thực thể và tinh gọn cấu trúc (18 bảng → 11 bảng)

### 1.1 Đoạn văn mô tả nghiệp vụ Cụm 1 *(theo Bước 3.1 PTIT)*

Doanh nghiệp vận hành theo mô hình một tổ chức duy nhất gồm nhiều **chi nhánh** trực thuộc và cây **phòng ban** phân cấp theo năm **miền nhiệm vụ** (*Điều hành chung*, *Nhân sự*, *Tiền lương và Phúc lợi*, *Kỹ thuật và Công nghệ*, *Kinh doanh và Vận hành*). Mỗi chi nhánh lưu thông tin địa chỉ, **tọa độ** định vị, bán kính hợp lệ và người quản lý; mỗi phòng ban gắn với một miền nhiệm vụ và người đứng đầu phòng. Mỗi **nhân viên** có **tài khoản** đăng nhập, **chức danh**, thông tin liên hệ, tài khoản ngân hàng, dữ liệu **mẫu khuôn mặt**, các mốc **phiên bản lương hợp đồng** qua từng kỳ điều chỉnh và được gán các **vai trò hệ thống**. Mỗi vai trò chứa tập **quyền** kèm phạm vi mặc định và mỗi miền nhiệm vụ phòng ban quy định tập quyền chuyên môn riêng; khi cấp phát hoặc điều chuyển nhân sự, hệ thống tổng hợp thành danh sách **quyền hiệu lực** theo nguồn gốc phát sinh, phạm vi chi nhánh hoặc phòng ban và khoảng thời gian hiệu lực.

### 1.2 Bảng sàng lọc danh từ chuẩn PTIT

| Danh từ trích xuất | Nhóm theo quy tắc PTIT | Xử lý thiết kế | Kết quả lớp / bảng |
| :--- | :--- | :--- | :--- |
| *Doanh nghiệp, Hệ thống, Tổ chức, Dữ liệu* | Danh từ chung chung / phạm vi toàn hệ thống đơn nhất | **Loại bỏ** *(hệ thống phục vụ một doanh nghiệp duy nhất)* | — |
| *Tọa độ, Bán kính, Địa chỉ, Mẫu khuôn mặt, Tài khoản ngân hàng* | Danh từ giá trị / thông số gắn liền thực thể | **Chuyển thành thuộc tính** | Thuộc tính của `Branch`, `User` |
| *Tài khoản, Nhân viên, Trưởng phòng, Giám đốc, Quản trị viên* | Danh từ chỉ vai trò người dùng cùng bản chất tài khoản | **Gộp chung thành 1 thực thể** | `User` (`users`) |
| *Chi nhánh* | Đối tượng nghiệp vụ có định danh và vòng đời | **Giữ làm Thực thể** | `Branch` (`branches`) |
| *Phòng ban* | Đối tượng nghiệp vụ có phân cấp và miền nhiệm vụ | **Giữ làm Thực thể** | `Department` (`departments`) |
| *Chức danh* | Danh mục đối tượng nghiệp vụ mô tả thứ bậc nhân sự | **Giữ làm Thực thể** | `JobTitle` (`job_titles`) |
| *Phiên bản lương hợp đồng* | Dữ liệu lịch sử gắn sống còn với nhân viên (`1–n`) | **Giữ làm Thực thể hợp thành** | `ContractSalaryVersion` (`contract_salary_versions`) |
| *Vai trò hệ thống, Quyền* | Hai thực thể có quan hệ `n-n` *(1 vai trò gồm nhiều quyền, 1 quyền nằm ở nhiều vai trò)* | **Giữ + bẻ `n-n` qua thực thể liên kết** | `SystemRole`, `Permission`, `RolePermission` |
| *Tài khoản – Vai trò* | Quan hệ `n-n` giữa `User` và `SystemRole` | **Bẻ `n-n` qua thực thể liên kết** | `UserRole` (`user_roles`) |
| *Miền nhiệm vụ – Quyền* | Ánh xạ 5 miền phòng ban với tập quyền chuyên môn | **Giữ làm Thực thể liên kết** | `DomainPermission` (`domain_permissions`) |
| *Quyền hiệu lực* | Thực thể giao giữa người dùng, mã quyền, nguồn cấp và phạm vi | **Giữ làm Thực thể cốt lõi** | `PermissionGrant` (`permission_grants`) |

### 1.3 Giải trình tinh gọn từ 18 bảng cài đặt thực tế xuống 11 bảng thiết kế

Đối chiếu từ **91 bản migration Flyway** và biên bản nợ kỹ thuật **`IL-096`**, Cụm 1 trong cơ sở dữ liệu cài đặt hiện có **18 bảng** (7 bảng tổ chức/hồ sơ + 11 bảng phân quyền). Trong thiết kế chuẩn hóa của Mục 2.2, **7 bảng trùng lặp/tách lẻ** được gộp hoặc loại bỏ mà không làm mất bất kỳ quy tắc nghiệp vụ nào:

| Bảng ở CSDL cài đặt | Hiện trạng phân mảnh / dư thừa | Phương án co gọn trong thiết kế |
| :--- | :--- | :--- |
| `role_permission_scope_types` (`V28`) | Trùng hoàn toàn khóa chính `(role_id, permission_id)` với `role_permissions` (`V11`), chỉ thêm 1 cột `scope_type`. | **Gộp cột `scope_type`** trực tiếp vào `role_permissions`. |
| `job_title_permissions` (`V12`) | Di sản cũ; quy tắc hiện hành cấm dùng Chức danh để cấp quyền runtime. | **Loại bỏ** *(Chức danh chỉ lưu thông tin nhân sự & thứ bậc cấp duyệt)*. |
| `authority_sources` (`V20`) | Bẻ riêng nguồn cấp quyền rồi lặp lại trạng thái `status`, `valid_from`, `valid_to` với `permission_grants`; thực tế không sử dụng ủy quyền tạm thời. | **Gộp thành cột `source_type`** `ENUM('ROLE', 'DOMAIN', 'DIRECT')` ngay trên `permission_grants`. |
| `authorization_scopes` (`V20`) | Bảng trung gian lookup giữ `scope_type`, `branch_id`, `department_id` khiến mỗi lần kiểm quyền phải nối dây chuyền 3 bảng. | **Gộp 4 cột** (`scope_type`, `scope_key`, `branch_id`, `department_id`) trực tiếp lên `permission_grants`. |
| `permission_approval_requests` (`V20`) | Bảng đơn lẻ loi nằm ngoài cụm đơn từ, chưa phát triển thành quy trình riêng. | **Đưa về cụm Đơn từ chung** *(Cụm 4)* nếu mở rộng luồng xin cấp quyền. |
| `employee_bank_accounts` (`V21`) | Tách bảng riêng dù mỗi nhân viên dùng 1 tài khoản nhận lương đang lưu sẵn trên `users`. | **Giữ trực tiếp** các trường ngân hàng trên `users`. |
| `employment_profiles` & `employment_assignment_versions` (`V21`, `V35`) | Tách nhỏ thông tin hồ sơ gắn chặt với `users` và lịch sử lương hợp đồng `contract_salary_versions`. | **Tinh gọn** về `users` và `contract_salary_versions`. |

---

## 2. Thiết kế Biểu đồ lớp Cụm 1 (`Phụ lục Cụm 1 (Biểu đồ lớp)`)

*(Chèn `Phụ lục Cụm 1 (Biểu đồ lớp): Biểu đồ lớp Tổ chức, Nhân sự và Phân quyền` từ tệp [cum-1-lop-to-chuc-phan-quyen.puml](../../../diagrams/class/theo-cum/cum-1-lop-to-chuc-phan-quyen.puml))*

### Bảng tổng hợp 11 lớp thực thể

| STT | Tên lớp | Vai trò chính | Thuộc tính trọng tâm | Phương thức nghiệp vụ tiêu biểu |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `Branch` | Chi nhánh / Trụ sở chính & vùng định vị chấm công | `id`, `branchCode`, `branchName`, `latitude`, `longitude`, `radiusMeters`, `isHeadquarters`, `status` | `+ isWithinGeofence(lat: Double, lng: Double): Boolean`<br>`+ isAllowedIp(ipAddress: String): Boolean` |
| 2 | `Department` | Phòng ban phân cấp gắn miền nhiệm vụ | `id`, `departmentCode`, `departmentName`, `domain`, `description`, `status` | `+ hasDomain(domainName: String): Boolean`<br>`+ isActive(): Boolean` |
| 3 | `JobTitle` | Chức danh nhân sự & thứ bậc cấp duyệt | `id`, `titleCode`, `titleName`, `level`, `defaultRole`, `status` | `+ outranks(other: JobTitle): Boolean` |
| 4 | `User` | Tài khoản định danh, hồ sơ, sinh trắc học & ngân hàng | `id`, `employeeCode`, `fullName`, `email`, `password`, `status`, `faceEncoding`, `phoneNumber`, `bankAccountNumber`, `bankBin` | `+ isActive(): Boolean`<br>`+ updateContact(phone: String, personalEmail: String): void`<br>`+ updateBankAccount(...): void`<br>`+ registerFaceSample(...): void` |
| 5 | `ContractSalaryVersion` | Phiên bản lương hợp đồng theo ngày hiệu lực | `id`, `versionNumber`, `baseSalary`, `insuranceSalary`, `allowance`, `status`, `effectiveDate`, `decisionReference`, `approvedAt` | `+ isEffectiveOn(date: LocalDate): Boolean`<br>`+ approve(approverId: Long): void` |
| 6 | `SystemRole` | Vai trò cơ bản hệ thống (`Nhân viên`, `Trưởng phòng`, `Giám đốc`, `Quản trị viên`) | `id`, `roleCode`, `roleName`, `description`, `isSystemDefault` | `+ isSystemDefault(): Boolean` |
| 7 | `Permission` | Danh mục mã quyền chuẩn dạng `phân hệ:hành động` | `id`, `code`, `name`, `module`, `description` | `+ matchesCode(permissionCode: String): Boolean` |
| 8 | `UserRole` | Lớp liên kết gán vai trò cho tài khoản | `userId`, `roleId` | `+ isAssignedTo(targetRoleId: Long): Boolean` |
| 9 | `RolePermission` | Lớp liên kết gán quyền & phạm vi mặc định theo vai trò | `roleId`, `permissionId`, `scopeType` | `+ getDefaultScopeType(): String` |
| 10 | `DomainPermission` | Ánh xạ quyền chuyên môn theo 5 miền phòng ban | `id`, `domain`, `scopeType`, `description` | `+ appliesToDomain(targetDomain: String): Boolean` |
| 11 | `PermissionGrant` | Quyền hiệu lực runtime kèm nguồn cấp và phạm vi đơn vị | `id`, `sourceType`, `scopeType`, `scopeKey`, `status`, `validFrom`, `validTo`, `createdAt` | `+ isEffectiveAt(time: LocalDateTime): Boolean`<br>`+ coversDepartment(deptId: Long): Boolean`<br>`+ coversBranch(targetBranchId: Long): Boolean`<br>`+ revoke(): void` |

---

## 3. Thiết kế Lược đồ và Đặc tả 11 bảng CSDL MySQL 8 (`Phụ lục Cụm 1 (Lược đồ ERD)`)

*(Chèn `Phụ lục Cụm 1 (Lược đồ ERD): Lược đồ ERD Tổ chức, Nhân sự và Phân quyền` từ tệp [cum-1-erd-to-chuc-phan-quyen.puml](../../../diagrams/erd/theo-cum/cum-1-erd-to-chuc-phan-quyen.puml))*

### Cơ chế vận hành phân quyền runtime trên mô hình 6 bảng

1. **Tạo / gán quyền theo vai trò và miền phòng ban:** Khi nhân viên được gán vai trò qua `user_roles` hoặc chuyển phòng ban trong `departments`, hệ thống tổng hợp tập quyền từ `role_permissions` (nguồn `ROLE`) và `domain_permissions` khớp `departments.domain` (nguồn `DOMAIN`), đồng thời bổ sung quyền cấp lẻ của Quản trị viên (nguồn `DIRECT`) để ghi thành các dòng quyền hiệu lực vào `permission_grants`.
2. **Định danh phạm vi duy nhất (`scope_key`):** Vì `branch_id` và `department_id` có thể mang giá trị `NULL` khi phạm vi là `SELF` hoặc `COMPANY`, cột `scope_key` (ví dụ `SELF`, `COMPANY`, `DEPT:12`, `BRANCH:3`) bảo đảm ràng buộc duy nhất `UNIQUE(user_id, permission_id, source_type, scope_key)` và giúp máy chủ kiểm quyền trực tiếp trên **duy nhất 1 bảng `permission_grants`**.

### Đặc tả chi tiết 11 bảng dữ liệu

**Bảng 2.15: Đặc tả bảng `branches` (Chi nhánh)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính chi nhánh |
| `branch_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã chi nhánh duy nhất |
| `branch_name` | `VARCHAR(255)` | `NOT NULL` | Tên chi nhánh / trụ sở |
| `address` | `VARCHAR(500)` | `NULL` | Địa chỉ chi nhánh |
| `latitude` | `DOUBLE` | `NULL` | Vĩ độ điểm chấm công |
| `longitude` | `DOUBLE` | `NULL` | Kinh độ điểm chấm công |
| `radius_meters` | `DOUBLE` | `NULL` | Bán kính cho phép chấm công (mét) |
| `accuracy_tolerance_meters` | `DOUBLE` | `NULL` | Sai số định vị cho phép |
| `allowed_ip_ranges` | `VARCHAR(500)` | `NULL` | Dải địa chỉ mạng nội bộ hợp lệ |
| `wifi_ssid` | `VARCHAR(255)` | `NULL` | Tên mạng Wi-Fi chi nhánh |
| `verification_mode` | `VARCHAR(30)` | `NULL` | Chế độ xác minh vị trí chấm công |
| `is_headquarters` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu trụ sở chính |
| `manager_id` | `BIGINT` | `FK -> users(id), NULL` | Giám đốc / người phụ trách chi nhánh |
| `parent_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh cấp cha |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hoạt động |

**Bảng 2.16: Đặc tả bảng `departments` (Phòng ban)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính phòng ban |
| `department_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã phòng ban duy nhất |
| `department_name` | `VARCHAR(255)` | `NOT NULL` | Tên phòng ban |
| `domain` | `ENUM('GENERAL','HR','PAYROLL','TECH','BUSINESS')` | `NOT NULL` | Miền nhiệm vụ chuyên môn của phòng ban |
| `description` | `VARCHAR(500)` | `NULL` | Mô tả chức năng phòng ban |
| `branch_id` | `BIGINT` | `NOT NULL, FK -> branches(id)` | Chi nhánh trực thuộc |
| `manager_id` | `BIGINT` | `FK -> users(id), NULL` | Trưởng phòng phụ trách |
| `parent_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban cấp cha |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hoạt động |

**Bảng 2.17: Đặc tả bảng `job_titles` (Chức danh)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính chức danh |
| `title_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã chức danh |
| `title_name` | `VARCHAR(255)` | `NOT NULL` | Tên chức danh |
| `level` | `INT` | `NOT NULL, DEFAULT 0` | Thứ bậc phân cấp (0: Nhân viên, 1: Trưởng phòng/GĐ chi nhánh, 2: Tổng Giám đốc) |
| `default_role` | `VARCHAR(50)` | `NULL` | Mã vai trò gợi ý hiển thị trên biểu mẫu |
| `description` | `VARCHAR(500)` | `NULL` | Mô tả chức danh |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái sử dụng |

**Bảng 2.18: Đặc tả bảng `users` (Người dùng / Nhân viên)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính nhân viên |
| `employee_code` | `VARCHAR(50)` | `UK, NULL` | Mã nhân viên |
| `full_name` | `VARCHAR(255)` | `NOT NULL` | Họ và tên |
| `email` | `VARCHAR(255)` | `NOT NULL, UK` | Thư điện tử công vụ dùng đăng nhập |
| `password` | `VARCHAR(255)` | `NOT NULL` | Mật khẩu đã băm |
| `status` | `VARCHAR(30)` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái tài khoản (`ACTIVE`, `LOCKED`, `RESIGNED`) |
| `must_change_password` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Bắt buộc đổi mật khẩu ở lần đăng nhập đầu |
| `face_encoding` | `TEXT` | `NULL` | Véc-tơ đặc trưng khuôn mặt 128 chiều đã duyệt |
| `avatar_path` | `VARCHAR(500)` | `NULL` | Đường dẫn ảnh khuôn mặt đối soát |
| `phone_number` | `VARCHAR(30)` | `NULL` | Số điện thoại liên hệ cá nhân |
| `personal_email` | `VARCHAR(255)` | `NULL` | Thư điện tử cá nhân nhận thông báo khôi phục |
| `citizen_id` | `VARCHAR(30)` | `NULL` | Số định danh công dân |
| `gender` | `VARCHAR(20)` | `NULL` | Giới tính |
| `bank_account_number` | `VARCHAR(50)` | `NULL` | Số tài khoản ngân hàng nhận lương |
| `bank_account_name` | `VARCHAR(255)` | `NULL` | Tên chủ tài khoản |
| `bank_name` | `VARCHAR(255)` | `NULL` | Tên ngân hàng theo danh mục ngân hàng Việt Nam |
| `bank_bin` | `VARCHAR(20)` | `NULL` | Mã định danh liên ngân hàng |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh công tác |
| `department_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban trực thuộc |
| `job_title_id` | `BIGINT` | `FK -> job_titles(id), NULL` | Chức danh nhân sự |

> *Ghi chú tách bạch dữ liệu tài khoản và tiền lương:* Toàn bộ 4 cột tài chính di sản (`base_salary`, `insurance_salary`, `responsibility_allowance`, `other_allowance`) đã được loại bỏ khỏi `users`. Lương cơ sở và căn cứ bảo hiểm cá nhân lấy từ nguồn sự thật duy nhất `contract_salary_versions` (bảng 2.19), còn phụ cấp cố định theo chức danh lấy từ chính sách chế độ (Cụm 5).
>
> *Ghi chú giữ đồng thời `branch_id` và `department_id` trên `users`:* Nhân sự từ cấp Trưởng phòng trở xuống bắt buộc thuộc một phòng ban thuộc cùng chi nhánh (`department_id` không rỗng); riêng Giám đốc Chi nhánh và Tổng Giám đốc không thuộc phòng ban tác nghiệp cụ thể (`department_id` có thể `NULL`) nên cần giữ `branch_id` trực tiếp trên `users` để xác định chi nhánh công tác và phạm vi điều hành. Trên Biểu đồ lớp `Phụ lục Cụm 1 (Biểu đồ lớp)`, `managerId` được giữ làm thuộc tính của `Branch` và `Department` để tránh vẽ dây song song với quan hệ nhân sự thuộc đơn vị.

**Bảng 2.19: Đặc tả bảng `contract_salary_versions` (Phiên bản lương hợp đồng)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính phiên bản lương |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK(user_id, version_number)` | Nhân viên được điều chỉnh lương |
| `version_number` | `INT` | `NOT NULL` | Số thứ tự phiên bản lương |
| `base_salary` | `DECIMAL(15,2)` | `NOT NULL` | Mức lương cơ bản mới |
| `insurance_salary` | `DECIMAL(15,2)` | `NULL` | Mức lương căn cứ đóng bảo hiểm theo hợp đồng |
| `allowance` | `DECIMAL(15,2)` | `NOT NULL, DEFAULT 0.00` | Mức phụ cấp hợp đồng |
| `status` | `VARCHAR(24)` | `NOT NULL` | Trạng thái đề xuất (`PENDING`, `ACTIVE`, `REJECTED`, `SUPERSEDED`) |
| `effective_date` | `DATE` | `NOT NULL` | Ngày bắt đầu áp dụng mức lương |
| `decision_reference` | `VARCHAR(255)` | `NULL` | Số hiệu quyết định nhân sự |
| `proposed_by` | `BIGINT` | `FK -> users(id), NULL` | Người đề xuất *(miền Nhân sự)* |
| `approved_by` | `BIGINT` | `FK -> users(id), NULL` | Người phê duyệt *(Giám đốc)* |
| `approved_at` | `DATETIME` | `NULL` | Thời điểm phê duyệt |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo bản ghi |

**Bảng 2.20: Đặc tả bảng `system_roles` (Vai trò hệ thống)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính vai trò |
| `role_code` | `VARCHAR(50)` | `NOT NULL, UK` | Mã vai trò (`ROLE_EMPLOYEE`, `ROLE_MANAGER`, `ROLE_EXECUTIVE`, `ROLE_ADMIN`) |
| `role_name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị tiếng Việt |
| `description` | `VARCHAR(500)` | `NULL` | Mô tả trách nhiệm vai trò |
| `is_system_default` | `BOOLEAN` | `NOT NULL, DEFAULT FALSE` | Đánh dấu vai trò lõi không được xóa |

**Bảng 2.21: Đặc tả bảng `permissions` (Danh mục quyền)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quyền |
| `code` | `VARCHAR(100)` | `NOT NULL, UK` | Mã quyền chuẩn `phân_hệ:hành_động` |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên mô tả quyền |
| `module` | `VARCHAR(50)` | `NOT NULL` | Phân hệ nghiệp vụ tương ứng |
| `description` | `VARCHAR(500)` | `NULL` | Diễn giải phạm vi tác vụ |

**Bảng 2.22: Đặc tả bảng `user_roles` (Gán vai trò người dùng)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `user_id` | `BIGINT` | `PK, FK -> users(id)` | Mã nhân viên |
| `role_id` | `BIGINT` | `PK, FK -> system_roles(id)` | Mã vai trò hệ thống |

**Bảng 2.23: Đặc tả bảng `role_permissions` (Quyền & phạm vi mặc định của vai trò)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `role_id` | `BIGINT` | `PK, FK -> system_roles(id)` | Mã vai trò |
| `permission_id` | `BIGINT` | `PK, FK -> permissions(id)` | Mã quyền |
| `scope_type` | `ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY')` | `NOT NULL` | Phạm vi dữ liệu mặc định khi cấp quyền từ vai trò |

**Bảng 2.24: Đặc tả bảng `domain_permissions` (Quyền chuyên môn theo miền phòng ban)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính bản ghi ánh xạ miền |
| `domain` | `ENUM('GENERAL','HR','PAYROLL','TECH','BUSINESS')` | `NOT NULL, UK(domain, permission_id)` | Miền nhiệm vụ phòng ban |
| `permission_id` | `BIGINT` | `NOT NULL, FK -> permissions(id), UK(domain, permission_id)` | Mã quyền chuyên môn được cấp cho nhân sự thuộc miền |
| `scope_type` | `ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY')` | `NOT NULL` | Phạm vi mặc định của quyền theo miền |
| `description` | `VARCHAR(255)` | `NULL` | Ghi chú mục đích cấp quyền |

**Bảng 2.25: Đặc tả bảng `permission_grants` (Quyền hiệu lực runtime)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính quyền hiệu lực |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id), UK` | Nhân viên được cấp quyền |
| `permission_id` | `BIGINT` | `NOT NULL, FK -> permissions(id), UK` | Mã quyền được cấp |
| `source_type` | `ENUM('ROLE','DOMAIN','DIRECT')` | `NOT NULL, UK` | Nguồn phát sinh quyền *(Vai trò / Miền / Cấp trực tiếp)* |
| `scope_type` | `ENUM('SELF','DEPT_DIRECT','UNIT_TREE','ASSIGNED_BRANCH','COMPANY')` | `NOT NULL` | Cấp độ phạm vi dữ liệu |
| `scope_key` | `VARCHAR(64)` | `NOT NULL, UK` | Khóa chuẩn hóa chống trùng (`SELF`, `COMPANY`, `DEPT:{id}`, `BRANCH:{id}`) |
| `branch_id` | `BIGINT` | `FK -> branches(id), NULL` | Chi nhánh giới hạn *(khi phạm vi là chi nhánh)* |
| `department_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban giới hạn *(khi phạm vi là phòng/cây đơn vị)* |
| `status` | `ENUM('ACTIVE','REVOKED','EXPIRED','SUSPENDED')` | `NOT NULL, DEFAULT 'ACTIVE'` | Trạng thái hiệu lực |
| `valid_from` | `DATETIME` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Mốc bắt đầu hiệu lực |
| `valid_to` | `DATETIME` | `NULL` | Mốc hết hạn *(NULL nếu vô thời hạn)* |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm cấp phát |

---

## 4. Ma trận truy vết chéo Cụm 1 (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)

| Use Case liên quan (`Mục 2.1`) | Lớp thực thể sử dụng (`Phụ lục Cụm 1 (Biểu đồ lớp)`) | Bảng CSDL lưu trữ (`Phụ lục Cụm 1 (Lược đồ ERD)`) | Dữ liệu kiểm chứng (`XA-3`) |
| :--- | :--- | :--- | :--- |
| **UC-01:** Xác thực tài khoản | `User`, `UserRole`, `SystemRole`, `PermissionGrant`, `Permission` | `users`, `user_roles`, `system_roles`, `permission_grants`, `permissions` | Tài khoản đăng nhập, mật khẩu, trạng thái khóa, quyền hiệu lực sau đăng nhập |
| **UC-04:** Tra cứu hồ sơ, thu nhập cá nhân & đăng ký khuôn mặt | `User`, `Branch`, `Department`, `JobTitle` | `users`, `branches`, `departments`, `job_titles` | Danh bạ công vụ, thông tin liên hệ, tài khoản ngân hàng, ảnh và đặc trưng khuôn mặt |
| **UC-07:** Tiếp nhận hồ sơ nhân sự, duyệt khuôn mặt & đề xuất lương HĐ | `User`, `Department`, `JobTitle`, `ContractSalaryVersion`, `PermissionGrant` | `users`, `departments`, `job_titles`, `contract_salary_versions`, `permission_grants` | Hồ sơ nhân viên mới, duyệt `face_encoding`, đề xuất mức lương mới & hiệu lực |
| **UC-12:** Giám đốc duyệt quyết định lương HĐ & cơ cấu tổ chức | `ContractSalaryVersion`, `Branch`, `Department`, `PermissionGrant` | `contract_salary_versions`, `branches`, `departments`, `permission_grants` | Phê duyệt nâng lương hợp đồng, thay đổi chi nhánh/phòng ban đúng phạm vi |
| **UC-13:** Cấu hình tổ chức, tọa độ chấm công, tài khoản & phân quyền theo miền | `Branch`, `Department`, `JobTitle`, `User`, `SystemRole`, `RolePermission`, `UserRole`, `DomainPermission`, `Permission`, `PermissionGrant` | Toàn bộ 11 bảng Cụm 1 | Tọa độ – bán kính chấm công, cây phòng ban gắn `domain`, gán vai trò, cấp/thu hồi `permission_grants` |
