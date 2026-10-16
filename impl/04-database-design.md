# 04. Thiết kế cơ sở dữ liệu đích

Đây là dictionary/ERD thiết kế, **không phải SQL migration có thể chạy ngay**. Bắt buộc kiểm kê schema vật lý theo tài liệu 08 vì V1/V13/entity đang có khác biệt. MySQL là nguồn dữ liệu nghiệp vụ; không tạo lại DB.

## 1. Quy ước chung

- PK dùng BIGINT; business code độc lập, không hiển thị cạnh tên trên UI thông thường. Mọi bảng thuộc tenant có `tenant_id NOT NULL`, `UNIQUE(tenant_id,id)` để composite FK bảo đảm cùng doanh nghiệp.
- Danh tính và quan hệ tổ chức tách làm hai Module: `accounts` giữ email/password/lifecycle toàn cục; `tenant_memberships` giữ `account_id`, `tenant_id`, phòng hiện tại và quyền tenant. Một account có thể có nhiều membership; toàn bộ dữ liệu nhân sự/nghiệp vụ trỏ theo `(tenant_id,membership_id)`, không dùng `users` làm đồng thời account và employee.
- Tenant là pháp nhân và đơn vị chi trả của một kỳ lương REGULAR. Điều chuyển liên chi nhánh chỉ đổi assignment/phân bổ net; phân bổ chi phí chủ lao động còn D11. Chuyển sang pháp nhân khác là kết thúc membership cũ và tạo membership mới; số dư phép, thâm niên và BHXH không tự sao chép.
- `departments.tenant_id` là ownership trực tiếp, được composite FK với `branches(tenant_id,id)`. `tenant_memberships(tenant_id,current_department_id)` phải trỏ department cùng tenant. Tenant của membership không suy qua join để làm ranh giới bảo mật.
- Account PLATFORM không có membership; domain PLATFORM không dùng tenant NULL như wildcard query.
- Mã trạng thái/permission/scope dùng enum canonical backend, lưu VARCHAR; CHECK/lookup tương ứng và mapping UI sinh đồng bộ. Không dùng ordinal; mã lạ bị từ chối khi ghi.
- Bảng mutable có `version BIGINT`, created_at/updated_at UTC. Bản đã duyệt dùng revision mới, không sửa payload tại chỗ.
- VND dùng `DECIMAL(19,0)` và BigDecimal khi tính; tỉ lệ/ngày công dùng DECIMAL có scale. Giữ currency rõ ràng; chuyển số legacy có kiểm tổng, không làm tròn ngầm.
- Giao dịch lịch sử dùng RESTRICT thay cascade delete account/membership/tenant. Ngừng hoạt động bằng status; xóa/anonymize theo policy lưu trữ phải chốt riêng.
- Index ưu tiên `(tenant_id,status,...)`, `(tenant_id,owner_membership_id,work_date)`, `(tenant_id,department_id,...)`; không index độc lập tenant rồi hy vọng query toàn bảng đủ nhanh.

## 2. ERD tổng quan (rút gọn)

