# Bảng Ma Trận Phân Quyền & Quy Chuẩn Thẩm Quyền Doanh Nghiệp (Enterprise Permission & Authority Matrix)
*Phiên bản 11.1 — Làm Rõ Quyền Đọc Tài Chính, Điều Hướng IT, Quyền Duyệt Được Ủy Quyền & Điều Kiện Xuất UNC*

---

## I. MÔ HÌNH VAI TRÒ DOANH NGHIỆP & TÁCH BIỆT MIỀN PHÂN QUYỀN

Hệ thống xác lập 6 nhóm vai trò chức năng theo nguyên tắc **Tách biệt quyền thao tác và phạm vi đơn vị**:

1. **`ROLE_EXECUTIVE` (Ban Giám Đốc / Lãnh đạo Cấp cao / Người Được Ủy Quyền):**
   - **Thẩm quyền Phê duyệt & Quyết định (Governance & Approval):** Quyết định cơ cấu tổ chức, ban hành quy chế ca kíp, phê duyệt chủ trương bổ nhiệm & điều chỉnh mức lương hợp đồng (`salary:change_approve`), phê duyệt bảng lương tháng chi trả (`payroll:approve`), và ký duyệt Lệnh chi ngân hàng (`disbursement:sign_approve`) theo hạn mức giao dịch được ủy quyền.
   - *Phê duyệt bảng lương tập thể:* Được quyền phê duyệt bảng lương tháng tập thể của doanh nghiệp có chứa dòng lương của chính mình với điều kiện mức lương cá nhân đã cố định theo hợp đồng đã duyệt và bảng lương đã được bước kiểm tra (`VERIFIED`) xác nhận hợp lệ.
   - *Ranh giới:* Không trực tiếp thao tác nhập liệu chi tiết hàng ngày.
2. **`ROLE_ADMIN` (Quản trị viên Kỹ thuật & Vận hành Hạ tầng):**
   - **Vận hành tham số kỹ thuật:** Cấu hình tham số AI nhận diện khuôn mặt, thiết lập tọa độ Geofence GPS/IP Wifi của các điểm chấm công (`org:device_location_manage`), kết nối cổng thanh toán ngân hàng, hỗ trợ kỹ thuật mật khẩu và tài khoản (`user:lock`, `user:reset_pwd_tech`).
   - **Biên giới phân quyền:** Chỉ được cấp các vai trò tiêu chuẩn (`role:assign_standard`) căn cứ trên quyết định bổ nhiệm hợp lệ; cấm tự nâng quyền hoặc gán vai trò tài chính/điều hành khi thiếu Ticket phê duyệt. Cấm tự gán bản thân làm quản lý phòng ban.
   - *Ràng buộc SoD:* Bị cô lập khỏi dữ liệu bảng lương tháng của người khác, thông tin tài chính và dashboard điều hành nhân sự (`report:executive`). Vẫn giữ quyền tự phục vụ (ESS) để xem phiếu lương và thông tin ngân hàng của chính bản thân mình (`payroll:read_own`, `user:read_bank_details` với `SCOPE_SELF`).
3. **`ROLE_HR_OFFICER` (Chuyên viên Nhân sự & Tuyển dụng):**
   - **Hồ sơ & Hợp đồng:** Quản lý vòng đời nhân sự (Onboarding), hồ sơ nhân viên, soạn thảo và theo dõi mức lương hợp đồng (`contract:salary_read`, `contract:salary_propose`), xác minh Face ID.
   - **Hành chính & Cơ cấu:** Đề xuất cơ cấu phòng ban/chức danh (`org:structure_propose`), đề xuất quy chế ca kíp (`shift:policy_propose`), quản lý lịch nghỉ lễ và chính sách phép, nghiệm thu và khóa bảng công kỳ (`timesheet:lock_company`), xem dashboard nhân sự toàn công ty (`report:executive`).
   - *Ràng buộc SoD:* Cập nhật hồ sơ hành chính (`user:profile_update`) không được trực tiếp thay đổi mức lương đã duyệt, vai trò, quyền hạn hay scope. Không tham gia tính toán chi tiết và duyệt chi trả tiền lương.
