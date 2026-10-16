# 10. Ràng buộc dữ liệu và cơ chế MySQL

Tài liệu này là baseline thiết kế cho migration sau P0, không phải script được phép chạy ngay. Mỗi invariant ghi rõ nơi ép: FK/UNIQUE/CHECK, generated column, trigger giới hạn, hoặc Module command có khóa dòng.

## 1. Identity và tenant membership

`accounts` là danh tính đăng nhập; `tenant_memberships` là danh tính tác nghiệp trong một doanh nghiệp. JWT mang `account_id`, `membership_id`, `tenant_id`, `security_revision` của account và `permission_revision` của membership. Đổi tenant là chọn membership khác và phát token mới.

```text
accounts(id, email, password_hash, account_kind, account_status, security_revision)
tenant_memberships(id, tenant_id, account_id, current_department_id,
                   current_assignment_id, membership_status, permission_revision)
```

- `accounts.email` unique toàn cục: đăng nhập không cần chọn tenant. Legacy email trùng phải được cách ly để quyết định hợp nhất thủ công, không tự chọn account.
- `membership_invitations` giữ email/token hash, tenant, hạn và người mời trước account. `UNIQUE(token_hash)`, generated `pending_email_key=IF(status='PENDING',normalized_email,NULL)` + UNIQUE tenant/key chặn hai lời mời đang chờ; command/job chuyển EXPIRED trước khi mời lại. Chỉ sau xác minh email mới tìm/tạo account/membership; invitation chưa nhận không cấp quyền.
- `UNIQUE(tenant_id, account_id)` bảo đảm một account chỉ có một membership trong cùng tenant.
- `departments` có `tenant_id`; composite FK `(tenant_id, branch_id)` trỏ branch và `(tenant_id,current_department_id)` trỏ department.
- Mọi FK nhân sự dùng `(tenant_id,membership_id)`. Account PLATFORM không có tenant membership; quyền platform dùng `account_id` và domain PLATFORM.

## 1.1. Hồ sơ nhân sự và vòng đời employment

- `accounts` không giữ tên pháp lý. `membership_profiles` giữ họ tên hiển thị trong tenant, điện thoại, CCCD/MST/BHXH dưới dạng ciphertext + key_id + blind index; tên trên tenant A không được tự lộ sang tenant B.
- `employment_profiles` là 1–1 với membership, giữ employee_code và UNIQUE `(tenant_id,employee_code)`. `employment_spells` là lịch sử từng đợt làm việc; contract_salary_versions và assignment phải gắn một spell. Generated `open_spell_key = IF(end_date IS NULL,membership_id,NULL)` + UNIQUE `(tenant_id,open_spell_key)` chặn hai spell mở; overlap giữa hai spell đã đóng do command khóa membership, trigger chặn đường ghi ngoài command và job rà soát.
- Membership state: INVITED → ACTIVE ↔ SUSPENDED → ENDED. INVITED chưa có scope tác nghiệp; ACTIVE chỉ dùng assignment hiệu lực; SUSPENDED chặn thao tác mới; ENDED giữ current_department_id/current_assignment_id như con trỏ lịch sử chỉ đọc đến assignment cuối **đã đóng**, không được dùng để suy scope. Khi spell kết thúc, đóng assignment; không xóa pointer để tránh mất dấu vết. ESS grace là output từ spell.end_date + ess policy version; quyền read-only còn phải kiểm policy và grant.
- Điều kiện nhận lương là spell phủ một phần pay period, không phải trạng thái hiện tại. Nhờ đó vẫn trả khoản cuối kỳ cho người đã kết thúc spell.

## 2. Phòng hiện tại và lịch sử điều chuyển

Khoảng hiệu lực dùng nửa mở `[valid_from, valid_to)`. Assignment có `open_key GENERATED ALWAYS AS (IF(valid_to IS NULL, membership_id, NULL)) STORED` và unique `(tenant_id,open_key)` để chặn hơn một assignment mở.

