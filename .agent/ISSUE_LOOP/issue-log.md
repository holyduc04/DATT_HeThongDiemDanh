# Issue Log

## IL-054 — Ký lệnh chi bằng khóa tạm và mất chứng cứ khi thử lại

- Status: Investigating
- Severity: High
- Module: core-backend / disbursement / audit
- Tags: `disbursement`, `signature`, `retry`, `audit`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Khi thiếu khóa ký đã cấu hình, service tự sinh cặp RSA tạm nhưng không giữ public key; chữ ký của lệnh chi không kiểm chứng lại được. Thử lại order FAILED ghi đè mã lệnh, chữ ký và tham chiếu ngân hàng cũ, làm mất chứng cứ lần thất bại.

### Resolution / Prevention
- Chặn ký nếu không có khóa cấu hình; lưu snapshot bất biến của attempt trước khi reset order để thử lại. Bất kỳ nhánh ký/thử lại nào cũng phải giữ đủ khóa xác minh, kết quả ngân hàng và chuỗi audit.

### Verification
- Service chặn ký khi thiếu khóa tổ chức và xác minh chữ ký với public key trước SIGNED; V40 lưu lịch sử attempt trước khi reset. Backend compile và OpenAPI generator thành công. Chưa áp V40 hoặc xác minh khóa/ngân hàng thật, giữ Investigating.

## IL-053 — Lệnh chi thất bại không có đường thử lại

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / disbursement
- Tags: `disbursement`, `retry`, `payment-obligation`, `ui`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- V39 giới hạn một order/revision, nhưng khi đối soát thất bại order thành FAILED còn nghĩa vụ vẫn RESERVED; create chỉ nhận PENDING. Revision không thể tạo lệnh mới và không có đường thử lại trên UI.

### Resolution / Prevention
- Cung cấp thao tác thử lại có kiểm quyền, trạng thái và audit trên cùng revision/order; đồng bộ trạng thái nghĩa vụ, tránh tạo khoản chi trùng. Rà đường lỗi sau khi thêm UNIQUE vào một workflow đã có nhánh FAILED.

### Verification
- Retry trên cùng order kiểm FAILED, mã giao dịch, revision APPROVED, nghĩa vụ RESERVED và tổng tiền; V40 lưu chứng cứ. Backend compile và OpenAPI generator thành công. Chưa áp V40 hoặc kiểm ngân hàng/MySQL runtime, giữ Investigating.

## IL-052 — Scope hẹp có thể xem metadata và tạo revision lương toàn công ty

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / RBAC
- Tags: `payroll`, `scope`, `metadata`, `calculate`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Endpoint period/revisions trả metadata revision toàn kỳ cho grant có scope hẹp. Endpoint calculate chỉ kiểm authority, vẫn tính toàn bộ nhân viên trong kỳ và trả tổng revision.

### Resolution / Prevention
- Kiểm tra full scope trên tất cả dòng công của kỳ trước khi tính hoặc trả metadata revision toàn công ty; chỉ trả DTO giới hạn nếu có trường hợp chỉ đọc một phần. Rà cả metadata, không chỉ dữ liệu dòng chi tiết, khi thêm grant tách lẻ.

### Verification
- Period/revisions chỉ trả run và revision khi một grant bao phủ toàn bộ dòng lương; calculate kiểm scope tất cả dòng công trước khi tạo revision. Backend compile và OpenAPI generator thành công. Chưa thử grant scope hẹp tại runtime, giữ Investigating.

## IL-051 — Ngày cutover lương mới nằm giữa tháng nhưng báo cáo chặn cả tháng

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / reporting
- Tags: `payroll`, `cutover`, `migration`, `report`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- V35 chỉ ghi nhận vị trí hiện tại từ `CURRENT_DATE`, trong khi bản đầu báo cáo từ 10/2026 chỉ đọc revision mới; tháng áp migration không có lịch sử vị trí đầu tháng đáng tin. Dời cứng sang 11/2026 vẫn sai nếu MySQL áp migration sau tháng 10.

### Resolution / Prevention
- Ghi mốc cutover động bằng đầu tháng tiếp theo ngày migration thực tế; đồng bộ giới hạn tính lại và nguồn báo cáo theo cùng mốc. Trước khi thay nguồn báo cáo, đối chiếu thời điểm bắt đầu của từng dữ liệu migration.

### Verification
- V35 lưu `payroll_revision_cutover`, PayrollWorkflowService và ReportService cùng đọc mốc động; backend compile và OpenAPI generator thành công. Chưa áp V35 trên MySQL/runtime, giữ Investigating.

## IL-050 — Maker có thể tự phê duyệt bảng lương sau Checker

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / authorization
- Tags: `payroll`, `sod`, `approval`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- `PayrollWorkflowService.approvePayroll` chỉ kiểm revision đã `VERIFIED`, chưa chặn người lập bảng lương dùng quyền Approver để tự duyệt; trái với ma trận SoD tại `docs/presentation/rbac-presentation-matrix.md`.

### Resolution / Prevention
- Kiểm tra danh tính Maker khi duyệt và áp profile SoD có hiệu lực cho các vai trò phê duyệt. Khi thêm nhánh workflow tài chính, đối chiếu cả quyền cấp và quan hệ người tham gia giữa các bước.

### Verification
- Backend đã chặn Maker tự phê duyệt revision; `mvn -q -DskipTests compile` thành công. Chưa xác minh tài khoản nhiều grant tại runtime, giữ Investigating.

## IL-049 — Thay màn bảng lương làm mất lối vào tạm ứng và chi trả

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / payroll
- Tags: `payroll`, `advance`, `disbursement`, `permission`, `ui`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Route `/admin/payroll` đổi sang workflow mới nhưng thao tác tạm ứng và lệnh chi ở màn cũ không còn lối vào, dù hệ thống vẫn có grant và API tương ứng; bảng lương mới cũng chưa khấu trừ tạm ứng đã duyệt.

### Resolution / Prevention
- Nối lại UI tạm ứng, chi trả qua các route và grant phù hợp; đưa tạm ứng đã duyệt vào dòng lương trước khi tạo lệnh chi. Khi thay trang nghiệp vụ, đối chiếu toàn bộ action và permission của trang cũ với map route mới.

### Verification
- V39 lưu `advance_amount` theo revision và ràng buộc một order/revision; backend compile, OpenAPI generator và frontend build thành công. Chưa áp V39 trên MySQL hay kiểm thao tác giao diện runtime, giữ Investigating.

## IL-048 — ID căn cứ tính lương chưa được ràng buộc khóa ngoại

- Status: Investigating
- Severity: Medium
- Module: core-backend / database
- Tags: `payroll`, `migration`, `referential-integrity`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- V35 và V37 ghi ID quyết định lương, phụ cấp, phân công và quy tắc vào dòng lương nhưng chưa khai báo FK; dữ liệu có thể trỏ tới bản ghi nguồn không tồn tại.

### Resolution / Prevention
- Bổ sung FK và CHECK trước khi áp V35–V38 lên MySQL; mọi cột được dùng làm chứng cứ tính lương phải có ràng buộc cơ sở dữ liệu hoặc lý do ngoại lệ rõ ràng.

### Verification
- V35/V37/V38 đã thêm FK/CHECK cho các nguồn lương; backend compile và OpenAPI generator thành công. Chưa áp migration trên MySQL, giữ Investigating.

## IL-047 — Quyền thao tác lương không khớp dữ liệu và nút trên UI

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / RBAC
- Tags: `payroll`, `permission`, `scope`, `ui`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 3
- Owner/agent: Codex

### Symptom / Root cause
- Grant riêng đề xuất/duyệt lương hoặc quản lý BH mở trang chế độ nhưng bộ chọn nhân viên chỉ gọi API `user:read`; nút trả bảng lương kiểm `payroll:reject` trong khi API cần `payroll:verify` hoặc `payroll:approve`. Bảng lương lấy tên qua một trang nhân viên bị giới hạn 100 người.
- Tái diễn khi bổ sung lệnh chi: route `/admin/payroll` và API metadata kỳ lương chỉ nhận `payroll:read_all`, khiến tài khoản chỉ có `payroll:calculate`, `payroll:verify` hoặc `payroll:approve` không vào được workflow.
- Tái diễn trong review cuối: UI chi tiết khoản chi chỉ hiện với `payroll:read_all` dù API cho grant `disbursement:create`, `disbursement:sign_approve`, `payroll:export_unc` và `payroll:reconcile_paid`; xem IL-053 cho nhánh thất bại.
- Tái diễn ở bộ chọn nhân viên dùng union nhiều grant: tài khoản có các scope khác nhau có thể chọn người nằm ngoài scope của action cụ thể và chỉ bị từ chối sau khi gửi form.

### Resolution / Prevention
- Cung cấp selector theo chính phạm vi grant nghiệp vụ, trả tên trên dòng lương theo quyền đọc lương; mỗi nút dùng đúng quyền mà endpoint yêu cầu. Đối chiếu menu → route → action → API cả với grant tách lẻ.
- Prevention bổ sung: với mỗi action grant, kiểm tra có đường đi từ sidebar đến metadata và dòng chi tiết cần thiết; không mặc định grant đọc tổng hợp đi kèm grant thao tác.
- Prevention bổ sung: bảng permission phải so cả điều kiện render từng cột/bảng chi tiết với danh sách grant của GET tương ứng.
- Prevention bổ sung: selector và trạng thái nút phải được tính theo grant của thao tác sắp thực hiện, không dựa trên hợp phạm vi của mọi grant trong trang.

### Verification
- Selector, dòng lương và các action đã nối theo grant; route/period metadata mở cho calculate/verify/approve. Frontend build và backend compile thành công; chưa nhập vai từng grant tại runtime, giữ Investigating.

### History
- 2026-10-24: tái diễn trong task bổ sung tạm ứng/chi trả và chốt workflow lương; đã yêu cầu đồng bộ grant route và API metadata.
- 2026-10-24: tái diễn trong review cuối của giao diện lệnh chi khi bảng chi tiết còn bị ràng buộc sai grant.
- 2026-10-24: tái diễn khi review selector nhân viên dùng cho nhiều thao tác có scope khác nhau.

## IL-046 — Khoản BH phải nộp bị che khi vượt lương phát sinh

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / insurance
- Tags: `payroll`, `insurance`, `reconciliation`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- `PayrollWorkflowService` ép thực nhận âm thành 0 nhưng vẫn ghi toàn bộ BH người lao động là đã khấu trừ; trường hợp lương phát sinh thấp hơn BH tháng làm mất khoản cần thu/đối soát.

### Resolution / Prevention
- Chặn tính lương khi thiếu mô hình xử lý khoản chênh, hoặc lưu nghĩa vụ còn lại riêng; không âm thầm điều chỉnh số thực nhận.

### Verification
- Payroll từ chối revision có net âm thay vì ghi 0; backend compile thành công. Chưa kiểm dữ liệu MySQL/runtime, giữ Investigating.

## IL-045 — Ca ngày nghỉ/lễ được tính như ngày thường

- Status: Investigating
- Severity: High
- Module: core-backend / timesheet / payroll
- Tags: `holiday`, `rest-day`, `overtime`, `payroll`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Ngày nghỉ/lễ bị loại khỏi mẫu số công chuẩn nhưng dòng ca ngày đó vẫn có giờ trả lương; khi không ghi OT, payroll cộng thêm một ngày theo đơn giá thường dù chưa có chính sách ngày nghỉ/lễ.

### Resolution / Prevention
- Chặn chụp công/tính lương ca ngày nghỉ/lễ khi chưa có chính sách đơn giá đã phê duyệt; ngày loại khỏi mẫu số phải được phân loại rõ trước khi cộng tiền.

### Verification
- Daily snapshot chặn ca/chấm công ngày nghỉ/lễ khi thiếu chính sách; backend compile thành công. Chưa kiểm dữ liệu MySQL/runtime, giữ Investigating.

## IL-044 — Workflow lương thiếu schema request trong OpenAPI

- Status: Investigating
- Severity: Medium
- Module: core-backend / frontend / OpenAPI
- Tags: `openapi`, `payroll`, `contract`, `frontend`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Frontend không thể nối thao tác tính lương và từ chối revision theo nguồn contract vì request của API là `Map` không mô tả cấu trúc trường trong OpenAPI.

### Root cause / Resolution
- Controller dùng request generic thay vì DTO có kiểu. Đổi sang `CalculatePayrollRequest` và `RejectPayrollRequest`, tạo lại OpenAPI từ backend và nối UI theo schema generated.

### Prevention
- Endpoint workflow mới phải có request/response typed; kiểm tra schema generated trước khi nối action trong frontend.

### Verification
- Backend compile và OpenAPI generated có DTO `CalculatePayrollRequest`/`RejectPayrollRequest`; frontend đã nối nút tính lương và `npm.cmd run build` thành công. Chưa xác minh API runtime, giữ Investigating.

## IL-043 — Bảng công tháng tự gán 176 giờ thay vì lấy chứng từ theo ngày

- Status: Investigating
- Severity: Critical
- Module: core-backend / timesheet / payroll
- Tags: `timesheet`, `attendance`, `leave`, `payroll`, `daily-snapshot`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 1
- Owner/agent: Codex

### Symptom
- Bản chụp bảng công ghi giờ chuẩn và giờ thực tế 176 cho mọi nhân viên, nên người mới vào giữa tháng, vắng mặt hoặc có đơn nghỉ vẫn có thể được tính đủ lương tháng.

### Root cause
- `TimesheetService.snapshotTimesheetLines` dùng hằng số 176 giờ và không tổng hợp lịch ca, chấm công, đơn nghỉ đã duyệt theo từng ngày.
- `AttendanceService` trừ mặc định 60 phút cho ca từ 4 giờ dù ca có thể không cấu hình giờ nghỉ, làm sai số giờ thực tế so với giờ ca.
- Trong task thay snapshot theo ngày, `DailyTimesheetSnapshotService` chỉ gom nhân viên từ lương/lịch/chấm công/đơn nghỉ, bỏ sót người đang làm việc mà thiếu tất cả nguồn trên.

### Resolution / workaround
- V36 và `DailyTimesheetSnapshotService` lưu dòng công theo ngày với chứng từ lịch ca/chấm công/đơn nghỉ; bảng công tháng tổng hợp từ các dòng này. Thiếu hoặc xung đột nguồn thì chặn khóa công và tính lương.
- Dùng thời lượng nghỉ của chính ca khi tính công; mở loại đơn nghỉ không lương để xác định số ngày nghỉ không hưởng lương cho bảo hiểm.

