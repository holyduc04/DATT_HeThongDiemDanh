# Ví dụ xuyên suốt: xuất hoá đơn
Tất cả dữ liệu, IDs, trạng thái và kết quả dưới đây là minh họa. Không phải kết quả chạy test thật. Policy giả định trong ví dụ phải được thay bằng authority của repo đích.

## 1. Yêu cầu và assumptions
Người dùng muốn tải file hoá đơn cho bộ lọc hiện tại. Giả định đã được chủ sản phẩm chấp nhận: chỉ dữ liệu tenant của người gọi; file riêng tư; worker nền khi cần. Chưa có yêu cầu về retention/size/timeouts thì Analyst hỏi hoặc ghi unresolved.

AC-01: file chỉ chứa hoá đơn được phép xem.
AC-02: nội dung khớp bộ lọc đã xác nhận.
AC-03: UI hiển thị trạng thái nghiệp vụ và hành động hợp lệ.
AC-04: retry không tạo tác dụng phụ trùng ngoài contract.
AC-05: lỗi hoặc unknown state không gây false success/raw technical leak.

## 2. Discovery và retrieval
Trace request → authorization → export job → storage → download → UI.
Tìm lessons theo resource ownership, asynchronous retry, data presentation; không chỉ search chữ “invoice”.

## 3. UX và design
| Internal field | UI/output |
| --- | --- |
| job_id | Chỉ dùng internal routing trừ khi cần support reference |
| status=PROCESSING | “Đang tạo báo cáo”; chưa có download action |
| status=READY | “Báo cáo đã sẵn sàng”; quyền download vẫn kiểm backend |
| storage_key | Không gửi cho client nếu không có nhu cầu/quyền |
| last_error.stack | Không gửi/hiển thị; log được bảo vệ |
| unknown status | Nội dung trung tính; không đoán file đã sẵn sàng |

Architect định nghĩa authorization ở request và download, worker identity/tenant context, idempotency contract và private output. Security reviewer xem quyền thay đổi trong lúc job chạy; chỉ authority mới quyết policy revalidation cụ thể.

## 4. Work packages
WP1 backend contract/authz; WP2 worker/output; WP3 mapper/UI; WP4 tests.
Cho parallel chỉ nếu file scope không chồng lấn và contract đã ổn định. Review bản tích hợp sau cùng.

## 5. Finding minh họa
Reviewer phát hiện download lookup theo job ID không kiểm owner.
Root cause giả định được kiểm chứng: quyền tạo job bị nhầm là quyền tải mọi job.
Coder sửa boundary theo policy; QA thiết kế cross-tenant denied và same-tenant allowed, thử baseline/fix trong fixture an toàn. Reviewer đóng chỉ sau quan sát evidence đúng revision.

Finding UX: UI hiển thị EXPORT_WORKER_RETRY_EXHAUSTED.
Coder mapping copy phù hợp contract, không khẳng định “không có dữ liệu bị ảnh hưởng” nếu chưa biết. QA kiểm enum mới/null và failure; UX reviewer quan sát output.

## 6. Khái quát
Lesson A: identity hoặc possession of ID không chứng minh quyền resource.
Lesson B: internal representation cần semantic projection trước user-facing boundary.
Learning reviewer yêu cầu analogous case (tải tài liệu), irrelevant case (nội dung công khai), exception case (trusted upstream guard có hiệu lực).

## 7. Release
Chỉ ready sau independent evidence và no blocker. File/job migration, config, privacy, cleanup và monitoring theo runbook thật. Nếu thiếu runtime/test environment, giữ unverified; không biến ví dụ này thành proof.
