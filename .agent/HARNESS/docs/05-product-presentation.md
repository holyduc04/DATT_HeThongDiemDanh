# 05. Dữ liệu hiển thị và ngôn ngữ production
## Nguyên tắc
API response là biểu diễn hệ thống, không phải giao diện. Mỗi surface cần thiết kế thông tin theo người dùng, quyền và quyết định họ cần thực hiện. Áp dụng cho UI, email, notification, export và báo lỗi.

```mermaid
flowchart TD
    D["Dữ liệu nội bộ"] --> A["Authorization và response projection"]
    A --> R["API contract được phép gửi"]
    R --> V["Presentation mapper hoặc view model"]
    V --> U["UI và nội dung nghiệp vụ"]
    V --> E["Email và export theo surface"]
    U --> Q["QA và UX review"]
    E --> Q
```

Backend loại dữ liệu không được phép gửi. Mapper chọn field, format và diễn giải cho surface. Không cần abstraction framework mới nếu function/component boundary rõ đã đủ.

## Bảng quy tắc
| Dữ liệu | Cách trình bày |
| --- | --- |
| PENDING_REVIEW | Nhãn nghiệp vụ “Chờ duyệt” được chấp nhận |
| created_at | Nhãn ngày tạo, locale/timezone phù hợp |
| Internal ID/storage path/debug metadata | Không hiển thị nếu không có nhu cầu; backend loại nếu không được phép biết |
| Mã giao dịch phục vụ hỗ trợ | Có thể hiển thị/copy theo quyền và mục đích |
| Tiền minor units | Theo currency contract; không mặc định mọi currency chia 100 |
| Null/empty/zero | Mapping theo semantics; thiếu tiền không thành 0 |
| Stack trace/raw JSON | Không hiện ở surface thông thường |
| Unknown enum | Fallback trung tính, không in raw value, không đoán hành động an toàn |

## Trạng thái và hành động
Mỗi enum cần label, meaning, allowed actions, visual treatment và explanatory text nếu cần. Backend vẫn enforce transition/quyền; disable button không phải access control.
Không biến PAYMENT_CAPTURE_FAILED thành khẳng định “chưa trừ tiền” nếu contract không chứng minh. Trạng thái chưa rõ kết quả thanh toán không nên gợi retry vô điều kiện.

## UX writing
Nói hành động/nghiệp vụ, không dùng tên kỹ thuật. “Đã lưu thay đổi” thay “Mutation successful”; “Chưa có đơn hàng” khác “Không có kết quả phù hợp”. Lỗi nêu chuyện gì xảy ra, ảnh hưởng và bước tiếp theo khi biết chắc.
Không tự nói “đã lưu”, “không mất dữ liệu”, “thử lại sẽ an toàn” nếu thiếu evidence. Validation lỗi field nên chỉ đúng field/cách sửa, giữ input khi phù hợp. Tránh blame user, placeholder copy và câu mơ hồ “có lỗi xảy ra” khi đã có thông tin hữu ích.

## Screen states
| State | Yêu cầu |
| --- | --- |
| Loading | Nêu đang tải gì, tránh duplicate submission |
| Empty | Phân biệt dữ liệu chưa có, filter rỗng, chưa đủ quyền |
| Error | Phạm vi lỗi và action hợp lệ |
| Partial/stale | Nêu dữ liệu thiếu/cũ nếu ảnh hưởng quyết định |
| Permission denied | Nội dung không tiết lộ resource vượt quyền |
| Success | Khớp server-confirmed outcome |
| Destructive | Đối tượng, hậu quả, hoàn tác rõ |

Accessibility: label, keyboard/focus, semantic structure, error association; không chỉ dùng màu/icon. Kiểm text dài, ngôn ngữ khác, timezone và số lớn.

## Artifact bắt buộc cho UI
Bảng field → visible audience → label → conversion → missing/unknown behavior → actions → test. UX designer viết, Architect kiểm contract, coder implement, QA test, UX reviewer duyệt semantics.
Không render bảng từ Object.keys(response) cho màn hình sản phẩm trừ khi có yêu cầu rõ cho công cụ kỹ thuật.

## Gate
Không có field lộ sai quyền/mục đích; enum và lỗi được mapping; đủ states liên quan; không false reassurance; UI actions khớp quyền/trạng thái. Test unknown enum, null, malformed/timezone/precision và partial failure.
