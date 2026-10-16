# 08. Học nguyên nhân tổng quát và chuyển giao
## Hai loại bộ nhớ
Finding lưu sự cố cụ thể. Lesson lưu nguyên tắc có phạm vi và bằng chứng. Không dùng log lỗi dài như một cuốn luật bắt mọi agent đọc.

```mermaid
flowchart TD
    F["Finding đã xác minh"] --> C["Phân tích chuỗi nhân quả"]
    C --> A["Bỏ chi tiết ngẫu nhiên"]
    A --> L["Candidate lesson"]
    L --> R["Learning reviewer độc lập"]
    R -->|Quá rộng hoặc thiếu proof| C
    R -->|Đủ điều kiện| T["Transfer evaluation"]
    T -->|Đạt| K["Validated lesson"]
    T -->|Chưa đạt| L
    K --> S["Truy xuất cho feature mới"]
    S --> E["Apply, adapt hoặc not applicable"]
    E --> V["Design, tests và review"]
```

## Cách khái quát
1. Tái dựng input → assumption → decision → state change → failure.
2. Phân biệt nguyên nhân với triệu chứng; liên hệ accepted invariant.
3. Bỏ tên endpoint/entity nhưng giữ điều kiện cần gây lỗi.
4. Ghi trigger, phạm vi, exceptions và phản ví dụ.
5. Đề xuất prevention tại owner sớm nhất: context, design, native test, type/schema hoặc validation.
6. Reviewer kiểm tránh policy mới không có authority.
7. Thử feature khác cùng cơ chế, trường hợp không liên quan và exception hợp lệ.

Không tự khẳng định causal root cause chỉ từ tương quan. Nếu evidence còn thiếu, lesson giữ candidate. Một bug không chứng minh phổ quát.

## Ví dụ 1: authorization
Cụ thể: update order không kiểm tenant.
Cơ chế: caller chọn resource → lookup theo ID → thao tác mà chưa chứng minh quyền trên resource.
Nguyên tắc: authentication không đủ cho resource authorization.
Áp dụng: xoá document, download invoice, export, background job.
Ngoại lệ: resource công khai theo policy hoặc upstream boundary đã kiểm quyền với hiệu lực còn đúng.
Prevention: scoped query/policy boundary phù hợp repo + negative cross-tenant tests, không thêm tenant_id máy móc.

## Ví dụ 2: presentation
Cụ thể: UI in PAYMENT_CAPTURE_FAILED và stack trace.
Cơ chế: internal representation vượt presentation boundary mà không chọn lọc/diễn giải.
Nguyên tắc: surface cần data projection và user semantics rõ.
Áp dụng: UI, notification, email, export; ngoại lệ công cụ debug có quyền và mục đích rõ.
Prevention: field mapping, enum fallback, error contract, UX review và tests. Backend data minimization vẫn độc lập với UI hiding.

## Lesson schema
ID/version/status, causal_pattern, violated_invariant/source, applies_when, exceptions, design_questions, prevention, positive/negative/exception cases, evidence findings, transfer evaluation, owner, review date, supersedes/removal condition.

## Lifecycle
candidate → validated → deprecated/superseded. Rejected candidate vẫn có rationale ngắn để tránh đề xuất lại; không trở thành guidance.
Validated lesson là tri thức đã kiểm trong phạm vi, không tự biến thành normative policy. Muốn encode mandatory invariant phải có authority.

## Retrieval lúc bắt đầu task
Index theo mechanism (resource ownership, untrusted input, retry side effect, state transition, data presentation), không chỉ tên file. Discovery/Planner chọn ít bài học liên quan; worker ghi apply/adapt/not_applicable và source. Không có match thì ghi none, không bịa.
Retrieval có thể bắt đầu bằng Markdown index + search, không cần vector database trước khi có nhu cầu.

## Đo hiệu quả
Theo dõi recurrence trong các task thực sự thuộc scope, retrieval hit/miss, lesson được áp dụng đúng, false positives, human correction và maintenance cost. Không hứa “không bao giờ tái phạm”.
Fresh replay phải giữ task/environment tương đương và ghi điều kiện khác biệt; chưa replay thì pending, không claim improved.