```mermaid
erDiagram
  TENANTS ||--o{ BRANCHES : owns
  TENANTS ||--o{ TENANT_BANK_ACCOUNTS : owns
  BRANCHES ||--o{ DEPARTMENTS : contains
  ACCOUNTS ||--o{ TENANT_MEMBERSHIPS : joins
  TENANTS ||--o{ MEMBERSHIP_INVITATIONS : invites
  TENANTS ||--o{ TENANT_MEMBERSHIPS : contains
  DEPARTMENTS ||--o{ TENANT_MEMBERSHIPS : current_department
  TENANT_MEMBERSHIPS ||--o| MEMBERSHIP_PROFILES : personal_data
  TENANT_MEMBERSHIPS ||--o| EMPLOYMENT_PROFILES : has
  TENANT_MEMBERSHIPS ||--o{ EMPLOYMENT_SPELLS : employed_as
  EMPLOYMENT_SPELLS ||--o{ EMPLOYMENT_ASSIGNMENTS : contains
  TENANT_MEMBERSHIPS ||--o{ EMPLOYMENT_ASSIGNMENTS : has_history
  DEPARTMENTS ||--o{ EMPLOYMENT_ASSIGNMENTS : assigns
  TENANT_MEMBERSHIPS ||--o{ AUTHORITY_SOURCES : receives
  PERMISSION_APPROVAL_ITEMS ||--o{ AUTHORITY_SOURCES : approved_source
  AUTHORITY_SOURCES ||--o{ PERMISSION_GRANTS : derives
  PERMISSIONS ||--o{ PERMISSION_GRANTS : authorizes
  PERMISSION_SCOPE_TYPES ||--o{ PERMISSION_GRANTS : allows
  AUTHORIZATION_SCOPES ||--o{ PERMISSION_GRANTS : limits
  TENANT_MEMBERSHIPS ||--o{ CONTRACT_SALARY_VERSIONS : earns
  CONTRACT_SALARY_VERSIONS ||--o{ CONTRACT_ALLOWANCE_VERSIONS : details
  TENANT_MEMBERSHIPS ||--o{ LEAVE_BALANCE_ENTRIES : accrues
  LEAVE_POLICY_VERSIONS ||--o{ LEAVE_BALANCE_ENTRIES : governs
  TENANT_MEMBERSHIPS ||--o{ USER_SHIFT_SCHEDULES : scheduled
  USER_SHIFT_SCHEDULES ||--o{ ATTENDANCES : records
  PAY_PERIODS ||--o| TIMESHEET_PERIODS : owns
  TIMESHEET_PERIODS ||--o{ TIMESHEET_REVISIONS : versions
  TIMESHEET_REVISIONS ||--o{ TIMESHEET_DEPT_CONFIRMATIONS : requires
  TIMESHEET_REVISIONS ||--o{ TIMESHEET_LINES : snapshots
  TIMESHEET_LINES ||--o{ PAYROLL_LINE_ALLOCATIONS : basis
  PAY_PERIODS ||--o{ PAYROLL_RUNS : settles
  PAYROLL_RUNS ||--o{ PAYROLL_REVISIONS : versions
  APPROVAL_SUBJECTS ||--o| PAYROLL_RUNS : approves
  TIMESHEET_REVISIONS ||--o{ PAYROLL_REVISIONS : source
  PAYROLL_REVISIONS ||--o{ PAYROLL_LINES : contains
  STATUTORY_RULE_VERSIONS ||--o{ PAYROLL_POLICY_VERSIONS : applies_to
  STATUTORY_RULE_VERSIONS ||--o{ STATUTORY_FORMULA_VERSIONS : contains
  PAYROLL_POLICY_VERSIONS ||--o{ PAYROLL_REVISIONS : governs
  PAYROLL_POLICY_VERSIONS ||--o{ PAYROLL_FORMULA_VERSIONS : contains
  PAYROLL_LINES ||--o{ PAYROLL_LINE_COMPONENTS : explains
  PAYROLL_FORMULA_VERSIONS ||--o{ PAYROLL_LINE_COMPONENTS : calculates
  STATUTORY_FORMULA_VERSIONS ||--o{ PAYROLL_LINE_COMPONENTS : legally_calculates
  PAYROLL_REVISIONS ||--o{ PAYMENT_OBLIGATIONS : creates
  PAYROLL_LINES ||--o{ PAYROLL_LINE_ALLOCATIONS : allocates
  PAYROLL_LINES ||--o| PAYMENT_OBLIGATIONS : owes
  EMPLOYEE_BANK_ACCOUNTS ||--o{ PAYROLL_LINES : selected_account
  EMPLOYEE_BANK_ACCOUNTS ||--o{ DISBURSEMENT_ITEMS : beneficiary_account
  PAYROLL_LINES ||--o{ PAYROLL_ADJUSTMENT_LEDGER : adjusts
  PAYMENT_OBLIGATIONS ||--o{ DISBURSEMENT_ITEMS : settles
  PAYROLL_REVISIONS ||--o{ DISBURSEMENT_ORDERS : pays
  DISBURSEMENT_ORDERS ||--o{ DISBURSEMENT_ITEMS : contains
  DISBURSEMENT_ITEMS ||--o{ PAYMENT_ATTEMPTS : retries
  PAYMENT_ATTEMPTS ||--o{ PAYMENT_EVIDENCE : proves
  APPROVAL_SUBJECTS ||--o{ APPROVAL_SUBJECT_REVISIONS : versions
  APPROVAL_SUBJECT_REVISIONS ||--o| PAYROLL_REVISIONS : payroll_version
  APPROVAL_SUBJECT_REVISIONS ||--o{ APPROVAL_PARTICIPANTS : assigns
  APPROVAL_PARTICIPANTS ||--o{ APPROVAL_STAGE_ASSIGNMENTS : performs
  APPROVAL_STAGE_ASSIGNMENTS ||--o{ APPROVAL_DECISIONS : decides
  TENANTS ||--o{ LEGACY_APPROVAL_IMPORTS : quarantines
  APPROVAL_SUBJECTS ||--o| LEAVE_REQUESTS : approves
  APPROVAL_SUBJECTS ||--o| PERMISSION_APPROVAL_REQUESTS : approves
  DOMAIN_EVENTS ||--o{ NOTIFICATION_OUTBOX : notifies
  DOMAIN_EVENTS }o--o| APPROVAL_SUBJECTS : optional_opaque_reference
  TENANT_BANK_ACCOUNTS ||--o{ DISBURSEMENT_ORDERS : funds
  TENANT_BANK_ACCOUNTS ||--o{ TENANT_BANK_ACCOUNT_REVISIONS : versions
  TENANT_BANK_ACCOUNT_REVISIONS ||--o{ DISBURSEMENT_ORDERS : source_snapshot
  TENANT_BANK_ACCOUNTS ||--o{ BANK_SIGNER_MANDATES : mandates
```

Entity viết hoa trong ERD là mô hình đích; bảng legacy có thể giữ tên riêng. Chi tiết ánh xạ bên dưới quyết định rename/migrate sau khi inventory, không áp ERD bằng công cụ auto-create.

Đường DOMAIN_EVENTS → APPROVAL_SUBJECTS trong ERD chỉ diễn tả **tham chiếu khái niệm tùy chọn**; domain event không tạo FK đến subject vì nhiều event thuộc attendance/swap và có thể sống lâu hơn aggregate.

### 2.1. Bản đồ ownership — không suy diễn lẫn giữa nhân sự và tài nguyên pháp nhân

| Nhóm thực thể | Đường ownership bắt buộc | Có `tenant_id` trực tiếp? | Quy tắc nhất quán |
| --- | --- | --- | --- |
| Account | Không thuộc tenant; chỉ giữ danh tính đăng nhập | **Không** | Một account có thể vào nhiều tenant qua membership. Email unique toàn cục vì đăng nhập không bắt chọn tenant. |
| Tenant membership | `membership.tenant_id → tenants.id`, `membership.current_department_id → departments(tenant_id,id)` | **Có** | Là chủ thể nhân sự/authorization trong tenant; composite FK chặn account được dùng nhầm tenant. |
| Membership profile / employment profile / spell / assignment | Tất cả → membership; assignment → spell và department cùng tenant | **Có** | Membership profile giữ PII theo tenant; employment profile là định danh nhân sự; spell là một giai đoạn làm việc; assignment là lịch sử vị trí trong spell. |
| Tài nguyên vận hành gắn nhân sự (ca, công, đơn, bảng công, lương, hồ sơ ngân hàng cá nhân) | `resource.tenant_id` + FK/snapshot membership/department phù hợp | **Có** | `tenant_id` phục vụ cô lập query và composite FK; khi ghi phải khớp membership cùng tenant. |
| Tài nguyên pháp nhân (tài khoản nguồn, cấu hình ngân hàng, lệnh chi) | `resource.tenant_id → tenants.id` | **Có** | Không suy từ user/department. `tenant_bank_accounts` thuộc trực tiếp tenant; mandate, order và cấu hình ngân hàng phải cùng tenant với tài khoản nguồn. |
| Account PLATFORM | Domain PLATFORM, ngoài cây tổ chức | Chỉ NULL theo domain PLATFORM | Không được dùng NULL như wildcard hoặc biến thành user HUMAN không có department. |

