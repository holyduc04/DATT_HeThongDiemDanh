# Kiểm thử chấm công theo system role và domain — 26/11/2026

## Phạm vi và môi trường

- Task `ATTENDANCE-ROLE-DOMAIN-QA-20261126`: kiểm API với toàn bộ 20 tài khoản, 5 role hiệu lực và 5 domain của bộ seed hiện hành. Clone riêng `attendance_flow_qa_20261126` từ nguồn V83, backend `:18081`, frontend `:15174`; chỉ thao tác ghi trên clone.
- Contract lấy từ OpenAPI generated. Đổi mật khẩu bắt buộc trên clone trước khi đánh giá quyền. Token và bằng chứng chi tiết giữ ở `.local-backups/attendance-flow-qa-20261126/`; không công bố mật khẩu, PII hoặc ảnh khuôn mặt.
- Không thay role, domain, permission, policy hoặc code ứng dụng trong task này. Không suy quyền từ chức danh.
- Hậu kiểm: nguồn vẫn 20 tài khoản/349 bản công; clone có 20 tài khoản/350 bản công sau một đề nghị remote mới. Giải trình chỉ thay giờ bản công trên clone.

## Kết quả API và phạm vi dữ liệu

| Kiểm tra | Kết quả |
| --- | --- |
| Đăng nhập và auth/me | 20/20 thành công sau xử lý cổng đổi mật khẩu trên clone |
| Trạng thái và lịch sử cá nhân | 20/20 HTTP 200; đối chiếu ID với DB: 349 dòng, 0 dòng thuộc người khác |
| Face check-in/out với body rỗng | 40/40 trả 400 ATT_008 thiếu GPS; đây là kiểm validation, chưa chứng minh xác minh khuôn mặt hay quyền ghi thành công |
| Bảng công ngày 03/11, có/không userId HCM | 40/40 HTTP 200 nhưng rỗng; CEO có read_scope vẫn không thấy công có thật (IL-106) |
| Queue remote | 20/20 bị 403 |
| Queue giải trình | CEO 200, 3 đơn có sẵn; 19 actor còn lại 403 |

### Chấm công từ xa

1. HR manager phân ca ngày 26/11 cho nhân viên BUSINESS Hà Nội qua API, HTTP 200.
2. Gửi remote với lý do rỗng: 400 VAL_001.
3. Gửi lý do hợp lệ: HTTP 200 nhưng response không parse được; lịch sử xác nhận đã lưu công `id=2571`, PENDING_REMOTE. Gửi lại bị 400 ATT_015, không tạo thêm công.
4. Cả 20 tài khoản gọi duyệt bản ghi này đều 403. Không tài khoản nào có grant `attendance:approve_remote`: chuỗi bị kẹt ở bước duyệt (IL-096, Recurrence 2).
5. Nhân viên khác gọi manual checkout cho bản công này bị 403.

### Giải trình công

- Bản công cá nhân `id=2482`, ngày 03/11: gửi no-op bị 400; người khác gửi sửa bản công bị 403 AUTH_002.
- Nhân viên đề nghị đổi giờ vào thành 08:05:00: HTTP 200 nhưng JSON hỏng; queue CEO xác nhận đã lưu đơn `id=14`. Gửi đơn thứ hai khi đang pending bị 400.
- Trưởng phòng BUSINESS duyệt bị 403. CEO duyệt 200; lịch sử cá nhân xác nhận giờ vào đổi thành 08:05:00. Duyệt lại bị 400 REQ_004.
- GET my-requests HTTP 200 nhưng JSON không hợp lệ, dài 499.609 ký tự. Log runtime xác nhận vòng entity Department–User vượt độ sâu 1000. IL-001 tái diễn ở submit/my-requests; không quy lỗi cho GET pending đang dùng DTO và vẫn hoạt động.

## Kiểm tra giao diện

Chrome DevTools dùng token thật từ auth/login và dữ liệu auth/me để khởi tạo phiên, không giả lập role/grant. Kiểm 7 actor đại diện, 21 lượt mở route:

| Actor | Điểm danh / lịch sử cá nhân | Bảng chấm công quản lý |
| --- | --- | --- |
| Nhân viên BUSINESS | Mở được, thấy trạng thái chờ remote vừa gửi | Bị guard chặn |
| Thực tập sinh HR | Mở được | Bị guard chặn |
| Trưởng phòng HR | Mở được | Bị chặn, chuyển về hồ sơ HR |
| Trưởng phòng BUSINESS | Mở được | Bị chặn, chuyển về dashboard |
| Giám đốc chi nhánh BUSINESS | Mở được | Bị chặn, chuyển về dashboard |
| Tổng Giám đốc GENERAL | Mở được | Mở được `/executive/attendance`; API bảng công rỗng |
| Quản trị IT TECH | Bị chuyển về giám sát hệ thống | Bị chuyển về giám sát hệ thống |