### Prevention
- Không tạo giờ công cố định thay dữ liệu nguồn. Mọi dòng lương phải truy được ngày công, chính sách có hiệu lực và phiên bản bảng công đã khóa.
- Đối chiếu cách tính giờ nghỉ của ca ở Attendance và Timesheet khi sửa một trong hai luồng.
- Tập ứng viên khóa công phải bắt đầu từ hồ sơ việc làm giao kỳ; review case nhân viên mới chưa có lịch/lương và xác nhận hệ thống báo thiếu nguồn.

### Verification
- `mvn.cmd -q -DskipTests compile` và `git diff --check` thành công sau V36; chưa áp V36 lên MySQL, chạy test, xác minh dữ liệu vận hành hoặc review độc lập cuối.

### History
- 2026-10-24: phát hiện khi tích hợp lương theo quyết định có hiệu lực và ngày công thực tế.
- 2026-10-24: tái diễn trong task daily snapshot do tập ứng viên không bao gồm hồ sơ việc làm đang hiệu lực; bổ sung kiểm tra fail-closed cho người thiếu lịch/chứng từ.

## IL-042 — Lương và chế độ bị nhập tùy ý khi tạo/sửa nhân viên

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / payroll
- Tags: `onboarding`, `salary`, `allowance`, `insurance`, `payroll-policy`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Form thêm/sửa nhân viên cho nhập lương, phụ cấp và lương đóng BHXH; báo cáo lương dùng 10,5% và lương mặc định 10 triệu không theo quyết định có hiệu lực.

### Root cause
- Verified root cause: `AdminController` lưu các trường tài chính trực tiếp trên `users`; `ReportService` đọc lại và tính bảo hiểm từ hằng số; `PayrollWorkflowService` dự phòng từ `users.base_salary` khi thiếu phiên bản lương.

### Resolution / workaround
- Tách tài khoản khỏi lương và chế độ, thêm V35 cho phụ cấp chức danh, quy tắc BH, lương tối thiểu vùng theo chi nhánh và hồ sơ tham gia; chỉ tính từ quyết định và chính sách có ngày hiệu lực, duyệt và nguồn tham chiếu. Các giá trị legacy giữ để đối chiếu, không tự chuyển thành quyết định đã duyệt.

### Prevention
- Khi thêm trường tài chính, không nhận trên API tạo/sửa tài khoản; phải có workflow phê duyệt và bản ghi hiệu lực. Chặn tính lương nếu thiếu nguồn chính sách, không fallback sang giá trị mặc định.

### Verification
- Compile backend và OpenAPI generator trên H2 cô lập đã chạy; chưa áp V35 lên MySQL, chưa xác minh đầy đủ điều kiện tham gia BH theo từng loại hợp đồng và biến động giữa kỳ, giữ Investigating.
- Kỳ lương trước cutover chưa khóa không được tái tính bằng chính sách V35 vì phân công chỉ có lịch sử từ ngày migration; cần báo không đủ chứng cứ thay vì suy diễn.

### History
- 2026-10-24: ghi nhận và triển khai bước tách nguồn lương/chế độ; chờ review độc lập và xác minh dữ liệu vận hành.

## IL-039 — Check constraint chức danh không nhận role HR/Payroll hiện hành

- Status: Open
- Severity: Medium
- Module: core-backend / database
- Tags: `rbac`, `job-title`, `schema-check`, `demo-account`
- First seen: 2026-10-21
- Last seen: 2026-10-21
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- `job_titles.chk_job_title_role` chỉ nhận `ROLE_HR_PAYROLL` và các mã cũ, không nhận `ROLE_HR_OFFICER` hoặc `ROLE_PAYROLL_OFFICER`; cập nhật `default_role` theo role thực của bộ demo bị từ chối với MySQL 3819.

### Reproduction
- Truy vấn `SHOW CREATE TABLE job_titles` trên database V30; transaction dọn dữ liệu đầu tiên bị rollback khi thử cập nhật `default_role`.

### Root cause
- Verified root cause: constraint từ V4/V6 không được mở rộng khi V19/V20 bổ sung hai role chuẩn. `default_role` là metadata chức danh, không phải nguồn phân quyền runtime.

### Resolution / workaround
- Giữ nguyên mã legacy trong chức danh 64/65/66; role và grant thực tế của bảy tài khoản demo đã được chuẩn hóa độc lập trong `user_roles`/`permission_grants`.

### Prevention
- Migration RBAC thêm role mới phải cập nhật check constraint của mọi cột metadata chứa role; kiểm tra nhập vai trò mới vào chức danh trên bản sao schema trước khi áp.

### Verification
- `SHOW CREATE TABLE job_titles` ngày 2026-10-21 xác nhận thiếu hai mã role; transaction đầu rollback nguyên vẹn; transaction dọn lại thành công khi không đổi ba giá trị metadata này.

### History
- 2026-10-21: phát hiện khi chuẩn hóa bộ tài khoản demo.


## IL-038 — Tài khoản kế toán trưởng nhận role Executive thay vì Payroll Officer

- Status: Resolved (local database)
- Severity: High
- Module: database / core-backend / RBAC
- Tags: `rbac`, `role-assignment`, `demo-account`, `payroll`, `sod`
- First seen: 2026-10-21
- Last seen: 2026-10-21
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Database local trong container `attendance-db` gán `chief.accountant@demo.local` vào `ROLE_EXECUTIVE` trong `user_roles`, trong khi `users.role` vẫn là `ROLE_HR_PAYROLL`; tài khoản có 54 grant ACTIVE giống nhóm Executive. Không có tài khoản nào được gán `ROLE_HR_OFFICER`.

### Reproduction
- Truy vấn đọc `users`, `user_roles`, `system_roles` và `permission_grants` sau khi khởi động riêng container `attendance-db`.

### Root cause
- Verified root cause: `scripts/seed_rich_enterprise_data.py` gán cứng `(user_id=11, role_id=2)` với chú thích "checker / executive scope". Role ID 2 thực tế là `ROLE_EXECUTIVE`; V28 materialize quyền từ assignment này thành grant.

### Resolution / workaround
- Sau backup, gỡ authority source/grant Executive và gán `ROLE_PAYROLL_OFFICER` cho tài khoản kế toán trưởng trên DB local; đồng thời thêm `ROLE_HR_OFFICER` cho tài khoản nhân sự demo. Bỏ hai câu gán role bằng ID cứng khỏi script seed dữ liệu lớn và yêu cầu cờ opt-in trước khi chạy script.

### Prevention
- Sau khi seed hoặc migration RBAC, đối chiếu role assignment và grant của tài khoản đại diện với ma trận SoD; kiểm tra âm rằng Checker không có quyền Executive.

### Verification
- Truy vấn đọc ngày 2026-10-21: `chief.accountant@demo.local` có `users.role=ROLE_HR_PAYROLL`, `user_roles=ROLE_EXECUTIVE`, 54 grant ACTIVE; `cb.specialist@demo.local` có `user_roles=ROLE_PAYROLL_OFFICER`, 40 grant ACTIVE. Không có assignment `ROLE_HR_OFFICER`.
- Sau cleanup: Checker có đúng một `ROLE_PAYROLL_OFFICER`, 40 grant ACTIVE, không có `report:executive`; HR có đúng một `ROLE_HR_OFFICER`, 63 grant ACTIVE. Cả bảy tài khoản vẫn `ACTIVE` và hash mật khẩu demo khớp.

### History
- 2026-10-21: phát hiện khi kiểm tra tài khoản demo trực tiếp trên database.
- 2026-10-21: xác định câu INSERT gán sai trong script seed, sửa dữ liệu local và ngăn script tự nạp lại dữ liệu lớn.


## IL-040 — Tạo ca lỗi 500 do thiếu mã ca và định biên đặt sai phạm vi

- Status: Investigating
- Severity: High
- Module: core-backend / frontend
- Tags: `shift`, `shift_code`, `max_slots`, `capacity`, `unit-scope`
- First seen: 2026-10-23
- Last seen: 2026-10-23
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- POST `/api/v1/shifts/add` từ form chỉ gửi tên và giờ, DB báo `Column 'shift_code' cannot be null` và UI nhận HTTP 500.
- Form và thẻ ca cho nhập/hiện `maxSlots` chung cho ca; giới hạn này gộp mọi đơn vị tổ chức.

### Root cause / Resolution
- `shifts.shift_code` là NOT NULL/UNIQUE trong V1 nhưng form không gửi, `ShiftController` lưu entity trực tiếp mà không sinh mã.
- `max_slots` được đặt trên mẫu ca trong V14 và `ShiftQuotaService` đếm lịch theo ca/ngày trên toàn doanh nghiệp, không có khóa đơn vị.
- Đã chuyển việc sinh mã ca kỹ thuật sang server, bỏ định biên chung khỏi form và đưa maxSlots cũ về 0 ở V32. Định biên theo đơn vị cần chốt loại đơn vị và triển khai riêng trước khi coi hoàn tất.

### Prevention
- Mọi cột DB bắt buộc mà UI không nhập phải được server cấp giá trị trước khi lưu; đối chiếu schema và payload khi thêm form tạo entity.
- Giới hạn nhân sự chỉ được chặn khi quota key và phép đếm cùng mang đúng đơn vị tổ chức; không dùng trường trên mẫu ca làm giới hạn toàn doanh nghiệp.

### Verification
- Chưa xác minh API tạo ca sau khi triển khai bản sửa; issue chưa Resolved.
- 2026-10-23: V33 tách quyền định nghĩa ca (`shift:write`) khỏi phân ca (`schedule:assign`) và tạo `department_shift_capacities` theo phòng ban × ca. Backend dùng giao dịch DB khi phân ca/duyệt đổi ca; frontend có form định biên trong màn phân ca. `mvn.cmd -q -DskipTests compile` và `npm.cmd run build` thành công. Chưa chạy API với bản backend mới và chưa sinh lại OpenAPI; issue tiếp tục Investigating.
- 2026-10-23: Rà ca gãy: giữ nhiều ca khác nhau mỗi ngày, yêu cầu ca cụ thể khi chấm công/đổi/xóa; cron và đơn nghỉ phép xử lý theo từng ca. V34 thêm snapshot phòng ban vào lịch và backfill theo hồ sơ hiện tại. Không tự chia giới hạn toàn cục cũ cho phòng ban vì thiếu quy tắc phân bổ; cấu hình mới mặc định chưa giới hạn cho tới khi đặt định biên. Chưa xác minh runtime hoặc triển khai V34 nên issue vẫn Investigating.
- 2026-10-24: Review source phát hiện đơn từ xa đang chờ của một ca có thể chặn ca gãy khác; đã ưu tiên ca chưa chấm và kiểm đúng ca được chọn trước AI. Review cũng nêu khả năng phép đếm quota đọc snapshot cũ dưới MySQL `REPEATABLE_READ` sau khi chờ khóa; đổi boundary phân ca/định biên/duyệt sang `READ_COMMITTED`. Đây là suy luận chưa được kiểm chứng bằng giao dịch cạnh tranh trên MySQL; giữ Investigating.

## IL-041 — Chạy Spring profile test nhưng chạm database local

- Status: Resolved (mitigation vận hành; còn cần review triển khai)
- Severity: High
- Module: infrastructure / core-backend
- Tags: `spring-profile`, `flyway`, `database`, `openapi-generation`
- First seen: 2026-10-23
- Last seen: 2026-10-23
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Khi chạy Spring Boot tạm để sinh OpenAPI, profile `test` được kích hoạt nhưng ứng dụng vẫn dùng datasource MySQL local và tự áp V32, V33 lên schema `attendance_sys`.

### Root cause
- Maven `spring-boot:run` đã không đưa `src/test/resources/application-test.yml` vào runtime classpath như giả định. Việc chỉ khai báo profile không chứng minh datasource đã cô lập.

### Resolution / workaround
- Dừng tiến trình tạm ngay khi thấy log datasource MySQL. Không rollback Flyway hoặc dữ liệu bằng suy đoán.
- V32 đã đặt giới hạn ca toàn cục về 0, V33 đã tách quyền và bỏ cột `shifts.max_slots`. Do image backend Docker cũ còn đọc cột này, đã thêm lại riêng cột legacy `max_slots INT NOT NULL DEFAULT 0` trên DB local để duy trì tương thích; không đổi dữ liệu khác. Flyway vẫn ở v33. Chỉ được bỏ cột tạm sau khi bản backend mới được review và triển khai.

### Prevention
- Trước khi khởi động Spring phục vụ sinh tài liệu, truyền rõ URL/driver datasource cô lập và `spring.flyway.enabled=false`; xác minh các biến cấu hình hiệu lực hoặc dùng môi trường/container cô lập trước khi cho phép startup.
- Không xem tên profile `test` là bằng chứng cô lập; kiểm tra log `Database:` và cổng kết nối trước mọi migration. Không khởi động backend chỉ để lấy OpenAPI khi chưa chứng minh được target database.

### Verification
- Log Flyway ghi current v31, V32/V33 success, v33; read-only SQL xác nhận cột legacy đã trở lại và Flyway v33 success. `docker compose ps backend` ghi backend image cũ vẫn running; cổng 18080 không có listener và không còn process Spring tạm.
- Lần sinh OpenAPI sau đó dùng classpath có H2 và override rõ URL `jdbc:h2:mem:openapi_isolated_20261023`, driver H2, `spring.flyway.enabled=false`; log Hikari xác nhận kết nối H2 trước khi gọi Springdoc. Đã dừng tiến trình và xác nhận cổng 18080 không còn listener. Không dùng MySQL cho lần này.

## IL-037 — Quyền nghiệp vụ có grant nhưng chưa có màn hình thao tác

- Status: Open
- Severity: Medium
- Module: frontend / core-backend
- Tags: `rbac`, `navigation`, `permission-grant`, `workflow`
- First seen: 2026-10-21
- Last seen: 2026-10-23
- Recurrence: 9
- Owner/agent: Codex

