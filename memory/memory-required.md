# Project Memory là bắt buộc

Dự án có một thư mục `memory/` dùng để lưu lại các kiến thức, quyết định và context quan trọng của dự án.

**Memory là project knowledge, không phải changelog:**
- **Changelog:** Ghi lại *đã thay đổi gì*.
- **Memory:** Ghi lại *dự án nên được hiểu và vận hành như thế nào*.

---

## 1. Khi nào bắt buộc cập nhật Memory

Agent **MUST** update `memory/` sau các câu hỏi, quyết định hoặc phát hiện có tính chất critical và có khả năng ảnh hưởng đến cách phát triển dự án trong tương lai.

### Đặc biệt bắt buộc cập nhật khi:
- Có architectural decision mới.
- Thay đổi hoặc xác nhận project convention.
- Phát hiện một constraint quan trọng.
- Xác định một behavior/business rule quan trọng.
- Có quyết định ảnh hưởng đến nhiều module.
- Có thay đổi cách sử dụng API.
- Có thay đổi database/schema/data flow.
- Có thay đổi authentication/authorization.
- Có quyết định về technology/library/framework.
- Có workaround quan trọng cần duy trì.
- Phát hiện một limitation của hệ thống.
- Có quy tắc mà các task sau này cần biết.
- User đưa ra một yêu cầu/định hướng mang tính lâu dài cho project.
- Có câu hỏi critical mà câu trả lời có thể làm thay đổi cách implement các task trong tương lai.
- Agent phát hiện thông tin quan trọng mà nếu không lưu lại, agent khác có thể đưa ra quyết định sai trong tương lai.

---

## 2. Nguyên tắc đánh giá

Nếu thông tin có khả năng khiến một agent tương lai:

> *"Nếu biết thông tin này từ đầu thì tôi sẽ implement khác."*

thì **MUST** lưu thông tin đó vào `memory/`.

> **Lưu ý:** Nếu chỉ là thông tin tạm thời, chỉ phục vụ một task cụ thể và không có giá trị cho các task sau, không cần lưu Memory.

---

## 3. Quy trình cập nhật Memory

Sau khi gặp một câu hỏi/decision critical:

1. Xác định thông tin có giá trị lâu dài.
2. Kiểm tra `memory/` hiện tại trước khi tạo file mới.
3. **Nếu đã có memory liên quan:**
   - Cập nhật file hiện có.
   - Không tạo duplicate knowledge.
4. **Nếu chưa có:**
   - Tạo memory phù hợp.
   - Đảm bảo memory mô tả: `Context` + `Decision` + `Reason` + `Impact` khi cần thiết.
   - Nếu decision thay thế một decision cũ, phải cập nhật hoặc đánh dấu decision cũ đã obsolete.
5. **Không lưu thông tin suy đoán như fact.**

---

## 4. Format Memory

Memory nên tập trung vào kiến thức có khả năng tái sử dụng.

### Ví dụ chuẩn:

````markdown
# User API Integration

## Context
Backend API được định nghĩa bằng OpenAPI và frontend không nên phụ thuộc vào implementation detail của backend.

## Decision
Mọi API integration phải dựa trên OpenAPI specification.

## Rules
- Không đọc backend source để suy luận API contract.
- Sử dụng `openapi.yaml` hoặc `openapi.json`.
- OpenAPI được generate bằng script.
- Không chỉnh sửa OpenAPI thủ công.

## Impact
Các thay đổi API phải được thực hiện ở backend source và regenerate OpenAPI trước khi frontend integration được cập nhật.
````

---

## 5. Không được dùng Memory như Changelog

Không ghi kiểu:
```text
2026-09-14: đã sửa API X
```
vào Memory nếu đó chỉ là lịch sử thay đổi.

### Thay vào đó, Memory phải trả lời được:
- Quyết định là gì?
- Tại sao có quyết định đó?
- Rule nào cần tuân theo?
- Điều gì cần lưu ý trong các task tương lai?