`tenant_memberships.current_assignment_id` và `current_department_id` cùng nullable khi chưa onboarding; composite FK tới `(tenant_id,membership_id,department_id,id)` của assignment ép pointer thuộc đúng membership và department. Invariant pointer phải còn hiệu lực không ép được chỉ bằng MySQL CHECK/FK:

1. Module `transferMembership` khóa row membership (`SELECT ... FOR UPDATE`).
2. Đóng assignment cũ, tạo assignment mới, cập nhật pointer trong cùng transaction.
3. Assignment mới phải nằm trong khoảng spell của cùng membership; command kiểm containment dưới khóa, trigger kiểm đường ghi khác, job phát hiện legacy/manual write. Khi membership ACTIVE, pointer phải trỏ assignment mở và hiệu lực; khi ENDED, pointer trỏ assignment cuối đã đóng là hợp lệ.

Không cập nhật `tenant_id` membership để “chuyển doanh nghiệp”; kết thúc membership cũ và tạo membership mới.

## 3. Payroll/timesheet không chồng lấn

Tenant là pháp nhân và đơn vị settlement. Một PAYROLL REGULAR luôn là cấp tenant; không tồn tại coverage branch/department ở timesheet_periods hoặc payroll_runs. Lý do là một membership có thể điều chuyển liên chi nhánh trong cùng kỳ: nếu run theo branch, công của người đó không có aggregate chi trả hợp lệ. Điều chuyển tenant là spell/membership mới, không phải transfer assignment.