Điểm kiểm tra khi tạo FK/composite FK: `tenant_id` của membership và tài nguyên nghiệp vụ là ranh giới dữ liệu trực tiếp; department/assignment chỉ xác định vị trí tổ chức. Vì vậy tenant không bị thay đổi hàng loạt nếu cơ cấu branch/department bị sửa.

## 3. Identity, organization, quyền

| Bảng | Giữ/thêm | Cột chính ngoài PK | Khóa/ràng buộc |
| --- | --- | --- | --- |
| tenants | Giữ V7 | code, name, status, timezone, policy_version | code unique toàn platform; không xóa cascade dữ liệu nghiệp vụ |
| accounts | Đổi nghĩa từ users legacy / thêm | email, password_hash, account_status, security_revision, account_kind PLATFORM/HUMAN, optional alias | Chỉ là danh tính đăng nhập, không giữ họ tên pháp lý/nhân sự. Email unique toàn cục; PLATFORM không có membership. Migration legacy tạo 1 account cho mỗi user, không tự hợp nhất email/identity. |
| membership_invitations | Thêm | tenant_id,normalized_email,token_hash,pending_email_key generated,invited_by_membership_id nullable,invited_by_account_id nullable,expires_at,status,accepted_account_id nullable | CHECK đúng một người mời tenant/platform; `UNIQUE(token_hash)` và `UNIQUE(tenant_id,pending_email_key)` với `pending_email_key=IF(status='PENDING',normalized_email,NULL)` chặn hai lời mời đang chờ/cùng tenant. Token thô gửi một lần, DB chỉ giữ hash; hết hạn phải chuyển EXPIRED bằng command/job trước khi mời lại. Sau xác minh email mới tìm/tạo account/membership, không cấp quyền từ invitation chưa nhận. |
| tenant_memberships | Thêm | **tenant_id**, account_id, current_department_id, current_assignment_id, membership_status, permission_revision | UNIQUE tenant/account; FK composite tới department và assignment; HUMAN hoạt động luôn có tenant ngay cả khi onboarding chưa xong. |
| membership_profiles | Thêm | tenant_id,membership_id,legal_name,phone,identity_ciphertext,identity_key_id,identity_hash,tax_ciphertext,tax_key_id,tax_hash,social_insurance_ciphertext,social_insurance_key_id,social_insurance_hash | PII thuộc từng tenant; ciphertext luôn đi cùng key id, hash mù/HMAC chỉ phục vụ phát hiện trùng có kiểm soát. Không đưa tên pháp lý sang account. |
| employment_profiles | Thêm tách khỏi account | tenant_id,membership_id,employee_code | UNIQUE `(tenant_id,membership_id)` và `(tenant_id,employee_code)`; **employee** là membership có employment profile và spell hợp lệ. Mã nhân viên thuộc membership, không thuộc account. |
| employment_spells | Thêm | tenant_id,membership_id,spell_no,start_date,end_date,employment_status,ess_policy_version,open_spell_key generated | Mỗi đợt làm việc một spell; UNIQUE `(tenant_id,open_spell_key)` cho tối đa một spell mở. Chặn khoảng thời gian chồng nhau bằng command khóa membership + kiểm overlap, trigger cho đường ghi ngoài command và job kiểm dữ liệu cũ. Payroll xét spell phủ một phần kỳ. |
| employment_assignments | Thêm lịch sử | tenant_id,membership_id,spell_id,department_id,job_title_id,valid_from,valid_to | FK composite membership/spell/department; khoảng nửa mở `[valid_from,valid_to)`, unique generated key chặn hơn một assignment mở. Assignment phải nằm trong spell; pointer của membership trỏ assignment hiện hành qua `transferMembership` transaction. |
| branches / departments | Giữ V2/V3/V7 | tenant_id,parent_id,branch_id cho department,manager_id legacy | Department có tenant_id và FK `(tenant_id,branch_id) → branches`; parent cùng tenant, không chu kỳ; manager_id chỉ là metadata cơ cấu, không tự phát quyền. |
| reporting_relationships | Thêm | tenant_id,manager_membership_id,report_membership_id,valid_from,valid_to | FK composite membership; không tự báo cáo cho mình/cycle; dùng anti-subordinate, không suy từ level chức danh. |
| job_titles, public_holidays, leave_types, system_metadata | Giữ nhưng phân miền | tenant_id cho cấu hình tenant; template platform riêng nếu cần | Dữ liệu đang dùng chung phải clone/cấp sở hữu rõ; không tự chọn tenant 1 |
| permissions | Giữ V11 | code,module,label_vi,resource_kind,field_group | code unique; nội dung từ matrix; quyền kỹ thuật ngoài matrix chờ D01 |
| system_roles / role_permissions / role_permission_scope_types | Giữ V11/V18 + thêm | tenant_id/domain,role_code,template_version; permission và allowed scope type | Unique domain+tenant-normalized+role_code; template chỉ định scope được phép, scope cụ thể nằm ở authority source/grant. |
| permission_approval_requests / permission_approval_items | Thêm | request tenant_id,approval_subject_id,requester_membership_id,beneficiary_membership_id,status,content_hash; item permission_id,scope_id,role_id,valid_from/valid_to | Item là snapshot quyền bất biến, CHECK đúng một trong role/permission. Không lưu approver trên request; status là projection do Authorization Module đổi từ decision. |
| authority_sources | Thêm | tenant_id/domain, membership_id hoặc account_id, source_type,role_id,scope_id,parent_source_id,depth,parent_depth,approval_item_id nullable,platform_authority_operation_id nullable,revoked_at,valid_from/valid_to | CHECK đúng một subject theo domain. TENANT từ ticket trỏ approval item; PLATFORM trỏ platform_authority_operation và có approval_item NULL, không dùng FK tenant NULL làm bảo vệ. CHECK root/delegated depth và FK parent depth chặn chu trình. |
| platform_authority_operations | Thêm, tách khỏi tenant approval | actor_account_id,target_account_id,operation,ticket_ref,approved_by_account_id,created_at,evidence_hash | Chỉ DB role/dịch vụ vận hành chuyên biệt được INSERT/thu hồi; tài khoản ứng dụng tenant không có quyền ghi bảng hoặc nguồn PLATFORM. CHECK actor, approver, target đôi một khác nhau; UNIQUE `(id,target_account_id)` làm đích FK source. Bootstrap hai account đầu tiên còn D01. Audit bất biến. |
| authorization_scopes | Thêm | tenant_id/domain,scope_type,branch_id,department_id,target_key generated | FK tenant-aware; CHECK đúng target theo type; `target_key` generated, không nhập tay. |
| permission_scope_types / role_permission_scope_types | Thêm / giữ | permission_id,scope_type; role_id,permission_id,scope_type | FK chung `(permission_id,scope_type)` áp cho mọi grant; FK role ba cột áp riêng khi role_id khác NULL. |
| permission_grants | Thêm | tenant_id/domain,source_id,approval_item_id nullable,role_id nullable,permission_id,scope_type,scope_id,valid_from/valid_to,revoked_at | Grant từ ticket phải trỏ item đã duyệt và chứng minh action/scope/thời hạn là tập con. Grant role có FK `(tenant_id,source_id,role_id)` về source và FK role/permission/scope; grant trực tiếp bị khóa ở runtime cho tới D01, migration bridge phải có provenance được duyệt. Không lưu ACTIVE status riêng. |

