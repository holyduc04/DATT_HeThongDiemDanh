---
name: se-doc-audit
description: Audit (rà soát, kiểm tra chất lượng, chấm lỗi) và sinh tài liệu phân tích thiết kế cho đồ án Công nghệ phần mềm - gồm đặc tả yêu cầu (SRS), Use Case (biểu đồ + đặc tả), Sequence Diagram, Class Diagram, Activity Diagram, ERD, kế hoạch kiểm thử. Dùng skill này bất cứ khi nào người dùng nhắc đến đồ án, báo cáo CNPM/công nghệ phần mềm, use case, UC, sequence, biểu đồ tuần tự, biểu đồ lớp, include/extend, đặc tả yêu cầu, SRS, tài liệu thiết kế, hoặc nhờ "xem giúp tài liệu có sai/thiếu gì không", "viết tài liệu cho đồ án", "kiểm tra UC, sequence, class có khớp nhau không", kể cả khi họ không dùng chữ "audit".
---

# SE Doc Audit - Audit và sinh tài liệu đồ án Công nghệ phần mềm

Skill làm hai việc: **(A) Audit** tài liệu có sẵn và **(B) Sinh** tài liệu còn thiếu. Một bộ tài liệu tốt không chỉ có từng sơ đồ đúng, mà các tài liệu phải **khớp nhau** (yêu cầu → use case → sequence → class → test). Đây là phần hội đồng phản biện chấm kỹ nhất, nên luôn kiểm tra nhất quán chéo.

## Cấu trúc skill

```
se-doc-audit/
├── SKILL.md                      (quy trình chính, file này)
├── references/                   (đọc khi cần, chỉ đọc file liên quan)
│   ├── usecase.md                UC-A..D: actor, include, extend, đặc tả
│   ├── sequence.md               SD-A..B: B-C-E, message, alt/opt/loop
│   ├── class-diagram.md          CD-A..C: visibility, kiểu, quan hệ
│   ├── traceability.md           XA-1..5, bảng truy vết, thang mức độ
│   ├── sources.md                nguồn giáo trình Nhập môn CNPM (PTIT)
│   └── Nhập môn công nghệ phần mềm.pdf  giáo trình PTIT cục bộ (nguồn chuẩn tạo & audit tài liệu)
├── scripts/
│   └── check_consistency.py      kiểm Sequence↔Class trên Mermaid
└── assets/
    ├── report-template.md        mẫu báo cáo audit
    ├── uc-spec-template.md       mẫu đặc tả Use Case
    └── example-diagrams.md       ví dụ Mermaid để thử script
```

## Bước 0: Xác định chế độ và phạm vi

| Chế độ | Khi nào | Đầu ra |
|---|---|---|
| **Audit** | Người dùng đưa tài liệu/sơ đồ có sẵn | Báo cáo lỗi + đề xuất sửa |
| **Sinh** | Chỉ có mô tả đề tài/yêu cầu | Tài liệu mới |
| **Audit + Sửa** | Muốn cả hai | Báo cáo + bản đã chỉnh |

Cần biết: tên đề tài, actor chính, mức đang làm (phân tích hay thiết kế), chuẩn trình bày của trường/giảng viên (nếu có), ngôn ngữ (mặc định tiếng Việt), công cụ vẽ (mặc định **Mermaid**, có thể dùng PlantUML). Thiếu thì hỏi ngắn gọn, tối đa 1-2 câu.

## Bước 1: Dựng bảng truy vết

```
Yêu cầu (FR) → Use Case (UC) → Sequence (SD) → Class/DB → Test (TC)
```

Mỗi UC truy về ít nhất một FR; mỗi UC chính có ít nhất một sequence và test case. Ô trống trong bảng là một phát hiện audit.

## Bước 2A: Audit

Chỉ đọc file `references/` ứng với loại tài liệu đang audit (mỗi mục có mã để trích dẫn):

