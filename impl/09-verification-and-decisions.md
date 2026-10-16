# Nghiệm thu và quyết định còn mở

## 1. Quyết định cần chốt trước phần triển khai tương ứng

| ID | Nội dung | Mặc định an toàn trong thiết kế |
| --- | --- | --- |
| D01 | Người được sửa template role, cấp quyền trực tiếp, thu hồi/suspend grant và bootstrap Executive đầu tiên | Không suy từ `role:assign_*` thành quyền quản trị tùy ý; chưa có quy trình hợp lệ thì không mở chức năng. Platform chỉ bàn giao IT Admin theo matrix |
| D02 | Schema vật lý thực tế, lịch sử V1/V13, CHECK trạng thái và dữ liệu legacy | Trước migration phải kiểm kê bản sao **và** chạy spike FK/CHECK/generated index trên MySQL 8 đích; không coi tài liệu/entity là DDL đã chứng minh |
| D03 | Routing đổi ca khác phòng, người duyệt khi khuyết quản lý, số tầng theo loại đơn; hủy đơn đã duyệt | Chỉ dùng quyền matrix, HR ngoại lệ vẫn phải bao phủ scope; `leave:cancel_own` chỉ đơn chưa duyệt. Không tự thêm quyền hủy sau duyệt |
| D04 | Điều chỉnh âm/thu hồi tiền, kỳ bù trừ, quy tắc thuế/phụ cấp và lịch freeze | Không tự trừ lương hoặc coi số âm là lệnh chi; cần chính sách được doanh nghiệp xác nhận |
| D05 | Xem lịch sử khi nhân viên chuyển phòng; khoảng truy cập ESS sau nghỉ và dữ liệu nào được đọc | Tách đơn vị tại thời điểm phát sinh khỏi đơn vị hiện tại; chưa chốt thì không mở lịch sử phòng cũ cho quản lý mới. Giữ giới hạn 60 ngày và chỉ đọc theo matrix |
| D06 | Nguồn kết quả ngân hàng/UNC, xác minh mandate, hạn mức, bằng chứng ký và retention | Không coi tải file hay chữ ký kỹ thuật hiện có là chứng cứ ngân hàng đã trả tiền; chỉ đối soát có bằng chứng |
| D07 | Đăng ký mặt lần đầu có cần HR duyệt, ai xử lý manual checkout/ứng lương/công tác và sửa tenant metadata | Không lấy quyền gần tên để tự cấp cho tính năng chưa được matrix bao phủ; giữ các chức năng đó ngoài cutover cho đến khi chốt |
| D08 | Đa membership, email đăng nhập toàn cục, chính sách chuyển tenant và consent/retention sinh trắc | Chốt accounts + tenant_memberships; email unique toàn cục, không tự hợp nhất legacy identity; chưa triển khai face lifecycle nếu chưa có consent/retention |
| D09 (chốt SoD payroll; signer còn mở) | SoD payroll cho doanh nghiệp nhỏ và quan hệ reviewer với bank signer | STRICT_3 là baseline; TWO_EYES chỉ nới Checker/Approver cùng REVIEW, không nới Maker. Một người không tự chạy payroll; việc reviewer kiêm signer cần policy mandate cụ thể trước cutover |
| D10 (còn mở) | Phòng chưa xác nhận công: chặn cả kỳ tenant hay tách phần thiếu sang ADJUSTMENT; reporting chi nhánh | Hiện fail closed: không khóa/phát hành REGULAR nếu thiếu phòng. Chưa triển khai tách phần thiếu trước khi user/business owner quyết định; payroll_line_allocations chỉ phân bổ net theo phút công, quy tắc thuế/BHXH vẫn cần đối chiếu |
| D11 (còn mở) | Phân bổ chi phí chủ lao động, thuế/BHXH theo chi nhánh và trường hợp không có phút công | Baseline `payroll_line_allocations` chỉ phân bổ net theo phút công có FK tới timesheet; không dùng bảng này làm sổ chi phí pháp lý. Phương pháp cost/zero-minute phải được nghiệp vụ chốt trước migration tương ứng |
| D12 (còn mở) | Hạn mức ký chi cộng dồn theo ngày/tài khoản và chính sách nhiều currency | `bank_signer_mandates.limit_amount` chỉ là trần mỗi lệnh VND ở baseline; chưa coi nó là hạn mức ngày. Nếu nghiệp vụ cần cộng dồn phải có ledger/hạn mức riêng và khóa đồng thời |
| D13 (còn mở) | Onboarding invitation, mở lại membership ENDED, thời hạn/loại dữ liệu ESS sau nghỉ | State ownership đã chốt ở 05: account quyết định đăng nhập, membership quyết định vào tenant, spell/policy quyết định ESS và kỳ lương; ENDED giữ pointer assignment cuối chỉ đọc. Trước khi chốt quy trình tái kích hoạt và grace cụ thể, mặc định tạo spell mới/không tự mở ESS sau ENDED |
| D14 (còn mở) | Quy tắc tích lũy/chuyển kỳ/chuyển pháp nhân số dư phép | Ledger phép có policy version và entry bất biến, nhưng không tự cộng dồn hoặc chuyển số dư khi đổi tenant nếu chưa có chính sách được duyệt |
| D15 (còn mở) | Nguồn pháp lý, hiệu lực/jurisdiction, người publish và giới hạn override thuế/BHXH | Tách statutory_rule_versions do nền tảng publish khỏi payroll_policy_versions tenant; không nạp mức luật định giả, không cho tenant tự sửa TAX/INSURANCE. Cần thẩm định pháp lý/quy định hiện hành trước seed và cutover |