### Ràng buộc quyền quan trọng

- `tenant_memberships.tenant_id` là nguồn tenant chuẩn của nhân sự; `current_department_id` xác định phòng hiện tại, còn `current_assignment_id` bảo đảm pointer thuộc cùng membership/phòng bằng composite FK. Không chuyển tenant bằng UPDATE đơn giản; cross-tenant là quy trình kết thúc membership cũ và tạo membership mới.
- `employment_assignments` là lịch sử; command `transferMembership` khóa membership, đóng assignment cũ, tạo assignment mới và cập nhật pointer. Trigger chỉ chặn dữ liệu cục bộ không hợp lệ; job kiểm tra định kỳ phát hiện pointer trỏ assignment đã đóng.
- `SCOPE_DEPT_DIRECT` dùng `current_department_id` hoặc department snapshot đúng thời điểm. Báo cáo/công/lương lịch sử dùng assignment segment/snapshot, không dùng phòng hiện tại để viết lại quá khứ.
- Không dùng unique chứa NULL hoặc target key nhập tay để chống trùng; `target_key` generated từ scope_type + FK branch/department. Giá trị generated không thay tenant_id thực, không coi 0 là tenant thật.
- FK grant→source có subject và domain/tenant khớp; trigger/command + CHECK kiểm domain NULL nếu composite FK không đủ diễn đạt platform. Không chỉ FK tới một `id` rồi bỏ tenant.
- Scope UNIT_TREE chọn đúng một root branch hoặc department, tham chiếu đúng bảng; không polymorphic ID không kiểm loại. SELF không nhận user ID tùy ý.
- Grant status không đủ: nguồn parent còn hiệu lực, approval còn hợp lệ, chưa quá valid_until. Thu hồi role không xóa history; effective permission là hợp các nguồn còn hiệu lực của đúng action.
- Với delegation: source con cùng tenant/subject được ủy quyền, quyền/scope con nằm trong cha và `valid_to` con không vượt cha. Depth/parent_depth không đổi; baseline cấm ủy quyền tiếp (depth > 1). Containment cây do command kiểm và job đối soát, không suy từ FK.
- `user_roles` cũ chỉ đọc trong adapter chuyển tiếp, ngừng làm nguồn quyết định sau cutover; job_title_permissions không trực tiếp phát quyền.
- Chuỗi `approval_subjects` chỉ dành cho TENANT. Quyền PLATFORM không có membership nên cấp/thu hồi qua quy trình vận hành ngoài ứng dụng: ticket, hai người độc lập, operation/audit; `authority_sources` PLATFORM có FK `(platform_authority_operation_id,account_id)` → `(id,target_account_id)` của operation, không approval item tenant. Do composite FK chứa tenant NULL sẽ bị bỏ qua, command/trigger còn kiểm domain/source type. Không giả `tenant_id=NULL` là tenant. Thao tác PLATFORM theo matrix trong ứng dụng (tạo tenant/bàn giao admin ban đầu) vẫn kiểm permission nền tảng nhưng không tự nâng quyền PLATFORM.

## 4. Hồ sơ, hợp đồng, sinh trắc và file