| Tài liệu | Đọc |
|---|---|
| Use Case diagram / đặc tả | `references/usecase.md` |
| Sequence diagram | `references/sequence.md` |
| Class diagram / ERD | `references/class-diagram.md` |
| Nhiều tài liệu cùng lúc, hoặc "có khớp nhau không" | `references/traceability.md` (luôn đọc cuối cùng) |
| Chuẩn học thuật, định nghĩa, mẫu trình bày PTIT (tạo mới & audit) | `references/Nhập môn công nghệ phần mềm.pdf` (ưu tiên số 1) |
| Cần trích nguồn giáo trình môn học | `references/sources.md` |

**Chạy script khi tài liệu viết bằng Mermaid** (nhanh và lặp lại được):

```bash
python scripts/check_consistency.py <file.md | thư mục>
```

Script kiểm lifeline/method Sequence↔Class (XA-2), chữ ký message (SD-B1), message trả về (SD-B2), visibility và kiểu dữ liệu (CD-B1, CD-B2). Dùng kết quả làm đầu vào cho báo cáo, rồi tự kiểm tra các mục cần hiểu nghiệp vụ (UC-A..C, SD-A, XA-1, XA-3). Nếu tài liệu là ảnh/PDF/Word, đọc trực tiếp và audit thủ công.

Những lỗi hay gặp nhất, soi trước tiên:
- Vẽ elip UC mang tên menu/module ("Quản lý X") thay vì mục tiêu nghiệp vụ.
- `include` Đăng nhập (phải là tiền điều kiện); `extend` dùng cho CRUD.
- Sequence: Actor gọi thẳng Control/Entity, Boundary gọi thẳng DB, message ghi văn xuôi, thiếu return.
- Class: thuộc tính `public`, thiếu kiểu dữ liệu, quan hệ n-n trực tiếp, nhầm composition/aggregation.
- Message trong sequence không có method tương ứng ở class; `opt` không khớp `extend`.

Nếu người dùng chỉ đưa một loại tài liệu, chỉ audit phần đó và phần nhất quán chéo kiểm tra được; ghi rõ phần nào chưa thể kiểm do thiếu tài liệu.

### Nguyên tắc khi audit
- Chỉ báo lỗi có bằng chứng: nêu **vị trí** (tài liệu, mã UC, số bước, tên lớp) và mã mục checklist.
- Mỗi lỗi kèm **cách sửa cụ thể**, không chỉ nói "cần cải thiện".
- Điều chưa chắc ghi là "cần xác nhận với nhóm/giảng viên", không khẳng định bừa.
- Ghi nhận 1-3 điểm tốt để người dùng biết cái gì giữ lại.
- Mức độ nghiêm trọng theo thang trong `references/traceability.md` (nghiêm trọng / trung bình / nhẹ / gợi ý).

## Bước 2B: Sinh tài liệu

> **Bắt buộc trước khi sinh:** Tham chiếu trực tiếp giáo trình PTIT cục bộ tại `references/Nhập môn công nghệ phần mềm.pdf` (kết hợp checklist tương ứng trong `references/`) làm chuẩn gốc để tránh sai ký hiệu, sai khái niệm và lệch mẫu trình bày.

Sinh theo thứ tự, bước sau dựa bước trước, và **tự áp checklist khi sinh** để không tạo ra lỗi cần audit lại:

1. Actor và yêu cầu (FR/NFR) từ mô tả đề tài; actor là vai trò nghiệp vụ, có thể có kế thừa.
2. Use Case diagram + bảng UC (mỗi UC là một mục tiêu; không elip tên module; include/extend đúng nghĩa).
3. Đặc tả từng UC theo mẫu bên dưới.
4. Sequence cho từng UC chính (Actor → Boundary → Control → Entity; message có tên hàm + tham số; có return; alt/opt/loop đúng chỗ).
5. Class diagram: lớp phân tích trước (Entity), rồi lớp thiết kế chi tiết (Boundary, Service, Entity, DTO) với visibility, kiểu dữ liệu, multiplicity.
6. Test case cho từng UC (mã, mô tả, dữ liệu vào, kết quả mong đợi), phủ luồng chính, thay thế, ngoại lệ.

