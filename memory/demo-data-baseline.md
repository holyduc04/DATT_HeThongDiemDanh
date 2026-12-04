# Bộ tài khoản demo gọn cho database local

## Baseline chức danh sau chuẩn hóa V83

- Database local có đúng 6 chức danh: `CEO`, `DIRECTOR`, `DEPT_HEAD`, `OFFICIAL_STAFF`, `SYS_ADMIN`, `INTERN`. Hai nhân viên HR/Payroll dùng `OFFICIAL_STAFF`, vẫn nhận quyền chuyên môn từ `ROLE_STAFF` + domain. Bảy chức danh `DEMO_*` và hai chức danh chuyên viên đã bị xóa sau khi chuyển tham chiếu; không dùng số liệu 8 chức danh active/15 bản ghi của giai đoạn V82 làm baseline hiện hành.
- V83 lưu domain trong lịch sử bổ nhiệm và quy tắc phụ cấp để bảo toàn sáu mức phụ cấp demo khi gộp chức danh. Cleanup xóa dữ liệu chỉ dành cho `attendance_current` đã khóa UUID và các count, có rehearsal clone và backup private. Khi reset về fixture V81, phải chạy lại seed V82 và cleanup V83 theo đúng thứ tự; không chạy trực tiếp script seed V82 trên database V83.

## Quyết định phân quyền mới ngày 23/11/2026

- Lớp seed 16 tài khoản/bốn role bên dưới là giai đoạn đầu. Mô hình hiện hành có bốn role nghiệp vụ `ROLE_INTERN`, `ROLE_STAFF`, `ROLE_MANAGER`, `ROLE_DIRECTOR` và ngoại lệ kỹ thuật `ROLE_ADMIN`; `system role + domain` tạo grant nền, chức danh chỉ mô tả hoặc mở rộng quyền trong giới hạn đó. Cấp bổ nhiệm của CEO là 2, giám đốc chi nhánh là 1 trong `user_role_levels`, không lấy từ chức danh khi chạy.
- Seed tiếp nối thêm bốn tài khoản thực tập sinh theo HR/PAYROLL/TECH/BUSINESS và đổi chức danh hai tài khoản chuyên môn HR/lương. Bảy user demo mới qua hai lượt seed có mã nhân viên duy nhất và employment profile (bốn `INTERN`, ba `ACTIVE`); admin IT chủ ý không có profile lao động. Danh sách tài khoản hiện hành ở `docs/testing/domain-role-seed-2026-11-23.md`. Script giai đoạn đầu `seed_domain_roles_20261123.mjs` chỉ dùng với baseline V81/13 tài khoản; sau V82 dùng `seed_role_domain_foundation_20261123.mjs`.
- Grant phải được cấp lại qua API role assignment sau khi thay chức danh hoặc thêm user. Không xem `users.role`, job title, domain metadata hoặc đăng nhập thành công là bằng chứng quyền hiệu lực.

## Quyết định tiếp nối ngày 23/11/2026

- User xác nhận lớp seed mới cho database local: giữ 5 domain và danh mục permission, dùng bốn role `ROLE_DIRECTOR`, `ROLE_MANAGER`, `ROLE_STAFF`, `ROLE_ADMIN` cho toàn bộ cohort. Mười role trong catalog được giữ vì có tham chiếu lịch sử; chỉ assignment hiện hành của cohort được đổi.
- Năm chức danh `CEO` cấp 2, `DIRECTOR`, `DEPT_HEAD`, `OFFICIAL_STAFF`, `SYS_ADMIN` cấp 1 là danh mục ACTIVE theo ảnh. Bảy chức danh demo cũ chuyển INACTIVE. Từ 13 user cũ thêm ba user để có 16, mỗi user một role. Script seed bổ sung tách khỏi fixture reset 04/11 đã pin hash; sau reset cũ phải chạy lại seed bổ sung.
- Trước ghi dữ liệu phải kiểm server UUID/Flyway/FK và backup private; sau ghi phải kiểm `users.role`, `user_roles`, `authority_sources`, `permission_grants` và đăng nhập. Role mới có bundle hẹp hơn các role HR/Payroll/Executive cũ; domain metadata không tự materialize permission grant. Chưa được dùng chứng cứ QA workflow cũ để kết luận workflow mới đạt.
- Danh sách tài khoản theo domain và giới hạn nghiệm thu nằm trong `docs/testing/domain-role-seed-2026-11-23.md`. Credential không được ghi vào memory/tài liệu/Git.

