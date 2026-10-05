# Backend Engineering Base

## 1. Mục tiêu

Backend chịu trách nhiệm xác thực, phân quyền, nghiệp vụ chấm công, nghỉ phép, lịch làm, payroll, metadata và điều phối AI face service.

## 2. Quy ước module

```text
controller  -> nhận request, validate input, trả response
service     -> nghiệp vụ và transaction
repository  -> truy cập dữ liệu
model       -> entity/domain
dto         -> request/response boundary
config      -> security, CORS, database, external clients
exception   -> lỗi domain và handler thống nhất
```

- Controller không chứa nghiệp vụ dài.
- Service không trả entity trực tiếp nếu response có DTO.
- Repository không được gọi từ controller.
- Transaction đặt ở service boundary.
- Mọi thay đổi API phải cập nhật source backend rồi regenerate OpenAPI.

## 3. Checklist triển khai

- [ ] Xác định module và ownership.
- [ ] Đọc OpenAPI trước khi sửa integration frontend.
- [ ] Tạo DTO cho request/response nếu contract thay đổi.
- [ ] Validate input và quyền truy cập ở boundary.
- [ ] Xử lý transaction, null, concurrency và idempotency.
- [ ] Viết test service/controller cho case thành công và lỗi.
- [ ] Kiểm tra migration/schema nếu thay đổi dữ liệu.
- [ ] Cập nhật OpenAPI generated, changelog và tài liệu kiến trúc.

## 4. Quy tắc lỗi

- Không trả stack trace hoặc secret cho client.
- Dùng message tiếng Việt ở UI-facing error; giữ error code ổn định cho frontend.
- Lỗi validation, authentication, authorization, not-found và conflict phải phân biệt được.
- Log có correlation/request id nếu có; không log password, token, face encoding hoặc ảnh khuôn mặt.

## 5. Face service

- Face service là external boundary; luôn có timeout, retry có giới hạn và fallback rõ ràng.
- Không coi “không kết nối AI” là “xác minh thành công”.
- Ghi nhận kết quả liveness/face match theo mã kết quả chuẩn, không suy diễn từ message tự do.