### Symptom
- Ma trận V11.1 và V20 cấp nhiều quyền hành động như `payroll:verify`, `role:assign_standard`, `user:update_contact_own`; UI hiện chưa có luồng thao tác tương ứng cho tất cả quyền. Hồ sơ và cập nhật ngân hàng đã có lối vào, còn một số trang khác chỉ hiển thị dữ liệu hoặc nút legacy.

### Root cause
- Verified root cause: phần cấp grant được triển khai rộng hơn bộ màn hình hiện hữu; trước task này các điều hướng sau đăng nhập còn giả định mọi tài khoản nghiệp vụ đều vào được `/admin/dashboard`.

### Resolution / workaround
- Đã sửa lối vào cho các màn hình hiện có, thêm bảng chấm công và duyệt công từ xa; các workflow chưa triển khai được liệt kê tại `docs/reviews/ui-permission-entry-audit.md`, không tạo menu dẫn tới trang giả.
- Đợt 2026-10-21 tiếp theo: thêm bảng công kỳ theo năm/tháng, quản lý vai trò tùy chỉnh, mở tab ngày nghỉ/chính sách phép theo grant, tách quyền duyệt đổi ca khỏi duyệt phép và đối chiếu 104 mã quyền tại `docs/reviews/permission-ui-matrix.md`. Issue vẫn Open vì nhiều quyền chưa có UI hoặc OpenAPI contract đầy đủ.
- Đợt 2026-10-22: bổ sung lối vào lịch sử công và lịch làm việc theo quyền ở cổng nhân viên. Sửa GET `/schedules` dùng phạm vi `schedule:read`/`schedule:assign` và chỉ thêm bản ghi của chính người đăng nhập nếu có `schedule:read_own`; trước đó endpoint dùng `user:read` khiến grant lịch cá nhân trả danh sách rỗng. Issue vẫn Open vì hồ sơ cá nhân, phiếu lương và một số workflow khác chưa có contract/UI.
- Đợt rà soát tiếp theo 2026-10-22: tạo `docs/reviews/role-ui-map.md` đối chiếu sáu role mặc định với trang đầu, từng route/menu, permission và khoảng trống; phát hiện trang đầu của Payroll/IT bị chọn theo thứ tự menu chung, đã đổi ưu tiên route có grant phù hợp.
- Đợt 2026-10-22 sau phản hồi của user: chuyển bản đồ role → UI vào `frontend/src/config/roleUiMap.tsx`; menu hai cổng, route guard và trang đầu dùng chung catalogue này. `AGENTS.md` chỉ rõ khi nào agent phải đọc/cập nhật file.
- Đợt 2026-10-23: thêm component vào từng `UI_ROUTES`, dựng route từ catalogue trong `App.jsx` và thay hai layout khác nhau bằng `WorkspaceLayout.jsx` dùng chung cho mọi role. `AdminLayout.jsx`/`EmployeeLayout.jsx` chỉ còn là re-export tương thích. Menu nhóm theo chức năng và lọc bằng grant hiệu lực.
- Đợt tiếp theo 2026-10-23: khôi phục khu vực tài khoản, Đổi mật khẩu và Đăng xuất ở chân sidebar theo thiết kế cũ cho mọi role; thêm `/employee/profile` và API hồ sơ/ngân hàng tự phục vụ với quyền riêng. Issue vẫn Open do cập nhật liên hệ và các workflow khác chưa có.
- Đợt sửa form ngân hàng 2026-10-23: thay tên ngân hàng nhập tay bằng danh mục VietQR tìm kiếm được; một lựa chọn cấp đồng thời tên và BIN, có cache theo ngày cùng snapshot dự phòng. Issue vẫn Open cho các workflow khác.
- Đợt nhóm sidebar 2026-10-23: chuyển các nhãn `UI_ROUTES.section` thành nhóm mở/thu trong `WorkspaceLayout.jsx`, tự mở nhóm chứa trang hiện tại và đưa Cá nhân xuống sau nhóm nghiệp vụ khi tài khoản có quyền; menu tiếp tục lọc theo grant.
- Tái diễn 2026-10-23 sau task nhóm sidebar: gom Điểm danh, Lịch sử công, Lịch làm việc và Đơn từ vào `CÁ NHÂN` khiến bảng mô tả role che mất các miền quyền nhân viên. Đối chiếu lại bundle `ROLE_EMPLOYEE` trong V20 và tách nhóm theo `attendance:*`, `schedule:*`, `leave:*`/`correction:*`/`shift:swap_*`, `user:*`; khóa accordion theo `portal:section` để giữ thứ tự nhóm tự phục vụ sau nghiệp vụ.
- Tái diễn 2026-10-23 sau bản mock trong chat: đặt nhãn “Chấm công của tôi”, “Lịch làm việc của tôi”, “Đơn từ của tôi” dù các route này vốn là tự phục vụ. Đổi nhãn runtime thành “Chấm công”, “Lịch làm việc”, “Đơn từ”; chỉ dùng permission và API để xác định chủ thể dữ liệu.

### Prevention
- Khi thêm quyền vào role, đối chiếu grant với route, menu, thao tác trên trang và endpoint OpenAPI; quyền chỉ có grant nhưng chưa có workflow phải ghi rõ trạng thái thiếu UI.
- Trước khi mô tả cổng nhân viên là đủ, đối chiếu từng quyền tự phục vụ với một route có thật, liên kết menu, endpoint OpenAPI và kiểm tra API trả dữ liệu của chính tài khoản demo; thiếu bất kỳ mục nào thì giữ IL-037 ở trạng thái Open.
- Mọi thay đổi role bundle, route hoặc menu phải cập nhật đồng thời `role-ui-map.md` và `permission-ui-matrix.md`; đối chiếu 6 role mặc định, vai trò alias và thứ tự trang đầu trước khi chốt UI. Mục có route nhưng thiếu action/API vẫn ghi “chưa hoàn chỉnh”.
- Trước khi sửa route/menu, đối chiếu `UI_ROUTES` và `ROLE_UI_MAP` trong `frontend/src/config/roleUiMap.tsx`; mỗi route phải có component, nhãn, nhóm và permission trong một entry. `App.jsx` dựng route và `WorkspaceLayout.jsx` dựng menu từ catalogue; không thêm layout riêng theo role. Chỉ dùng `ROLE_UI_MAP` để chọn trang đầu sau khi xác nhận grant mở route.
- Khi thay layout chung, đối chiếu vị trí thao tác của thiết kế cũ: danh tính, Đổi mật khẩu và Đăng xuất phải ở chân sidebar trên cả desktop và mobile; kiểm tra không xuất hiện bản sao ở header.
- Form ngân hàng tự phục vụ phải chọn từ danh mục thay vì nhập tên thủ công; khi lưu phải gửi `bankName` và `bankBin` cùng nguồn lựa chọn, có phương án dùng được khi danh mục ngoài không tải được.
- Khi thêm route vào sidebar, đặt `section` có ý nghĩa trong `UI_ROUTES`; kiểm tra nhóm đó mở/thu được, nhóm chứa route đang xem tự mở, mục hiện tại được đánh dấu và role không có grant không thấy route.
- Khi báo cáo role hoặc đổi nhóm menu, lập đối chiếu từng route tự phục vụ với permission V20 và entry `UI_ROUTES`; kiểm tra nhân viên thấy riêng nhóm Chấm công, Lịch làm việc, Đơn từ và Cá nhân với grant mặc định. Không dùng nhãn Cá nhân làm nhóm bao trùm cho nghiệp vụ.
- Kiểm tra tên nhóm trong mock và `UI_ROUTES.section` khớp nhau; không thêm “của tôi” vào nhãn nhóm tự phục vụ khi scope cá nhân đã được route/API xác định.

### Verification
- Đối chiếu tĩnh `V20__implement_authority_sources_and_scope_engine.sql`, `App.jsx`, `AdminLayout.jsx`, `EmployeeLayout.jsx` và trang nghiệp vụ; `npm.cmd run build` thành công ngày 2026-10-21.
- Đợt bổ sung cùng ngày: `npm.cmd run build` thành công sau khi thêm bảng công kỳ, quản lý vai trò và tách guard quyền; chưa rà runtime theo từng tài khoản, nên issue vẫn Open.
- Đợt 2026-10-22: `npm.cmd run build` và `mvn.cmd -q -DskipTests compile` thành công sau khi bổ sung lịch sử công, lịch cá nhân và guard API. Chưa rà runtime theo từng tài khoản; issue vẫn Open.
- Đợt bản đồ role 2026-10-22: đọc sáu bundle V20 cùng V29, đối chiếu `ADMIN_ENTRIES` bằng script đọc mã nguồn; trang đầu lần lượt Employee → `/employee/dashboard`, Manager/HR/Executive → `/admin/dashboard`, Payroll → `/admin/payroll`, IT → `/admin/system-monitoring`. `npm.cmd run build` thành công. Chưa có container database chấm công đang chạy để xác nhận grant và UI runtime của bảy tài khoản demo.
- Đợt giao diện chung 2026-10-23: `npm.cmd run build` thành công sau khi `App.jsx` dùng catalogue component và cả hai nhóm route dùng `WorkspaceLayout.jsx`. Chưa kiểm tra trực quan/đăng nhập theo từng tài khoản demo; issue vẫn Open vì nhiều workflow chưa đủ action/API.
- Đợt hồ sơ 2026-10-23: biên dịch backend bằng `mvn.cmd -q -DskipTests test-compile`, sinh OpenAPI từ service chạy với profile test mà không chạy test suite; `npm.cmd run build` thành công. Chưa xác minh giao diện bằng tài khoản demo trên database vận hành.
- Đợt danh mục ngân hàng 2026-10-23: đọc danh mục VietQR công khai (76 mục), xác nhận CORS cho frontend, `npm.cmd run build` thành công. Chưa xác nhận thao tác chọn/lưu trên trình duyệt với tài khoản demo.
- Đợt nhóm sidebar 2026-10-23: `npm.cmd run build` thành công; chưa kiểm tra trực quan desktop/mobile với từng role demo.
- Đợt tách nhóm theo permission 2026-10-23: đối chiếu bundle `ROLE_EMPLOYEE` trong V20 với 5 route cá nhân; toàn bộ 49 mã permission dùng trong `UI_ROUTES` đều có trong V20. `npm.cmd run build` thành công; chưa xác minh bằng grant và thao tác runtime của từng tài khoản demo.

### History
- 2026-10-21: phát hiện và ghi phạm vi còn thiếu khi rà soát từng role.
- 2026-10-21: user yêu cầu đối chiếu từng permission với UI; bổ sung các workflow có contract và lập ma trận phần còn thiếu.
- 2026-10-22: user chỉ ra cổng nhân viên còn thiếu; bổ sung lịch cá nhân, lịch sử công và cập nhật phạm vi đọc lịch ở backend.
- Recurrence 1: task rà UI theo từng role ngày 2026-10-22 vẫn để cổng nhân viên chỉ có hai lối vào chính; ảnh `/employee/dashboard` của user là bằng chứng tái diễn.
- Recurrence 2: task bổ sung hai lối vào nhân viên vẫn chưa tạo bản đồ role → UI như user yêu cầu; thiếu tài liệu chiều này khiến khó thấy trang đầu Payroll/IT và các workflow còn thiếu.
- Recurrence 3: task trước tạo Markdown nhưng chưa có file `.tsx` được runtime sử dụng; user yêu cầu nguồn map có thể được agent/code đọc trực tiếp.
- Recurrence 4: task chuyển sang file `.tsx` vẫn giữ hai layout và cách điều hướng khác nhau giữa cổng cá nhân/nghiệp vụ; user yêu cầu một thiết kế chung cho mọi role.
- Recurrence 5: task gộp layout đã chuyển Đăng xuất và Đổi mật khẩu lên góc phải header, khác vị trí chân sidebar của thiết kế cũ; user yêu cầu bám sát bố cục ban đầu.
- Recurrence 6: task thêm hồ sơ và ngân hàng vẫn để người dùng nhập tên ngân hàng thủ công, thiếu danh mục ngân hàng và dễ sai tên/BIN; user yêu cầu ô chọn ngân hàng có sẵn.
- Recurrence 7: task gộp sidebar mới chỉ in nhãn nhóm tĩnh, thiếu khả năng mở/thu và thứ tự tương ứng với sidebar nghiệp vụ cũ; user yêu cầu phần nhóm rõ ràng cho sidebar.


## IL-036 — Gỡ multi tenant còn lệch test, seed, OpenAPI và migration

- Status: Resolved (source; database cutover pending)
- Severity: High
- Module: core-backend / database / scripts / API contract
- Tags: `single-organization`, `tenant-removal`, `flyway`, `openapi`, `test`, `seed`
- First seen: 2026-10-21
- Last seen: 2026-10-21
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Model đã bỏ `tenantId` nhưng 73 lời gọi builder `.tenantId(...)` còn trong test; ví dụ `AdminControllerCreateUserTest.java:56` và `TimesheetServiceTest.java:67`.
- Script `seed_rich_enterprise_data.py` và `seed_roles_demo.py` còn ghi/truy vấn `tenant_id` mà V31 xóa.
- OpenAPI vẫn khai báo `tenantId` trong 19 schema, ví dụ `User` và `Branch`.
- V31 thêm FK `departments.branch_id` với `ON DELETE RESTRICT` dù V2 đã có FK cùng cột với `ON DELETE SET NULL`.

### Root cause

- Verified root cause: Việc dọn schema và model chưa được đồng bộ với test, script, API generated và FK lịch sử.

### Resolution / workaround

- Đã bỏ các builder `tenantId` trong test, sửa script seed và smoke, sinh lại OpenAPI từ backend, gỡ FK trùng khỏi V31.
- Database vận hành chưa áp V31; cần backup mới và cutover có kiểm soát.

### Prevention

- Trước khi kết luận hoàn tất migration xóa cột: kiểm tra test compile, toàn bộ script ghi/truy vấn DB, OpenAPI generated và inventory FK/index trên schema đã áp; lưu bằng chứng rehearsal và backup.

### Verification

- `scripts/generate-openapi.ps1` thành công: biên dịch 14 nguồn test, chạy `OpenApiGeneratorTest` 1/1 pass; cả hai bản OpenAPI không còn `tenantId`.
- Rehearsal MySQL 8.0.46 trên bản sao lưu trước V28: chạy V28, V29, V30 và V31 thành công; kiểm tra `information_schema` cho 0 cột `tenant_id`, 0 bảng tenant cũ, FK `fk_dept_branch` giữ `ON DELETE SET NULL`, còn 1.227 user.
- `python -m py_compile` cho ba script pass; rà số placeholder SQL `%s` so với tuple đối số không phát hiện lệch.
- Chưa áp V31 lên database vận hành; đây là giới hạn triển khai, không phải bằng chứng migration đã chạy ở môi trường đó.