- `pay_periods` có `period_code` canonical (ví dụ `MONTHLY:2026-10`) và UNIQUE `(tenant_id, period_type, period_code)`. Command/job vẫn kiểm overlap đối với kỳ ngoại lệ, vì MySQL không có exclusion constraint.
- Một `timesheet_period` tenant-level cho một pay period: UNIQUE `(tenant_id,pay_period_id)`. `timesheet_revisions` là parent thật; lines và department confirmations dùng FK đến revision, không dùng một số revision rời.
- `timesheet_lines` có hạt `membership + department + assignment segment`; phòng xác nhận đúng phần công của mình khi điều chuyển giữa kỳ. Payroll revision có FK composite về timesheet revision của đúng pay period.
- Dòng công có FK `(tenant_id,assignment_id,membership_id,department_id)` về assignment và UNIQUE `(tenant_id,timesheet_revision_id,membership_id,assignment_id,department_id,minutes)` làm đích FK của allocation. `basis_quantity` là phút snapshot từ đúng dòng công, không phải bản nhập tùy ý; command còn kiểm revision công của payroll.
- Một payroll run REGULAR còn hiệu lực dùng generated `regular_period_key` và UNIQUE `(tenant_id,regular_period_key)`; vì vậy không cần payroll_employee_claims/timesheet_employee_claims. ADJUSTMENT là run chênh lệch tách biệt, không thay thế regular run.
- Trong **một run**, `approval_subject_revisions.status` ghi tiến trình phê duyệt chung; `payroll_revisions.state` là projection nghiệp vụ được Payroll Module cập nhật nguyên tử khi quyết định hợp lệ được ghi. Không có writer độc lập cho hai trạng thái. Generated `approved_key = IF(state IN ('APPROVED','PAID'),run_id,NULL)` và UNIQUE `(tenant_id,approved_key)` chặn hai revision duyệt cùng lúc. Không VOID run đã có obligation/hold; revision có obligation không thể chuyển INVALIDATED để nhả unique key. Khi còn revision APPROVED, current_revision_id phải trỏ đúng revision đó; trước khi tính revision kế tiếp phải INVALIDATE bản cũ nếu chưa có obligation. Tạo obligation chỉ từ approved revision đang là current_revision của run, trong command khóa run và revision. Trigger/command ngăn đường ghi khác thay đổi state trái invariant.
- Run ADJUSTMENT có `payroll_lines.adjusts_line_id` bắt buộc trên mỗi line, FK đến line gốc cùng tenant; REGULAR phải NULL. Command kiểm parent_run, membership và provenance cùng người/kỳ, không dùng adjustment để tạo nghĩa vụ gốc thứ hai.
- Department chưa xác nhận không được âm thầm rơi khỏi lương. Quyết định xử lý là D10 còn mở. Cho đến khi chốt, fail closed: không khóa công/phát hành REGULAR khi thiếu phòng; chưa triển khai nhánh chuyển phần thiếu sang ADJUSTMENT.
- Payroll APPROVED **chưa có obligation** có thể bị INVALIDATED có audit trước khi mở lại bảng công; trạng thái này nhả approved_key để tạo revision mới theo workflow. Nếu đã có obligation thì cấm invalidate/reopen; thay đổi số tiền phải tạo ADJUSTMENT.
- `payroll_line_allocations` phân bổ **net** theo phút công của assignment segment; SUM allocated_net_amount = line.net phải kiểm dưới khóa line trước duyệt. Phần dư làm tròn VND phân theo số dư lớn nhất, hòa thì assignment_id nhỏ hơn. Employer cost chưa có cột/phương pháp trong baseline, nên không tuyên bố allocation này thay thế sổ chi phí thuế/BHXH. Nó không tạo bảng lương chi nhánh.
- Line sao chép `timesheet_revision_id` và `policy_version_id` qua FK composite về payroll revision; allocation FK composite về line gồm `timesheet_revision_id`, rồi FK về timesheet line cùng assignment/phút. Như vậy không thể gắn allocation của bảng công khác chỉ vì cùng membership.
- `payroll_line_components` chứa từng đoạn `[segment_from,segment_to)` theo employment spell và contract_salary_version; salary/insurance component bắt buộc FK cùng `(tenant_id,membership_id,employment_spell_id)`, lưu insurance_base_snapshot. Command khóa membership/contract và kiểm đoạn nằm trong cả spell lẫn hiệu lực hợp đồng, không overlap thành phần cùng loại; một payroll line không còn `contract_revision` duy nhất. Thành phần thuế/làm tròn không cần FK hợp đồng giả.
- Tách `statutory_rule_versions`/`statutory_formula_versions` thuộc PLATFORM cho quy tắc TAX/INSURANCE với nguồn, jurisdiction và hiệu lực; `payroll_policy_versions` của tenant FK tới đúng statutory version và chỉ chứa tham số tenant được cho phép. `payroll_formula_versions` của tenant dành cho BASE_SALARY/ALLOWANCE/OT/ROUNDING. Component có hai FK nullable theo loại và CHECK **đúng một** `tenant_formula_version_id` hoặc `statutory_formula_version_id`, kèm statutory version copy từ line/policy để không lẫn bản luật định. D15 còn mở nguồn pháp lý, thẩm quyền publish và các override hợp lệ; chưa nạp mức thuế/BHXH giả định. Command kiểm bản PUBLISHED/hiệu lực và `SUM` component khớp net sau rounding; hash revision bao gồm toàn bộ component.

## 4. Chi trả không phân đoạn

Baseline hỗ trợ **một nghĩa vụ — một item giữ chỗ tại một thời điểm**, không có `payment_reservations`, `reserved_amount` hoặc `settled_amount`.