## Trạng thái thực thi 2026-11-04

- User chốt “Bàn giao dữ liệu, giữ tunnel dừng”. Nguồn hiện có13 tài khoản/16 role assignment/12 đối tượng lương,2 chi nhánh/7 phòng/7 chức danh/2 ca. QA dữ liệu nguồn380/380 đạt (`source-final-positive-qa.json` SHA6bd1ae40...51ecc), tháng10/11 vẫn OPEN và11 pending; không chạy workflow duyệt trên nguồn.
- Source V81 đã migrate sau freshV80 recovery proof; QA minimaldelta/cross-lineage và exact restore freshV81 `f22a167...2724a` đạt trước DELETE. Source reset-seed actual1/skip0/error0 hoàn tất, journal `source-reset-seed-v3.json` SHA828e6207...15dacd. Backend exact imagebf93...2314 hoạt động sau JWT-only rotation;13 tài khoản login/me/profile qua direct/proxy và token cũ còn hạn bị từ chối đã kiểm.
- Chrome kiểm7 actor đại diện, không phải toàn bộ route/action/mobile. IL-092 (Admin policy-manage mở đọc đơn người khác), IL-093 (Unicode hợp lệ bị hỏng trên UI) và IL-094 (public-origin CORS403) còn Open, chưa được sửa; user nhận bộ dữ liệu local với các finding này. Không tuyên bố toàn bộ security/UI/public đạt. Ngrok dừng; event scheduler đã khôi phục originalON theo cleanup gate riêng, toàn server0event và13/16/12/haiOPEN11pending không đổi.
- MySQL rehearsal `attendance-reset-mysql-20261104` đã dừng sau xác minh đúng UUID/volume test; container/volume/backup/evidence được giữ, không xóa. Nguồn3308 vẫn hoạt động; không tự mở lại clone13308 hoặc tunnel.
- Sau bàn giao reset, user yêu cầu mật khẩu chung do user chọn cho cả13 tài khoản. Đã đổi qua API tự phục vụ; QA độc lập13 login/me qua5173 đúng danh tính, mật khẩu cũ trả400/`AUTH_003` và không cấp token. Credential hiện hành ở `.local-backups/reset-demo-implementation-20261104/demo-password.private`; bản cũ giữ private tại `.local-backups/change-demo-password-20261104/old-password.private`. Counts13/16/12/haiOPEN11pending, digest nghiệp vụ và runtime không đổi; evidence `completion.json` trong thư mục đổi mật khẩu và `change-demo-password-qa-20261104/qa-result.json` đều ignored. Không dùng hash users/credential trước đổi để xác nhận trạng thái sau đổi.
- Credential/backup tiếp tục private và ignored; JWT mới và env trước rotation ở `jwt-secret-v3.private`/`env-before-jwt-v3.private` trong thư mục reset implementation; fresh full SQL/config bundles giữ để phục hồi đúng version. Không chép nội dung secret vào Git, tài liệu hoặc lời nhắn.

## Context

Database local từng chứa hơn 1.200 người dùng và dữ liệu chấm công/lương sinh hàng loạt. Việc này làm khó kiểm tra UI theo vai trò và có một tài khoản kế toán trưởng được gán nhầm quyền Executive.

## Decision

