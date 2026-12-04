# Bộ tài khoản demo theo domain và vai trò — 23/11/2026

## Dữ liệu hiện hành sau V83 và chuẩn hóa 6 chức danh

Database local `attendance_current` có **5 domain**, **11 mã system role trong catalog** (6 mã legacy giữ để tham chiếu), **5 role đang sử dụng** gồm bốn role nghiệp vụ và `ROLE_ADMIN` IT, **6 chức danh đang tồn tại**, **20 tài khoản**. Sáu chức danh là `CEO`, `DIRECTOR`, `DEPT_HEAD`, `OFFICIAL_STAFF`, `SYS_ADMIN`, `INTERN`; không còn bản ghi `DEMO_*`, `HR_SPECIALIST`, `PAYROLL_SPECIALIST` trong `job_titles`. Cấp bên dưới là cấp **bổ nhiệm hệ thống** trong `user_role_levels`, độc lập với cấp của chức danh. Danh sách này là bản xuất dữ liệu tài khoản theo domain; không chứa mật khẩu hoặc token.

| Domain | Tài khoản | System role | Cấp bổ nhiệm | Chức danh |
| --- | --- | --- | ---: | --- |
| BUSINESS | `director.hcm@demo.local` | Giám đốc | 1 | Giám đốc Chi nhánh |
| BUSINESS | `manager.hn@demo.local` | Trưởng phòng | 1 | Trưởng phòng |
| BUSINESS | `manager.child@demo.local` | Trưởng phòng | 1 | Trưởng phòng |
| BUSINESS | `manager.hcm@demo.local` | Trưởng phòng | 1 | Trưởng phòng |
| BUSINESS | `employee.hn@demo.local` | Nhân viên | 0 | Nhân viên |
| BUSINESS | `employee.peer@demo.local` | Nhân viên | 0 | Nhân viên |
| BUSINESS | `employee.child@demo.local` | Nhân viên | 0 | Nhân viên |
| BUSINESS | `employee.hcm@demo.local` | Nhân viên | 0 | Nhân viên |
| BUSINESS | `intern.business@demo.local` | Thực tập sinh | 0 | Thực tập sinh |
| GENERAL | `ceo@demo.local` | Giám đốc | 2 | Tổng Giám đốc |
| HR | `nhung.dh@demo.local` | Trưởng phòng | 1 | Trưởng phòng |
| HR | `hr.staff@demo.local` | Nhân viên | 0 | Nhân viên |
| HR | `intern.hr@demo.local` | Thực tập sinh | 0 | Thực tập sinh |
| PAYROLL | `chief.accountant@demo.local` | Trưởng phòng | 1 | Trưởng phòng |
| PAYROLL | `cb.specialist@demo.local` | Nhân viên | 0 | Nhân viên |
| PAYROLL | `intern.payroll@demo.local` | Thực tập sinh | 0 | Thực tập sinh |
| TECH | `admin@congty.com` | Quản trị IT | 0 | Quản trị viên Hệ thống |
| TECH | `manager.tech@demo.local` | Trưởng phòng | 1 | Trưởng phòng |
| TECH | `tech.staff@demo.local` | Nhân viên | 0 | Nhân viên |
| TECH | `intern.tech@demo.local` | Thực tập sinh | 0 | Thực tập sinh |

`ROLE_STAFF` là role nhân viên hiện hành; `ROLE_INTERN`, `ROLE_MANAGER`, `ROLE_DIRECTOR` và `ROLE_ADMIN` là bốn mã còn lại. Danh mục `domain_permissions` giữ nguyên. Quyền lõi HR (`user:onboard`, `face:manage`) và Payroll (`payroll:calculate`) của nhân viên được cấp từ role + domain, không cần chức danh chuyên viên. Hai quyền xuất là phần mở rộng có giới hạn theo title/domain; `OFFICIAL_STAFF` được gắn quyền xuất để giữ grant hiện hành. `job_titles.default_role` còn tồn tại vì schema legacy nhưng không gán quyền.

V83 lưu domain tại lịch sử bổ nhiệm và quy tắc phụ cấp để sau khi gộp chức danh vẫn phân biệt mức 500.000 của nhân viên BUSINESS với 1.000.000 của nhân viên PAYROLL. Sáu quy tắc phụ cấp demo còn nguyên: CEO GENERAL 3.000.000; trưởng phòng BUSINESS/HR/PAYROLL 2.000.000; nhân viên BUSINESS 500.000; nhân viên PAYROLL 1.000.000. Cả 12 lịch sử bổ nhiệm có đúng một quy tắc phụ cấp tương ứng. Script `scripts/testing/consolidate_job_titles_20261125.mjs` chỉ xóa trên database demo có UUID, version, số user, số tham chiếu đúng; script `rehearse_title_consolidation_20261125.mjs` đã diễn tập trên clone. Backup riêng trước V83 và trước xóa nằm trong `.local-backups/`.

Bảy tài khoản thêm qua hai lượt seed có mã nhân viên demo duy nhất (`DEMO_DIR_HCM`, `DEMO_HR_STAFF`, `DEMO_TECH_STAFF`, `DEMO_INTERN_HR`, `DEMO_INTERN_PAY`, `DEMO_INTERN_TECH`, `DEMO_INTERN_BUS`) và hồ sơ lao động: ba tài khoản đầu `ACTIVE`, bốn tài khoản thực tập `INTERN`. Admin IT chủ ý không có hồ sơ lao động. Mật khẩu chung của cohort chỉ lưu ở file private hiện hành; tài khoản mới được đánh dấu phải đổi mật khẩu.

