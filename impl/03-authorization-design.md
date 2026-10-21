# 03. Thiết kế authorization theo matrix V11.1

## 1. Mô hình quyết định

```text
ALLOW = identity hợp lệ
    AND tenant/domain khớp
    AND tồn tại grant còn hiệu lực của đúng action bao phủ target
    AND trạng thái nghiệp vụ cho phép
    AND các invariant SoD/self-approval/ủy quyền được thỏa mãn
```

Không lấy hợp tất cả permission nhân với hợp tất cả scope. Ví dụ A có `(leave:read_scope,TENANT)` và `(leave:approve,DEPT_DIRECT,D10)` vẫn chỉ duyệt D10. Nhiều grant cùng action được hợp phạm vi, nhưng không vượt tenant hoặc điều kiện cấm. Có SELF và TENANT đồng thời không làm mất quyền rộng hợp lệ; SELF không là deny override.

## 2. Principal và đối tượng đích

- `ActorContext`: accountId, domain TENANT/PLATFORM, membershipId, tenantId, accountSecurityRevision, membershipPermissionRevision, accountStatus; TENANT bắt buộc membershipId/tenantId, PLATFORM chỉ có accountId. Không dùng entity legacy User đầy đủ làm principal.
- `ResourceContext`: tenantId, loại/id resource, ownerMembershipId, branchId, departmentId, revision, status, các chủ thể tham gia (maker, checker, beneficiary, applicant).
- Actor TENANT không chọn tenant khác bằng query/header; request filter chỉ nhận membership đã nằm trong token và kiểm account/membership revision. Tài nguyên pháp nhân như `tenant_bank_accounts` dùng tenant_id trực tiếp của chính tài nguyên.
- Quyền vận hành lịch sử không mang nghĩa grant nghiệp vụ. Admin được bàn giao là danh tính khác, không dùng cơ chế mạo danh tài khoản đặc quyền.

## 3. Scope và truy vấn

| Scope | Predicate / điều kiện target |
| --- | --- |
| SELF | ownerMembership/account đúng actor; đơn đổi ca B được xem/xác nhận nếu là participant B được chỉ định, không mở danh sách nhân sự toàn tenant |
| DEPT_DIRECT | `target.department_id` bằng phòng được bổ nhiệm, target và actor membership cùng tenant; không duyệt con. Dữ liệu lịch sử dùng assignment segment/snapshot tại thời điểm phát sinh, không dùng phòng hiện tại để mở rộng hồi tố. |
| UNIT_TREE | target nằm trong cây đơn vị root đã cấp; root có `target_kind=BRANCH/DEPARTMENT`, cùng tenant, cây không chu kỳ |
| ASSIGNED_BRANCH | target.branch_id bằng chi nhánh được giao, không tự đệ quy chi nhánh con |
| TENANT | resource tenant bằng actor tenant; vẫn kiểm action/field/invariant |
| PLATFORM | chỉ danh mục tenant, trạng thái hệ thống và audit nền tảng theo permission matrix |

Chọn recursive query trên quan hệ parent hiện có cho quy mô hiện tại; closure table chỉ bổ sung khi đo thấy cần. Grant `scope_target_id` không được là ID tự do không có loại. Department/branch assignment phải có bằng chứng bổ nhiệm. Query hàng loạt phải dùng cùng predicate với query theo ID. Khi nhân sự chuyển phòng: đề xuất quyền vận hành theo đơn vị hiện tại; báo cáo lương/audit dùng đơn vị snapshot — cần chốt D05 trước cutover lịch sử.

## 4. Nguồn quyền và vòng đời