- `disbursement_items.hold_key` là generated column: obligation_id chỉ khi status đang giữ chỗ, SETTLED hoặc RETURN_PENDING_EVIDENCE, còn lại NULL.
- Unique `(tenant_id,hold_key)` là cách MySQL thay partial unique index.
- `payroll_lines.bank_ref` là **id của revision** trong `employee_bank_accounts`, không phải mã ngân hàng; line net dương phải có bank_ref và FK `(tenant_id,membership_id,bank_ref)` tới revision của chính người đó. `payment_obligations` sao chép `membership_id,bank_ref` NOT NULL và FK `(tenant_id,payroll_line_id,payroll_revision_id,amount,currency,membership_id,bank_ref) → payroll_lines(tenant_id,id,revision_id,net,currency,membership_id,bank_ref)`; line có UNIQUE đủ bộ cột đích. CHECK amount > 0 và UNIQUE tenant/payroll_line; amount/currency/revision/membership/bank_ref của line duyệt là bất biến.
- Net < 0 đi `payroll_adjustment_ledger` append-only sau phê duyệt; net = 0 không sinh obligation hay ledger. Ledger có FK cùng tenant/membership tới line và line gốc (`adjusts_line_id`), amount âm, currency, approval_subject_id và `reverses_entry_id` cho dòng bù mới. Không UPDATE/DELETE entry đã ghi, không tham chiếu ledger từ disbursement item. D04 vẫn quyết định cách thu hồi thật.
- Order có payroll_revision_id và UNIQUE `(tenant_id,id,payroll_revision_id,currency)`; obligation có UNIQUE `(tenant_id,id,payroll_revision_id,amount,currency,membership_id,bank_ref)`. Item FK đến hai composite key bằng revision/amount/currency và thêm membership/obligation_bank_ref, nên item không thể đổi người được trả. Item FK `(tenant_id,membership_id,beneficiary_bank_revision_id)` tới `employee_bank_accounts(tenant_id,membership_id,id)`; tất cả khóa người nhận NOT NULL. CHECK `replaces_item_id IS NOT NULL OR beneficiary_bank_revision_id=obligation_bank_ref` bảo đảm item gốc dùng tài khoản đã chốt; FK `replaces_item_id` cùng obligation/membership chặn thay thế chéo người. Order.total là dẫn xuất: command ký khóa order/items, tính SUM item.amount, kiểm total trước khi ký; trigger chặn sửa payload đã ký.
- `payment_attempts` là retry kỹ thuật của cùng item. UNKNOWN_TIMEOUT luôn giữ chỗ. Item replacement dùng **cùng obligation** sau FAILED dứt khoát, RETURNED/REVERSED có evidence hoặc `CANCELLED_BEFORE_SEND` có `disbursement_cancellation_evidence`. Trạng thái sau chỉ hợp lệ khi command khóa order/item/export/dispatch, xác nhận chưa cấp UNC/chưa gửi adapter; item SIGNED phải hủy hiệu lực nghiệp vụ của order/chữ ký và lập order mới. Đã xuất hoặc kết quả không rõ không được vào nhánh này. Hold nhả trong cùng transaction với proof/state; RETURN_PENDING_EVIDENCE vẫn giữ hold.
- Replacement **không đổi membership người nhận**; chỉ đổi sang revision tài khoản VERIFIED khác của cùng người sau approval độc lập người tạo item. Command kiểm VERIFIED/name match **khi tạo item và khi ký**, cả với item gốc; nếu bank_ref bị thu hồi trước gửi, không ký item gốc mà đi nhánh hủy trước gửi. FK không ép được trạng thái VERIFIED. ADJUSTMENT chỉ dùng khi amount phải đổi.
- Tài khoản nguồn có identity `tenant_bank_accounts` và snapshot bất biến `tenant_bank_account_revisions`; con trỏ `current_revision_id` nullable vì insert hai bước. Order FK composite `(tenant_id,source_bank_account_id,source_bank_account_revision_id,currency)` đến revision; thay đổi ngân hàng/số tài khoản tạo revision mới, không đổi dữ liệu lịch sử của order. Mandate có UNIQUE `(tenant_id,id,signer_membership_id,bank_account_id,currency)` và order FK composite đến đúng người ký/tài khoản/tiền tệ. Trước SIGNED cột ký có thể NULL; từ SIGNED command/CHECK yêu cầu đủ, kiểm thời hạn mandate và `total <= limit_amount`. Baseline limit là **mỗi lệnh**, không phải tổng ngày (D12).
- CHECK `(signed_by_membership_id IS NULL OR signed_by_membership_id <> created_by_membership_id)` trên order; `created_by_membership_id` NOT NULL. Đây là SoD cấp DB giữa người lập và người ký, ngoài điều kiện mandate.
- Replacement item bắt buộc `approval_subject_id` khi `replaces_item_id` có giá trị; subject dùng SELF_EXCLUDED với owner là người lập item và beneficiary là người nhận. Decision do reviewer độc lập đưa ra trước khi phát hành replacement.
- payment_obligations.status là projection do Payment Module cập nhật từ item/evidence; không có command chung cho module khác tự ghi trạng thái obligation.
- Revision đã có obligation/order không được tính lại. Sai lệch sau đó tạo PAYROLL ADJUSTMENT và ledger điều chỉnh, không sửa lịch sử.

