# Frontend Engineering Base

## 1. Kiến trúc

- React component page nằm trong `frontend/src/pages`.
- API client nằm trong `frontend/src/api`.
- Layout dùng chung nằm trong `frontend/src/components/layout`.
- Auth state nằm trong `frontend/src/context`.
- Mapping hiển thị enum dùng `frontend/src/utils/displayLabels.js`.

## 2. Quy tắc hiển thị

- Enum Backend chỉ được hiển thị qua mapping tiếng Việt dùng chung.
- Không render `ROLE_*`, `ACTIVE`, `GPS_OR_IP`, `ON_TIME` hoặc mã kỹ thuật khác.
- Không dùng dạng `ENUM (Nhãn)` hoặc ghép tiếng Anh trong ngoặc.
- Enum chưa map hiển thị `Chưa xác định`, không hiển thị raw value.
- Text tự do dài được ellipsis khi cần, nhưng phải có `title`, tooltip hoặc vùng xem đầy đủ.
- Với entity có cả `code/id` và `name`, mọi danh sách, select, tiêu đề, breadcrumb, badge và chi tiết dành cho người dùng phải hiển thị **tên**; không dùng dạng `code - name`, `name (code)` hoặc hiển thị mã cạnh tên.
- `code/id` chỉ được giữ ở `value`, request/API, điều kiện/filter kỹ thuật và form cấu hình bắt buộc nhập mã; không render trong thông tin nhân sự, chi nhánh, phòng ban, ca, đơn từ, payroll hoặc audit summary.

## 3. UI/UX checklist

- [ ] Trạng thái có nhãn chữ, không chỉ dùng màu/chấm màu.
- [ ] Nút/icon có accessible name và target đủ lớn.
- [ ] Form có label, hint, validation và thông báo lỗi rõ.
- [ ] Loading/empty/error state được thiết kế riêng.
- [ ] Bảng có responsive overflow hợp lý, không cắt mất dữ liệu quan trọng.
- [ ] Không dùng emoji làm icon cấu trúc.
- [ ] Kiểm tra desktop, mobile hẹp và keyboard focus.

## 4. Data flow

```text
Page -> api client -> axiosClient -> Backend OpenAPI contract
Page <- normalized response <- api client
Page -> displayLabels -> Vietnamese UI label
```

Không gọi API trực tiếp từ component nếu có API module tương ứng. Không đọc backend source để tự đoán contract khi `openapi.yaml/json` đã tồn tại.

## 5. Kiểm tra trước bàn giao

```powershell
Set-Location frontend
npm run lint
npm run build
```
