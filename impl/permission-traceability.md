# Đối chiếu permission → thiết kế → nghiệm thu

Nguồn: [matrix V11.1](../docs/presentation/rbac-presentation-matrix.md), SHA-256 `af562e9de294b5529a985a3447b870304932d0ecc2c59a930c49dbf30e43fb12`. Tổng cộng **75 permission** trong các hàng matrix. Bảng là chỉ mục thiết kế, không phải seed SQL hay bằng chứng đã triển khai.

Scope, vai trò mặc định và quy tắc giữ nguyên ở matrix; không lấy tập scope của một permission cấp đồng loạt cho mọi role. State guard xem [05](05-state-machines.md); thiết kế bảng xem [04](04-database-design.md); Txx xem [09](09-verification-and-decisions.md). Tên bảng mới là đề xuất; bảng legacy phải đối chiếu P0. Với mỗi hàng kiểm thêm thiếu quyền/sai scope theo phần 2 của 09.

| Permission | Module chịu trách nhiệm | Dữ liệu chính | Kịch bản |
| --- | --- | --- | --- |

Quy ước dữ liệu đích: mọi tác nhân tenant trong các dòng dưới là `tenant_memberships`; `accounts` chỉ giữ danh tính đăng nhập. Các tên `user:*` là mã permission matrix, không quyết định tên FK vật lý.
| `user:read_own` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `user:update_contact_own` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `user:request_info_change` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `user:update_bank_own` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `face:register_first` | Personnel + Attendance | face_enrollments / file_assets | T01, T06, T16 |
| `face:request_reregister` | Personnel + Attendance | face_enrollments / file_assets | T01, T06, T16 |
| `schedule:read_own` | Scheduling | user_shift_schedules / employment_assignments | T02, T03, T09 |
| `shift:swap_propose` | Scheduling | shift_policy_proposals / shift_change_requests / user_shift_schedules | T02, T09 |
| `shift:swap_accept` | Scheduling | shift_policy_proposals / shift_change_requests / user_shift_schedules | T02, T09 |
| `attendance:checkin` | Attendance | attendances / attendance_events / remote_attendance_requests | T01, T02, T07, T16 |
| `attendance:read_own` | Attendance | attendances / attendance_events / remote_attendance_requests | T01, T02, T07, T16 |
| `leave:submit_own` | Requests | leave_requests / approval_decisions / leave_types | T02, T03, T06, T07 |
| `leave:cancel_own` | Requests | leave_requests / approval_decisions / leave_types | T02, T03, T06, T07 |
| `leave:read_own` | Requests | leave_requests / approval_decisions / leave_types | T02, T03, T06, T07 |
| `payroll:read_own` | Payroll | payroll_runs / payroll_revisions / payroll_lines | T05, T11, T13, T14 |
| `org:read` | Organization | branches / departments / organization_proposals | T01, T02, T08 |
| `org:structure_propose` | Organization | branches / departments / organization_proposals | T01, T02, T08 |
| `org:structure_approve` | Organization | branches / departments / organization_proposals | T01, T02, T08 |
| `org:device_location_manage` | Organization | branches / departments / organization_proposals | T01, T02, T08 |
| `shift:read` | Scheduling | shift_policy_proposals / shift_change_requests / user_shift_schedules | T02, T09 |
| `shift:policy_propose` | Scheduling | shift_policy_proposals / shift_change_requests / user_shift_schedules | T02, T09 |
| `shift:policy_approve` | Scheduling | shift_policy_proposals / shift_change_requests / user_shift_schedules | T02, T09 |
| `schedule:read` | Scheduling | user_shift_schedules / employment_assignments | T02, T03, T09 |
| `schedule:assign` | Scheduling | user_shift_schedules / employment_assignments | T02, T03, T09 |
| `shift:swap_approve` | Scheduling | shift_policy_proposals / shift_change_requests / user_shift_schedules | T02, T09 |
| `user:read_core` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `user:read_bank_details` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `contract:salary_read` | Personnel | contract_salary_versions | T05, T07 |
| `contract:salary_propose` | Personnel | contract_salary_versions | T05, T07 |
| `salary:change_approve` | Personnel | contract_salary_versions / approval_decisions / owner_resolutions | T07 |
| `user:onboard` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `user:profile_update` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `user:lock` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `user:reset_pwd_tech` | Personnel | employment_profiles / profile_change_requests / employee_bank_accounts | T01, T02, T05, T06, T08 |
| `face:verify_manage` | Personnel + Attendance | face_enrollments / file_assets | T01, T06, T16 |
| `attendance:read_scope` | Attendance | attendances / attendance_events / remote_attendance_requests | T01, T02, T07, T16 |
| `attendance:approve_remote` | Attendance | attendances / attendance_events / remote_attendance_requests | T01, T02, T07, T16 |
| `timesheet:confirm_dept` | Timesheet | timesheet_periods / timesheet_dept_confirmations / timesheet_lines | T10, T11, T14 |
| `timesheet:reject_dept` | Timesheet | timesheet_periods / timesheet_dept_confirmations / timesheet_lines | T10, T11, T14 |
| `timesheet:lock_company` | Timesheet | timesheet_periods / timesheet_dept_confirmations / timesheet_lines | T10, T11, T14 |
| `timesheet:unlock` | Timesheet | timesheet_periods / timesheet_dept_confirmations / timesheet_lines | T10, T11, T14 |
| `leave:read_scope` | Requests | leave_requests / approval_decisions / leave_types | T02, T03, T06, T07 |
| `leave:approve` | Requests | leave_requests / approval_decisions / leave_types | T02, T03, T06, T07 |
| `leave:approve_ot` | Requests | leave_requests / approval_decisions / leave_types | T02, T03, T06, T07 |
| `correction:approve` | Requests | attendance_corrections / approval_decisions | T02, T07, T10 |
| `approval:delegate` | Authorization | authority_sources / permission_grants | T03, T04, T07 |
| `holiday:manage` | Requests | public_holidays | T01, T10 |
| `leave:policy_manage` | Requests | leave_requests / approval_decisions / leave_types | T02, T03, T06, T07 |
| `timesheet:read_locked` | Timesheet | timesheet_periods / timesheet_dept_confirmations / timesheet_lines | T10, T11, T14 |
| `payroll:read_all` | Payroll | payroll_runs / payroll_revisions / payroll_lines | T05, T11, T13, T14 |
| `payroll:calculate` | Payroll | payroll_runs / payroll_revisions / payroll_lines | T05, T11, T13, T14 |
| `payroll:verify` | Payroll | payroll_runs / payroll_revisions / payroll_lines | T05, T11, T13, T14 |
| `payroll:reject` | Payroll | payroll_runs / payroll_revisions / payroll_lines | T05, T11, T13, T14 |
| `payroll:approve` | Payroll | payroll_runs / payroll_revisions / payroll_lines | T05, T11, T13, T14 |
| `disbursement:create` | Disbursement | disbursement_orders / disbursement_items / payment_obligations | T12, T13, T14 |
| `disbursement:sign_approve` | Disbursement | disbursement_orders / disbursement_items / payment_obligations | T12, T13, T14 |
| `payroll:reconcile_paid` | Disbursement + Payroll | payment_evidence / payment_obligations / payroll_runs | T12, T13, T14 |
| `payroll:adjustment_create` | Payroll | payroll_runs / payroll_revisions / payroll_lines | T05, T11, T13, T14 |
| `report:department` | Reporting | projection từ bảng thuộc Module nghiệp vụ, có scope | T02, T05, T17 |
| `report:branch` | Reporting | projection từ bảng thuộc Module nghiệp vụ, có scope | T02, T05, T17 |
| `report:executive` | Reporting | projection từ bảng thuộc Module nghiệp vụ, có scope | T02, T05, T17 |
| `report:payroll_summary` | Reporting | projection từ bảng thuộc Module nghiệp vụ, có scope | T02, T05, T17 |
| `system:config` | Platform/tenant configuration | system_metadata | T01, T05 |
| `role:assign_standard` | Authorization | permission_approval_requests / authority_sources / permission_grants | T03, T04, T08 |
| `role:assign_privileged_propose` | Authorization | permission_approval_requests / authority_sources / permission_grants | T03, T04, T08 |
| `role:assign_privileged_approve` | Authorization | permission_approval_requests / authority_sources / permission_grants | T03, T04, T08 |
| `audit:read_tenant` | Audit | audit_events | T01, T02, T05 |
| `bank:config_propose` | Disbursement | bank_config_change_requests / tenant_bank_accounts / bank_signer_mandates | T05, T07, T12 |
| `bank:config_approve` | Disbursement | bank_config_change_requests / tenant_bank_accounts / bank_signer_mandates | T05, T07, T12 |