Đây là khoảng trống cần quyết định, không phải đề nghị tự mở rộng matrix. Không chặn phần độc lập đã đủ quy tắc chỉ vì phần khác chưa chốt.

## 2. Bộ kịch bản nghiệm thu bắt buộc

| ID | Tình huống | Kết quả phải đạt |
| --- | --- | --- |
| T01 | Hai tenant có dữ liệu tương tự; truy cập ID, filter, export, file, WebSocket của tenant khác | Không đọc/ghi/rò tổng số, tên hoặc sự kiện; PLATFORM không vượt sang nghiệp vụ tenant |
| T02 | Trưởng phòng A có phòng con B và phòng ngang C | DEPT_DIRECT chỉ A; UNIT_TREE được cấp rõ ràng mới A+B; ASSIGNED_BRANCH không tự thêm chi nhánh con |
| T03 | Một người có read TENANT và approve DEPT_DIRECT | Đọc rộng nhưng chỉ duyệt đúng phòng; không tạo tích chéo quyền-scope |
| T04 | Hai role cùng cấp quyền, thu hồi một role; hết hạn ủy quyền | Nguồn còn hợp lệ vẫn giữ quyền; nguồn bị thu hồi không còn hiệu lực; request mới không tin quyền JWT cũ |
| T05 | IT Admin đọc hồ sơ/audit; Payroll chỉ scope chi nhánh | IT không nhận lương/STK thô; quyền lương không mở STK; quyền STK không mở lương; scope kiểm từng trường |
| T06 | Service account, tài khoản vận hành, nhân viên thử việc/đã nghỉ | Chỉ nhân sự đủ điều kiện có ESS; đã nghỉ chỉ đọc trong thời hạn, không check-in/nộp đơn |
| T07 | Duyệt đơn mình, tăng lương cho mình hoặc cấp dưới duyệt cấp trên | Backend từ chối; ngoại lệ nghị quyết chủ sở hữu không vượt SoD/tenant và chỉ áp dụng nghiệp vụ được matrix cho phép |
| T08 | Gán role tiêu chuẩn cho bản thân, sửa ticket sau duyệt, grant vượt approval item, ủy quyền sâu hai cấp hoặc vượt scope/thời hạn cha | Từ chối; provisioning đúng snapshot; source role khớp grant, direct grant đóng tới D01; không cycle parent |
| T09 | Đổi ca B chưa đồng ý, thiếu một phòng xác nhận, hai request đồng thời | Không đổi lịch trước đủ điều kiện; kiểm lại conflict và cập nhật hai lịch nguyên tử |
| T10 | Còn phòng chưa xác nhận, HR trả lại, mở công đã khóa | Không khóa sớm; confirmation theo revision; REGULAR tenant-level bị chặn; mở lại vô hiệu hóa đúng payroll chưa chi |
| T11 | Maker verify/approve, CALCULATED nhảy APPROVED, sửa số sau verify; approve hai revision cùng run | Từ chối; chỉ VERIFIED được approve; STRICT_3/TWO_EYES giữ Maker tách reviewer; approved_key chặn revision thứ hai, không VOID run/INVALIDATE revision có obligation |
| T12 | Lập/ký/xuất UNC | Chỉ từ lương duyệt, đủ mandate/hạn mức, snapshot bất biến; `disbursement:create` không xuất UNC chưa ký |
| T13 | Double-submit, timeout, bank callback lặp, replacement/hoàn tiền; đổi tài khoản sau hoàn | Một nghĩa vụ không trả hai lần; UNKNOWN/RETURN_PENDING_EVIDENCE giữ hold; FAILED/RETURNED có evidence mới được thay thế cùng obligation; chỉ đổi tài khoản VERIFIED/name match của cùng người sau approval độc lập |
| T14 | Mở công khi DRAFT, SIGNED, EXPORTED, IN_FLIGHT, PARTIAL, PAID | Nháp/đã ký chưa gửi được hủy có vết; đã xuất/chưa rõ kết quả bị chặn; phần đã trả giữ nguyên, điều chỉnh riêng |
| T15 | Enum mới, dữ liệu dài, API lỗi, không quyền, direct URL | Nhãn tiếng Việt/fallback đúng; không mã-tên/role-cấp; không trang trắng; DTO không chứa trường cấm |
| T16 | AI lỗi, ảnh giả, upload độc hại, tải ảnh người khác | Không fail-open; check-in không được ghi thành công khi xác minh thất bại; file có quyền và giới hạn riêng |
| T17 | Dashboard, tổng số và báo cáo có scope | Tổng hợp từ cùng tập dữ liệu được phép; không có overload báo cáo bỏ tenant |
| T18 | Migration từ bản sao schema thực tế và cutover legacy | Không orphan/cross-tenant; email trùng, user thiếu department, tái tuyển dụng, mã nhân viên trùng và PII backfill được phân loại; tổng tiền đối soát; không nâng LOCKED thành APPROVED; endpoint cũ không bypass |
| T19 | Event attendance/swap không có approval subject; mở notification qua event ID | Chỉ owner Module giải locator bằng query có tenant/scope/action; event không tự cấp quyền, tài nguyên đã lưu trữ trả trạng thái an toàn |
| T20 | Ký order với total lệch SUM item; obligation lệch line.net/currency; allocation thiếu/rounding dư | Từ chối trước ký/approve; composite FK và CHECK từ chối số tiền sai; allocation net cộng chính xác theo quy tắc phần dư |
| T21 | Người gửi/người hưởng lợi tự duyệt đơn ngoài lương; Maker bị gán REVIEW; replacement do người lập tự duyệt | SELF_EXCLUDED và stage CHECK chặn; decision phải từ participant REVIEW độc lập có grant hợp lệ |
| T22 | Tăng lương/đổi bảo hiểm giữa kỳ hoặc hai spell trong kỳ; allocation dùng phút khác dòng công | Component tách đúng đoạn hợp đồng/spell cùng tenant; FK và command từ chối phút/scope/hiệu lực sai |
| T23 | Đổi STK nguồn sau ký, ký bởi người khác mandate hoặc currency sai, vượt limit mỗi lệnh | Order cũ giữ revision nguồn; composite FK và command chặn người ký/account/currency/hạn mức sai |
| T24 | Net âm hoặc zero, ledger reversal, cố tạo obligation/lệnh chi âm | Net âm chỉ ghi ledger append-only; zero không sinh nghĩa vụ; reversal là entry mới có provenance; không chi âm |
| T25 | Obligation nhân viên A bị gắn revision tài khoản của B; item gốc dùng tài khoản khác bank_ref; replacement đổi membership | Composite FK/CHECK từ chối cả ba; chỉ cho revision VERIFIED khác của A qua approval độc lập |
| T26 | Người lập lệnh tự ký, signer không đúng mandate/currency; platform account bị ép vào approval tenant | Từ chối signer trùng creator; quyền PLATFORM qua quy trình vận hành có ticket/audit, không đi qua subject tenant |
| T27 | Import đơn legacy tự duyệt/thiếu approver/participant; bank source V17 không có snapshot lịch sử | Báo cáo số lượng/anomaly, cách ly read-only; không tạo decision giả hay gán revision nguồn hiện hành cho order cũ nếu không chứng minh được |
| T28 | Policy/formula version bị sửa sau publish; component lệch subtotal; allocation dùng revision công khác; peer tự đồng ý đổi ca | Từ chối; hash bao trùm component, FK đúng policy/timesheet, PEER khác owner và đúng người nhận |
| T29 | Mời email chưa có account; nghỉ rồi quay lại; sử dụng phép hai lần từ cùng request | Invitation không tạo quyền trước nhận lời; tạo spell mới; leave ledger chặn trừ lặp và không tự chuyển số dư qua tenant |
| T30 | Tài khoản nhận bị thu hồi trước gửi, item DRAFT/SIGNED; thử hủy sau xuất UNC hoặc UNKNOWN | Chưa gửi có proof thì CANCELLED_BEFORE_SEND nhả hold, replacement cùng người/VERIFIED/review độc lập; đã xuất/UNKNOWN vẫn giữ hold, không giả chưa gửi |
| T31 | Dùng revision bank PENDING/REVOKED lúc tạo hoặc lúc ký; tenant tự publish công thức thuế/BHXH | Từ chối; statutory version thuộc nền tảng, policy tenant trỏ đúng bản đã publish/hiệu lực và chỉ override được phần cho phép |
| T32 | FK 5–7 cột sai membership/currency/revision; CHECK stage/depth; generated UNIQUE/FK và NULL bypass | Chạy DDL spike MySQL 8 trên schema tạm, mỗi invariant có case âm DB từ chối; ghi phiên bản/engine/kết quả, không lấy kiểm tra tĩnh làm bằng chứng runtime |
| T33 | USE phép đã REVERSAL rồi nộp lại cùng request; hai invitation PENDING cùng email | Request cũ terminal, nộp lại ID mới; UNIQUE used_request_key chặn trừ lại ID cũ. Invitation pending trùng bị chặn, token_hash unique |

Mỗi permission trong [traceability](permission-traceability.md) cần ít nhất một positive case, một thiếu-quyền case và một sai-scope case (PLATFORM thay bằng sai ranh giới). Mutation thêm wrong-state, stale-version, replay và self-approval nếu áp dụng.

## 3. Bằng chứng và giới hạn của hồ sơ

- Đã khảo sát source, migration và OpenAPI theo đường dẫn trong [01](01-current-state.md); đây không phải audit đầy đủ mọi dòng code.
- Chưa kiểm schema DB đang chạy, render Mermaid bằng trình duyệt, chạy app build/unit/integration/Playwright hay bank sandbox trong task tài liệu này.
- Các test T01–T33 là **tiêu chí cần triển khai**; chỉ T32 có thể được spike MySQL xác minh một phần trên schema thử, không thay test migration/runtime.
- Reviewer phụ không cung cấp kết quả do giới hạn sử dụng; không coi hồ sơ đã được review độc lập.
- Trước coding kiểm lại hash matrix; nếu matrix đổi phải đối chiếu traceability, enum, state guard và contract liên quan.