### History

- 2026-10-21: ghi nhận sau rà soát working tree.
- 2026-10-21: sửa bốn điểm trong source, sinh lại OpenAPI và rehearsal V31 trên bản sao; chờ cutover database vận hành.

## IL-035 — Grant Admin lệch ma trận, mở dashboard điều hành

- Status: Open
- Severity: High
- Module: core-backend / frontend
- Tags: `rbac`, `permission-grant`, `ROLE_ADMIN`, `report:executive`, `sod`
- First seen: 2026-10-20
- Last seen: 2026-10-20
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Admin có grant `report:executive` nên menu và route `/admin/dashboard` cho truy cập, trái ranh giới SoD trong ma trận quyền phiên bản 11.1.

### Root cause

- Verified root cause: V19 thêm `report:executive` cho `ROLE_ADMIN`; V20 đổi ma trận bằng `INSERT IGNORE` nhưng không xóa mapping cũ. `role_permissions` và `permission_grants` của tài khoản Admin vẫn chứa quyền này; frontend hiển thị Dashboard theo đúng grant đang nhận.

### Resolution / workaround

- Chưa thu hồi grant trong đợt rà soát giao diện; cần migration có phạm vi rõ và kiểm tra các grant được cấp từ nguồn khác trước khi thu hồi.

### Prevention

- Đối chiếu `role_permissions` và grant active với ma trận SoD sau mỗi migration RBAC; kiểm tra âm rằng Admin không nhận `report:executive` và không vào được dashboard điều hành.

### Verification

- Truy vấn DB ngày 2026-10-20 xác nhận `ROLE_ADMIN` có mapping `report:executive` và tài khoản Admin có một grant active cho quyền này.
- `AdminLayout.jsx` và `App.jsx` dùng `report:executive` để hiển thị/bảo vệ dashboard; ma trận tại `docs/presentation/rbac-presentation-matrix.md` cấm Admin truy cập dashboard điều hành.

### History

- 2026-10-20: phát hiện trong lần rà soát giao diện theo permission thực tế.

## IL-034 — Menu bảng chấm công dẫn tới route chưa tồn tại

- Status: Resolved
- Severity: Medium
- Module: frontend
- Tags: `rbac`, `navigation`, `attendance`, `route`
- First seen: 2026-10-20
- Last seen: 2026-10-21
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Người có `attendance:read`, `attendance:read_all` hoặc `attendance:read_dept` thấy mục “Bảng chấm công”, nhưng mở `/admin/attendance` bị route `*` chuyển hướng.

### Root cause

- Verified root cause: `AdminLayout.jsx` thêm link `/admin/attendance`; `App.jsx` không khai báo route này và `pages/admin/` không có trang tương ứng.

### Resolution / workaround

- Đã thêm `/admin/attendance` với trang bảng chấm công theo ngày, sử dụng `/api/v1/reports/daily-records` trong OpenAPI. Route và menu cùng kiểm tra nhóm quyền đọc chấm công.

### Prevention

- Khi thêm menu, đối chiếu `to` với route trong `App.jsx` và kiểm tra điều hướng bằng tài khoản có đúng permission; chỉ hiển thị mục khi có trang thực sự.

### Verification

- Đối chiếu tĩnh `AdminLayout.jsx:198-199`, danh sách route `App.jsx` và danh sách file `frontend/src/pages/admin` ngày 2026-10-20.
- DB hiện có Admin, Executive, Payroll Officer và hai Line Manager có grant đọc chấm công liên quan, nên lỗi có thể xuất hiện trong các giao diện này.
- 2026-10-21: `App.jsx` có route `/admin/attendance`, `AdminAttendance.jsx` tồn tại và frontend build thành công.

### History

- 2026-10-20: phát hiện khi rà soát giao diện theo quyền thực tế của 1.228 tài khoản.
- 2026-10-21: thêm trang và route tương ứng; chuyển Resolved.

## IL-033 — Tạo user chưa cấp grant theo role

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: `user-create`, `rbac`, `permission-grant`, `role-assignment`
- First seen: 2026-10-20
- Last seen: 2026-10-20
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- API tạo user trả thành công và ghi `users.role`, nhưng không có bản ghi `user_roles`/`permission_grants`; tài khoản mới không có quyền ESS khi đăng nhập.

### Root cause

- Verified root cause: `AdminController.createUser` chỉ lưu `User`; sau V28, `users.role` và `job_titles.default_role` không còn là nguồn quyền runtime.

### Resolution / workaround

- Đã gán `ROLE_EMPLOYEE` cho tài khoản vừa tạo qua API phân quyền, xác nhận có 20 grant active.
- Sửa nguồn tạo user để luôn khởi đầu với `ROLE_EMPLOYEE` và gọi luồng gán role sau khi lưu user; role đặc quyền phải được gán riêng. Bọc thao tác database trong transaction.

### Prevention

- Test tạo user với role yêu cầu và chức danh mặc định là Admin phải xác nhận user vẫn là Nhân viên và `assignRolesToUser` được gọi cho role Nhân viên.
- Mỗi lần tạo user thực tế phải kiểm cả `user_roles` và grant hiệu lực, không chỉ trường `users.role`.

### Verification

- Tài khoản mới tạo qua API đã được gán `ROLE_EMPLOYEE` và có 20 grant active; vector khuôn mặt lưu trong DB hợp lệ 128 chiều.
- `mvn -q -Dtest=AdminControllerCreateUserTest test` pass; backend Docker build và khởi động thành công với nguồn sửa lỗi.
- Đăng nhập tài khoản mới trên backend sau triển khai trả `ROLE_EMPLOYEE`, 20 permission và `mustChangePassword=true`.

### History

- 2026-10-20: phát hiện khi tạo tài khoản kèm ảnh nhận diện; sửa nguồn và backfill quyền cho tài khoản vừa tạo.

## IL-032 — Admin không có quyền tạo tài khoản khi thiếu HR Officer

- Status: Resolved
- Severity: Medium
- Module: core-backend / frontend
- Tags: `rbac`, `user:create`, `ROLE_ADMIN`, `permission-grant`
- First seen: 2026-10-20
- Last seen: 2026-10-20
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Database có một Admin đang hoạt động nhưng không có tài khoản HR Officer; không tài khoản nào có grant `user:create` để thêm user.

### Root cause

- Verified root cause: V19 đã gỡ `user:create` khỏi bundle `ROLE_ADMIN`; V28 chỉ materialize các quyền còn trong bundle, nên Admin hiện tại không có grant hiệu lực.

### Resolution / workaround

- Theo yêu cầu mới của user, cấp `user:create` cho `ROLE_ADMIN` với `SCOPE_TENANT` trong V29 và backfill grant cho các Admin đã được gán role.
- Áp cùng SQL vào database Docker đang chạy để Admin hiện tại dùng được ngay. Màn hình preview được đồng bộ theo quyền mới.

### Prevention

- Khi đổi quyền của role sau V28, phải cập nhật đồng thời `role_permissions`, `role_permission_scope_types` và `permission_grants` cho người đã được gán role; kiểm tra grant thực tế trong database.
- Frontend phải kiểm `user:create` từ token, không dùng tên role để cho phép tạo user. Sau khi cấp quyền, đăng nhập lại để token nhận permission mới.

### Verification

- SQL V29 chạy thành công trên database Docker; `admin@congty.com` có `user:create`, `SCOPE_TENANT`, grant và authority source đều `ACTIVE`.
- Flyway history ghi V29 success; đăng nhập Admin sau triển khai có permission `user:create`.
- `git diff --check` sạch; `npm.cmd run build` pass.

### History

- 2026-10-20: phát hiện và xử lý theo yêu cầu cấp quyền tạo user cho Admin.

## IL-030 — Thiết kế đa tenant vượt nhu cầu một doanh nghiệp

- Status: Resolved
- Severity: High
- Module: docs / core-backend / database
- Tags: `architecture`, `single-organization`, `tenant`, `data-scope`, `flyway`
- First seen: 2026-10-12
- Last seen: 2026-10-20
- Recurrence: 1 (task gỡ Super Admin ngày 2026-10-20: UI/API tenant và tài khoản nền tảng vẫn còn sau V27)

### Root cause

- Thiết kế `accounts` + `tenant_memberships` được chọn khi giả định hệ thống phải phục vụ nhiều doanh nghiệp. Yêu cầu sản phẩm đã chốt lại là một doanh nghiệp với nhiều đơn vị, nên tiếp tục cutover theo membership sẽ tạo độ phức tạp không có giá trị.

### Resolution / Prevention

- ADR-005 và memory hiện hành khóa định nghĩa: một doanh nghiệp vận hành, phạm vi dữ liệu theo đơn vị.
- V27 dùng generated key duy nhất để DB từ chối doanh nghiệp thứ hai; `tenant_id` chỉ còn là khóa tương thích.
- Không xóa V26 hay dữ liệu đã áp trong cùng thay đổi. Mọi purge/cắt schema phải có inventory dependency, backup và rehearsal riêng.
- Gỡ route/menu/trang Super Admin và API tạo/quản lý tenant; chuyển giám sát hệ thống sang quyền `system:config` của Admin; V30 vô hiệu hóa tài khoản nền tảng và gỡ bundle role. Kiểm tra tĩnh sau mỗi lần đơn giản hóa kiến trúc: không còn route tạo tenant và không còn vai trò nền tảng có thể đăng nhập.

### Verification

- Đã đối chiếu code: JWT/repository hiện vẫn phụ thuộc `tenant_id`, còn DataScopeService đã có cơ chế scope đơn vị.
- Rehearsal V27 trên schema sao chép: tạo cột generated và unique index thành công; thử tạo doanh nghiệp thứ hai bị chặn bởi `uq_tenants_single_organization`.
- Database Docker: Flyway V27 success, `tenants` có đúng một bản ghi và backend khởi động thành công.
- 2026-10-20: frontend build, test giám sát/backend và test sinh OpenAPI pass; Flyway V30 success trên database Docker, tài khoản nền tảng `INACTIVE`, role và assignment nền tảng đều còn 0.

### History

- 2026-10-20: recurrence do phần Super Admin của thiết kế cũ chưa được loại khỏi sản phẩm; bổ sung quy tắc kiểm tra route, role và tài khoản nền tảng sau cutover.
- 2026-10-12: thay thế hướng cutover đa tenant trước khi chuyển writer runtime sang membership.
- 2026-10-12: rehearsal và áp Flyway V27 thành công sau khi Docker sẵn sàng.

## IL-029 — Migration chưa áp dụng chứa giả định schema legacy không đúng

- Status: Resolved
- Severity: High
- Module: core-backend / database
- Tags: `flyway`, `migration`, `rehearsal`, `schema-drift`, `mysql`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Symptom / Root cause

- Database Docker thực tế dừng ở Flyway V19 trong khi repository đã có V20–V25. V21 dùng `users.created_at`, nhưng schema V19 không có cột này; chạy trực tiếp sẽ dừng migration giữa chuỗi.
- Harness MySQL ban đầu có hai case âm bị một constraint khác chặn trước constraint mục tiêu, nên chưa chứng minh đúng invariant.

### Resolution / Prevention

- Rehearsal V20–V25 trên bản sao V19, sửa V21 dùng `CURRENT_DATE` cho mốc backfill thay vì suy diễn cột không tồn tại.
- Sửa harness để test cross-membership qua replacement và generated guard bằng participant riêng; MySQL 8.0.46 đạt 23/23 case.
- Sao lưu database trước V20 và V26; Flyway áp thành công V20–V26. V26 là expand migration, mapping legacy giữ provenance để không cắt writer `users` khi code chưa chuyển.
- Mọi migration mới bắt buộc rehearsal trên backup/schema thật; ca âm phải kiểm đúng named constraint, không chỉ cần bị SQL từ chối.

### Verification

- Rehearsal V20–V26 pass trên `attendance_migration_rehearsal_20261011`.
- Database `attendance_sys` Flyway history success tới V26; mapping V26: 1.227 account, 1.226 membership, 1 platform mapping, 0 legacy user chưa map.

### History

- 2026-10-11: phát hiện trong rehearsal, sửa migration/harness và áp production-local Docker thành công.

## IL-028 — Baseline tenant/payroll còn hở invariant xuyên bảng

- Status: Resolved (đặc tả)
- Severity: Critical
- Module: docs / database design / authorization
- Tags: `identity`, `membership`, `tenant`, `composite-fk`, `payroll`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 4

### Root cause / Resolution
- Baseline cũ dùng `users` đồng thời làm account và nhân sự, suy tenant qua department/branch. Cách này không tạo được composite FK tới user, không hỗ trợ account đa tenant và để payroll/timesheet/payment có các invariant chồng lấn chưa được biểu diễn theo MySQL.
- Thay baseline bằng `accounts` + `tenant_memberships`; membership có tenant trực tiếp, department tenant-aware và mọi FK nghiệp vụ dùng `(tenant_id,membership_id)`. Rà soát lặp lại phát hiện coverage theo chi nhánh và employee claims không phù hợp điều chuyển liên chi nhánh, thiếu parent timesheet revision, approval/payment provenance và spell/PII. Baseline mới dùng REGULAR cấp tenant, timesheet revision, employment spell, participant/stage assignment và mô hình một obligation–một item hold có đường hoàn tiền.
- Lần review tiếp theo phát hiện một REGULAR run vẫn có thể duyệt hai revision và tạo hai obligation cho cùng người; SoD STRICT_3 chưa được ép xuyên bảng; aggregate thiếu approval subject; role grant/direct grant và event locator mô tả chưa khép kín. Đã bổ sung approved_key, FK profile/stage, type FK approval aggregate, allowed scope hai tầng, delegation depth và event owner resolution.
- Lần review thứ ba phát hiện approval ngoài lương dùng NONE nên thiếu cấm tự duyệt, payroll line chỉ trỏ một hợp đồng, order trỏ tài khoản nguồn mutable và ledger âm chưa có bảng. Đã đặc tả SELF_EXCLUDED với owner/beneficiary, component theo đoạn spell/hợp đồng, source bank revision bất biến, ledger append-only và các CHECK/FK liên quan.
- Review lặp lần bốn phát hiện item có thể dùng tài khoản nhận của membership khác, PLATFORM không có đường approval hợp lệ, approval legacy sẽ va SoD mới và một số policy/leave/invitation thiếu thực thể nguồn. Baseline mới ép line→obligation→item cùng người và bank_ref, tách vận hành quyền PLATFORM, cách ly approval legacy, version hóa policy và thêm leave/invitation model.