4. **`ROLE_PAYROLL_OFFICER` (Chuyên viên Tiền lương & Phúc lợi - Maker / Checker):**
   - **Maker tính lương:** Tiếp nhận dữ liệu công đã khóa từ HR, hợp đồng lương và phụ cấp để tính toán chi tiết bảng lương tháng (`payroll:calculate`).
   - **Vận hành thanh toán:** Lập Lệnh chi ngân hàng (`disbursement:create`); chỉ được xuất file UNC phục vụ thanh toán sau khi lệnh chi đã được người có thẩm quyền ký duyệt. Theo dõi đối soát (`payroll:reconcile_paid`), lập phiếu điều chỉnh bổ sung (`payroll:adjustment_create`). Quyền lập lệnh không thay thế quyền duyệt chi.
   - **Checker kiểm tra:** Trưởng nhóm/Lead kế toán lương kiểm tra số liệu (`payroll:verify`), có quyền trả lại bảng lương yêu cầu tính toán lại (`payroll:reject`).
   - *Ràng buộc SoD:* Maker không tự kiểm tra (`payroll:verify`) và không tự phê duyệt bảng lương của chính mình lập.
5. **`ROLE_LINE_MANAGER` (Quản lý Đơn vị / Trưởng phòng ban / Trưởng bộ phận):**
   - **Quản lý bộ phận trực tiếp:** Xếp ca cho nhân viên, duyệt yêu cầu đổi ca, duyệt đơn nghỉ phép/OT/giải trình và xác nhận công cấp phòng ban (`timesheet:confirm_dept`) trong phạm vi được phân công (`SCOPE_DEPT_DIRECT` hoặc `SCOPE_UNIT_TREE`).
   - *Ràng buộc SoD:* Cấm tự duyệt đơn của chính mình. Không xem lương toàn công ty.
6. **`ROLE_EMPLOYEE` (Nhân viên / Cổng Tự Phục Vụ ESS):**
   - Tự chấm công Face ID + GPS, xem lịch ca, đề xuất đổi ca, cập nhật thông tin liên hệ sinh hoạt cá nhân, tự đổi STK nhận lương (có Freeze period), nộp và rút đơn, xem phiếu lương và thông tin ngân hàng của mình (`SCOPE_SELF`).
   - *Phân định sau thôi việc:* Nhân viên sau khi thôi việc (`employment_status = 'TERMINATED'`) chỉ được giữ quyền tra cứu có thời hạn (60 ngày) qua tài khoản giới hạn (`account_status = 'LIMITED_ACCESS'`). Toàn bộ quyền tác nghiệp (chấm công, nộp đơn, đổi ca) bị thu hồi ngay lập tức.
---

## II. PHẠM VI DỮ LIỆU & NGUYÊN TẮC GẮN SCOPE VỚI VAI TRÒ

### 1. Danh Mục Canonical Scope Duy Nhất

Mọi quyền hành động trong hệ thống bắt buộc phải liên kết với một trong 5 loại Scope chuẩn sau:

| Mã Scope Chuẩn | Ý Nghĩa Nghiệp Vụ & Ranh Giới Dữ Liệu | Đơn Vị Con Đi Kèm |
| :--- | :--- | :---: |
| **`SCOPE_SELF`** | Chỉ tác động trên dữ liệu thuộc về chính tài khoản người dùng (`user_id = auth.user_id`). Áp dụng cho mọi nhân sự nội bộ thuộc Tenant khi thực hiện quyền tự phục vụ (ESS). | Không |
| **`SCOPE_DEPT_DIRECT`** | Chỉ tác động nhân sự thuộc đúng phòng ban được bổ nhiệm quản lý trực tiếp (`department_id = target_id`). | **KHÔNG bao gồm phòng con** |
| **`SCOPE_UNIT_TREE`** | Tác động đơn vị được giao và toàn bộ cây phòng ban / đơn vị con trực thuộc cấp dưới. | **BAO GỒM toàn bộ cây con** |
| **`SCOPE_ASSIGNED_BRANCH`**| Tác động trong phạm vi chi nhánh được phân công phụ trách (`branch_id = target_id`). | Chỉ trong chi nhánh đó |
| **`SCOPE_TENANT`** | Tác động toàn bộ nhân sự, chi nhánh, phòng ban thuộc doanh nghiệp (`tenant_id`). | Toàn bộ doanh nghiệp |

---

### 2. Nguyên Tắc Đánh Giá Phân Quyền Kép (Dual Evaluation: Permission $\land$ Target Scope)

Hệ thống phân định rạch ròi giữa khả năng kỹ thuật của quyền và phạm vi được gán thực tế khi bổ nhiệm nhân sự:

$$\text{Được Thao Tác / Xem Dữ Liệu Chi Tiết} \iff \text{Có Quyền Phù Hợp (Permission)} \land \text{Target Scope Bao Phủ Đối Tượng Mục Tiêu}$$

