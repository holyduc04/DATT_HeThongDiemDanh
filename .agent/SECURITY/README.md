# Security Base

Khung kiểm tra dựa trên [OWASP ASVS](https://owasp.org/www-project-application-security-verification-standard/).

## 1. Authentication

- [ ] Password được hash bằng cơ chế phù hợp; không lưu plaintext.
- [ ] JWT/session có expiry, validation issuer/signature và logout strategy.
- [ ] Reset password token có expiry, one-time use và không lộ qua log.
- [ ] Có rate limit hoặc lockout phù hợp cho login/reset.
- [ ] Không gửi secret qua URL hoặc client bundle.

## 2. Authorization

- [ ] Kiểm tra quyền ở backend, không tin route guard frontend.
- [ ] Quyết định theo permission–scope, không bypass bằng tên role.
- [ ] Tenant context lấy từ membership đã ký trong token; mọi FK nghiệp vụ tenant-aware dùng `(tenant_id, membership_id)`.
- [ ] Kiểm tra object ownership, branch/department scope và SoD theo revision.
- [ ] Endpoint nhạy cảm có audit log an toàn.

## 3. Input/data

- [ ] Validate request server-side.
- [ ] Chống SQL injection, path traversal, SSRF và unsafe file upload.
- [ ] File ảnh có giới hạn MIME/size, tên lưu an toàn, không thực thi.
- [ ] Không log password, JWT, face encoding, raw image hoặc PII không cần thiết.
- [ ] Dữ liệu cá nhân/biometric có retention và access policy.
- [ ] CCCD/MST/BHXH và tài khoản ngân hàng lưu ciphertext kèm key_id; blind index chỉ dùng phát hiện trùng có kiểm soát.
- [ ] Domain event, audit reference và operation receipt không được dùng để authorize hoặc tải tài nguyên hiện hành.

## 4. AI face security

- [ ] Chống spoof/liveness trước khi ghi nhận điểm danh.
- [ ] Đo FAR/FRR và quản lý threshold bằng metadata có audit.
- [ ] Timeout/failure của AI phải fail closed cho điểm danh nhạy cảm.
- [ ] Ảnh/vector truyền giữa backend và AI qua kênh bảo mật.

## 5. Release gate

- [ ] Không có secret trong git.
- [ ] Dependency audit đã chạy.
- [ ] CORS/headers/config production đã kiểm tra.
- [ ] Error response không lộ implementation detail.
- [ ] Security regression test cho endpoint thay đổi.