## 5. Authorization và phê duyệt

- `authority_sources` là role assignment/grant source thực tế, không có `role_assignment_ref`. Dòng TENANT dùng `membership_id`; dòng PLATFORM dùng `account_id`; CHECK yêu cầu đúng một subject theo domain.
- Approval subject/participant/decision ở mục này chỉ có `tenant_id NOT NULL` và membership nên chỉ xử lý TENANT. Quyền PLATFORM bootstrap/cấp/thu hồi qua quy trình vận hành ngoài ứng dụng với ticket, hai account độc lập, `platform_authority_operations` và audit bất biến; `authority_sources` PLATFORM dùng FK `(platform_authority_operation_id,account_id)` → `(id,target_account_id)` của operation, `approval_item_id` NULL. Operation CHECK actor/approver/target đôi một khác nhau. Vì FK composite chứa tenant NULL bị MySQL bỏ qua, command/trigger kiểm domain/source type; không ép account nền tảng vào approval tenant hoặc cho UI tenant sửa quyền PLATFORM. Permission PLATFORM trong matrix vẫn kiểm ở runtime cho thao tác nền tảng bình thường.
- `permission_scope_types` cho phép action dùng scope type; `role_permission_scope_types` là tập con theo role. Scope cụ thể nằm ở source/grant, không phải default scope cố định của role.
- `permission_approval_items` là snapshot quyền chuẩn hóa và bất biến sau submit; `content_hash` tính từ item theo thứ tự canonical. Không lưu JSON actions/scopes thứ hai.
- Item permission có CHECK đúng một role_id hoặc permission_id. Grant phát sinh từ request mang approval_item_id NOT NULL của source; FK `(tenant_id,source_id,approval_item_id)` về authority_sources buộc cùng snapshot, FK item riêng buộc item tồn tại, còn command kiểm action/scope/thời hạn là tập con của item đã duyệt. FK đơn thuần không chứng minh containment. Mọi grant FK `(permission_id,scope_type)` về permission_scope_types. Grant role có role_id NOT NULL, FK `(tenant_id,source_id,role_id)` về authority_sources và FK `(role_id,permission_id,scope_type)` về role_permission_scope_types. Grant trực tiếp có role_id NULL và approval_item_id NOT NULL, chỉ mở sau D01; migration bridge giữ source + approval provenance riêng, không lọt qua FK role có NULL.
- Ủy quyền dùng parent_source_id, depth và parent_depth bất biến. CHECK `depth IN (0,1)` và CHECK `((depth=0 AND parent_source_id IS NULL AND parent_depth IS NULL) OR (depth=1 AND parent_source_id IS NOT NULL AND parent_depth=0))`; FK `(tenant_id,parent_source_id,parent_depth) → authority_sources(tenant_id,id,depth)` chặn cycle khi depth bất biến. CHECK thứ hai đóng lỗ hổng composite FK bỏ qua khi parent NULL. Valid-to con không vượt cha; quyền con ⊆ quyền cha, scope con ⊆ scope cha do command + cây closure/query và job kiểm tra.
- `approval_subjects(tenant_id,id,kind)` và `approval_subject_revisions(tenant_id,id,subject_id,revision,sod_profile,subject_owner_membership_id,beneficiary_membership_id)` là aggregate cha. `sod_profile` chỉ gồm STRICT_3, TWO_EYES, SELF_EXCLUDED; ngoài lương dùng SELF_EXCLUDED. Owner là người gửi/lập; beneficiary là người hưởng lợi, mặc định owner và bắt buộc không NULL cho SELF_EXCLUDED. `beneficiary_guard_id = COALESCE(beneficiary_membership_id,0)` là generated NOT NULL, 0 dành riêng sentinel (membership id > 0). Mỗi aggregate có approval_subject_id UNIQUE, subject_kind hằng số CHECK và FK typed đến subjects. Payroll run là subject, payroll revision dùng cùng số revision với approval_subject_revisions qua composite FK. Leave/correction/swap/remote, permission/profile/org/shift request, contract salary, bank config và replacement item dùng typed FK; replacement luôn có subject khi có `replaces_item_id`.
- `file_assets` chỉ lưu blob/metadata; từng Module tạo link table có FK tới aggregate của mình. Audit có thể giữ reference text bất biến, nhưng không được dùng reference đó làm đường tải file hoặc cấp quyền.
- `sod_profile`, owner và beneficiary guard được chốt **một lần** trên approval_subject_revisions, bất biến. Parent cần UNIQUE `(tenant_id,id,sod_profile,subject_owner_membership_id,beneficiary_guard_id)` làm đích FK. Mọi participant/stage assignment/decision đều có tenant_id. Participant sao chép các trường đó qua composite FK với revision; UNIQUE `(tenant_id,subject_revision_id,membership_id)` chặn một người vào hai duty group. CHECK REVIEW chỉ khi membership khác owner **và** beneficiary guard; PREPARE có thể là owner. PEER chỉ khi membership khác owner, đồng thời phải là đối tác được ghi trong typed shift request (command kiểm). Stage assignment FK composite khớp participant và CHECK `((stage='MAKER' AND duty_group='PREPARE') OR (stage IN ('CHECKER','APPROVER') AND duty_group='REVIEW') OR (stage='PEER_ACCEPT' AND duty_group='PEER'))`; các stage khác phải định nghĩa tường minh, không rơi vào NONE. Với payroll một ghế/stage: UNIQUE `(tenant_id,subject_revision_id,stage)`.
- Stage assignment có `strict_key = IF(sod_profile='STRICT_3',participant_id,NULL)` và UNIQUE `(tenant_id,subject_revision_id,strict_key)`: STRICT_3 không thể dùng lại participant ở hai stage; TWO_EYES cho cùng REVIEW participant làm CHECKER rồi APPROVER, nhưng Maker vẫn khác do UNIQUE participant membership + duty group. Workflow nhiều ghế/stage không dùng unique stage này và cần stage_slot được định nghĩa riêng.
- Participant được tạo khi tạo revision/phân công trước hành động. Decision FK stage assignment, lưu source_grant_id trỏ grant đã dùng; grant hết hiệu lực không xóa history. Request/proposal không lưu approver riêng; status là projection chỉ Module sở hữu đổi theo decision. Command vẫn kiểm anti-subordinate/beneficiary theo policy và SoD liên tài nguyên D09; CHECK trên participant là hàng rào tối thiểu, không thay policy. Doanh nghiệp một người không tự chạy payroll; có thể cấp membership cho kế toán thuê ngoài.
- Dữ liệu approval legacy tự duyệt/thiếu approver/thiếu participant nằm trong `legacy_approval_imports` read-only, giữ source id, snapshot, anomaly codes và trạng thái đối soát. Không tạo participant/decision giả để qua SELF_EXCLUDED/STRICT_3; không dùng dữ liệu này để cấp quyền mới hoặc tiếp tục workflow. Quyết định nghiệp vụ tiếp theo phải mở request mới theo policy hiện hành.