| Bảng | Cột/chức năng | Invariant |
| --- | --- | --- |
| profile_change_requests | tenant,membership_id,approval_subject_id,field_patch,evidence_file_id,proposer_membership_id,status,version | Whitelist trường hành chính; không role/scope/lương. Không lưu approver riêng; status là projection của quyết định do Profile Module sở hữu. |
| contract_salary_versions / contract_allowance_versions | contract: tenant,membership_id,spell_id,approval_subject_id,revision,effective_from,valid_to,base_salary,currency,insurance_base,status; allowance: contract_version_id,allowance_type,amount,currency | Không ghi đè hợp đồng đã duyệt; không chồng khoảng hiệu lực. Contract version có UNIQUE `(tenant_id,id,membership_id,spell_id)` làm đích FK component; phụ cấp là bảng con theo loại/currency. |
| employee_bank_accounts | tenant,membership_id,revision,account_ciphertext,account_last4,account_hash,key_id,bank_name/bin,beneficiary_name,name_match_status,effective_from,verified_by_membership_id,status | Mỗi row là revision bất biến có PK `id`; UNIQUE `(tenant_id,membership_id,id)` làm đích FK line/item. SELF chỉ tạo PENDING_VERIFICATION; payroll chỉ chọn VERIFIED và tên đã đối chiếu với membership_profiles.legal_name hoặc ngoại lệ có bằng chứng. |
| leave_policy_versions / leave_balance_entries | policy: tenant,id,version,effective_from,status,content_hash; entry: tenant,membership_id,leave_type_id,policy_version_id,entry_kind,quantity,period_id nullable,leave_request_id nullable,reverses_entry_id nullable,created_at | Policy PUBLISHED bất biến và entry FK đến policy. Ledger append-only; số dư là tổng theo thành viên/loại phép. CHECK `entry_kind='USE'` yêu cầu leave_request_id NOT NULL; generated `used_request_key=IF(entry_kind='USE',leave_request_id,NULL)` + UNIQUE `(tenant_id,leave_type_id,used_request_key)` chặn trừ hai lần. USE bị đảo không xóa entry cũ; đơn đã hủy là terminal, nộp lại tạo leave_request mới, không tái duyệt cùng ID. Chuyển tenant/carryover còn D14. |
| face_enrollments | tenant,membership_id,revision,model_id,embedding_dim,encrypted_embedding,key_id,status,verified_by_membership_id,evidence_file_id,retention_until | Không đưa embedding vào hồ sơ/API đọc chung; mẫu mới không tự thay ACTIVE trước xác minh; consent/retention là prerequisite trước triển khai. |
| file_assets | tenant,owner_membership_id,storage_key,mime,size,checksum,classification,status,key_id | Blob độc lập, không có `resource_kind/id` polymorphic. Mỗi Module sở hữu bảng link FK thật (ví dụ approval_subject_files, face_enrollment_files); tên object không là cơ chế cấp quyền. |
| module file-link tables | tenant,file_id,aggregate FK/revision tùy Module | Không dùng một bảng link polymorphic tự do; file tài liệu thuộc approval dùng `approval_subject_files` FK tới approval subject/revision. |
| data_consents | tenant,membership_id,purpose,policy_version,given_at,withdrawn_at,evidence_file_id | Consent sinh trắc là prerequisite trước enrollment; retention và crypto-shredding theo policy được phê duyệt. |
| organization_proposals / shift_policy_proposals | tenant,approval_subject_id,coverage_kind/unit,payload_revision,proposer_membership_id,status,effective_at | Tách phạm vi nghiệp vụ khỏi authorization scope; không lưu approver riêng; status là projection do Module sở hữu đổi theo decision. |

Không tự di chuyển/xóa faceEncoding hiện tại khi thiết kế. Khi triển khai enrollment phải đọc toàn bộ case memory và đo lại tương thích model/embedding.

## 5. Lịch, chấm công, đơn và bảng công

| Bảng | Phương án | Khóa/chỉ mục/quan hệ |
| --- | --- | --- |
| shifts | Giữ; thêm policy_revision/effective dates | tenant+id; giờ vào/ra/nghỉ, branch áp dụng; danh mục ca không làm mở scope nhân sự |
| user_shift_schedules (tên legacy; đích: membership_shift_schedules) | Giữ tạm; thêm membership_id,slot_id,work_date,starts_at,ends_at,revision,status | UNIQUE tenant/membership/work_date/slot; overlap kiểm dưới lock membership/ngày. Tên `user_*` chỉ là tên bảng cũ, không đổi thuật ngữ nhân sự chuẩn; quyết định rename sau inventory. |
| attendances | Giữ; gắn membership_id,schedule_id/work_date,checkin/out,quality_status,remote_request_id | UNIQUE tenant/schedule/membership; legacy không có schedule phải hòa giải; lưu event trước/after để truy vết |
| attendance_events | Thêm | tenant,attendance,event_type,occurred_at,actor_membership_id,evidence_file_id,source_request_id; append-only |
| leave_requests / attendance_corrections | Giữ typed table, membership_id,approval_subject_id, chuẩn hóa status,revision,scope snapshot | tenant/owner membership/status/date index; lưu loại phép/OT riêng; subject có type FK đúng loại |
| shift_change_requests | Giữ, bổ sung peer và 2 schedule IDs | tenant,approval_subject_id; participant A/B cùng tenant, peer_accepted_at,revision; DDL cũ có cột peer cần kiểm trước ALTER |
| remote_attendance_requests | Thêm/tách trạng thái duyệt khỏi kết quả công | tenant,owner_membership_id,approval_subject_id,evidence_file_id,location,status,decision; không biến từ chối thành event checkin thành công |
| approval_subjects / approval_subject_revisions | Thêm | subject tenant,id,kind; revision tenant,id,subject_id,revision,payload_hash,sod_profile,subject_owner_membership_id,beneficiary_membership_id nullable,beneficiary_guard_id generated,status | SELF_EXCLUDED cho luồng ngoài lương, không dùng NONE. Owner là người gửi/lập; beneficiary là người hưởng lợi (nếu khác owner); với SELF_EXCLUDED bắt buộc beneficiary, mặc định bằng owner. `beneficiary_guard_id = COALESCE(beneficiary_membership_id,0)` là khóa so khớp không NULL, 0 không phải membership hợp lệ. Subject có UNIQUE và typed FK; payroll revision dùng cùng số revision với subject revision. |
| approval_participants / approval_stage_assignments / approval_decisions | Thêm | mọi bảng: tenant_id; participant: subject_revision_id,sod_profile,subject_owner_membership_id,beneficiary_guard_id,duty_group,membership_id; assignment: participant_id,stage,sod_profile,duty_group; decision: stage_assignment_id,source_grant_id,decision,reason,at | Participant FK composite về revision gồm profile/owner/beneficiary guard; REVIEW khác owner/beneficiary, PEER khác owner và phải đúng người nhận đổi ca. Stage CHECK MAKER=PREPARE, CHECKER/APPROVER=REVIEW, PEER_ACCEPT=PEER. Participant UNIQUE revision/membership; strict_key cho STRICT_3; decision FK stage assignment và ghi grant đã dùng. Status request là projection, không lưu approver riêng. |
| legacy_approval_imports | Thêm, chỉ đọc | tenant_id,source_table,source_id,source_payload_hash,legacy_status,legacy_requester_id nullable,legacy_approver_id nullable,anomaly_codes,imported_at | Cách ly record cũ tự duyệt/thiếu approver/thiếu participant: không tạo approval_subject_revisions hoặc decision giả để né CHECK; không dùng làm nguồn grant, không được tiếp tục workflow. Có thể đối chiếu/lập request mới theo policy hiện hành. |
| pay_periods | Thêm | tenant,period_start,period_end,period_type,period_code,status | Kỳ chuẩn dùng chung cho công/lương; UNIQUE tenant/type/period_code. period_code canonical (ví dụ MONTHLY:2026-10) chặn tạo hai kỳ chuẩn cùng loại; overlap ngoài chuẩn được command/job kiểm rõ. |
| timesheet_periods | Thêm, không dùng payroll_periods làm bảng công | tenant,pay_period_id,status,current_revision_id | Một bảng công cấp tenant cho mỗi pay period: UNIQUE tenant/pay_period. Không có coverage_kind/unit, không FK authorization_scopes. |
| timesheet_revisions | Thêm | tenant,period_id,revision,status,content_hash,locked_at | Parent thật của lines/confirmations; UNIQUE tenant/period/revision. current_revision_id là nullable pointer tạo hai bước. |
| timesheet_dept_confirmations | Thêm | tenant,timesheet_revision_id,department_id,status,confirmed_by_membership_id,at | UNIQUE revision/department; chỉ xác nhận phần công của department trong assignment segment. |
| timesheet_lines | Thêm snapshot | tenant,timesheet_revision_id,membership_id,department_id,assignment_id,minutes,paid_leave,ot,source_refs | Hạt là membership + department + assignment segment; FK `(tenant_id,assignment_id,membership_id,department_id)` về employment_assignments cùng tenant; UNIQUE revision/membership/assignment và composite key chứa minutes làm đích FK allocation. |

