# Báo cáo kiểm thử hệ thống qua Chrome DevTools — 03/11/2026

Đã đăng nhập thành công 7 tài khoản demo và kiểm tra 45 route thuộc 5 vai trò thực tế. Hệ thống chưa đủ bằng chứng để nghiệm thu toàn bộ chức năng: có lỗi API đơn từ, tài khoản mẫu sai vai trò và thiếu dữ liệu tiền đề cho bảng lương/tạm ứng.

Báo cáo này được chia sẻ qua Git; raw evidence dưới `docs/evidence/system-audit-20261103/` được giữ trên máy chạy kiểm thử vì có snapshot/ảnh dữ liệu nhân viên. Các đường dẫn evidence bên dưới là tham chiếu cục bộ, không phải file đã xuất bản trên GitHub. Tại thời điểm kiểm thử, workspace chưa có metadata Git; việc nối lại lịch sử để push được thực hiện sau đợt audit.

## Môi trường và phương pháp

- Frontend: `http://localhost:5173`; backend Docker tại cổng 8080, AI cổng 5000; MySQL `attendance_current`, phục hồi snapshot trước V28 và đã migrate tới V80. Không bật multi-tenant.
- Công cụ thực thi: CLI chính thức của Chrome DevTools MCP 1.12.0, Node 22.23.4, Chrome headless với profile riêng. Plugin đã cài qua Marketplace local của Codex; native tools chưa được nạp vào phiên chat này nên thao tác qua CLI gọi daemon MCP.
- Điều khiển đăng nhập/form bằng snapshot và UID; thu Console/Network, ảnh và trạng thái DOM. Một số API đọc được gọi trong browser context đã đăng nhập để kiểm tra quyền, phạm vi dữ liệu và JSON hoàn chỉnh; đây là kiểm tra bổ sung, không thay thế luồng thao tác UI.
- Contract tham chiếu: `openapi.json` generated; không sửa contract hoặc suy luận endpoint từ backend source.
- Chỉ thực hiện đăng nhập, đọc, tìm kiếm, mở/đóng form và kiểm tra quyền. Không submit đơn, tạo/sửa nhân viên, đổi role, tính/chốt lương hay xác nhận chuyển tiền. Đăng nhập và request có thể phát sinh audit log của ứng dụng.
- Mật khẩu nhận qua biến môi trường; script che credential/JWT trước khi lưu evidence. Chưa có Git revision vì workspace hiện không có metadata `.git`; image đang chạy được ghi riêng trong `runtime-images.txt`.

## Kết quả đo

| Nhóm | Đạt | Lỗi | Bị chặn | Tổng |
| --- | ---: | ---: | ---: | ---: |
| Audit đăng nhập, vai trò, route, guard, mobile sau phân loại | 58 | 5 | 9 | 72 |
| Kiểm tra form, tìm kiếm, API, khách, URL công khai | 19 | 0 | 4 | 23 |
| JSON hoàn chỉnh và phạm vi dữ liệu | 10 | 0 | 0 | 10 |
| Tổng số checkpoint, gồm kiểm tra lặp/xác minh bổ sung | 87 | 5 | 13 | 105 |

`results.json` giữ nguyên kết quả máy: 58 PASS, 12 FAIL, 2 BLOCKED. Sau khi kiểm tra thông báo API và database, 7 route FAIL liên quan thiếu kỳ công/chính sách được phân loại BLOCKED, thay vì kết luận lỗi nghiệp vụ. Bảng trên không phải 105 chức năng độc lập và không phải tỷ lệ bao phủ toàn bộ hệ thống.

Năm checkpoint mobile ban đầu được kiểm tra lại bằng viewport emulation và đo `innerWidth/innerHeight` thực tế; kết quả thay thế nằm trong [mobile-exact-probes.json](../evidence/system-audit-20261103/mobile-exact-probes.json). Không cộng lại 5 lần đo này vào bảng tổng. Xem [evaluated-results.json](../evidence/system-audit-20261103/evaluated-results.json) để đối chiếu kết quả ban đầu và phân loại cuối cùng; lỗi phương pháp đo ban đầu được ghi tại IL-084.