### Prevention / Verification
- Trước migration phải lập bảng invariant → cơ chế ép (FK/unique generated/trigger/command lock/job) theo `impl/10-data-integrity-and-mysql.md`; không gọi một quy tắc là DB-enforced nếu chỉ có command.
- Trước migration phải review theo checklist: settlement REGULAR tenant-level; FK revision công→lương; PII thuộc membership; grant có approval provenance; item/order/obligation cùng revision; path FAILED/RETURNED; và SoD STRICT_3/TWO_EYES.
- Review mọi workflow approval, kể cả ngoài lương, theo owner/beneficiary/stage/duty group; mọi amount âm phải có đường ledger rõ ràng; mọi order lịch sử phải trỏ revision tài khoản nguồn bất biến. Không coi `limit_amount` là hạn mức ngày hoặc allocation net là chi phí chủ lao động.
- Với mọi đường chi tiền, kiểm invariant **cùng tenant + cùng membership + đúng revision tài khoản đã chốt** từ payroll line đến obligation/item; item replacement tuyệt đối không đổi người. Kiểm cả phía nguồn: signer khác creator và mandate khớp revision/tài khoản/currency.
- Trước migration kiểm count approval legacy tự duyệt/thiếu approver/participant và revision tài khoản nguồn V17; cách ly read-only thay vì hạ CHECK hoặc tự dựng decision. Mọi ID policy/formula phải có FK đến bản published bất biến, không chỉ lưu số version.
- Tình huống kiểm tra mới: hai revision cùng run được approve; maker tự được gán hai stage; source role khác grant role; grant từ item khác ticket; event attendance không có approval subject; hoàn tiền đổi người nhận chưa VERIFIED. Những tình huống này phải có test âm ở migration/Module tương ứng.
- Đã đồng bộ ERD, dictionary, architecture/security base, authorization, state machine, migration plan, sequence, memory và traceability. `node impl/verify-docs.mjs` pass (75 permission, 60 local links, hash matrix khớp); 7 PlantUML liên quan đã render SVG thành công. Đây là kiểm tra tĩnh tài liệu; chưa có DDL/migration/runtime.
- Vòng review này: `node impl/verify-docs.mjs` pass (12 Markdown, 75 permission, 60 local links, 16 Mermaid block, 16 PlantUML source/SVG, matrix hash khớp). T21–T24 là test cần viết, chưa được thực thi; DDL/composite FK chưa chạy MySQL.
- Vòng thứ tư: `node impl/verify-docs.mjs` pass cùng các chỉ số trên; `git diff --check` trên tài liệu được chỉnh không báo lỗi whitespace. T25–T29 và các FK người nhận tiền vẫn là tiêu chí nghiệm thu cần triển khai, chưa chạy MySQL hay kiểm dữ liệu legacy thật.

### History
- 2026-10-11: chốt kiến trúc accounts + tenant_memberships và baseline chống chồng payroll/payment.
- 2026-10-11: review lặp phát hiện mô hình payment/timesheet/approval chưa khép kín; cập nhật baseline tenant-settlement và tăng recurrence.
- 2026-10-11: review lần nữa phát hiện hở revision, SoD, approval aggregate và provenance; tăng recurrence, đồng bộ dictionary/integrity/state/sequence.
- 2026-10-11: review lặp lần ba phát hiện SELF_EXCLUDED/component theo đoạn/bank source revision/negative ledger; tăng recurrence và bổ sung D11/D12.
- 2026-10-11: review lặp lần bốn phát hiện hở người nhận tiền, approval PLATFORM và legacy; tăng recurrence, thêm ràng buộc người nhận/policy/invitation/leave cùng T25–T29.

## IL-027 — ERD bỏ sót quan hệ sở hữu trực tiếp tài khoản ngân hàng nguồn với tenant

- Status: Resolved (đặc tả)
- Severity: Medium
- Module: docs / database design
- Tags: `erd`, `tenant-bank-account`, `payment`, `data-model`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 1

### Root cause / Resolution
- Dictionary có trường tenant cho `tenant_bank_accounts` nhưng ERD chỉ nối tài khoản này với lệnh chi và mandate, nên không thể hiện chủ sở hữu pháp nhân trực tiếp.
- Bổ sung quan hệ `TENANTS → TENANT_BANK_ACCOUNTS` và xác định FK `tenant_bank_accounts.tenant_id → tenants.id`. Đây là quan hệ sở hữu nghiệp vụ trực tiếp, tách biệt với tenant membership của nhân sự.

### Prevention / Verification
- Khi review, kiểm tra đồng thời ERD, dictionary, authorization context, migration plan, traceability, memory và sequence diagram. Phân biệt account toàn cục, tenant membership và tài nguyên nghiệp vụ/pháp nhân có tenant_id trực tiếp.
- Đã đối chiếu ERD, dictionary, bản đồ ownership, authorization context, migration plan, traceability, memory và sequence diagram; mandate/lệnh chi được ghi rõ phải cùng tenant với tài khoản nguồn. Chưa tạo migration/runtime.

### History
- 2026-10-11: user phát hiện đường quan hệ tenant của tài khoản ngân hàng nguồn còn thiếu; đã bổ sung vào đặc tả.
- 2026-10-11: user phát hiện các tài liệu và sơ đồ liên quan chưa đồng bộ; đã rà soát và sửa toàn bộ reference trong phạm vi hồ sơ kiến trúc.

## IL-026 — ERD chưa biểu đạt liên kết phòng ban hiện tại của người dùng

- Status: Obsolete
- Severity: Medium
- Module: docs / database design
- Tags: `erd`, `tenant`, `department`, `data-scope`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 1

### Root cause / Resolution
- ERD ban đầu chỉ thể hiện users → tenant và assignment lịch sử → department. Lần sửa đầu thêm department nhưng vẫn giữ users → tenant, tạo hai đường sở hữu tổ chức trái với cây user → department → branch → tenant đã được user chốt.
- Chuẩn hóa cuối: `users.department_id` là liên kết phòng hiện tại; branch và tenant suy ra qua department. Lịch sử vẫn lưu ở employment_assignments, không có tenant/branch dư thừa.
- Quyết định này bị thay thế bởi IL-028: `accounts` + `tenant_memberships` dùng tenant trực tiếp/composite FK. Entry được giữ lại để giải thích vì sao không quay về mô hình users legacy.

### Prevention / Verification
- Khi review mô hình nhân sự, vẽ đầy đủ đường User → Department → Branch → Tenant trước; chỉ giữ tenant_id trực tiếp ở bảng nghiệp vụ/snapshot cần isolate query, không đặt lên user nếu tenant đã suy ra từ cây tổ chức.
- Đã cập nhật ERD, dictionary, predicate scope và memory. Chưa tạo migration/runtime; đối chiếu schema vật lý vẫn thuộc IL-023/P0.

### History
- 2026-10-11: user phản hồi đường users → tenant còn dư; sửa theo cây tổ chức đã chốt và tăng Recurrence.
- 2026-10-11: thay thế bởi accounts + tenant_memberships theo IL-028.


## IL-025 — Nhầm quyền thao tác với use case nghiệp vụ trong sơ đồ

- Status: Resolved
- Severity: Medium
- Module: docs / architecture
- Tags: `uml`, `use-case`, `permission`, `documentation`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Root cause / Resolution
- Bản sơ đồ đầu đã lấy từng permission làm một use case, làm sai mức trừu tượng: quyền là guard còn use case là mục tiêu nghiệp vụ của actor.
- Đã thay toàn bộ bằng 5 use case theo chức năng, 6 sequence và 5 communication diagram tại impl/diagrams; permission chỉ được đặt ở ghi chú điều kiện/traceability.

### Prevention / Verification
- Trước khi vẽ, xác định actor → mục tiêu nghiệp vụ → precondition/guard → hậu điều kiện; chỉ dùng include/extend cho quan hệ chức năng thực sự, không dùng để giả lập chuỗi phê duyệt.
- PlantUML render thành công 16 sơ đồ SVG; nguồn và output được kiểm tra trong impl/diagrams.


## IL-024 — PowerShell chưa nạp kiểu ZipArchiveMode khi tạo bản sao lưu

- Status: Resolved
- Severity: Low
- Module: tooling / docs
- Tags: `powershell`, `backup`, `cleanup`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Root cause / Resolution
- Chỉ nạp System.IO.Compression.FileSystem chưa làm ZipArchiveMode khả dụng trong phiên Windows PowerShell này.
- Nạp cả System.IO.Compression và System.IO.Compression.FileSystem trước khi mở ZIP.

### Prevention / Verification
- Khi dọn file, tạo archive trước, so SHA-256 từng entry và số lượng file rồi mới xóa các đường dẫn đã xác minh.
- Đã tạo ZIP 6 entry, tất cả hash khớp bản gốc; lần lỗi đầu chưa xóa file nào.


## IL-023 — Schema lương và trạng thái migration/entity cần đối chiếu trước chuyển đổi

- Status: Open (chưa kiểm schema vật lý)
- Severity: High
- Module: core-backend / database
- Tags: `migration`, `payroll`, `schema-drift`, `state-machine`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Symptom / Root cause
- Khảo sát tài liệu impl: V1 và V13 cùng định nghĩa payroll_periods nhưng khác cấu trúc/trạng thái; CREATE TABLE IF NOT EXISTS không tự nâng cấu trúc bảng đã tồn tại.
- Trạng thái CHECK trong migration nền của đơn từ cũng cần đối chiếu với enum/entity hiện tại. Cấu hình ddl-auto có thể tạo khác biệt giữa DB phát triển và lịch sử Flyway; chưa khẳng định drift thực tế khi chưa kiểm DB.

### Resolution / Prevention
- Đã kiểm kê database Docker tại V19, rehearsal V20–V26 trên schema sao chép, sửa compatibility V21 trước áp dụng và xác minh Flyway success đến V26. V26 mới là expand migration identity; chưa kết luận schema đích P2–P7 đã hoàn tất.
- Lưu bằng chứng nguồn ở impl/01-current-state.md và gate P0 ở impl/08-migration-and-delivery.md.
- Trước mọi migration liên quan phải so SHOW CREATE TABLE, Flyway history, constraint/index và trạng thái dữ liệu trên bản sao; thử restore backup.
- Không sửa checksum migration cũ; không suy LOCKED cũ thành VERIFIED/APPROVED/PAID, không chạy auto-DDL theo thiết kế đề xuất.

### Verification
- Đã đối chiếu tĩnh migration/entity phục vụ thiết kế. Chưa có kiểm chứng schema vật lý hoặc migration rehearsal; giữ Open.


## IL-022 — Ma trận permission chưa đồng bộ giữa dữ liệu nhạy cảm, menu và xuất UNC

- Status: Resolved (đặc tả; chưa xác minh runtime)
- Severity: High
- Module: docs
- Tags: `rbac`, `permission-scope`, `delegation`, `menu`, `unc`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Symptom / Root cause
- Matrix v11.0 gộp quyền đọc ngân hàng/lương hợp đồng trong câu mô tả; điều hướng IT tới trang chỉ Super Admin có quyền; menu đơn từ bỏ sót quyền duyệt OT/giải trình được ủy quyền; xuất UNC chưa ràng buộc ký duyệt.
- Nguyên nhân đã xác minh trong tài liệu: mô tả vai trò, bảng quyền và menu chưa được đối chiếu cùng điều kiện nghiệp vụ.

### Resolution / Prevention
- Đồng bộ cả bốn điểm trong matrix v11.1; không sửa mã nguồn.
- Khi sửa quyền, đối chiếu từng trường dữ liệu, scope, role mặc định, quyền được ủy quyền và đường vào menu; phân biệt lập lệnh với duyệt chi.

### Verification
- Kiểm tra tĩnh matrix: quyền tài chính tách riêng; IT về metadata theo system:config; menu đơn có leave:approve_ot và correction:approve; mọi mô tả xuất UNC của kế toán yêu cầu lệnh đã ký duyệt.
- Chưa kiểm thử runtime; trạng thái này chỉ xác nhận sửa đặc tả.

### History
- 2026-10-11: cập nhật theo yêu cầu user sửa bốn điểm review v11.0; ghi root CHANGELOG.md.


> Đây là sổ issue dùng chung của project. Agent bắt buộc đọc file này trước mỗi task có thay đổi repository. Không ghi secret, token, PII hoặc dữ liệu khuôn mặt thật.

## IL-021 — Bypass phân quyền hạt nhân qua vai trò cứng (Role-Coupled Authorization) và thiếu nguyên mẫu giao diện đa vai trò

- Status: Resolved
- Severity: High
- Module: `frontend`
- Tags: `rbac`, `ui-ux`, `zero-role-bypass`, `prototype`, `sod`, `permissions`
- First seen: 2026-10-10
- Last seen: 2026-10-11
- Recurrence: 1
- Owner/agent: Orca worker

### Symptom

- Frontend dùng các điều kiện cứng như `if (role === 'ROLE_ADMIN') return true;` hoặc `isExecutiveOrAdmin`, dẫn đến việc Admin IT xem trộm dữ liệu bảng lương, tài khoản ngân hàng và bypass qua kiểm tra permission hạt nhân.
- Khi người dùng muốn xem trước toàn diện giao diện thực tế của 7 vai trò (`ROLE_SUPER_ADMIN`, `ROLE_ADMIN`, `ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE`, `ROLE_LINE_MANAGER`, `ROLE_EMPLOYEE`) trước khi triển khai chính thức, hệ thống thiếu một bản nguyên mẫu tương tác động (Dynamic Interactive Prototype) để đối soát menu, bảng lương SoD, che giấu dữ liệu tài chính và cấm tự duyệt.

### Root cause

- Tư duy "Superuser assumption" cho rằng Admin có toàn quyền, không phân định giữa quyền quản trị hạ tầng IT và quyền nghiệp vụ tài chính/nhân sự.
- Logic Route Guard và Component chỉ kiểm tra role thô thay vì kiểm tra permission hạt nhân từ máy chủ.