## Findings và giới hạn

- **IL-096:** thiếu người duyệt remote và grant đọc bảng công ở các actor quản lý hiện hành. Cần chốt mapping trong giới hạn role + domain + level rồi nghiệm thu scope; không tự cấp toàn quyền trong task test.
- **IL-106:** API daily-records chỉ dùng `attendance:read`, không khớp grant `attendance:read_scope` của CEO mà UI chấp nhận.
- **IL-001:** response entity đệ quy ở remote submit, correction submit và my-requests; có thể báo lỗi trên UI dù đã ghi DB.
- 20/20 tài khoản chưa đăng ký khuôn mặt. Chưa thể nghiệm thu Face ID vào/ra thành công, chống giả, GPS thực, checkout/tính công hoàn chỉnh. OpenAPI cho face-check-in/out dùng object tự do, thiếu schema chi tiết đầu vào; không suy contract từ source để dựng request giả.
- Không kết luận toàn bộ scope bảng công quản lý đạt khi endpoint trả rỗng. Chưa kiểm cạnh tranh đồng thời, ca qua đêm và xuất báo cáo. Những phần trên là giới hạn của bằng chứng, không phải kết quả đạt.

Kết luận: luồng lịch sử cá nhân và các chặn thao tác sai đã đạt trong phạm vi thử; luồng chấm công đầy đủ chưa đạt do ba nhóm findings và thiếu dữ liệu khuôn mặt hợp lệ.

## Hậu kiểm bản sửa — ATTENDANCE-ROLE-DOMAIN-FIX-20261126

### Thay đổi và phạm vi cấp quyền

| Actor | Đọc bảng công | Duyệt remote |
| --- | --- | --- |
| Trưởng phòng HR cấp 1 | Tenant để tổng hợp công | Phòng trực tiếp được giao quản lý |
| Trưởng phòng BUSINESS/PAYROLL/TECH cấp 1 | Phòng trực tiếp được giao quản lý | Cùng phạm vi phòng trực tiếp |
| Giám đốc BUSINESS cấp 1 | Chi nhánh được giao | Cùng chi nhánh |
| Giám đốc GENERAL cấp 2 | Tenant | Tenant |
| Nhân viên, thực tập sinh, Admin IT | Không bổ sung quyền quản lý | Không bổ sung quyền duyệt |

- Policy materialize các grant từ role + domain + cấp bổ nhiệm, giữ nguyên danh mục permission/domain và chức danh. Không có phòng/chi nhánh được giao thì không fallback sang tenant. Cấm tự duyệt vẫn giữ nguyên.
- Daily-records hợp nhất scope của bốn mã quyền đọc được UI chấp nhận; userId chỉ thu hẹp scope. Lọc ca dùng ca của bản công, không dùng ca mặc định của hồ sơ.
- Remote submit/pending/approve và correction submit/my-requests trả DTO hữu hạn. OpenAPI JSON/YAML được sinh bằng OpenApiGeneratorTest; không sửa contract thủ công.

### Bằng chứng kiểm thử sau sửa