- Role là template quyền, không là nhánh bypass. Giữ 7 mã canonical của matrix.
- `authority_sources` là role assignment/nguồn grant thực tế: domain TENANT dùng membershipId, PLATFORM dùng accountId, có role/scope/bằng chứng/thời hạn/revokedAt. Không dùng role code hay role_assignment_ref làm ID nguồn.
- Grant/quyền PLATFORM không đi qua approval subject TENANT. Tạo/thu hồi nguồn PLATFORM qua quy trình vận hành ngoài ứng dụng có ticket, người duyệt account độc lập, `platform_authority_operations` và audit; source PLATFORM trỏ operation đó. `tenant_id=NULL` không là wildcard hay FK tenant hợp lệ. D01 còn phải chốt bootstrap hai account đầu tiên; quyền nền tảng không được tự cấp qua UI tenant.
- `permission_grants` lưu từng `(source,permission,scope)`; grant phát sinh từ ticket bắt buộc mang approvalItemId. Command đối chiếu action/scope/thời hạn với item bất biến; FK riêng không thể chứng minh tập con. Mọi grant dùng permission_scope_types; grant role có thêm FK role_permission_scope_types và `(source_id,role_id)` khớp nguồn. Grant trực tiếp bị đóng ở runtime tới quyết định D01.
- Sửa chức danh không tự cấp thêm permission. Giao diện HR giữ chức vụ nghiệp vụ; tác vụ cấp quyền ở màn hình được phép riêng.
- Thu hồi một nguồn chỉ vô hiệu grant nguồn đó. Thu hồi role template/quyền khỏi role yêu cầu xác định mọi nguồn bị ảnh hưởng và review, không mặc nhiên nâng quyền đang gán khi thêm quyền mới vào template.
- V11.1 chưa cho quyền sửa role definition/direct grant tùy ý: thiết kế có thể lưu nguồn phục vụ migration nhưng không mở UI/API cấp tùy ý trước quyết định D01.
- Bộ phận được gán thay đổi cũng là thay đổi quyền, cần nội dung bổ nhiệm/approval khớp, không chỉ kiểm tên role. Delegation baseline giới hạn một cấp: root depth 0, child depth 1/parent_depth 0, composite FK tới parent depth và CHECK chặn chu trình. Quyền/scope/thời hạn con là tập con nguồn cha; containment cây do command + job kiểm định.

## 5. Hiệu lực quyền đề xuất

Baseline đơn giản: quyết định quyền đọc từ DB hiện hành, JWT xác minh account/membership đã chọn nhưng không chứa quyền bất biến. Effective grant phải chưa revoked, còn thời hạn, source/approval còn hiệu lực, account/membership không khóa và tenant còn cho phép tác nghiệp. Chặn request mới sau khi thu hồi commit. Command đặc quyền kiểm lại khi ghi để không dùng quyết định trước thay đổi quyền.

FE tải lại capability khi login/đổi quyền/403; cache FE chỉ hỗ trợ trải nghiệm. Nếu sau này dùng cache server, phải có thiết kế stale/revocation riêng; không dựa vào cache miss mới phát hiện quyền bị thu hồi.

## 6. Field projection

| Nhóm dữ liệu | Quyền độc lập | Đầu ra khi không được đọc |
| --- | --- | --- |
| Hồ sơ cơ bản | user:read_core hoặc user:read_own đúng target | Không trả resource ngoài scope |
| Hợp đồng tài chính | contract:salary_read | Bỏ raw amount; trả chỉ dấu restricted nếu UI cần, không biến thành 0 |
| STK | user:read_bank_details | Chỉ chuỗi masked được phép, không raw + CSS hide |
| Chi tiết bảng lương | payroll:read_all hoặc payroll:read_own | Không trả bảng/đối tượng ngoài scope |
| Face encoding, key, secret | Không có quyền đọc raw trong matrix | Không đưa vào DTO hồ sơ/audit; chỉ Module chuyên trách xử lý nội bộ |
| Audit | audit:read_tenant/platform + quyền trường tương ứng | Lọc event theo scope rồi redact từng trường |

DTO hành chính phải loại baseSalary, role, grants, tenant và bank raw khỏi command `profile_update`. Field-level projection áp dụng cả export, websocket, email, file preview; không chỉ bảng nhân sự.

## 7. Invariant nghiệp vụ