### Resolution

- Áp dụng nguyên tắc **Zero Role Bypass**: Toàn bộ Route Guard và In-page actions bắt buộc kiểm tra qua `hasPermission(permCode)`. Cấm triệt để việc bypass qua `role === 'ROLE_ADMIN'`.
- Dựng thành công trang Bản Draft Động UI/UX 7 Vai Trò (`DynamicRoleDraftPreview.jsx`) tại Route `/preview/roles` (truy cập công khai hoặc qua nút tắt ở trang Đăng nhập và Top Header).
- Áp dụng chuẩn Design System Matt Pocock (`ui-ux-pro-max`, `ui-styling`): Minimalism & Swiss Style, Micro-interactions 150-250ms, SVG Icons `lucide-react`.
- Tích hợp 5 màn hình tương tác thực nghiệm:
  1. Menu Visibility Audit (đối soát 11 màn hình theo vai trò).
  2. Bảng lương Segregation of Duties (Maker Kế toán vs Approver Ban Giám Đốc, Admin/HR bị chặn 100%).
  3. Hồ sơ nhân sự (Nút tạo ẩn với Admin, Cột Lương & STK masked `******`).
  4. Đơn từ cấm tự duyệt (`applicant_id === current_user_id` $\rightarrow$ vô hiệu hóa nút duyệt).
  5. Cổng nhân viên ESS (Face ID chấm công, đồng hồ thực, lịch sử).
  6. Scroll Stress Tester (50 dòng nhân viên mô phỏng xác minh Header không trôi).
- Soạn thảo Báo cáo Lỗi Tổng Quát & Bài Học Kinh Nghiệm tại `docs/reports/ui-ux-general-error-analysis-lessons-learned.md`.

### Prevention

- Cấm hardcode `role === 'ROLE_ADMIN'` để cấp quyền trong frontend; chỉ dựa vào `hasPermission(permissionCode)`.
- Khi thiết kế giao diện đa vai trò, luôn dựng Dynamic Prototype hoặc Preview Matrix trước để đối soát trực quan.
- Quy trình kiểm thử bắt buộc 2 bước: Independent Reviewer $\rightarrow$ Orchestrator Gate trước khi bàn giao User.

### Verification

- Build production thành công `npm run build` (exit code 0).
- Subagent Independent Reviewer (Gate G6) thẩm tra độc lập: Đạt **ACCEPTED**.
- Orchestrator nghiệm thu đạt 100%.



## IL-020 — Cuộn chuột làm trôi Top Header và trượt ngang toàn bộ trang quản trị

- Status: Resolved
- Severity: High
- Module: `frontend`
- Tags: `ui-ux`, `scroll-bug`, `sticky-header`, `app-shell`, `overflow`, `mojibake`
- First seen: 2026-10-10
- Last seen: 2026-10-10
- Recurrence: 1
- Owner/agent: Orca worker

### Symptom

- Khi người dùng cuộn chuột dọc trong các màn hình quản trị (`/admin/users`, `/admin/audit-logs`...), Top Header màu trắng và tiêu đề trang bị cuộn trôi lên trên khỏi viewport (`headerTop = -190px`), người dùng mất thanh công cụ.
- Khi người dùng vuốt chuột ngang/touchpad hoặc kéo thanh cuộn dưới đáy, toàn bộ trang web (bao gồm cả Header) bị trượt ngang theo (`window-level pan`), tạo cảm giác layout bị xô lệch, vỡ giao diện.
- Bảng hiển thị xuất hiện lỗi Mojibake tiếng Việt `NhÃ¢n viÃªn Scale` do proxy thiếu cấu hình charset.

### Root cause

- `AdminLayout.jsx` sử dụng `min-h-screen` với `overflow-x-hidden` trên container cha, khiến `position: sticky` của `<header>` bị vô hiệu hóa theo tiêu chuẩn CSS. Cả trang web bị cuộn ở cấp độ window thay vì cuộn nội bộ trong container.
- Thuộc tính `overflow` của flex parent chưa khóa cứng viewport `100vh`, cho phép bảng con phình to vượt quá 100vw và kích hoạt window horizontal scrollbar.

### Resolution

- Tái cấu trúc cả hai layout (`AdminLayout.jsx` và `EmployeeLayout.jsx`) sang kiến trúc Enterprise App Shell chuẩn: Khóa cứng `h-screen max-h-screen overflow-hidden flex`.
- Tách Header/Navbar thành thành phần cố định (`h-16 shrink-0 z-20/z-30 shadow-xs`) nằm ngoài vùng scroll; Sidebar cố định `w-64 h-full shrink-0`.
- Vùng cuộn duy nhất là `<main className="flex-1 overflow-y-auto overflow-x-hidden">` ở cả cổng Admin và cổng Nhân viên.
- Gắn `sticky top-0 z-10 bg-slate-50 border-b` cho tiêu đề bảng (`<thead>`).
- Trong `index.css`: dùng `overflow-x: hidden; min-height: 100%` để chỉ khóa cứng tràn ngang, tuyệt đối không dùng `overflow: hidden` toàn cục làm đóng băng cuộn dọc của các trang.
- Bổ sung hàm tiện ích `cleanVietnameseText` tự động decode Mojibake UTF-8 bytes và thêm `charset utf-8;` vào `frontend/nginx.conf`.

### Prevention

- Không dùng `min-h-screen` cho ứng dụng quản trị phức tạp có fixed header/sidebar; luôn dùng Viewport-Locked App Shell (`h-screen overflow-hidden`).
- Không đặt `overflow: hidden` trên `html, body` ở cấp toàn cục; chỉ đặt `overflow-x: hidden`.
- Bất kỳ layout nào áp dụng app-shell phải đảm bảo `<main>` có `overflow-y-auto`.

### Verification

- Đo đạc qua Playwright headless:
  + Trang Admin `/admin/users`: `headerTop = 0` (bất biến khi cuộn main xuống 300px), `firstUserName = "Nhân viên Scale #1200"`, `scrollX = 0`.
  + Trang Nhân viên `/employee/dashboard`: `canScrollBefore = true`, `currentScrollTop = 386.66px` (cuộn mượt mà), `headerTop = 0` (Navbar cố định ở đỉnh), `windowScrollX = 0`, `windowScrollY = 0`.
- Deploy trực tiếp vào container Docker `attendance-frontend` và kiểm tra trực quan screenshot cả 2 phân hệ.

## IL-010 — Form nhân sự lộ vai trò phân quyền (System Role) và chức danh (Job Title) cho người dùng

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `personnel-form`, `role-leak`, `job-title`, `ux`, `rbac`, `openapi-contract`
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 0
- Owner/agent: Orca worker (task_e40e2d2514e6)

### Symptom

- `/admin/users/add` có section `Chức danh chuyên môn (Job Title)` và `Vai trò phân quyền hệ thống (System Role)`, trong đó field System Role bị `disabled` chỉ để hiển thị (dead UI).
- Option của dropdown Job Title render Tag vai trò (`getRoleLabel(j.defaultRole)`) và Tag `Cấp {j.level}` — dữ liệu kỹ thuật RBAC lọt vào màn hình nhân sự.
- `/admin/users`: cột `Vai trò` render `getRoleLabel(u.role)`; badge tím cạnh tên nhân viên render `u.jobTitle`; modal sửa có lặp lại cặp Job Title + System Role.
- `/admin/departments` modal danh sách nhân sự có cột `Vai trò` render `getRoleLabel(m.role)`.
- `AdminLayout` hiển thị `getRoleLabel(role)` dưới tên tài khoản đang đăng nhập; chip header rẽ nhánh theo role.

### Reproduction

- Đăng nhập tài khoản `ROLE_ADMIN` → mở `/admin/users/add`, xem khối grid 2 cột giữa form.
- Mở `/admin/users`, xem header cột và badge cạnh tên nhân viên; bấm sửa 1 nhân viên để xem modal.
- Mở `/admin/departments` → chi tiết phòng ban → bảng Nhân sự.

### Root cause

- Verified root cause: form nhân sự bê nguyên mô hình RBAC của backend (`role`, `jobTitle`, `jobTitleId`, `level`) ra UI để người dùng cuối chọn, dù các field này là dữ liệu kỹ thuật hệ thống; backend convention là tự suy ra `role` từ `defaultRole` của chức danh nên UI render thành nội dung chết.
- Verified (theo OpenAPI `User` là request body của `POST /api/v1/admin/users` và `PUT /api/v1/admin/users/{id}`): schema **không có mảng `required`**, tức `role`, `jobTitle`, `jobTitleEntity`, `jobTitleId`, `level` đều optional theo contract.
- Đây là biến thể lặp lại của cùng một pattern đã ghi ở IL-005: sửa form nhưng bỏ sót các bề mặt hiển thị cùng dữ liệu ở list/badge/table/sidebar.

### Resolution / workaround

- Quyết định API contract: vì `User` không có field required, **loại bỏ hoàn toàn** `role` / `jobTitle` / `jobTitleEntity` / `jobTitleId` khỏi payload của cả create và update; không gửi default kỹ thuật nào. Không sửa backend và không sửa OpenAPI generated.
- `AddUser.jsx`: xóa 2 `Form.Item`, xóa state `jobTitles`, xóa lời gọi `metadataApi.getAllJobTitles()`, xóa `handleJobTitleChange`; grid còn lại chuyển từ `grid-cols-1 md:grid-cols-2` sang `grid-cols-1 sm:grid-cols-2` cho 2 trường Ca lương.
- `ManageUsers.jsx`: xóa cột `Vai trò`, badge `u.jobTitle`, `colSpan` 8→7, bỏ `getAllJobTitles` khỏi `loadData`, xóa cặp Form.Item Job Title + System Role trong modal sửa và `handleEditJobTitleChange`; bỏ import không dùng (`Briefcase`, `Shield`, `HelpCircle`, `Tag`, `getRoleLabel`, `ROLE_OPTIONS`, `metadataApi`).
- `ManageDepartments.jsx`: bỏ cột `Vai trò` trong bảng nhân sự phòng ban.
- `AdminLayout.jsx`: bỏ nhãn vai trò dưới tên tài khoản (thay bằng mã nhân viên `employeeCode`), chip header rẽ nhánh theo role → nhãn tĩnh `Cổng quản trị hệ thống`.
- Giữ nguyên tab `Danh mục Chức danh Doanh nghiệp` trong `/admin/metadata` cùng toàn bộ `metadataApi.getAllJobTitles/createJobTitle/...`: đây là màn hình quản trị danh mục (`titleCode`, `level`, `defaultRole`) nên `level`/`defaultRole` là thuộc tính cấu hình bắt buộc nhập tay, không phải dữ liệu hiển thị cho người dùng phổ thông.

### Prevention

- Trước khi kết thúc task ẩn field, grep toàn bộ `frontend/src` cho `getRoleLabel`, `ROLE_OPTIONS`, `jobTitle`, `u.role`, `Cấp`, `Vai trò`, `System Role` và xử lý **mọi** bề mặt hiển thị (form, list, badge, table, sidebar, tooltip, placeholder) — mở rộng checklist IL-005 Prevention cho role/jobTitle.
- Phân biệt bắt buộc: `role` dùng cho route guard/authorization nội bộ (`ProtectedRoute`, `App.jsx`, `AuthContext`, nav menu, `isAdmin`) được giữ nguyên; chỉ cấm **render** trong màn hình user-facing nhân sự.
- Mọi màn hình quản trị danh mục (metadata catalog) được phép hiển thị `level`/`defaultRole` vì đó là thuộc tính cấu hình bắt buộc nhập theo AGENTS §9.
- Trước khi sửa payload API phải đọc `required` trong OpenAPI schema; không suy đoán contract từ backend source (AGENTS §4/§7).

### Verification

- `npm.cmd run lint` exit 0 (không error, chỉ warning pre-existing); `npm.cmd run build` pass, `dist` rebuild 2026-10-03.
- Grep `frontend/src` không còn `getRoleLabel`/`ROLE_OPTIONS`/`jobTitle`/`Vai trò`/`Chức danh`/`Cấp` trong `AddUser.jsx`, `ManageUsers.jsx`, `ManageDepartments.jsx`; chỉ còn 2 comment giải thích trong `AddUser.jsx`/`ManageUsers.jsx` và `ShieldAlert` của menu Nhật ký kiểm toán trong `AdminLayout.jsx`.
- `metadataApi.js` không bị sửa; OpenAPI không bị sửa; backend không bị sửa.

### History

- 2026-10-03: ghi nhận và sửa trong task dứt điểm UX/API flow form nhân sự theo phản hồi user.

## IL-004 — Form chi nhánh bắt người dùng nhập Vĩ độ/Kinh độ (WGS-84) khó hiểu

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `branch-form`, `ux`, `geofence`, `latitude-longitude`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_363d495a24cd)

### Symptom

- Form tạo/sửa chi nhánh (`ManageBranches.jsx`) hiển thị hai ô bắt buộc `Vĩ độ (Latitude - WGS-84)` / `Kinh độ (Longitude - WGS-84)` dạng nhập số tay; người dùng phổ thông không hiểu WGS-84 và dễ nhập sai.
- Trường `accuracyToleranceMeters` có trong payload nhưng không có input tương ứng nên bị kẹt ở giá trị mặc định 50 mà UI không cho biết.
- Các nhãn `Bán kính hàng rào Geofence`, `Ngưỡng sai số GPS tối đa`, `Phương thức xác thực địa điểm`, `Dải IP`, `Wi-Fi SSID` thiếu help text, người dùng không biết chọn giá trị nào.

### Reproduction

- Mở `/admin/branches` → Thêm đơn vị / Chỉnh sửa → xem Section 2 và 3 của modal.

### Root cause

- Verified root cause: UI phơi bày trực tiếp field kỹ thuật backend (latitude/longitude WGS-84, Geofence, GPS accuracy, verificationMode) thay vì luồng chọn vị trí thân thiện (địa chỉ + bản đồ + GPS).

### Resolution / workaround