* **Quy tắc bảo vệ dữ liệu nhạy cảm (STK ngân hàng, Lương hợp đồng):**
  * `user:read_bank_details` chỉ cho phép đọc thông tin ngân hàng. Mọi nhân sự được đọc của chính mình với `SCOPE_SELF`; muốn đọc của người khác phải có chính quyền này với scope bao phủ người đó. Nếu không có quyền phù hợp, STK bị che dạng `******1234`.
  * `contract:salary_read` chỉ cho phép đọc mức lương hợp đồng trong scope được cấp; mặc định dành cho HR, Kế toán tiền lương và Ban Giám Đốc trong phạm vi phụ trách.
  * Hai quyền độc lập: quyền đọc lương hợp đồng không cho phép đọc đầy đủ STK, và quyền đọc STK không cho phép đọc lương hợp đồng hay bảng lương tháng. Mỗi trường dữ liệu phải được kiểm tra bằng đúng permission và scope tương ứng.
* **Scope Mặc Định Được Gán Khi Bổ Nhiệm Vai Trò:**
  * **Mọi nhân sự Tenant (bao gồm cả Quản lý, HR, Kế toán, IT, Exec):** Mặc định gắn `SCOPE_SELF` cho nhóm quyền tự phục vụ cá nhân (ESS).
  * **Trưởng phòng trực tiếp (`ROLE_LINE_MANAGER`):** Mặc định gắn `SCOPE_DEPT_DIRECT` (chỉ quản lý phòng trực tiếp, **không mặc định có quyền trên phòng con**).
  * **Lãnh đạo Khối / Đơn vị con:** Được bổ nhiệm với `SCOPE_UNIT_TREE` (quản lý đơn vị được giao và toàn bộ cây con trực thuộc).
  * **Nhân sự (`ROLE_HR_OFFICER`) & Kế toán (`ROLE_PAYROLL_OFFICER`):** Được gắn `SCOPE_TENANT` (nếu phụ trách toàn công ty) hoặc `SCOPE_ASSIGNED_BRANCH` (nếu phân công theo chi nhánh cụ thể).
  * **Ban Giám Đốc (`ROLE_EXECUTIVE`):** Mặc định gắn `SCOPE_TENANT`.
  * **IT Admin (`ROLE_ADMIN`):** Gắn `SCOPE_TENANT` chỉ cho các quyền kỹ thuật hệ thống.
  * *Nguyên tắc bất biến:* **Không tự động suy đoán mở rộng scope theo chức danh.** Người dùng chỉ có quyền trên đúng target scope được cấp trong hồ sơ phân quyền.

---

## III. MA TRẬN PHÂN QUYỀN HẠT NHÂN CHI TIẾT (PERMISSION & AUTHORITY MATRIX)