- **Baseline hiện hành đã thực thi ngày 2026-11-04:** `attendance_current` có13 tài khoản,2 chi nhánh,7 phòng,7 chức danh,2 ca,16 role assignment và12 đối tượng lương. Bộ7 tài khoản bên dưới là lịch sử trước reset, không dùng để xác định tài khoản hoặc mật khẩu hiện tại.
- Fixture của lần reset nằm tại `scripts/testing/fixtures/demo-reset-20261104.json`, pin proposal/delta/action-map bằng SHA; không tự đổi số tiền, role hay marker. Ba trưởng đơn vị CEO/HR/Checker nhận thêm LINE_MANAGER qua assignment riêng. Checker vẫn là PAYROLL_OFFICER, không có Executive; legacy metadata ROLE_MANAGER không thay runtime LINE_MANAGER.
- Admin kỹ thuật không có employment profile, salary, schedule hoặc attendance để không lọt vào candidate bảng công/lương. Scope registry và `departments.manager_id` phải tồn tại trước khi materialize grant qua `RbacService.assignRolesToUser`; lookup role code, không dùng ID cố định.
- Lúc reset, mật khẩu được sinh qua private env; sau đó user chọn lại mật khẩu chung bằng task đổi mật khẩu riêng. Không cố định giá trị vào source/memory hoặc thay chính sách/reset tool để khớp credential hiện hành. Không copy hash/PII/key từ backup vào fixture. Dữ liệu công lịch sử phải có marker SYNTHETIC_DEMO và không có ảnh hoặc chứng cứ xác minh vị trí giả. Kỳ tháng 10 và 11 bàn giao ở OPEN; chỉ chạy workflow duyệt trên clone riêng.
- Công cụ có default dry-run; reset 69 mutable bằng DELETE child-first với FK-on, giữ nguyên 10 pure catalog/Flyway. Seed có stage commit; khi lỗi phải giữ maintenance và dùng fresh full backup đã restore thử để recovery, không retry seed dang dở hoặc hứa rollback toàn bộ.
- Chỉ dùng harness opt-in explicit context khi reset. DataSeeder chỉ tạo HN-HQ khi branch count bằng0 trước cờ seed admin; khi final đã có2branch và13user thì không thêm branch/admin lúc normal startup. Không start backend giữa DELETE và seed chưa xong.
- V81 đã được user duyệt để sửa schema thiếu HR_CONFIRMED. Clone fresh-derived v3 seed QA379/379 và workflow493/493 đạt; source migration/seed/runtime được kiểm riêng như trạng thái hiện hành ở trên. Workflow clone APPROVED không thay trạng thái OPEN của nguồn.
- Rehearsal full seed lặp lại phải restore approved backup trước để lấy đúng branch template CNHN/CNHCM; cấu hình cơ sở đã trở thành DEMO_* không được tự dùng thay template hoặc lách guard. Không retry seed partial.

### Baseline cũ trước reset 2026-11-04

- Trước reset từng giữ7 tài khoản đại diện6 vai trò. Danh tính/tài khoản hiện hành lấy từ fixture13 đã duyệt và hướng dẫn `docs/testing/demo-data-2026-11-04.md`; không phục hồi password hoặc user legacy từ baseline cũ.
- Tên hiển thị là họ tên tiếng Việt; `users.role`, `user_roles` và permission grant phải thống nhất theo vai trò chuẩn. Maker và Checker là hai tài khoản khác nhau trong cùng vai trò Payroll Officer.
- Database demo mặc định chỉ giữ hồ sơ đăng nhập, grant và cấu hình tham chiếu tối thiểu. Không tự nạp lại dữ liệu chấm công, đơn từ hoặc bảng lương hàng loạt. `scripts/seed_rich_enterprise_data.py` yêu cầu cờ `ALLOW_RICH_DEMO_SEED=1` khi chủ động tạo lại dữ liệu lớn.
- `job_titles.default_role` không phải nguồn phân quyền. Schema V30 còn constraint legacy cho HR/Payroll; xem IL-039 trước khi chỉnh metadata này.

## Impact

Khi tạo lại môi trường demo, đối chiếu đủ sáu vai trò và quyền runtime thay vì dựa vào `users.role` hoặc chức danh. Mật khẩu demo có thể thay đổi, không lưu giá trị cố định ở memory này.