- Ẩn ô nhập tay latitude/longitude; giữ chúng ở form state (hidden Form.Item) để payload API không đổi. Thêm thẻ `Vị trí đã chọn` hiển thị địa chỉ + hướng dẫn chọn bằng tìm kiếm/GPS/bản đồ; không lộ tọa độ kỹ thuật mặc định.
- Đổi nhãn thân thiện: `Bán kính cho phép chấm công`, `Sai số định vị tối đa cho phép`, `Cách xác nhận nhân viên có mặt`, `Dải địa chỉ IP công ty`, `Tên Wi-Fi công ty`, kèm tooltip/extra ví dụ.
- Đưa `accuracyToleranceMeters` vào mục `Cài đặt nâng cao` có thể thu gọn để không mất dữ liệu API mà không làm rối người dùng phổ thông.

### Prevention

- Khi thêm field kỹ thuật (tọa độ, ngưỡng, enum backend), luôn bọc bằng label/help text tiếng Việt và ưu tiên chọn qua bản đồ/danh sách; không bắt nhập số/toạ độ tay.
- Giữ field kỹ thuật ở form state/request ngay cả khi ẩn khỏi UI để không phá vỡ API contract.

### Verification

- `npm run lint` pass, `npm run build` pass (dist rebuild 2026-10-02).
- Enum hiển thị vẫn qua `displayLabels.js`; không sửa OpenAPI thủ công; payload `handleSubmit` giữ nguyên các field.

### History

- 2026-10-02: ghi nhận và sửa trong task review UX form chi nhánh.
- 2026-10-02: loại bỏ dòng tọa độ kỹ thuật còn sót khỏi thẻ vị trí sau review UX theo người dùng phổ thông.
- 2026-10-02: audit toàn diện phát hiện tọa độ thô còn sót ở bảng danh sách và FaceCamera; đã sửa trong IL-005 (task_16482ec83433).

## IL-001 — API đơn từ trả HTTP 500 khi audit Frontend

- Status: Open
- Severity: High
- Module: `core-backend`, `frontend`
- Tags: `leave-api`, `http-500`, `playwright`, `runtime`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: TBD

### Symptom

- `/admin/leaves` và `/employee/leaves` nhận HTTP 500 từ API đơn từ trong Playwright audit.
- UI vẫn render layout và trạng thái rỗng nhưng không tải được dữ liệu.

### Reproduction

- Khởi chạy backend, đăng nhập bằng tài khoản test và mở hai route trên bằng Frontend Vite.
- Kiểm tra Network/console, một hoặc nhiều request trong nhóm tải leave data trả 500.

### Root cause

- Verified root cause: chưa xác định; cần kiểm tra log backend và contract OpenAPI.
- Hypothesis: lỗi runtime hoặc dữ liệu backend, không kết luận từ riêng UI.

### Resolution / workaround

- Frontend hiển thị trạng thái không có dữ liệu và thông báo lỗi thay vì làm hỏng toàn bộ page.

### Prevention

- Backend bổ sung test cho endpoint đơn từ và kiểm tra log trước khi kết luận UI lỗi.
- E2E dùng fixture dữ liệu ổn định cho leave/shift-change/correction.

### Verification

- Playwright xác nhận route không rỗng, không redirect và không tràn ngang; lỗi 500 vẫn tái hiện.

### History

- 2026-10-02: ghi nhận trong Playwright audit; chờ backend điều tra.

## IL-002 — Camera không được hỗ trợ trong Playwright headless

- Status: Workaround
- Severity: Medium
- Module: `frontend`, `ai-face-service`
- Tags: `camera`, `playwright`, `headless`, `face-verification`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: TBD

### Symptom

- `/employee/dashboard` ghi `NotSupportedError` khi component camera khởi tạo trong Chromium headless.

### Root cause

- Verified root cause: môi trường headless không cung cấp thiết bị camera thật cho luồng kiểm thử hiện tại.

### Resolution / workaround

- Không đánh dấu nhận diện thất bại chỉ dựa trên lỗi camera trong headless audit.
- Dùng mock camera hoặc browser/device có camera khi cần xác minh luồng thật.

### Prevention

- Tách UI smoke test khỏi camera integration test.
- Chuẩn bị fixture/mock media stream cho E2E camera.

### Verification

- Playwright xác nhận page vẫn render; chỉ camera capability bị giới hạn.

### History

- 2026-10-02: ghi nhận trong Playwright audit.

## IL-003 — Ant Design deprecated props gây console warning

- Status: Resolved
- Severity: Low
- Module: `frontend`
- Tags: `antd`, `deprecated`, `console-warning`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Console warning với `destroyOnClose`, `bodyStyle` và static message context.

### Root cause

- Frontend dùng API cũ của Ant Design và static message thay vì context message.

### Resolution

- Đổi sang `destroyOnHidden`, `styles.body` và `App.useApp()` tại trang quản lý đơn từ.

### Prevention

- Khi nâng version Ant Design, chạy lint/build và Playwright console audit.
- Không thêm lại prop API đã deprecated.

### Verification

- Không còn `destroyOnClose` hoặc `bodyStyle` trong `frontend/src`.
- Playwright không còn warning deprecated tương ứng.

### History

- 2026-10-02: đã sửa và xác minh.
- 2026-10-02: audit UI/UX toàn diện (task_16482ec83433) phát hiện static `message` antd vẫn còn ở 6 file (EmployeeLeaves, EmployeeDashboard, ManageSchedules, Payroll, ManageMetadata, AddUser) + `RefreshCw` chưa import gây crash khi danh sách metadata rỗng + import thừa; đã chuyển sang `App.useApp()`, bổ sung import, xóa import thừa. Xem IL-007.

## IL-005 — Tọa độ kỹ thuật còn sót ở bảng chi nhánh và trạng thái GPS FaceCamera

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `branch-table`, `face-camera`, `ux`, `geofence`, `latitude-longitude`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Bảng `/admin/branches` (ManageBranches.jsx) hiển thị `latitude.toFixed(4), longitude.toFixed(4)` dạng font-mono dưới mỗi địa chỉ, dù form đã ẩn nhập tay theo IL-004.
- FaceCamera hiển thị `GPS: lat, lng` trong badge trạng thái cho nhân viên phổ thông.

### Reproduction

- Mở `/admin/branches` → tab Danh sách → cột địa chỉ. Chấm công ở `/employee/dashboard` khi GPS đã bật.

### Root cause

- Verified root cause: IL-004 chỉ xử lý form nhập liệu, bỏ sót các bề mặt hiển thị tọa độ thô khác (table cell, GPS status badge).

### Resolution / workaround

- Bảng chi nhánh: thay cặp số bằng nhãn `Đã ghim vị trí` + link `Xem bản đồ` (mở Google Maps); giữ link, bỏ số.
- FaceCamera: badge GPS báo `Đã xác định vị trí GPS` thay vì in tọa độ; tọa độ vẫn gửi trong payload API.

### Prevention

- Khi ẩn field kỹ thuật khỏi form, rà soát toàn bộ bề mặt hiển thị cùng dữ liệu (table, badge, tooltip, export) trong cùng task.
- Áp dụng checklist IL-004 Prevention cho mọi field tọa độ/ngưỡng/enum backend.

### Verification

- `npm run lint` pass (exit 0), `npm run build` pass (dist rebuild 2026-10-02).
- Không còn `toFixed(4)` hiển thị tọa độ cho người dùng trong `frontend/src` (chỉ còn xử lý nội bộ khi lưu/chọn vị trí).

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-006 — Tài khoản ROLE_EXECUTIVE bị điều hướng sai sau đăng nhập/đổi mật khẩu

- Status: Resolved
- Severity: High
- Module: `frontend`
- Tags: `role-redirect`, `executive`, `login`, `navigation`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Đăng nhập bằng tài khoản Ban lãnh đạo bị đưa về `/employee/dashboard` thay vì `/admin/dashboard` (Login.jsx chỉ rẽ ADMIN/MANAGER).
- Đổi mật khẩu xong cũng rẽ sai tương tự (ChangePassword.jsx); nút `Trang Quản trị` trong EmployeeLayout ẩn với EXECUTIVE.

### Reproduction

- Đăng nhập role ROLE_EXECUTIVE → quan sát route sau login; đổi mật khẩu → quan sát redirect; mở cổng nhân viên bằng tài khoản lãnh đạo.

### Root cause

- Verified root cause: ba điểm rẽ nhánh role liệt kê thiếu `ROLE_EXECUTIVE` dù App.jsx/ProtectedRoute đã cho phép role này vào `/admin`.

### Resolution / workaround

- Bổ sung `ROLE_EXECUTIVE` vào điều kiện redirect ở Login.jsx, ChangePassword.jsx; EmployeeLayout hiển thị nút Trang Quản trị cho cả 3 role quản trị.
- Xóa khối hiển thị mật khẩu demo (`admin123`) khỏi trang Login, thay bằng link quên mật khẩu.

### Prevention

- Khi thêm role mới, grep toàn bộ `ROLE_` trong `frontend/src` và cập nhật mọi điểm rẽ nhánh, không chỉ route guard.
- Không hiển thị credential mặc định trên UI đăng nhập.

### Verification

- `npm run lint` pass, `npm run build` pass (2026-10-02). Kiểm tra tĩnh 3 file đã bao gồm ROLE_EXECUTIVE.

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-007 — Static antd message, import thiếu/thừa và crash khi metadata rỗng

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `antd`, `deprecated`, `import`, `runtime-crash`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 1
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- 6 file dùng static `message` từ antd (gây console warning theo IL-003): EmployeeLeaves, EmployeeDashboard, ManageSchedules, Payroll, ManageMetadata, AddUser.
- ManageMetadata render `<RefreshCw />` khi danh sách rỗng nhưng chưa import → crash runtime khi filter không khớp.
- Import thừa: Search/UserCheck (ManageSchedules), Send/XCircle (EmployeeDashboard), Bar (AdminDashboard), CheckCircle/XCircle/Shield/CornerDownRight (ManageBranches), Tooltip (ManageMetadata), Search (AuditLogs).

### Reproduction

- Mở `/admin/metadata` khi bộ lọc không khớp bản ghi nào → crash. Mở console ở các trang còn lại thấy warning static message.

### Root cause

- Verified root cause: IL-003 chỉ sửa trang quản lý đơn từ, các page khác vẫn dùng API message cũ; import RefreshCw bị sót khi thêm empty-state.

### Resolution / workaround

- Chuyển toàn bộ sang `App.useApp()` (đã xác minh `main.jsx` bọc `<AntdApp>` toàn app).
- Bổ sung import RefreshCw; xóa import không dùng.
- ManageMetadata `getStatusTag` so sánh theo mã `status === 'ACTIVE'` thay vì so chuỗi nhãn tiếng Việt; hệ số lương lễ tính động từ `payMultiplier` thay vì cứng `300%`.
- AddUser dùng `getRoleLabel()` cho 4 Tag vai trò thay vì nhãn cứng.

### Prevention

- Mở rộng checklist IL-003 cho mọi file mới/sửa: cấm `import { message } from 'antd'`, bắt buộc `App.useApp()`.
- Empty-state nào dùng icon phải kiểm tra import trước khi kết thúc task.

### Verification

- `npm run lint` exit 0, không còn lỗi `jsx-no-undef`; `npm run build` pass (2026-10-02).

### History

- 2026-10-02: tái diễn pattern IL-003 trên diện rộng; ghi nhận Recurrence 1 và sửa trong audit UI/UX toàn diện.

## IL-008 — Thiếu trạng thái loading/error/retry và lỗi UX nhỏ trên 5 page

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `loading-state`, `error-state`, `retry`, `colspan`, `form-ux`, `a11y`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- ManageLeaves, EmployeeLeaves, ManageSchedules, Payroll, EmployeeDashboard: khi API lỗi (ví dụ HTTP 500 đơn từ như IL-001) chỉ hiện dòng trống, không có banner lỗi/nút thử lại; bảng hiện text rỗng ngay cả khi đang tải.
- Form giải trình bắt nhập tay `attendanceId` số trong khi không nơi nào hiển thị ID.
- Form nghỉ phép gửi `type=OT` thay vì mã chuẩn `TANG_CA` trong displayLabels.
- colSpan lệch số cột: ManageSchedules 6/5, ManageLeaves corrections 6/5, EmployeeLeaves corrections 5/4, Payroll 10/9.
- Tiêu đề `Phân Công Ca Làm Việc (Schedules)` ghép tiếng Anh trong ngoặc; cột tổng giờ hiện `Xp` khó hiểu; select tháng/năm và tab chế độ camera thiếu aria-label.

### Reproduction

- Ngắt API hoặc mở khi backend 500 → các page trên không báo lỗi. Mở modal giải trình → không biết điền ID nào.

### Root cause

- Verified root cause: các page chỉ xử lý empty mà không phân biệt loading/error; form dùng field kỹ thuật thay vì chọn từ dữ liệu sẵn có.

### Resolution / workaround

- Thêm `loadError` + banner `role="alert"` + nút Thử lại và hàng loading cho cả 5 page; empty-text phân biệt 3 trạng thái.
- Form giải trình: Select buổi công từ `reportApi.getPersonalHistory()` (`Ngày — Vào/Ra`), giữ `attendanceId` làm value gửi API.
- Loại đơn dùng `LEAVE_REQUEST_TYPE_OPTIONS` (chuẩn `TANG_CA`); sửa colSpan đúng số cột; bỏ `(Schedules)`; `Xp` → `phút`; bổ sung aria-label/select và `role=tablist/tab`.

### Prevention

- Mọi table/list mới phải có đủ 3 trạng thái loading/error/empty + retry; colSpan phải bằng số cột header (kiểm tra khi review).
- Form không bắt nhập ID kỹ thuật nếu UI không hiển thị ID đó; ưu tiên Select từ dữ liệu đã tải.

### Verification

- `npm run lint` exit 0, `npm run build` pass (dist rebuild 2026-10-02).

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-009 — Ghi shell trực tiếp làm rỗng 5 file frontend, phải khôi phục bằng viết lại

- Status: Resolved
- Severity: Critical
- Module: `frontend`, `docs`
- Tags: `process`, `data-loss`, `shell-write`, `recovery`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Lệnh PowerShell dùng `WriteAllText` với biểu thức `-replace` lỗi đã ghi đè 5 file (`ManageLeaves`, `EmployeeLeaves`, `ManageSchedules`, `Payroll`, `EmployeeDashboard`) thành 0 byte.

### Reproduction

- Chạy script thay thế `catch (err)` bằng shell thay vì công cụ edit chuyên dụng; toán tử `-replace` nhận sai số tham số, biến kết quả thành mảng rỗng và vẫn ghi file.