Thiếu thông tin đề tài thì nêu **giả định** ở đầu tài liệu và hỏi lại điểm ảnh hưởng lớn tới thiết kế, không tự bịa im lặng.

### Mẫu đặc tả UC
Mẫu đầy đủ: `assets/uc-spec-template.md`. Ví dụ rút gọn:
```markdown
**UC-03: Đặt hàng**
- Actor: Khách hàng
- Mô tả: Khách hàng xác nhận đơn hàng từ giỏ hàng.
- Tiền điều kiện: Đã đăng nhập; giỏ hàng có ít nhất 1 sản phẩm.
- Hậu điều kiện: Đơn hàng được tạo, trạng thái "Chờ xử lý".
- Luồng chính:
  1. Khách hàng chọn "Thanh toán".
  2. Hệ thống hiển thị thông tin đơn hàng và địa chỉ giao.
  3. Khách hàng xác nhận.
  4. Hệ thống lưu đơn hàng và thông báo thành công.
- Luồng thay thế: 2a. Khách hàng sửa địa chỉ giao → quay lại bước 2.
- Luồng ngoại lệ: 4a. Sản phẩm hết hàng → thông báo và quay lại giỏ hàng.
- Include: Kiểm tra tồn kho. Extend: (nếu có) Áp mã giảm giá.
```

### Mẫu Sequence (Mermaid)
```mermaid
sequenceDiagram
    actor KH as Khách hàng
    participant UI as OrderView
    participant C as OrderService
    participant E as Order
    KH->>UI: Chọn "Thanh toán"
    UI->>C: createOrder(cartId: String)
    C->>C: checkStock(cartId)
    alt Còn hàng
        C->>E: save(order)
        E-->>C: return Order
        C-->>UI: return OrderDTO
    else Hết hàng
        C-->>UI: throw OutOfStockException
    end
    UI-->>KH: Hiển thị kết quả
```
Lưu ý: tên lifeline và hàm phải khớp class diagram (XA-2); luồng ngoại lệ khớp đặc tả UC (XA-1).

## Bước 3: Báo cáo audit

Dùng `assets/report-template.md` (tóm tắt, bảng truy vết, bảng phát hiện có cột mã mục, điểm tốt, việc nên làm tiếp, giả định cần xác nhận). Nếu có nhiều phát hiện, nhóm theo mức độ; nếu người dùng muốn file nộp, xuất sang định dạng họ yêu cầu.

## Nguồn tham khảo
Giáo trình chính thức của môn *Nhập môn công nghệ phần mềm* (PTIT — Trần Đình Quế, Nguyễn Mạnh Hùng) đã được lưu cục bộ tại `.agent/skills/se-doc-audit/references/Nhập môn công nghệ phần mềm.pdf` (`references/Nhập môn công nghệ phần mềm.pdf`). Đây là **tài liệu tham chiếu bắt buộc, ưu tiên cao nhất** khi tạo mới và audit mọi tài liệu phân tích thiết kế / báo cáo đồ án (ưu tiên chuẩn, khái niệm và mẫu trong PDF này hơn checklist chung). Thông tin trích dẫn chi tiết xem tại `references/sources.md`.

## Lưu ý cuối
- Đây là tài liệu học thuật: ưu tiên **đúng chuẩn UML và nhất quán** hơn là cầu kỳ.
- Mẫu/yêu cầu riêng của giảng viên hoặc trường có ưu tiên cao hơn skill này.
- Có thể sinh bản nháp kèm giải thích lý do thiết kế để người dùng hiểu và tự hoàn thiện, không thay thế việc học của họ.