Danh sách phòng phải xác nhận được chụp theo revision của kỳ. Mở lại chỉ các phòng bị ảnh hưởng cần xác nhận lại; cách xác định scope lịch sử được chốt ở D05. Không cho correction sửa công đã khóa nếu chưa có quyền mở kỳ và quy trình phụ thuộc.

## 6. Lương và thanh toán

Đề xuất **bảng mới `payroll_runs`/`payroll_lines`** thay vì sửa ngầm ý nghĩa bảng legacy `payroll_periods`/`payroll_snapshots`. Giữ legacy read-only và link provenance; tên mới tránh xung đột V1/V13. API compatibility Adapter cho dữ liệu cũ sau khi contract xác nhận.

| Bảng mới / giữ | Cột chính | Constraint và ghi chú |
| --- | --- | --- |
| payroll_runs | tenant,pay_period_id,approval_subject_id,run_type REGULAR/ADJUSTMENT,parent_run_id,run_no,status,current_revision_id | REGULAR chỉ cấp tenant; generated regular_period_key + UNIQUE tenant/key cho tối đa một run REGULAR không VOIDED/kỳ. Run có obligation không được VOID. |
| statutory_rule_versions / statutory_formula_versions | platform: id,jurisdiction,effective_from,valid_to,source_reference,status,content_hash; formula: statutory_rule_version_id,rule_type TAX/INSURANCE,immutable_payload | Nền tảng publish phiên bản bất biến, có nguồn và khoảng hiệu lực; UNIQUE `(statutory_rule_version_id,formula_id)` cho FK. Tenant không tự sửa mức luật định. Giá trị/nguồn pháp lý và biến thể địa phương phải rà soát ở D15, không tự coi cấu hình platform là tư vấn pháp lý. |
| payroll_policy_versions / payroll_formula_versions | policy: tenant,id,version,statutory_rule_version_id,effective_from,valid_to,status,content_hash; formula: tenant,id,policy_version_id,rule_type,version,parameters_hash,immutable_payload | Policy tenant PUBLISHED bất biến, FK tới statutory rule đã publish; UNIQUE `(tenant_id,id,statutory_rule_version_id)` làm đích FK. Formula tenant chỉ BASE_SALARY/ALLOWANCE/OT/ROUNDING và phần lựa chọn được statutory schema cho phép; không tự publish TAX/INSURANCE thay bản luật định. D15 còn chốt ranh giới override hợp lệ. |
| payroll_revisions | tenant,run_id,approval_subject_id,approval_subject_revision_id,revision,pay_period_id,timesheet_period_id,timesheet_revision_id,state,policy_version_id,statutory_rule_version_id,created_at,content_hash,approved_key generated | FK `(tenant_id,policy_version_id,statutory_rule_version_id)` tới policy để cố định bản luật định; UNIQUE `(tenant_id,id,policy_version_id,statutory_rule_version_id,timesheet_revision_id)` cho line. Command kiểm cả hai bản PUBLISHED/đúng hiệu lực; UNIQUE run/revision và tenant/approved_key. State là projection Payroll Module. |
| payroll_lines / payroll_line_components | line: tenant,revision_id,policy_version_id,statutory_rule_version_id,timesheet_revision_id,membership_id,adjusts_line_id nullable,bank_ref nullable,org snapshot,base/ot/deductions/net,currency,rounding_adjustment; component: tenant,line_id,policy_version_id,statutory_rule_version_id,component_type,employment_spell_id,contract_salary_version_id nullable,segment_from,segment_to,insurance_base_snapshot,amount,currency,tenant_formula_version_id nullable,statutory_formula_version_id nullable | Line FK `(tenant_id,revision_id,policy_version_id,statutory_rule_version_id,timesheet_revision_id)` tới revision; UNIQUE cho obligation/allocation và `(tenant_id,id,policy_version_id,statutory_rule_version_id)` cho component. CHECK `net <= 0 OR bank_ref IS NOT NULL`, bank_ref FK cùng membership. Component FK tới line và CHECK đúng một formula source: tenant formula `(tenant_id,policy_version_id,tenant_formula_version_id)` hoặc statutory formula `(statutory_rule_version_id,statutory_formula_version_id)`; TAX/INSURANCE bắt buộc nguồn statutory. Tổng component amount có dấu + rounding_adjustment = net, kiểm dưới khóa line lúc chốt; hash revision bao trùm toàn bộ component. Net âm đi ledger, net=0 không tạo obligation/ledger. |
| payroll_line_allocations | tenant,payroll_line_id,timesheet_revision_id,membership_id,branch_id,department_id,assignment_id,allocation_basis,basis_quantity,allocated_net_amount,currency | Phân bổ **net**; FK `(tenant_id,payroll_line_id,timesheet_revision_id,membership_id)` tới line để ép đúng revision công của payroll, FK `(tenant_id,timesheet_revision_id,membership_id,assignment_id,department_id,basis_quantity)` tới timesheet_lines. SUM allocated_net_amount = line.net, phần dư theo số dư lớn nhất. Employer cost là D11. |
| payroll_adjustment_ledger | tenant,membership_id,payroll_line_id,adjusts_line_id,amount,currency,approval_subject_id,reverses_entry_id nullable,entry_kind,created_at | Append-only; `entry_kind=NEGATIVE_ADJUSTMENT` có amount < 0 sau phê duyệt; `REVERSAL` có amount > 0 và trỏ dòng âm gốc. Reversal chỉ triệt tiêu ledger, không tự sinh nghĩa vụ/lệnh chi. Không UPDATE dòng cũ; cách thu hồi thực tế còn D04. FK line gốc/line điều chỉnh cùng tenant và membership. |
| payment_obligations | tenant,payroll_line_id,payroll_revision_id,membership_id,bank_ref,amount,currency,status | `membership_id` và `bank_ref` NOT NULL; FK `(tenant_id,payroll_line_id,payroll_revision_id,amount,currency,membership_id,bank_ref) → payroll_lines(tenant_id,id,revision_id,net,currency,membership_id,bank_ref)` ép đúng người, số tiền và tài khoản đã chốt. Line có UNIQUE đúng bộ cột đích; obligation UNIQUE `(tenant_id,id,payroll_revision_id,amount,currency,membership_id,bank_ref)` cho item, CHECK amount > 0. |
| tenant_bank_accounts | tenant_id,account_name,current_revision_id nullable,status | FK trực tiếp tenant → tenants; chỉ là identity tài khoản nguồn. Con trỏ revision nullable khi tạo hai bước, FK `(tenant_id,id,current_revision_id)` về revision cùng account. Không sửa số tài khoản tại chỗ. |
| tenant_bank_account_revisions | tenant_id,id,bank_account_id,revision,encrypted_number,key_id,account_hash,last4,bank,currency,status,approval_subject_id,valid_from | UNIQUE `(tenant_id,bank_account_id,revision)`, `(tenant_id,bank_account_id,id)` cho con trỏ và `(tenant_id,bank_account_id,id,currency)` cho FK order; số tài khoản/currency/bank và approval snapshot bất biến sau duyệt. Revision cũ vẫn tồn tại để order lịch sử trỏ đúng. |
| bank_signer_mandates | tenant_id,bank_account_id,signer_membership_id,limit_amount,currency,valid_from,valid_to,evidence_file_id,status | Composite FK cùng tenant; UNIQUE `(tenant_id,id,signer_membership_id,bank_account_id,currency)` làm đích FK order. `limit_amount` là trần **mỗi lệnh** baseline; cộng dồn/ngày là D12, không suy diễn từ cột này. |
| bank_config_change_requests | tenant,approval_subject_id,source_bank_account_id,proposed_revision_id,secret_reference,proposer_membership_id,status | FK `(tenant_id,source_bank_account_id,proposed_revision_id)` đến revision tài khoản nguồn cùng tenant; 4 mắt qua approval_decisions, không lưu approver riêng/raw secret; status là projection do Bank Module đổi. |
| disbursement_orders | tenant,payroll_revision_id,source_bank_account_id,source_bank_account_revision_id,order_no,status,total,currency,created_by_membership_id,signed_by_membership_id,mandate_id,signed_payload_hash/signature,version | FK tới đúng revision tài khoản nguồn và mandate theo người ký/account/currency. CHECK `signed_by_membership_id IS NULL OR signed_by_membership_id <> created_by_membership_id`; từ SIGNED mandate/signer không NULL. Command kiểm hiệu lực mandate, trần mỗi lệnh, revision APPROVED; immutable sau ký. |
| disbursement_items | tenant,order_id,obligation_id,payroll_revision_id,membership_id,obligation_bank_ref,amount,currency,beneficiary_bank_revision_id,beneficiary_snapshot,status,replaces_item_id,approval_subject_id nullable,hold_key generated | FK item→obligation chứa revision/amount/currency/membership/bank_ref; FK `(tenant_id,membership_id,beneficiary_bank_revision_id)` → tài khoản cùng người, các cột NOT NULL. UNIQUE `(tenant_id,id,obligation_id,membership_id)` và replacement FK về item cũ cùng obligation/membership. CHECK `replaces_item_id IS NOT NULL OR beneficiary_bank_revision_id = obligation_bank_ref` ép item gốc dùng bank_ref line. Replacement SELF_EXCLUDED chỉ sau FAILED/RETURNED có bằng chứng **hoặc** CANCELLED_BEFORE_SEND có proof chưa gửi; luôn cùng người, revision mới VERIFIED và duyệt độc lập. |
| disbursement_cancellation_evidence | tenant,order_id,item_id,actor_membership_id,reason,pre_send_check_at,order_payload_hash,no_export_no_dispatch_hash,status | Bằng chứng bất biến cho CANCELLED_BEFORE_SEND: command khóa order/item và cả đường export/dispatch, kiểm chưa có UNC đã cấp hoặc attempt đã gửi, ghi snapshot trước khi nhả hold. Nếu đã xuất hoặc kết quả không rõ, không được dùng trạng thái này. |
| payment_attempts | tenant,item_id,attempt_no,idempotency_key,bank_reference,status,last_checked_at | Retry kỹ thuật của cùng item; UNIQUE tenant/idempotency_key; timeout không FAILED và không tạo replacement. |
| payment_evidence | tenant,attempt_id,source_type,external_event_id,payload_hash,evidence_file_id,verified_by_membership_id,at | Callback có khóa chống lặp, đối soát file có người xác nhận; không lưu credential |
| owner_resolutions | tenant,owner_membership_id,document_file_id,scope_of_decision,validity,recorded_by_membership_id,status | Chủ sở hữu phải có membership cùng tenant để dùng ngoại lệ này; trường hợp chủ ngoài tenant chưa thuộc baseline. Không bỏ SoD hoặc mandate. |