| Tài khoản demo | Vai trò thực nhận | Phạm vi route đã duyệt |
| --- | --- | --- |
| employee.hn@demo.local | Nhân viên | 8 route cá nhân |
| admin@congty.com | Quản trị viên | 9 route quản trị |
| manager.hn@demo.local | Quản lý trực tiếp | 7 route quản lý |
| cb.specialist@demo.local | Chuyên viên tiền lương | 9 route tiền lương |
| ceo@demo.local | Ban điều hành | 12 route điều hành |
| nhung.dh@demo.local | Nhân viên, sai bộ mẫu HR | Chỉ xác minh đăng nhập/role; chưa kiểm tra portal HR |
| chief.accountant@demo.local | Ban điều hành, sai bộ mẫu Checker | Chỉ xác minh đăng nhập/role; chưa kiểm tra Checker đúng vai trò |

Không duyệt thêm toàn bộ route tự phục vụ của từng vai trò nghiệp vụ. Danh sách route và từng checkpoint có trong [results.json](../evidence/system-audit-20261103/results.json).

## Phát hiện cần xử lý

| Ưu tiên / issue | Quan sát đã xác minh | Ảnh hưởng / bằng chứng |
| --- | --- | --- |
| Cao — IL-001, IL-018 | Manager nhận HTTP 500 ở `shift-requests/pending` và `corrections/pending`; Executive nhận 500 ở `corrections/pending` | Không tải đầy đủ đơn chờ duyệt. [Manager](../evidence/system-audit-20261103/manager-manager-leaves.json), [Executive](../evidence/system-audit-20261103/executive-executive-leaves.json) |
| Cao — IL-038 | HR demo nhận vai trò Nhân viên; Checker nhận Ban điều hành; không có assignment HR trong database hiện tại | Không thể kiểm thử HR/Checker đúng quyền và có rủi ro phân công sai quyền. [Kết quả đăng nhập](../evidence/system-audit-20261103/results.json), [inventory role](../evidence/system-audit-20261103/database-readiness.txt) |
| Vừa — IL-082 | `/admin/system-monitoring` hiển thị `NHÂN SỰ ACTIVE` | Vi phạm quy tắc nhãn trạng thái tiếng Việt. [Ảnh đã xem trực tiếp](../evidence/system-audit-20261103/admin-admin-system-monitoring.png) |
| Tiền đề kiểm thử — IL-083 | `timesheet_periods=0`, `salary_advance_policies=0`; workflow kỳ tháng 10 và 11 trả 404, chính sách tạm ứng trả 400 | Chặn kiểm thử thu nhập, bảng lương, tạm ứng và lệnh chi. [API](../evidence/system-audit-20261103/functional-probes.json), [database](../evidence/system-audit-20261103/database-readiness.txt) |

Log backend ghi nhận hai nguyên nhân runtime: truyền String `PENDING` vào tham số `ApprovalStatus`, và JSON đệ quy giữa `Department.manager` với `User.departmentEntity`. [Log rút gọn](../evidence/system-audit-20261103/backend-errors.txt) xác minh các lỗi có xảy ra; chưa đối chiếu request ID để gắn từng stack trace với từng endpoint. Không kết luận mọi endpoint đơn từ đều lỗi: kiểm tra bổ sung `leaves/all` với Manager/Payroll/Executive đều nhận JSON hoàn chỉnh HTTP 200.

IL-038 tái diễn sau restore dữ liệu trước đợt sửa assignment ngày 21/10. V80 chạy thành công không có nghĩa các chỉnh dữ liệu ngoài migration đã được áp dụng lại. Không sửa role hoặc dữ liệu trong đợt audit này.

## Các kiểm tra đạt và giới hạn của kết luận

