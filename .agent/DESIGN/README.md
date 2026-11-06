# Design & UI/UX Base

Tên thư mục giữ nguyên theo yêu cầu dự án (`DESGIN`).

## 1. Nguyên tắc hình ảnh

- Sản phẩm nội bộ enterprise: ưu tiên rõ ràng, tin cậy, density vừa phải.
- Dùng design token cho màu, spacing, radius, typography và trạng thái.
- Một semantic state dùng một hệ màu nhất quán: success, warning, error, info, neutral.
- Không dùng màu là tín hiệu duy nhất; trạng thái phải có text/icon phù hợp.

## 2. Layout checklist

- [ ] Page có title, context và primary action rõ.
- [ ] Section có hierarchy và spacing 4/8px nhất quán.
- [ ] Bảng ưu tiên cột quan trọng, hỗ trợ responsive.
- [ ] Modal có focus/close/keyboard behavior đúng.
- [ ] Empty, loading, error và success state không bị bỏ trống.
- [ ] Long text có cơ chế xem đầy đủ.
- [ ] Contrast văn bản thường đạt tối thiểu 4.5:1.

## 3. Form checklist

- Label không thay bằng placeholder.
- Required field có dấu hiệu và message rõ.
- Input enum hiển thị label tiếng Việt duy nhất; value vẫn là mã API.
- Không reset dữ liệu người dùng khi validation lỗi.
- Submit button có loading và disabled state.

## 4. Review record

```markdown
### Page/component:
### Persona:
### Primary task:
### Problems found:
### Decision:
### Accessibility:
### Responsive checks:
### Evidence/screenshot:
```