> **Quy chuẩn mã:** Toàn bộ bảng sử dụng 100% mã Canonical đã định nghĩa:
> - **Scope:** `SCOPE_SELF`, `SCOPE_DEPT_DIRECT`, `SCOPE_UNIT_TREE`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_TENANT`.
> - **Vai trò:** `ROLE_EMPLOYEE`, `ROLE_LINE_MANAGER`, `ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE`, `ROLE_ADMIN`.

| Phân Hệ | Mã Quyền Chi Tiết | Scope Hợp Lệ | Vai Trò Mặc Định & Scope Gán | Điều Kiện Ràng Buộc & Điều Kiện Cấm |
| :--- | :--- | :--- | :--- | :--- |
| **Cổng ESS** | `user:read_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Đọc hồ sơ cá nhân của chính mình. |
| | `user:update_contact_own`| `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Chỉ được tự sửa SĐT, địa chỉ tạm trú, avatar cá nhân. |
| | `user:request_info_change`| `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Yêu cầu đổi CCCD/Email chính thức (cần HR duyệt qua `user:profile_update`). |
| | `user:update_bank_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Tự đổi STK nhận lương (có Freeze period trước ngày chốt lương). |
| | `face:register_first` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Tự chụp Face ID lần đầu khi Onboarding. |
| | `face:request_reregister`| `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Yêu cầu chụp lại Face ID (cần HR xác minh). |
| | `schedule:read_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Xem lịch ca làm việc của chính mình. |
| | `shift:swap_propose` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Đề xuất đổi ca cho đồng nghiệp khác. |
| | `shift:swap_accept` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Đồng nghiệp đồng ý/từ chối yêu cầu đổi ca. |
| | `attendance:checkin` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Chấm công Face ID + GPS (Chỉ khi ACTIVE hoặc PROBATION). |
| | `attendance:read_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Xem lịch sử chấm công cá nhân. |
| | `leave:submit_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Tự nộp đơn nghỉ phép/OT/giải trình quên chấm công. |
| | `leave:cancel_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Rút lại đơn khi cấp trên chưa phê duyệt. |
| | `leave:read_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Xem trạng thái các đơn của chính mình. |
| | `payroll:read_own` | `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`) | Xem phiếu lương cá nhân (kể cả sau thôi việc trong 60 ngày). |
| **Cơ Cấu** | `org:read` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER`, `ROLE_HR_OFFICER`, `ROLE_EXECUTIVE`, `ROLE_ADMIN` | Xem sơ đồ tổ chức trong scope được giao. |
| | `org:structure_propose`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Lập đề xuất cơ cấu phòng ban, vị trí công việc mới. |
| | `org:structure_approve`| `SCOPE_TENANT` | `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Phê duyệt ban hành cơ cấu tổ chức doanh nghiệp. |
| | `org:device_location_manage`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_ADMIN` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Cấu hình tọa độ GPS, bán kính Geofence, IP Wifi điểm danh. |
| **Ca Kíp** | `shift:read` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`), `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`), `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Xem danh mục ca làm việc áp dụng trong scope được giao để phân ca. Trưởng phòng đọc ca áp dụng cho phòng mình; không tự nâng scope. |
| | `shift:policy_propose`| `SCOPE_TENANT` | `ROLE_HR_OFFICER` (`SCOPE_TENANT`) | Soạn thảo quy chế ca làm việc mới của doanh nghiệp. |
| | `shift:policy_approve`| `SCOPE_TENANT` | `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Phê duyệt ban hành quy chế ca làm việc doanh nghiệp. |
| | `schedule:read` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER`, `ROLE_HR_OFFICER`, `ROLE_EXECUTIVE` | Xem lịch ca nhân sự trong scope được giao. |
| | `schedule:assign` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`), `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Xếp ca cho nhân viên trong scope được giao. |
| | `shift:swap_approve` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`), `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Duyệt đổi ca. `ROLE_HR_OFFICER` duyệt phạm vi toàn cty khi khuyết quản lý hoặc xử lý ngoại lệ. |
| **Nhân Sự** | `user:read_core` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER`, `ROLE_HR_OFFICER`, `ROLE_ADMIN`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE` | Xem danh sách nhân viên cơ bản (Mã, Tên, Phòng ban, Trạng thái). |
| | `user:read_bank_details`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_SELF` | Mọi nhân sự Tenant (`SCOPE_SELF`), `ROLE_PAYROLL_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`), `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Hiện đầy đủ STK & Ngân hàng khi permission VÀ scope bao phủ người được xem. `SCOPE_SELF` chỉ xem được của chính mình. Người khác bị masked `******1234`. |
| | `contract:salary_read` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE` | Xem mức lương thỏa thuận trong hợp đồng khi scope bao phủ người được xem. |
| | `contract:salary_propose`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Soạn thảo phiếu điều chỉnh mức lương hợp đồng. |
| | `salary:change_approve`| `SCOPE_TENANT` | `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Phê duyệt mức lương mới. Cấm tự duyệt tăng lương cho mình (trừ ngoại lệ chủ sở hữu có nghị quyết). |
| | `user:onboard` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Tiếp nhận hồ sơ và khởi tạo nhân sự mới. |
| | `user:profile_update` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Cập nhật hồ sơ hành chính, điều khoản phi tài chính hợp đồng; duyệt đổi CCCD/Email. CẤM sửa lương đã duyệt, cấm gán vai trò/scope. |
| | `user:lock` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`), `ROLE_ADMIN` (Kỹ thuật) | Tạm khóa hoặc Mở khóa tài khoản nhân sự (Lock / Unlock). |
| | `user:reset_pwd_tech` | `SCOPE_TENANT` | `ROLE_ADMIN` (`SCOPE_TENANT`), `ROLE_HR_OFFICER` (`SCOPE_TENANT`) | Khởi tạo lại mật khẩu ban đầu hỗ trợ người dùng. |
| | `face:verify_manage` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Xác minh và phê duyệt mẫu Face ID đăng ký lại. |
| **Bảng Công**| `attendance:read_scope`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER`, `ROLE_HR_OFFICER`, `ROLE_EXECUTIVE` | Xem dữ liệu chấm công hàng ngày trong scope. |
| | `attendance:approve_remote`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`), `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Duyệt công ngoài vị trí GPS (Cấm tự duyệt). `ROLE_HR_OFFICER` duyệt toàn cty khi khuyết quản lý. |
| | `timesheet:confirm_dept`| `SCOPE_DEPT_DIRECT`, `SCOPE_UNIT_TREE` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`) | Quản lý xác nhận công bộ phận trực tiếp của mình. |
| | `timesheet:reject_dept` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Trả lại bảng công yêu cầu bộ phận giải trình lại. |
| | `timesheet:lock_company`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Khóa công kỳ khi 100% phòng ban thuộc phạm vi kỳ công được phân công đã xác nhận. |
| | `timesheet:unlock` | `SCOPE_TENANT` | `ROLE_HR_OFFICER`, `ROLE_EXECUTIVE` | Mở lại bảng công đã khóa (Kích hoạt Cascading Invalidation). |
| **Đơn Từ** | `leave:read_scope` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER`, `ROLE_HR_OFFICER`, `ROLE_EXECUTIVE` | Xem danh sách đơn trong phạm vi quản lý. |
| | `leave:approve` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`), `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`), `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Phê duyệt đơn nghỉ phép (Quy tắc Cấm tự duyệt). |
| | `leave:approve_ot` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`), `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`), `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Phê duyệt làm thêm giờ OT (Quy tắc Cấm tự duyệt). |
| | `correction:approve` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`), `ROLE_HR_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Phê duyệt giải trình quên chấm công (Cấm tự duyệt). |
| | `approval:delegate` | `SCOPE_SELF` | `ROLE_LINE_MANAGER`, `ROLE_HR_OFFICER`, `ROLE_EXECUTIVE` | Thiết lập người ủy quyền: Chỉ trong quyền & scope mình sở hữu; Chỉ nhóm quyền vận hành thường nhật; Cấm ủy quyền tài chính/vai trò; Người nhận vẫn bị ràng buộc SoD. |
| | `holiday:manage` | `SCOPE_TENANT` | `ROLE_HR_OFFICER` (`SCOPE_TENANT`) | Quản lý lịch ngày nghỉ lễ quốc gia, nghỉ bù. |
| | `leave:policy_manage` | `SCOPE_TENANT` | `ROLE_HR_OFFICER` (`SCOPE_TENANT`), `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Quản lý chính sách phép năm, quy định loại đơn từ. |
| **Tiền Lương**| `timesheet:read_locked`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Đọc bảng công đã khóa làm căn cứ tính lương. |
| | `payroll:read_all` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE` | Đọc chi tiết bảng tính lương tháng trong scope. |
| | `payroll:calculate` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Maker tính toán bảng lương tháng. |
| | `payroll:verify` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER` (Lead / Kế toán trưởng), `ROLE_EXECUTIVE` | Checker kiểm tra số liệu bảng lương (Maker $\ne$ Checker). |
| | `payroll:reject` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER` (Checker / Lead), `ROLE_EXECUTIVE` | Quyền trả lại bảng lương: Checker trả về từ CALCULATED; Approver trả về từ VERIFIED. |
| | `payroll:approve` | `SCOPE_TENANT` | `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Approver duyệt bảng lương tháng (Bắt buộc từ VERIFIED). Được duyệt bảng lương tập thể có tên mình nếu mức lương cá nhân đã cố định theo hợp đồng và đã verify. |
| | `disbursement:create` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Lập Lệnh chi từ bảng lương đã duyệt. Chỉ xuất UNC phục vụ thanh toán sau khi chính lệnh chi đó đã được người có thẩm quyền ký duyệt; bản nháp không được dùng để thanh toán. Quyền lập lệnh không thay thế quyền duyệt chi. |
| | `disbursement:sign_approve`| `SCOPE_TENANT` | `ROLE_EXECUTIVE` (Theo ủy quyền TK & hạn mức) | Ký số Lệnh chi ngân hàng theo hạn mức giao dịch; xuất file UNC đã ký số. |
| | `payroll:reconcile_paid`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE` | Đối soát và xác nhận đã giải ngân xong từ ngân hàng. |
| | `payroll:adjustment_create`| `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH` | `ROLE_PAYROLL_OFFICER` (`SCOPE_TENANT` / `SCOPE_ASSIGNED_BRANCH`) | Tạo Đợt thanh toán bổ sung / Điều chỉnh hồi tố độc lập. |
| **Báo Cáo** | `report:department` | `SCOPE_DEPT_DIRECT`, `SCOPE_UNIT_TREE` | `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`) | Báo cáo chuyên cần cấp bộ phận quản lý. |
| | `report:branch` | `SCOPE_ASSIGNED_BRANCH` | Quản lý chi nhánh (`SCOPE_ASSIGNED_BRANCH`), `ROLE_HR_OFFICER` (`SCOPE_ASSIGNED_BRANCH`) | Báo cáo chuyên cần và nhân sự cấp chi nhánh. |
| | `report:executive` | `SCOPE_TENANT` | `ROLE_EXECUTIVE` (`SCOPE_TENANT`), `ROLE_HR_OFFICER` (`SCOPE_TENANT`) | Dashboard giám sát nhân sự & biến động toàn công ty (Ẩn với `ROLE_ADMIN`). |
| | `report:payroll_summary`| `SCOPE_TENANT` | `ROLE_PAYROLL_OFFICER` (`SCOPE_TENANT`), `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Báo cáo tổng hợp quỹ lương & chi phí nhân sự. |
| **Hệ Thống** | `system:config` | `SCOPE_TENANT` | `ROLE_ADMIN` (`SCOPE_TENANT`) | Cấu hình tham số kỹ thuật, camera, model AI. |
| | `role:assign_standard` | `SCOPE_TENANT` | `ROLE_ADMIN` (`SCOPE_TENANT`) | Cấp vai trò tiêu chuẩn (`ROLE_EMPLOYEE`, `ROLE_LINE_MANAGER`) căn cứ văn bản bổ nhiệm; cấm tự gán bản thân làm quản lý. |
| | `role:assign_privileged_propose`| `SCOPE_TENANT` | `ROLE_HR_OFFICER`, `ROLE_ADMIN` (`SCOPE_TENANT`) | Lập đề xuất cấp vai trò đặc quyền/mở rộng scope. |
| | `role:assign_privileged_approve`| `SCOPE_TENANT` | `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Phê duyệt cấp vai trò đặc quyền. Cấm tự duyệt (`approver_id \ne beneficiary_id`); quyền cấp không vượt quá nội dung đã duyệt. |
| | `audit:read_tenant` | `SCOPE_TENANT`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_UNIT_TREE`, `SCOPE_DEPT_DIRECT` | `ROLE_ADMIN` (`SCOPE_TENANT`), `ROLE_EXECUTIVE` (`SCOPE_TENANT`), `ROLE_LINE_MANAGER` (`SCOPE_DEPT_DIRECT` / `SCOPE_UNIT_TREE`) | Đọc nhật ký kiểm toán (theo Scope và Field Masking). |
| | `bank:config_propose` | `SCOPE_TENANT` | `ROLE_ADMIN` (`SCOPE_TENANT`), `ROLE_PAYROLL_OFFICER` (`SCOPE_TENANT`) | Đề xuất cấu hình tài khoản trích nợ / API Key ngân hàng. |
| | `bank:config_approve` | `SCOPE_TENANT` | `ROLE_EXECUTIVE` (`SCOPE_TENANT`) | Phê duyệt cấu hình trích nợ (Nguyên tắc 4 mắt). |
---

## IV. QUY TẮC NGHIỆP VỤ BẤT BIẾN (INVARIANT BUSINESS RULES)

### 1. Phân Tách Trách Nhiệm Tiền Lương (Maker - Checker - Approver & Quyền Trả Về)
* **Maker $\ne$ Checker:** Kế toán lập bảng lương (`payroll:calculate`) không được tự kiểm tra số liệu mình lập (`payroll:verify`).
* **Maker $\ne$ Approver:** Người lập bảng lương không được tự phê duyệt bảng lương (`payroll:approve`).
* **Bắt buộc tuần tự:** Bảng lương chỉ được chuyển sang `APPROVED` từ trạng thái `VERIFIED`; cấm bỏ qua bước kiểm tra.
* **Quyền trả lại bảng lương (`payroll:reject`):**
  * Tại bước kiểm tra (Verification): Checker (`ROLE_PAYROLL_OFFICER` Lead) khi phát hiện sai số có quyền trả về từ `CALCULATED` về `DRAFT` kèm ghi chú giải trình để Maker tính lại.
  * Tại bước phê duyệt (Approval): Approver (`ROLE_EXECUTIVE`) khi phát hiện sai sót có quyền trả về từ `VERIFIED` về `CALCULATED` hoặc `DRAFT`.
* Việc Checker và Approver có bắt buộc khác nhau hay không là do chính sách doanh nghiệp cấu hình (Configurable Policy).

### 2. Thẩm Quyền Ký Chi Ngân Hàng & Hạn Mức Giao Dịch
* Thẩm quyền Ký Lệnh Chi (`disbursement:sign_approve`) được quản trị theo **Danh Sách Người Ký Hợp Lệ (Authorized Signers Matrix)** gắn với từng Tài khoản Ngân hàng nguồn:
  * Người ký phải có ủy quyền hợp lệ gắn với tài khoản nguồn.
  * Đơn hàng có tổng giá trị $\le$ Hạn mức giao dịch (Transaction Limit) được giao. Nếu vượt hạn mức, bắt buộc leo thang lên cấp thẩm quyền cao hơn.

### 3. Quy Tắc Người Hưởng Lợi, Phân Biệt Duyệt Lương Cá Nhân vs Bảng Lương Tập Thể, và Giới Hạn Ngoại Lệ Chủ Sở Hữu
* **Quy tắc Người Hưởng Lợi:**
  $$\text{Nếu } \text{approver\_id} === \text{beneficiary\_id} \implies \text{Từ chối 403 Forbidden (Cấm tự duyệt)}$$
  $$\text{Nếu Người Duyệt là cấp dưới của Người Hưởng Lợi theo sơ đồ báo cáo} \implies \text{Từ chối 403 Forbidden (Cấm duyệt ngược cấp)}$$
* **Phân biệt Duyệt Lương Cá Nhân vs Bảng Lương Tập Thể:**
  * **Duyệt điều chỉnh mức lương hợp đồng cá nhân (`salary:change_approve`):** Áp dụng quy tắc Cấm tự duyệt tuyệt đối. Ban Giám Đốc làm thuê không được tự ký tăng lương cho mình (bắt buộc HĐQT hoặc Chủ tịch công ty ký).
  * **Duyệt Bảng lương tháng tập thể (`payroll:approve`):** Ban Giám Đốc (`ROLE_EXECUTIVE`) **ĐƯỢC PHÉP phê duyệt bảng lương tập thể của công ty có chứa dòng lương của mình**, VỚI ĐIỀU KIỆN: Dòng lương của cá nhân đó khớp đúng với mức lương hợp đồng đã được phê duyệt trước đó và Bảng lương đã được Checker kiểm tra (`VERIFIED`). Đây không cấu thành hành vi tự duyệt tăng quyền lợi cá nhân.
* **Giới Hạn Nghiêm Ngặt của Ngoại Lệ Chủ Sở Hữu (`OWNER_RESOLUTION_LOGGED`):**
  * **Đối tượng:** Chỉ Chủ sở hữu duy nhất / Chủ tịch công ty giữ vai trò điều hành cao nhất (`ROLE_EXECUTIVE`) có tên trong Giấy chứng nhận đăng ký doanh nghiệp hoặc Điều lệ công ty đã được xác thực trong hồ sơ pháp lý của Tenant.
  * **Thẩm quyền sau khi ghi nhận Nghị quyết/Quyết định hợp lệ:** Được phép phê duyệt quyết định điều chỉnh mức lương hợp đồng của chính mình (`salary:change_approve`) và ký lệnh chi (`disbursement:sign_approve`).
  * **Ranh giới bất biến KHÔNG ĐƯỢC MIỄN TRỪ:** Ngoại lệ chủ sở hữu **chỉ miễn điều kiện người hưởng lợi (Anti-Beneficiary)**; tuyệt đối **KHÔNG ĐƯỢC MIỄN TRỪ**:
    1. Maker khác Checker/Approver (bảng lương vẫn phải do Kế toán lập).
    2. Điều kiện bảng lương bắt buộc phải qua bước kiểm tra (`VERIFIED`).
    3. Thẩm quyền ký trên tài khoản nguồn và hạn mức giao dịch ngân hàng.

### 4. Quy Trình Cấp Vai Trò & Giới Hạn Bổ Nhiệm Quản Lý
* IT Admin cấp vai trò tiêu chuẩn (`role:assign_standard`) bắt buộc căn cứ trên Quyết định bổ nhiệm nhân sự hợp lệ.
* **Cấm tự bổ nhiệm (Anti-Self-Assignment):** IT Admin không được tự gán cho chính mình vai trò quản lý đơn vị (`ROLE_LINE_MANAGER`) hoặc tự thay đổi đơn vị phụ trách của bản thân.
* Cấp các vai trò đặc quyền (`ROLE_ADMIN`, `ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE`) hoặc mở rộng Scope lên `SCOPE_TENANT`/`SCOPE_UNIT_TREE` bắt buộc phải qua 2 bước:
  1. **Đề xuất:** `role:assign_privileged_propose` (HR Lead hoặc IT Admin lập phiếu, xác định rõ danh sách quyền và target scope).
  2. **Phê duyệt:** `role:assign_privileged_approve` (Bắt buộc Ban Giám Đốc phê duyệt).
* **Ràng buộc:** Cấm tự phê duyệt (`approver_id \ne beneficiary_id`). Quyền và Scope được kích hoạt thực tế bắt buộc phải khớp chính xác 100% với nội dung đã duyệt, không được vượt quá.

### 5. Giới Hạn Nghiệp Vụ của Ủy Quyền Phê Duyệt (`approval:delegate`)
* **Nguyên tắc tương xứng:** Người ủy quyền chỉ được ủy quyền các quyền và phạm vi dữ liệu (scope) mà bản thân đang thực sự sở hữu hợp lệ.
* **Phạm vi nhóm quyền cho phép ủy quyền:** Chỉ áp dụng cho các quyền tác nghiệp vận hành thường nhật (`shift:swap_approve`, `leave:approve`, `leave:approve_ot`, `correction:approve`, `timesheet:confirm_dept`).
* **Cấm tuyệt đối ủy quyền:** Cấm ủy quyền các quyền tài chính, phê duyệt tiền lương (`payroll:approve`), ký lệnh chi ngân hàng (`disbursement:sign_approve`), cấp vai trò (`role:assign_*`) hoặc thay đổi mức lương hợp đồng (`salary:change_approve`).
* **Kế thừa ràng buộc:** Người nhận ủy quyền (Delegatee) vẫn bị ràng buộc 100% bởi quy tắc Cấm tự duyệt (không được duyệt đơn của chính mình) và Phân tách trách nhiệm (SoD).

---

## V. ĐIỀU KIỆN ÁNH XẠ GIAO DIỆN MENU UI (PERMISSION-DRIVEN UI CONTRACT)

1. **Menu Quản trị Doanh nghiệp:**
   * `/admin/dashboard`:
     * Hiển thị Dashboard điều hành khi có `report:executive` (Exec, HR).
     * Hiển thị Dashboard chi nhánh khi có `report:branch` (Branch Manager).
     * Hiển thị Dashboard bộ phận khi có `report:department` (Line Manager).
     * IT Admin không được cấp mặc định quyền dashboard nhân sự. Người chỉ có quyền kỹ thuật được điều hướng tới `/admin/metadata` khi có `system:config`.
   * `/admin/branches` & `/admin/departments`: Hiển thị khi có `org:structure_propose` HOẶC `org:structure_approve` HOẶC `org:device_location_manage`.
   * `/admin/shifts`: Hiển thị khi có `shift:policy_propose` HOẶC `shift:policy_approve` HOẶC `shift:read`.
   * `/admin/schedules`: Hiển thị khi có `schedule:assign` HOẶC `schedule:read`.
   * `/admin/users`: Hiển thị khi có `user:read_core`.
     * Nút "+ Thêm mới" chỉ hiện khi có `user:onboard`.
     * Cột Lương hợp đồng chỉ hiện khi có `contract:salary_read` VÀ scope bao phủ nhân viên đó.
     * Cột STK ngân hàng hiển thị đầy đủ khi có `user:read_bank_details` VÀ scope bao phủ nhân viên đó; trường hợp chỉ có `SCOPE_SELF` thì chỉ hiện đầy đủ cho chính mình, các dòng nhân sự khác bị che masked `******1234`.
   * `/admin/leaves`: Hiển thị khi có ít nhất một quyền: `leave:read_scope`, `leave:approve`, `leave:approve_ot`, `correction:approve`. Người chỉ được giao hoặc ủy quyền duyệt được đọc nội dung các đơn đúng loại và đúng scope cần xử lý; không mặc định được đọc toàn bộ danh sách đơn. Mỗi tab và nút duyệt kiểm tra quyền tương ứng; nút duyệt bị ẩn/disable nếu `applicant_id === current_user_id`.
   * `/admin/leaves/policies`: Hiển thị trang quản lý chính sách phép & ngày lễ khi có `leave:policy_manage` HOẶC `holiday:manage` (HR truy cập trực tiếp).
   * `/admin/payroll`: **Chỉ hiển thị khi sở hữu ít nhất một quyền quản trị cụ thể (loại trừ tuyệt đối `payroll:read_own`)**:
     * `payroll:calculate` (Maker tính lương).
     * `payroll:verify` (Checker kiểm tra số liệu).
     * `payroll:approve` (Approver duyệt bảng lương).
     * `payroll:read_all` (Xem toàn bộ bảng lương).
     * `disbursement:create` (Lập lệnh chi; chỉ xuất UNC phục vụ thanh toán khi lệnh đã được ký duyệt).
     * `disbursement:sign_approve` (Ký duyệt lệnh chi kiêm xuất UNC đã ký).
     * `payroll:reconcile_paid` (Đối soát giải ngân).
     * `payroll:adjustment_create` (Tạo đợt bổ sung).
   * `/admin/audit-logs`: Hiển thị khi có `audit:read_tenant`.
   * `/admin/metadata`: Hiển thị khi có `system:config` HOẶC `role:assign_standard` HOẶC `role:assign_privileged_propose` HOẶC `role:assign_privileged_approve`.
2. **Cổng Tự Phục Vụ Cá Nhân (ESS):**
   * `/employee/dashboard`, `/employee/attendance`, `/employee/leaves`: Hiển thị cho nhân viên đang làm việc (`ACTIVE`/`PROBATION`).
   * `/employee/payslips`: Hiển thị phiếu lương cá nhân cho nhân viên (dựa trên `payroll:read_own`), bao gồm cả nhân viên đã thôi việc trong thời hạn 60 ngày. Mọi nhân viên xem đầy đủ thông tin tài khoản ngân hàng của chính mình qua `user:read_bank_details` với `SCOPE_SELF`.