Thực thi: SQL V82 được diễn tập trên clone riêng, sau đó Flyway V82 chạy thành công trên nguồn; 20/20 user có một `user_roles`, một cấp bổ nhiệm, một nguồn `ROLE_APPOINTMENT` hoạt động và grant tương ứng. Các quyền điểm neo đã kiểm trong DB: CEO `report:executive`, giám đốc chi nhánh `report:department`, HR manager/staff `user:onboard`, Payroll manager `payroll:verify`, Payroll staff `payroll:calculate`. 20/20 đăng nhập qua API thành công. Trên image backend cuối, 4/4 gán role/domain/level sai bị từ chối, 0 grant nghiệp vụ ngoài miền trong các tài khoản HR/Payroll/Intern được kiểm, cohort không đổi sau thử âm. Backup private trước migration và trước seed nằm trong `.local-backups/domain-role-seed-20261123/`; không đưa vào Git.

Script seed `seed_role_domain_foundation_20261123.mjs` là lịch sử baseline V82, không dùng lại trực tiếp trên V83. Hậu kiểm V83 bằng `consolidate_job_titles_20261125.mjs --verify` và `--verify-api`: 6/6 chức danh chuẩn, 0 chức danh thừa, 0 bổ nhiệm thiếu phụ cấp, 20/20 đăng nhập; API trả 6 chức danh active và hai mức phụ cấp Nhân viên theo BUSINESS/PAYROLL. Hai tài khoản tự phục vụ BUSINESS/PAYROLL chỉ thấy phụ cấp đúng miền, 2/2. API và màn chính sách phụ cấp cho xem, ban hành theo domain; OpenAPI generated đã cập nhật. Script `seed_domain_roles_20261123.mjs` chỉ dành cho giai đoạn V81/13 user trước đó. Còn cần nghiệm thu đầy đủ từng action/API và scope dữ liệu, đặc biệt giao diện quản lý thiết bị TECH; xem IL-096.

## Lịch sử seed giai đoạn 1 (V81, 16 tài khoản)

Đây là lớp seed bổ sung trên database local `attendance_current` sau bộ reset ngày 04/11/2026. Dữ liệu domain và danh mục permission giữ nguyên. Trước seed: 5 domain, 10 bản ghi `system_roles`, 7 chức danh demo, 13 tài khoản và 16 assignment. Sau seed: 16 tài khoản, mỗi người có đúng một trong bốn role được chốt; 5 chức danh trong ảnh ở trạng thái `ACTIVE`. Sáu role legacy vẫn ở catalog để giữ tham chiếu, nhưng không còn gán cho cohort này.

| Domain | Tài khoản | Chức danh | Cấp | Vai trò |
| --- | --- | --- | ---: | --- |
| GENERAL | `ceo@demo.local` | Tổng Giám đốc | 2 | Giám đốc |
| HR | `nhung.dh@demo.local` | Trưởng phòng | 1 | Quản lý |
| HR | `hr.staff@demo.local` | Nhân viên | 1 | Nhân viên |
| PAYROLL | `chief.accountant@demo.local` | Trưởng phòng | 1 | Quản lý |
| PAYROLL | `cb.specialist@demo.local` | Nhân viên | 1 | Nhân viên |
| TECH | `admin@congty.com` | Quản trị viên Hệ thống | 1 | Quản trị viên IT |
| TECH | `manager.tech@demo.local` | Trưởng phòng | 1 | Quản lý |
| TECH | `tech.staff@demo.local` | Nhân viên | 1 | Nhân viên |
| BUSINESS | `director.hcm@demo.local` | Giám đốc Chi nhánh | 1 | Giám đốc |
| BUSINESS | `manager.hn@demo.local` | Trưởng phòng | 1 | Quản lý |
| BUSINESS | `manager.child@demo.local` | Trưởng phòng | 1 | Quản lý |
| BUSINESS | `manager.hcm@demo.local` | Trưởng phòng | 1 | Quản lý |
| BUSINESS | `employee.hn@demo.local` | Nhân viên | 1 | Nhân viên |
| BUSINESS | `employee.peer@demo.local` | Nhân viên | 1 | Nhân viên |
| BUSINESS | `employee.child@demo.local` | Nhân viên | 1 | Nhân viên |
| BUSINESS | `employee.hcm@demo.local` | Nhân viên | 1 | Nhân viên |

Ba tài khoản mới là `director.hcm`, `hr.staff` và `tech.staff`. Mật khẩu của chúng dùng cùng hash với tài khoản demo hiện hành, chỉ lưu private; tài khoản mới được đánh dấu phải đổi mật khẩu. Script `scripts/testing/seed_domain_roles_20261123.mjs` hỗ trợ kiểm kê, áp dụng có backup và kiểm đăng nhập. Backup nằm trong `.local-backups/domain-role-seed-20261123/`, không đưa vào Git. Script không chạy tự động khi khởi động; sau khi reset bằng fixture cũ, cần chạy lại lớp seed này.

`director.hcm@demo.local` được gán làm giám đốc chi nhánh `DEMO_HCM` để role Giám đốc có scope chi nhánh cụ thể. Các trưởng phòng hiện hữu tiếp tục là head phòng của mình.

Hậu kiểm trực tiếp: 16/16 tài khoản có đúng domain, chức danh, role trong `users.role` và `user_roles`; 16 nguồn `ROLE_APPOINTMENT` hoạt động; mỗi tài khoản có grant hoạt động; 16/16 đăng nhập qua proxy local thành công. Các quyền nghiệp vụ HR/Payroll/Executive cũ không được giữ khi chuyển role; role mới chỉ nhận bundle và scope đã cấu hình sẵn. Chưa nghiệm thu các workflow HR, lương, phê duyệt và phạm vi dữ liệu trên UI/API theo role mới; xem IL-096. Bằng chứng lịch sử 380/380 và 493/493 của bộ reset 04/11 không xác nhận bộ role mới.