- **8/8 test đạt**, 0 failure/error: AttendanceReadScopeTest (2), AttendanceRoleDomainFixTest (2), RoleDomainPermissionPolicyTest (3), OpenApiGeneratorTest (1). Maven dùng target riêng trong Docker sau lỗi class output của target host (IL-088 tái diễn). Docker build backend thành công.
- **20 tài khoản, 120 lượt API ma trận đạt**: auth/me, bảng công ngày 03/11 và filter user ở phòng con/chi nhánh khác, queue remote, my-requests. Tập ID bản công đối chiếu chính xác với database, không suy đạt từ mảng rỗng. CEO/HR manager thấy 12 dòng; trưởng phòng PAYROLL 2, TECH 1, BUSINESS HN 3, phòng con 2, HCM 2; giám đốc HCM 2. Các actor không có grant quản lý nhận danh sách bảng công rỗng và queue remote 403.
- **22 bước remote đạt**: bản `2571` được trưởng phòng HN duyệt; HR manager, quản lý phòng con, giám đốc HCM, nhân viên khác và Admin IT bị từ chối với bản HN. Các bản `2572`/`2573` kiểm tự duyệt, ngoài chi nhánh, từ chối → gửi lại cùng ID → duyệt qua CEO/giám đốc HCM. Gửi trùng và duyệt lặp bị chặn.
- **18 bước kiểm bổ sung đạt**: HR/PAYROLL/TECH/quản lý phòng con thấy và duyệt đơn của phòng mình; tạo một đơn dành cho kiểm UI. Không chỉ kiểm grant tồn tại mà đã ghi trạng thái cuối qua API.
- **9 bước giải trình đạt** trên bản công `2482` ngày 03/11: gửi đơn `15` trả JSON hợp lệ 625 ký tự; người khác gửi bị 403, gửi trùng bị 400, trưởng phòng không có correction:approve bị 403; CEO duyệt 200, duyệt lại 400. GET my-requests JSON hợp lệ 1.652 ký tự; lịch sử xác nhận giờ vào `08:06:00`. Fixture ngày 02/11 đã có đơn chờ và bị chặn đúng; không hủy đơn có sẵn để chạy test.
- **Chrome 11 actor**: 8 quản lý/giám đốc có menu và mở được route đúng portal, không có alert tải dữ liệu; BUSINESS staff, HR intern và Admin IT bị guard chặn route quản lý. Thao tác Duyệt → Đồng ý thực tế xử lý bản `2578`, queue về 0, lịch sử người gửi chuyển REMOTE. Chọn ngày 03/11 bằng calendar hiển thị đúng 3 dòng trong scope trưởng phòng HN.
- Hậu kiểm lịch sử cá nhân 20 actor: 356 dòng trả về, **0 dòng khác chủ** (API giới hạn lịch sử gần nhất). Clone có 357 bản công; log backend QA có 0 StreamConstraintsException/Infinite recursion sau các luồng trên.
- Evidence riêng: `.local-backups/attendance-flow-qa-20261126/retest-matrix-result.json`, `retest-workflow-result.json`, `retest-correction-result.json`, `department-positive-result.json`, `ui-fix-result.json`, `ui-approval-result.json`. Không công bố token, mật khẩu hay bản dump.

### Áp dụng hệ thống local và phần còn giới hạn

- Backend local `:8080` đã cập nhật bằng image kiểm trên QA. Script `scripts/testing/refresh_attendance_role_grants_20261126.mjs` đã sao lưu rồi provision lại chính role/cấp hiện có cho 8 actor trên clone và `attendance_current`. Hậu kiểm định danh, role, cấp bổ nhiệm, phòng, chức danh và catalog permission/domain không đổi.
- Docker inspect xác nhận nguồn và QA cùng image `sha256:0903149ea6439d3a53432b47968c771d689e0548beff664636db9a2e45daa72e`. Báo cáo Surefire đạt được lưu trong thư mục evidence riêng; hai container QA đã dừng sau kiểm thử, database clone và hệ thống nguồn được giữ lại.
- Qua frontend proxy `:5173`: **20/20 login + auth/me đạt**, 8 actor quản lý có grant mới; 13 actor không bị cổng đổi mật khẩu đã kiểm API đọc/queue đúng scope. 7 actor giữ yêu cầu đổi mật khẩu lần đầu, không bypass hoặc thay mật khẩu trên nguồn. Toàn bộ 20 actor đã kiểm đủ scope trên clone với phiên đăng nhập mới.
- Nguồn giữ **20 tài khoản, 6 chức danh, 349 bản công**; clone 20 tài khoản/357 bản công. Backup nguồn trước deploy và trước cấp grant nằm trong `.local-backups/attendance-grant-fix-20261126/`. Dữ liệu giao dịch kiểm thử không ghi vào nguồn.
- Người dùng cần đăng xuất/đăng nhập lại để JWT chứa grant mới. Token trước khi provision vẫn có danh sách permission cũ, dù auth/me đọc được danh sách mới; không coi phiên cũ là bằng chứng cấp quyền thất bại.
- **IL-106 đã sửa; IL-001 đã sửa boundary remote và correction được tái hiện.** Phần chấm công của IL-096 đã kiểm lại, nhưng IL-096 vẫn Open cho các workflow khác và khoảng trống UI ngoài phạm vi task.
- Face ID vào/ra, liveness/GPS thực vẫn chưa nghiệm thu vì cohort chưa có face enrollment. Không thay trạng thái các case nhận diện; xuất báo cáo, ca qua đêm và cạnh tranh đồng thời chưa thuộc bằng chứng của bản sửa này.