### Thanh toán và bất biến tiền

- Baseline không chia nhỏ: DRAFT, SIGNED, EXPORTED_PENDING_RECONCILIATION, IN_FLIGHT, UNKNOWN_TIMEOUT, SETTLED, RETURN_PENDING_EVIDENCE có hold_key=obligation_id; unique generated index cho phép tối đa một item giữ một obligation. `CANCELLED_BEFORE_SEND` nhả hold **chỉ** khi có cancellation evidence chứng minh chưa phát hành UNC/chưa gửi adapter, và mở đường replacement được duyệt. Item/order SIGNED nhưng chưa gửi phải hủy hiệu lực nghiệp vụ chữ ký, giữ payload/chữ ký lịch sử; order mới nếu payload thay đổi. Đã xuất hoặc kết quả không rõ vẫn giữ hold/đối soát, không giả là pre-send. FAILED dứt khoát hoặc RETURNED/REVERSED có evidence cũng mở replacement.
- Một run REGULAR chỉ có một payroll revision APPROVED/PAID tại một thời điểm. Không chuyển revision đã có obligation sang INVALIDATED, không VOID run đã có obligation/hold; thay số tiền dùng ADJUSTMENT với adjusts_line_id về line gốc.
- Chế độ xuất UNC: đã xuất file có khả năng được nộp ngân hàng, vì vậy không được hủy như nháp chưa gửi. Cần đối soát trước khi giải phóng.
- Order thành công không tự đóng cả run. PAID khi tất cả nghĩa vụ của run hoàn tất, kể cả item thay thế. payment_obligations.status do Payment Module chuyển từ bằng chứng/item. Revision có obligation/order không tính lại; thay số tiền dùng ADJUSTMENT. Revision tài khoản nhận phải VERIFIED **khi tạo item và khi ký**; nếu bị thu hồi trước khi gửi, đi CANCELLED_BEFORE_SEND có proof rồi tạo replacement, không sửa obligation/bank_ref gốc. Replacement **không đổi người hưởng lương**, chỉ đổi revision tài khoản VERIFIED của cùng membership sau duyệt độc lập.
- Thu hồi/điều chỉnh âm ghi ledger adjustment, không gửi lệnh chuyển tiền âm. `adjusts_line_id` NULL cho line âm của REGULAR, bắt buộc trỏ line gốc cùng membership cho ADJUSTMENT. Quyền và cách thu hồi thực tế chưa có trong matrix: D04.
- Ngân hàng tự động chưa trong phạm vi đang chạy được xác minh; `payment_attempts` hỗ trợ chuẩn bị, Adapter gửi chỉ bật sau phê duyệt nghiệp vụ và hợp đồng tích hợp.