### Root cause

- Verified root cause: vi phạm nguyên tắc dùng công cụ file chuyên dụng; script không kiểm tra nội dung trước khi ghi và không có backup.

### Resolution / workaround

- Viết lại toàn bộ 5 file bằng công cụ `write` từ nội dung đã đọc trong phiên audit kèm mọi fix đã áp dụng; xác minh kích thước, lint và build lại.

### Prevention

- Tuyệt đối không dùng shell (`Set-Content`, `WriteAllText`, redirect `>`) để sửa file; chỉ dùng công cụ edit/write.
- Mọi script batch chạm vào file phải dry-run/in nội dung trước khi ghi; dừng ngay khi có lỗi toán tử.

### Verification

- 5 file khôi phục đúng dung lượng; `npm run lint` exit 0; `npm run build` pass (2026-10-02).

### History

- 2026-10-02: ghi nhận và khắc phục trong cùng task audit.
## IL-012 - Row-level scope ban dau dung department string va role, co nguy co lo tenant

- Status: Mitigated / In progress
- Severity: Critical
- Module: core-backend, database
- Tags: multi-tenant, authorization, data-scope, IDOR
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 0

### Symptom

- Mot so endpoint tung dung findAll va so sanh ten phong ban, khong dam bao truong phong chi thay phong truc tiep.

### Resolution / Prevention

- Them tenant schema V7-V10 va DataScopeService.
- Truong phong chi lay department co manager_id la chinh minh; lanh dao chi nhanh moi di xuong cay chi nhanh.
- Khong dung department string cho authorization; moi endpoint moi phai co tenant va scope backend.

### Verification

- Truong phong HN: user 6. Lanh dao chi nhanh HN: user 6,9. Nhan vien IT: user 5.
- Maven compile, Docker startup va Flyway v10 pass.

### Pending

- Scoped query cho schedule, remote check-in, business trip, payroll va audit search.

## IL-013 - Them nhieu @PrePersist gay loi startup

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: jpa, lifecycle, startup
- First seen: 2026-10-03
- Recurrence: 0

### Root cause / Resolution

- Them callback tenant trung voi callback hien co cua LeaveRequest lam Hibernate fail khi khoi tao EntityManager. Da gop vao callback hien co.

### Prevention / Verification

- Kiem tra callback lifecycle truoc khi them moi; backend compile va container start sau V10 da pass.
## IL-014 - Bundle frontend cu va API client sai endpoint lam UI loi

- Status: Resolved
- Severity: High
- Module: frontend, core-backend
- Tags: ui-bundle, api-contract, stale-image, endpoint
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 1 (lien quan pattern IL-010: sua UI nhung bo sot bundle/deploy)

### Symptom

- Man hinh them nhan vien van hien Job Title/System Role/Cấp do container frontend dang phuc vu bundle cu.
- Trang phe duyet don goi `/corrections/all` va `/shift-requests/all`, backend khong co route va tra 500.

### Verified root cause

- Frontend source da bo field ky thuat nhung image dang chay chua duoc rebuild.
- API client khong dong bo voi contract route `/pending` va POST approve/reject cua backend.

### Resolution

- Rebuild frontend image sau khi sua source.
- Doi client sang `/pending`, POST `/{id}/approve` va POST `/{id}/reject`.
- Them kiem tra DataScopeService cho pending/approve/reject doi ca.

### Prevention

- Sau moi thay doi UI phai build image va xac nhan hash asset/container dang phuc vu.
- Moi API client phai doi chieu OpenAPI/controller mapping; khong dat route `/all` hoac `/status` theo suy doan.

### Verification

- `npm run lint` pass (chi con warning hien huu), `npm run build` pass.
- Docker frontend/backend build va startup pass.
- `/api/v1/corrections/pending` va `/api/v1/shift-requests/pending` tra HTTP 200 qua frontend proxy.

## IL-016 - Role hard-code bằng chuỗi trong authorization

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: authorization, enum, role, maintainability
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Resolution / Prevention

- Thêm `UserRole` làm canonical enum, có `value()` cho DB/JWT và `fromValue()` cho dữ liệu cũ.
- Thay authorization/runtime comparison bằng enum; role từ request được normalize trước khi lưu.

### Verification

- Backend compile pass sau khi chuẩn hóa.

### Pending

- Có thể chuyển column `users.role` sang `@Enumerated(EnumType.STRING)` ở migration riêng sau khi kiểm tra API compatibility.

## IL-017 - Màn hình quản lý đơn trắng khi một API phụ trả lỗi

- Status: Resolved
- Severity: High
- Module: frontend, core-backend
- Tags: ui, partial-failure, api, leaves
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Root cause / Resolution

- Bundle cũ gọi `/shift-requests/all` và `/corrections/all`; backend trả 500, `Promise.all` làm toàn bộ loader reject.
- Đồng bộ API client về `/pending`, đổi màn hình sang `Promise.allSettled` để lỗi một tab không làm trắng toàn trang.

### Verification

- Frontend lint pass; Docker frontend rebuild/restart.
- Log mới ghi nhận `/shift-requests/pending`, `/corrections/pending`, `/leaves/all` đều HTTP 200.

### Pending

- Bổ sung E2E test với từng API trả 401/403/500.

## IL-019 - Cột nhân viên trống trên màn hình phê duyệt đơn

- Status: Resolved
- Severity: Medium
- Module: frontend
- Tags: api-mapping, ui, leaves, dto
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Root cause / Resolution

- Backend DTO dùng `userName`; frontend đọc `employeeName`. Correction trả entity có `user.fullName` và timestamp `requestedCheckInTime`.
- Thêm normalize adapter tại `ManageLeaves.jsx` cho leave, shift request và correction.

### Prevention / Verification

- Đối chiếu response schema trước khi bind UI; không tự đặt tên field khác contract.
- Frontend lint/build pass.

## IL-018 - Status nghiệp vụ bị hard-code bằng chuỗi

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: enum, status, authorization, maintainability
- First seen: 2026-10-04
- Last seen: 2026-10-11
- Recurrence: 1

### Resolution / Prevention

- Tập trung toàn bộ enum công khai của backend vào `com.attendance.enums`, gồm enum nghiệp vụ, trạng thái xử lý AI và trạng thái idempotency.
- Chuẩn hóa so sánh/ghi trạng thái workflow qua enum và `PersistedStatus`; không thêm literal trạng thái trong service.
- Status từ request/API được normalize qua enum trước khi lưu; literal chỉ còn ở định nghĩa enum hoặc boundary tương thích persistence/query.

### Verification

- `mvn -q -DskipTests compile` pass sau khi chuẩn hóa enum vào package trung tâm.
- `mvn -q -Dtest=DisbursementWorkflowTest,TimesheetServiceTest test` pass sau khi chuyển entity, fixture và matcher sang enum typed.
- `mvn -q test` pass: 14 test suite, 72 test, 0 failure, 0 error.

### Pending

- Tiếp tục bổ sung test âm cho enum mới khi thêm trạng thái nghiệp vụ mới.

### Recurrence history

- 2026-10-11: Phát hiện enum phân tán ở `model`, `exception`, `statemachine` và enum lồng trong service; nguyên nhân là chưa có namespace chung bắt buộc.
- Prevention: enum mới phải đặt trong `com.attendance.enums`; kiểm tra bằng `rg` không để khai báo `enum` ở package backend khác, trừ enum nội bộ có lý do được ghi nhận.
- 2026-10-11: Chuyển toàn bộ field trạng thái entity sang enum + `EnumType.STRING`; DTO/API chỉ dùng chuỗi ở boundary.

## IL-015 - Mot so luong van hanh con query ngoai tenant/scope

- Status: Resolved (phase 2)
- Severity: Critical
- Module: core-backend
- Tags: multi-tenant, data-scope, IDOR, schedule, attendance, payroll
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Symptom

- Schedule, remote check-in, manual checkout, shift va report/payroll con dung query khong co tenant/scope o boundary.

### Root cause / Resolution / Prevention

- Phase foundation chua bao phu cac endpoint van hanh phu.
- Bo sung repository method theo tenant, user, khoang ngay va trang thai; dung `DataScopeService.canAccessUser` truoc moi target ID.
- Payroll/export query truc tiep theo tenant va `visibleUserIds`, khong loc tre sau khi tinh toan.

### Verification

- `mvn -q -DskipTests compile` pass.
- Da ghi sequence diagram phase 2 va ho so milestone 2.

### Pending

- Business trip, payroll snapshot va audit search can phase API rieng; chay smoke matrix sau deploy.

## IL-021 - Role bypass và hở phân quyền route do toán tử OR trong ProtectedRoute kèm thiếu phân quyền in-page

- Status: Resolved
- Severity: High
- Module: frontend
- Tags: rbac, security, protected-route, permissions, SoD
- First seen: 2026-10-10
- Last seen: 2026-10-10
- Recurrence: 0

### Symptom
- Người dùng có vai trò `ROLE_ADMIN` hoặc các vai trò quản lý có thể gõ trực tiếp URL vào các phân hệ bị cấm (như Bảng lương `/admin/payroll`, Xếp lịch `/admin/schedules`) dù không có quyền (`payroll:calculate`, `payroll:read_all`).
- Các trang quản trị (`ManageBranches`, `ManageDepartments`, `ManageShifts`, `Payroll`) tồn tại các cờ bypass `isAdmin ||` hoặc `isExecutiveOrAdmin`.
- Điều hướng sau đăng nhập thiếu xử lý cho `ROLE_HR_OFFICER` và `ROLE_PAYROLL_OFFICER`, dẫn đến việc bị rơi vào Cổng Nhân viên và không có lối chuyển sang Cổng Quản trị.

### Root cause
- `ProtectedRoute.jsx` sử dụng logic lỏng lẻo `isAuthorized = (roleMatches || permissionMatches)`. Do đó, người dùng thỏa mãn `allowedRoles` (như ROLE_ADMIN) sẽ tự động bypass qua mọi điều kiện `allowedPermissions`.
- Các trang con chưa áp dụng nguyên tắc kiểm tra quyền hạt nhân tuyệt đối, còn dựa dẫm vào tên Role kỹ thuật.

### Resolution
- Chuẩn hóa `ProtectedRoute.jsx`: đổi thành `isAuthorized = roleMatches && permissionMatches` (bắt buộc thỏa mãn cả Role và Permission hạt nhân).
- Bọc 100% các route con của `/admin` trong `App.jsx` bằng `allowedPermissions` chuẩn theo RBAC UI Presentation Contract v6.0.
- Loại bỏ hoàn toàn các cờ `isAdmin ||` và `isExecutiveOrAdmin` tại `ManageBranches.jsx`, `ManageDepartments.jsx`, `ManageShifts.jsx`, `Payroll.jsx`.
- Thêm điều hướng đúng cho `ROLE_HR_OFFICER` (`/admin/dashboard`) và `ROLE_PAYROLL_OFFICER` (`/admin/payroll`) trong `Login.jsx`, `ChangePassword.jsx`, `App.jsx`.
- Nút Xuất UNC và Sinh khóa PKI trong `Payroll.jsx` được ràng buộc chặt chẽ với quyền `payroll:export_unc` và `payroll:sign_lock`.

### Prevention
- Không bao giờ dùng toán tử `||` giữa roleMatches và permissionMatches trong route guards.
- Mọi nút bấm, modal và luồng nghiệp vụ trên frontend chỉ được phép kiểm tra `hasPermission('scope:action')`, cấm bypass bằng vai trò kỹ thuật.

### Verification
- Subagent Reviewer độc lập (Gate G6) nghiệm thu: ACCEPTED.
- Playwright E2E xác thực trên trình duyệt:
  + Admin gõ `/admin/payroll` bị chặn và đẩy về `/admin/dashboard`.
  + Admin vào `/admin/users` thấy lương masked `******`.
  + Kế toán gõ `/admin/metadata` bị chặn và đẩy về `/admin/dashboard`.
  + Cổng Nhân viên cuộn mượt mà (`scrollTop = 400px`, `empNavDiff = 0`).

## IL-031 - Matrix quyền chưa được runtime thực thi đầy đủ

- Status: Workaround
- Severity: High
- Module: core-backend
- Tags: rbac, permission-scope, data-scope, job-title, authorization
- First seen: 2026-10-12
- Last seen: 2026-10-12
- Recurrence: 0

### Symptom

- Trước V28, `RbacService` fallback sang permission hard-code theo role, `UNIT_TREE` không duyệt cây đơn vị và `DataScopeService` suy phạm vi từ role legacy.
- API/bảng permission theo Job Title vẫn còn để tương thích và cần được dọn trong migration riêng, dù không còn là nguồn runtime.

### Root cause / Resolution

- Cutover trước đây chưa materialize role assignment thành permission grant có scope.
- V28 tạo `role_permission_scope_types`, `authority_sources` và `permission_grants` từ mapping role chuẩn; runtime nay fail-closed nếu không có grant hợp lệ.
- `UNIT_TREE` dùng cây phòng ban thực tế; `DataScopeService` kiểm permission với `ResourceContext` thay vì enum role.

### Prevention

- Không tuyên bố hoàn tất matrix chỉ vì UI/seed có mã quyền; mỗi permission cần endpoint enforcement và test âm scope.
- Không thêm feature quyền mới vào fallback role hoặc job title; mọi thay đổi phải đi qua task cutover có migration, kiểm thử truy cập theo SELF/phòng trực tiếp/cây đơn vị.

### Verification

- Rehearsal V28 thành công trước khi áp database Docker; Flyway đã ghi nhận V28 thành công.
- Có 270 mapping role-permission-scope và 24.660 permission grant active sau backfill.
- `mvn -q -Dtest=RbacScopeEngineTest,RbacMatrixV6Test test`, `mvn -q -DskipTests compile` và `npm.cmd run build` đều pass.
- Chi tiết phạm vi và khoảng cách còn lại: `docs/reviews/permission-implementation-gap.md`.

### Pending

- Rà soát resource-level authorization cho toàn bộ command/query theo matrix và bổ sung test âm theo scope.
- Bổ sung cấu hình permission-scope cho custom role; dọn API/bảng Job Title permission legacy bằng migration riêng.
- Chốt permission chuyên biệt cho luồng tạm ứng lương thay vì mapping chuyển tiếp.
