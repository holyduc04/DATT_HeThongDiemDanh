# Doanh nghiệp vận hành duy nhất và phạm vi dữ liệu

> Phần thiết kế đa tenant trong tài liệu này là lịch sử. Quy tắc hiện hành nằm ở [single-organization-unit-scope.md](single-organization-unit-scope.md) và ADR-005.

## Context

Hệ thống chấm công có cây chi nhánh/phòng ban và cần cô lập dữ liệu theo doanh nghiệp, cá nhân và đơn vị quản lý.

## Decision

- Dùng `tenant_id` trên `tenant_memberships` và mọi tài nguyên nghiệp vụ làm lớp cô lập doanh nghiệp.
- Dùng `manager_id` + `parent_id` để xác định phạm vi đơn vị.
- Nhân viên chỉ thấy dữ liệu của chính mình.
- Trưởng phòng chỉ thấy phòng trực tiếp được giao.
- Lãnh đạo đơn vị cha/chi nhánh mới được thấy các đơn vị con thuộc phạm vi đó.
- Không dùng tên phòng ban dạng String để phân quyền.
- Không tin `userId`, `department` hoặc scope do frontend gửi để mở rộng quyền.

## Rules

- Mọi query dữ liệu nghiệp vụ phải có điều kiện tenant và scope.
- `accounts` giữ danh tính đăng nhập toàn cục; `tenant_memberships` giữ quan hệ account–tenant–department, trạng thái việc làm và permission revision. Một account có thể có nhiều membership; token luôn chọn một membership và mang `tenant_id` đã ký.
- `tenant_memberships.tenant_id` là ranh giới tenant trực tiếp của nhân sự. `departments.tenant_id` và composite FK với branch/membership ép mọi phòng cùng doanh nghiệp; không suy tenant nhân sự qua chuỗi join tại thời điểm authorize.
- Khi điều chuyển phòng, Module `transferMembership` đóng/mở assignment và đổi pointer current assignment trong một transaction. Chuyển tenant là đóng membership cũ và tạo membership mới; dữ liệu lịch sử dùng assignment segment/snapshot tại thời điểm phát sinh.
- `tenant_bank_accounts.tenant_id` phải FK trực tiếp đến `tenants.id`: tài khoản ngân hàng nguồn là tài sản/pháp nhân của doanh nghiệp. Mandate người ký và lệnh chi dùng tài khoản nguồn phải cùng tenant với tài khoản đó.
- Tenant là pháp nhân và đơn vị settlement của payroll REGULAR. Không tạo payroll run/bảng công theo chi nhánh; điều chuyển liên chi nhánh được ghi bằng assignment segment và payroll line allocation. Chuyển tenant kết thúc membership/spell cũ và tạo membership/spell mới.
- Hồ sơ PII thuộc membership trong từng tenant, không thuộc account toàn cục. Account chỉ giữ credential/alias; legal/display name nghiệp vụ, CCCD, MST, BHXH thuộc membership profile và trường nhạy cảm phải mã hóa kèm key_id/blind index.
- Employment spell phủ pay period quyết định eligibility lương; assignment thuộc spell. Membership ENDED giữ pointer assignment chỉ đọc để truy vết, không sinh scope hay quyền ESS.
- Mỗi kỳ chỉ có một REGULAR run cấp tenant, và mỗi run chỉ có một revision APPROVED/PAID tại một thời điểm. Revision có obligation không được INVALIDATED, run có obligation/hold không được VOID; ADJUSTMENT line trỏ line gốc.
- SoD profile của một lần phê duyệt nằm ở approval subject revision; participant và stage phải khớp profile qua FK. STRICT_3 dùng ba người, TWO_EYES chỉ cho Checker và Approver cùng reviewer; decision lưu grant thực tế đã dùng.
- Grant phát sinh từ ticket phải truy được approval item; action/scope/thời hạn không vượt item hoặc nguồn cha. Delegation chỉ một cấp, không ủy quyền tiếp; direct grant chưa mở khi D01 chưa chốt.
- Event chỉ mang locator opaque. Module sở hữu sự kiện phải kiểm tenant/scope/permission khi phân giải; event, audit và receipt không tự cấp quyền.
- D10 (phòng chưa xác nhận công) là quyết định nghiệp vụ còn mở. Hiện fail closed bằng cách chặn khóa kỳ/phát hành REGULAR; không tự chuyển người thiếu công sang ADJUSTMENT.
- Mọi endpoint thao tác theo ID phải kiểm tra object thuộc scope trước khi update/delete/approve.
- `role` chỉ xác định lớp quyền tổng quát; đơn vị quản lý phải lấy từ quan hệ manager trong database.
- Tài khoản Admin kỹ thuật chỉ được xem dữ liệu nghiệp vụ khi có permission tương ứng.
- Migration dữ liệu tenant phải thực hiện bằng Flyway; không sửa OpenAPI thủ công.