## 7. Audit, notification và metadata

- `audit_events`: tenant/domain,actor_account_id,actor_membership_id nullable,action,immutable_reference,resource_revision,decision,field_classification,redacted_diff,correlation_id,occurred_at; immutable, scope lịch sử xác định rõ. Không cấp cascade delete từ account/membership.
- `domain_events`: tenant,aggregate_type,aggregate_id,event_type,payload_hash,occurred_at; cặp type/id là opaque locator không FK vì sự kiện có thể thuộc attendance, swap, payroll hoặc tài nguyên đã lưu trữ. `notification_outbox` trỏ `domain_event_id`; chỉ Module sở hữu event_type được phân giải locator qua query có tenant/scope/permission trước khi dựng thông báo hoặc mở trang đích.
- `operation_receipts`: tenant,actor_account_id,actor_membership_id nullable,action,idempotency_key,request_hash,result_ref,status; unique theo tenant/actor/action/key, không lưu response nhạy cảm ngoài policy.
- Audit, receipt và domain event được phép giữ immutable locator không FK tới resource đã bị lưu trữ/xóa; đây là ngoại lệ có chủ ý. Consumer chung không được giải tham chiếu trực tiếp; Module sở hữu chỉ có thể tải lại tài nguyên qua đường đọc có kiểm quyền, và locator không bao giờ tự cấp quyền.
- Danh mục trạng thái/UI labels không tự sửa trên tenant để đổi ý nghĩa quyền; metadata policy có revision và owner cụ thể.

## 8. Kiểm kê và migration bắt buộc

Trước khi viết ALTER: lấy `SHOW CREATE TABLE`, constraints/indexes, Flyway history, counts/status distribution (aggregate, không PII); so V1/V7/V13/V17 với entity. Kiểm orphan/cross-tenant, email trùng, user thiếu department, lịch sử tái tuyển dụng, employee_code trùng, PII và bản ký cũ. Đếm approval legacy tự duyệt/thiếu approver/participant; đối chiếu bank_ref đúng membership và backfill revision tài khoản nguồn từ V17 theo snapshot có bằng chứng. Dữ liệu không đủ provenance cách ly read-only, không nới CHECK mới. Không xóa migration cũ/sửa checksum; xem [08](08-migration-and-delivery.md).