## 6. Invariant không thể biểu đạt thuần FK/CHECK

MySQL không có exclusion constraint và CHECK không dùng subquery. Vì vậy mỗi invariant phải thuộc một trong bốn cơ chế: generated unique, trigger giới hạn, command transaction có row lock, hoặc job kiểm tra/audit. Không mô tả một invariant là “DB enforced” nếu thực tế chỉ có command.

| Invariant | Cơ chế tối thiểu |
| --- | --- |
| Không overlap spell/assignment/contract | Command khóa membership + query overlap; generated unique cho dòng open; trigger chặn đường ghi ngoài command, job phát hiện legacy/manual write |
| Một face ACTIVE/membership | Generated active_key + unique; command thay mẫu theo revision |
| Một revision APPROVED/PAID mỗi payroll run | Generated approved_key + UNIQUE tenant/key; Payroll Module đổi state, command/trigger cấm invalidate sau obligation |
| Payroll maker/checker/approver theo profile | Composite FK profile/group + unique participant membership/stage/strict_key; command kiểm thứ tự stage và SoD liên tài nguyên |
| Grant role/direct đúng scope và source | permission_scope_types FK chung, role_permission_scope_types FK có điều kiện role, composite FK grant→source; direct grant chờ D01 |
| Delegation không vòng, không vượt parent | Depth/parent_depth CHECK + FK chặn vòng; command kiểm subset action/scope/time, job rà soát |
| Obligation đúng số net, item/order cùng revision | Composite FK tiền/currency/revision + CHECK amount dương; command khóa order/items và kiểm tổng khi ký |
| Domain event không thành nguồn quyền | Owner Module phân giải opaque locator qua query có tenant/scope/action; audit/receipt/event locator không dùng trực tiếp để tải resource |
| Order immutable sau SIGNED | Trigger chặn UPDATE payload + command tạo revision/order thay thế |
| Bank account payroll phải VERIFIED | FK/revision selection ở command; test âm bắt buộc |
| Sửa tài khoản trước gửi không kẹt/chuyển nhầm tiền | CANCELLED_BEFORE_SEND + proof không export/dispatch, release hold dưới khóa; replacement cùng người, VERIFIED tại tạo và ký, review độc lập |
| Luật định không thuộc tenant policy tự sửa | Statutory version PLATFORM + FK policy tenant; chỉ publisher platform được ghi, D15 chốt pháp lý/override |
| Item nhận tiền đúng membership/tài khoản đã duyệt | Composite FK line→obligation→item, FK item→revision tài khoản theo membership, CHECK tài khoản item gốc; command kiểm VERIFIED |
| Account PLATFORM không dùng tenant approval | Quy trình vận hành ngoài ứng dụng + audit/ticket độc lập; runtime cấm UI tenant tạo nguồn quyền platform |
| Consent/retention sinh trắc | `data_consents`, `retention_until`; workflow xóa/crypto-shredding phải được quyết định trước triển khai |
| Assignment nằm trong employment spell | Command lock + kiểm range containment; job phát hiện dữ liệu legacy/manual write |
| Không cycle reporting/delegation | depth bất biến/cấm redelegation; closure/query + job kiểm cycle |