- Đăng nhập 7 tài khoản thành công; 5 guard route theo vai trò chuyển về trang được phép. Khách truy cập route bảo vệ trở về login; API bảo vệ trả 403.
- Nhân viên đọc được hồ sơ của mình; không gọi được API danh sách nhân viên/giám sát quản trị. Admin không gọi được API bảng lương. Kết quả danh sách nhân viên mẫu không có field `password`.
- Quản lý có grant phòng ban trực tiếp: lọc phòng ban 5 nhận 3 người đúng phòng; lọc phòng ban con 11 nhận 0 người. Đây là kiểm tra hai phạm vi cụ thể, chưa chứng minh chống IDOR cho toàn bộ API.
- Form xin nghỉ, làm thêm, đổi ca và giải trình mở được, có trường bắt buộc và đóng được. Các tab cá nhân và tìm nhân viên hoạt động. Chưa chứng minh submit, validation nghiệp vụ, lưu dữ liệu hoặc phê duyệt.
- Form đăng nhập có kiểm tra HTML required và email không hợp lệ; trang quên mật khẩu render. Chưa gửi email/reset mật khẩu; cảnh báo accessibility login đã ghi riêng tại IL-081, không coi audit này là đã sửa.
- Kiểm tra viewport emulation 390×844 trên 5 trang đại diện: `innerWidth=390`, `innerHeight=844`, `documentWidth=390`. Đã xem trực tiếp [ảnh mobile nhân viên đo lại](../evidence/system-audit-20261103/employee-mobile-exact.png) và desktop giám sát. Chưa kiểm tra trực quan mọi trang, menu và modal ở mọi kích thước.
- URL ngrok `https://tricky-unsorted-diaphragm.ngrok-free.dev` mở được login trong secure context sau khi qua trang cảnh báo miễn phí của ngrok. Chưa đăng nhập/nghiệm thu camera hoặc WebSocket qua tunnel.
- Các request từng còn pending được kiểm tra bổ sung: schedules nhân viên, users/all của Admin/Executive và leaves/all của ba vai trò trả JSON hợp lệ. Không coi trạng thái pending trong ảnh chụp Network ban đầu là thành công nếu chưa có bằng chứng bổ sung.

## Chưa kiểm thử / bước tiếp theo

1. Xử lý IL-001/IL-018 và chạy lại đúng endpoint lỗi; bổ sung kiểm thử runtime enum và serialization trước khi kiểm thử phê duyệt.
2. Chuẩn bị đúng role/grant cho HR và Checker theo ma trận phân quyền; kiểm tra lại menu → route → action → API → phạm vi dữ liệu.
3. Tạo bộ dữ liệu thử nghiệm có ca làm, kỳ công, hợp đồng và chính sách tạm ứng; kiểm thử quy trình nhân viên gửi → quản lý duyệt → chốt công → tính/duyệt lương → lập/duyệt/đối soát lệnh chi trên database thử nghiệm.
4. Kiểm thử camera thực, đăng ký/xác minh khuôn mặt, ảnh giả, thử thách chủ động, FAR/FRR và GPS/IP trên thiết bị phù hợp. Không dùng kết quả Chrome headless để nghiệm thu nhận diện/liveness.
5. Kiểm thử CRUD, hủy/từ chối, thao tác trùng, chuyển trạng thái bị cấm, đồng thời, tải lớn và phục hồi lỗi. SMTP và ngân hàng cần môi trường thử nghiệm riêng; mảng email đang được user cho phép tạm bỏ qua.

Bốn driver nằm trong `scripts/testing/chrome-devtools-*.mjs`. Các driver probes dùng page ID từ phiên audit hiện tại, cần daemon và các session đăng nhập còn hoạt động. Để chạy lại từ đầu, khởi động CLI theo skill chính thức và chạy audit trước với `ATTENDANCE_AUDIT_PASSWORD`; không ghi mật khẩu vào script hoặc báo cáo. Một số assertion phạm vi dữ liệu đang dựa trên bộ fixture phòng ban 5/11 hiện tại.

Đây là kết quả kiểm thử của một agent trên runtime hiện có, chưa có review độc lập hoặc nghiệm thu toàn hệ thống.
