# API Contract Base

## 1. Source of truth

`core-backend/openapi.yaml` và `core-backend/openapi.json` là contract chính thức.

- Không sửa trực tiếp file generated.
- Thay đổi API: sửa backend source -> chạy generator -> kiểm tra diff OpenAPI -> cập nhật client/docs.
- Frontend chỉ tích hợp theo path, method, schema, enum và response trong OpenAPI.

## 2. Contract checklist

- [ ] Method/path có rõ ràng.
- [ ] Request body/query/path parameter có schema và validation.
- [ ] Response success/error có status code và schema.
- [ ] Enum được liệt kê đầy đủ.
- [ ] Authentication/authorization requirement được mô tả.
- [ ] Pagination, sorting, filtering có quy ước thống nhất.
- [ ] Date/time dùng format rõ ràng và timezone đã thống nhất.

## 3. Quy ước response

- Response thành công không trộn object nghiệp vụ với message tùy tiện.
- Error response phải có mã ổn định và message an toàn.
- Không trả password, token nội bộ, face encoding hoặc secret.
- Tên field trong JSON giữ nhất quán camelCase theo contract hiện hành.

## 4. Enum policy

- Backend giữ enum kỹ thuật.
- Frontend map enum sang tiếng Việt tại display layer.
- Không đổi enum chỉ để phục vụ text UI.
- Khi thêm enum phải cập nhật OpenAPI, mapping frontend, test và changelog.

## 5. API change record

```markdown
### [YYYY-MM-DD] Tên thay đổi
- Endpoint:
- Breaking change: Có/Không
- Request:
- Response:
- Migration:
- Consumer affected:
- Rollback:
```
