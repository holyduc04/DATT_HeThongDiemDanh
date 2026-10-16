# 04. Chuẩn kỹ thuật phát triển phần mềm
## Phân cấp
**MUST:** contract/policy/invariant được repo chấp nhận. **Conditional:** bắt buộc khi trigger có mặt. **Heuristic:** cần cân nhắc, không áp máy móc. Repository hiện có sở hữu chuẩn; muốn thêm policy phải nêu proposal và authority.

## Yêu cầu
AC rõ, nhất quán, kiểm thử được; có happy/alternative/error flow, non-goals và NFR liên quan. Duy trì requirement → design → code → test. Không tự phát minh SLA, retention hay quyền nghiệp vụ.

## Kiến trúc và thiết kế
| Nguyên tắc | Cách áp dụng | Tránh |
| --- | --- | --- |
| Separation of concerns | Tách trách nhiệm có lý do thay đổi khác nhau | Một module ôm UI, DB và policy |
| Cohesion/coupling | Gom logic cùng trách nhiệm, giảm phụ thuộc vòng | Cắt module chỉ theo số dòng |
| Encapsulation | Invariant có owner, sửa trạng thái qua boundary | Mọi module trực tiếp mutate state |
| Single responsibility | Đánh giá lý do thay đổi | Mỗi hàm nhỏ thành một service |
| Open/closed | Extension ở boundary có nhu cầu đã biết | Plugin framework cho tương lai giả định |
| Liskov substitution | Implementation thay thế vẫn giữ contract | Override phá pre/postcondition |
| Interface segregation | Consumer nhận capability cần dùng | Interface rộng ép dependency không cần |
| Dependency inversion | Domain không phụ thuộc chi tiết dễ thay khi phù hợp | Interface cho mọi class một cách máy móc |
| KISS/YAGNI | Đơn giản, đáp ứng nhu cầu hiện tại | Xây dư abstraction |
| DRY | Một owner cho cùng quy tắc nghiệp vụ | Gộp đoạn giống cú pháp nhưng khác semantics |

Không bắt mọi repo dùng microservices, DDD hay Clean Architecture. ADR nêu context, options, quyết định, consequences và điều kiện xem xét lại.

## Coding
- Theo formatter/linter/type checker và naming hiện có.
- Tên thể hiện nghiệp vụ; hàm/module dễ hiểu, tránh nesting quá sâu.
- Giá trị nghiệp vụ có tên/owner; không dùng magic values rải rác.
- Error handling rõ; không swallow exception hoặc giả thành công.
- Comment giải thích lý do/ràng buộc; không kể lại từng dòng.
- Không thêm dependency khi capability có sẵn đủ phù hợp; xem maintenance và attack surface.
- Bảo toàn user changes; tách refactor không liên quan khỏi feature.
- Không tự tắt lint/type/test để pass. Ngoại lệ phải ghi scope và authority.

## Dữ liệu và correctness
- Business invariant có owner; dùng DB constraint cho constraint DB có thể bảo đảm.
- Transaction bao quanh phần cần atomicity, không tự coi nhiều request là transaction.
- Xem race/lost update/duplicate khi concurrent execution có thể xảy ra.
- Tiền, đơn vị, timezone, encoding và precision theo contract.
- Null, empty, zero, missing, unavailable và forbidden có nghĩa khác nhau.
- Migration có compatibility, data preservation, backfill, recovery.
- Retry side effect cần idempotency hoặc cơ chế chống lặp hợp lệ.

## API/integration
Input/output/error schema rõ; fields required/optional/nullable phân biệt. Versioning và compatibility theo cam kết. Pagination/size limit khi tập dữ liệu không bị chặn. Timeout cho external calls; retry bounded và chỉ lỗi thích hợp; không retry mù payment.
Webhook/message xem xét xác thực nguồn, replay, duplicates và ordering. Circuit breaker, cache, queue chỉ thêm khi giải quyết vấn đề thật.

## Security/privacy
Validate input ở trust boundary; tách authentication khỏi resource-level authorization; least privilege. Parameterize SQL, tránh shell injection, kiểm path/HTML theo destination. Không lưu secret vào source/log/fixture. Backend loại field client không được biết; frontend hiding không thay quyền. Xem tenant leakage, SSRF, upload abuse, enumeration và resource exhaustion theo feature.

## Hiệu năng/reliability
Xét độ phức tạp theo quy mô, N+1, unbounded queries, memory growth và resource leak. Đo bottleneck trước tối ưu. Cache phải có invalidation và consistency semantics. Monitoring dựa trên failure quan trọng; không claim SLO đạt nếu chưa đo.

## Áp dụng theo role
Analyst sở hữu yêu cầu; Architect sở hữu design; Coder thực thi toàn bộ chuẩn liên quan; QA kiểm chứng; reviewers kiểm độc lập; Release manager kiểm vận hành. Review không chuyển trách nhiệm chất lượng khỏi coder.

## Waiver
Nếu cần ngoại lệ: ghi rule ID, lý do, scope, risk, approver, expiry và compensating control. Không dùng waiver do agent tự ký để bỏ blocker.