- Quyết định quyền lợi kiểm trực tiếp beneficiary với approver, bất kể người đề xuất: cấm tự duyệt và cấm người duyệt là cấp dưới của người hưởng lợi theo quan hệ báo cáo có hiệu lực. Thiếu dữ liệu quan hệ cần xác minh, không suy từ level chức danh. Ngoại lệ bảng lương tập thể/chủ sở hữu chỉ trong ranh giới matrix bên dưới.

- Duyệt phép/OT/correction/remote và đổi ca: không tự duyệt đơn hoặc thao tác hưởng lợi của chính mình; đổi ca kiểm cả hai participants. Người nhận ủy quyền vẫn bị kiểm này.
- Ủy quyền chỉ 5 action matrix IV.5: swap_approve, leave:approve, leave:approve_ot, correction:approve, timesheet:confirm_dept; cùng tenant, không quá scope/thời hạn nguồn. Không cho ủy quyền tiếp nếu chưa có policy cho phép.
- Payroll dùng participant duty group và stage assignment. SoD profile nằm một lần trên approval_subject_revision và được FK truyền xuống participant/stage. Profile STRICT_3 yêu cầu Maker, Checker, Approver là ba membership khác nhau; TWO_EYES cho một reviewer thuộc REVIEW làm CHECKER rồi APPROVER. Maker thuộc PREPARE không bao giờ tự duyệt. Decision lưu source_grant_id tại thời điểm hành động. SoD giữa reviewer và bank signer theo mandate/policy D09; doanh nghiệp một người cần reviewer độc lập (có thể là kế toán thuê ngoài có membership).
- Owner resolution: dùng đúng ngoại lệ matrix; lưu evidence và approval reference. Không bỏ điều kiện VERIFIED, maker khác checker/approver hoặc mandate ký nguồn tiền.
- Signer phải có `disbursement:sign_approve`, mandate nguồn tiền còn hiệu lực, hạn mức đủ, nội dung khớp phiên bản đã duyệt. Không coi bản ký cũ hợp lệ cho nội dung mới.
- `disbursement:create` cho xuất UNC phục vụ thanh toán chỉ khi order đã ký duyệt; không thêm permission mới chỉ để chia nút.

## 8. Chuyển quyền legacy — không alias mở rộng ngầm

| Cũ trong repo | Đích matrix | Cách chuyển |
| --- | --- | --- |
| ROLE_MANAGER | ROLE_LINE_MANAGER | Xác định DEPT_DIRECT/UNIT_TREE từ quyết định bổ nhiệm; mapping dữ liệu, không fallback runtime |
| user:read | user:read_core | Chuyển sau khi DTO tách trường tài chính |
| user:create / user:update | user:onboard / user:profile_update | Runtime hiện cấp `user:create` cho HR và Admin theo yêu cầu vận hành; không alias ngầm sang `user:onboard`. Matrix đích vẫn cần chốt riêng quyền onboarding. |
| org:write | structure_propose, structure_approve, device_location_manage | Tách theo vai trò và use case; không map một quyền thành cả ba |
| shift:write | shift:policy_propose / shift:policy_approve | Tách tác giả và người duyệt |
| leave:submit / correction:submit | leave:submit_own | Typed request; các action approve vẫn tách riêng |
| leave:read_all / attendance:read_all,read_dept | leave:read_scope / attendance:read_scope | Mang target scope cụ thể, không suy từ suffix mã |
| role:manage | role:assign_standard / privileged_propose / privileged_approve | Không giữ sửa role template tùy ý; D01 |
| payroll:lock / payroll:sign_lock / payroll:export | Chuỗi timesheet/payroll/disbursement mới | Không coi LOCKED legacy là VERIFIED/APPROVED; phân loại lịch sử |
| audit:read | audit:read_tenant hoặc audit:read_platform | Tách miền actor và dữ liệu |
| system:config ở platform | platform:monitoring nếu chỉ giám sát | Không tự cấp toàn bộ hệ thống; review grant cụ thể |

Tra tất cả permission bằng [bảng traceability](permission-traceability.md). Không thêm quyền ngoài matrix chỉ để làm endpoint cũ chạy qua gate.