## Phase 3 - Lịch sử triển khai (không dùng làm chính sách quyền mục tiêu)

Các mô tả Phase 3 dưới đây là lịch sử, đã bị thay thế về mặt đặc tả bởi matrix V11.1: Tenant Admin không toàn quyền nghiệp vụ; `system:config` thuộc tenant, không phải quyền platform. Chúng không chứng minh source hiện tại đã đáp ứng matrix.

- `ROLE_ADMIN`: Quản trị viên doanh nghiệp có tenant membership thuộc tenant X; quyền nghiệp vụ vẫn bị giới hạn theo permission/scope, không phải toàn quyền mặc định.
- Tự động hóa Onboarding Tenant: Khi tạo Tenant mới qua `TenantManagementService`, hệ thống tự sinh 5 vai trò cơ sở (`ROLE_ADMIN`, `ROLE_EXECUTIVE`, `ROLE_LINE_MANAGER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EMPLOYEE`) kèm quyền hạt nhân tương ứng và tạo sẵn 1 tài khoản Tenant Admin ban đầu (mã hóa mật khẩu BCrypt, bắt buộc đổi mật khẩu lần đầu).

## Impact
### Hồ sơ kiến trúc mục tiêu (2026-10-11)
- Context: source còn quyền phẳng/role legacy; migration và entity bảng lương có dấu hiệu không đồng nhất. Chưa kiểm schema DB vật lý.
- Đề xuất kỹ thuật: [impl/README.md](../impl/README.md) giữ modular monolith, tách authorization theo từng permission–scope và nguồn grant; tách bảng công, phê duyệt lương và thanh toán.
- Reason: tránh ghép chéo scope, role bypass và suy diễn LOCKED cũ thành đã duyệt/đã trả lương.
- Impact: chỉ là hồ sơ thiết kế, chưa migrate/đổi runtime. Trưởng phòng chỉ phòng trực tiếp; cây con cần grant UNIT_TREE rõ ràng, không suy từ chức danh hoặc manager_id đơn thuần. Các điểm cần chốt ở impl/09-verification-and-decisions.md.
- Review đặc tả tiếp theo: approval ngoài lương dùng SELF_EXCLUDED với owner/beneficiary, không có profile NONE; payroll line có component theo spell/contract segment; tài khoản nguồn ngân hàng có revision bất biến; net âm ghi ledger append-only, không tạo lệnh chi. Allocation baseline chỉ phân bổ net; hạn mức mandate là mỗi lệnh. D04/D10/D11/D12 còn là quyết định nghiệp vụ mở, không được tự suy diễn thành migration/runtime.
- Ranh giới chi trả: `bank_ref` của dòng lương là revision tài khoản nhận lương của chính membership; obligation sao chép membership/bank_ref và item phải FK về cùng người. Item gốc dùng bank_ref đã duyệt; replacement chỉ đổi revision tài khoản VERIFIED của **cùng** membership, không đổi người hưởng lương. Người lập lệnh khác người ký.
- Approval PLATFORM không đi qua subject TENANT: cấp/thu hồi quyền nền tảng dùng quy trình vận hành ngoài ứng dụng có ticket, hai account độc lập và audit; không dùng tenant NULL như wildcard. Approval legacy tự duyệt/thiếu người duyệt được cách ly chỉ đọc, không hạ chuẩn SoD mới.
- Payroll policy/formula và leave policy phải có version bất biến được tham chiếu; invitation có thể có trước account, chưa cấp quyền. Membership state/pointer ownership đã nêu trong impl/05; D10/D13/D14 vẫn chờ quyết định nghiệp vụ tương ứng. Đây là baseline thiết kế, chưa chạy migration/runtime.

### Ranh giới đặc tả permission (matrix v11.1)
- Nguồn đặc tả: `docs/presentation/rbac-presentation-matrix.md`; nội dung này là yêu cầu nghiệp vụ, không chứng minh code đã thực thi.
- Đọc ngân hàng và đọc lương hợp đồng là hai quyền độc lập; mỗi trường phải có đúng permission và scope bao phủ đối tượng. Quyền SELF không mở dữ liệu người khác.
- IT có `system:config` dùng trang cấu hình tenant; không được suy ra quyền `platform:monitoring` từ vai trò Admin.
- Người được giao/ủy quyền duyệt OT hoặc giải trình được vào menu đơn từ và đọc đúng đơn cần xử lý trong scope, không tự có quyền đọc toàn bộ danh sách.
- Quyền lập lệnh chi chỉ cho xuất UNC phục vụ thanh toán khi lệnh đó đã được người có thẩm quyền ký duyệt; không thay thế quyền duyệt chi.


Các module users, attendance, leave, correction, schedule, payroll, business trip, tenant management và audit log phải tuân thủ phân định SoD (Separation of Duties) giữa Platform và Tenant.