## 7. Tiền tệ, khóa và thuật ngữ

- Mọi amount/limit/contract/payroll/order có `currency CHAR(3)`. Baseline VND dùng `DECIMAL(19,0)` và CHECK currency VND; đa tiền tệ cần scale/rounding policy riêng.
- `payroll_policy_versions` chứa quy tắc làm tròn; payroll line lưu `rounding_adjustment` và policy version.
- Mọi ciphertext/embedding có `key_id`; bank account có `account_hash` dạng HMAC/blind index, không thay thế ciphertext.
- `version` là optimistic-lock technical version; `revision` là phiên bản nghiệp vụ bất biến; `*_policy_version`, `template_version`, `permission_revision`, `security_revision` phải ghi rõ chủ thể/versioning riêng.
- Quy ước tên: mọi chủ thể nhân sự dùng membership_id; actor ghi actor_account_id và actor_membership_id nullable; file dùng file_id/asset_id thống nhất theo bảng; effective_* là hiệu lực nghiệp vụ, valid_* là hạn quyền/assignment. Không dùng owner_user, verified_by, recorded_by mơ hồ.
- Vòng FK membership↔assignment, period/run↔revision dùng con trỏ nullable và insert hai bước trong command. MySQL không có deferred FK; migration/test phải chứng minh cả hai bước và không để pointer mồ côi.
