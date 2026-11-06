# Project memory

Memory là nơi lưu tri thức có giá trị cho task tương lai. Changelog ghi lịch sử thay đổi; issue log ghi lỗi, nguyên nhân và phòng ngừa. Không dùng memory làm nhật ký công việc.

## Chọn memory cần đọc

Bắt đầu từ [danh mục memory](README.md), tìm theo chủ đề/module. Đọc file liên quan trực tiếp; không cần đọc toàn thư mục.

## Khi nào cập nhật

Cập nhật khi có quyết định kiến trúc, quy tắc nghiệp vụ, convention, ranh giới bảo mật, constraint hoặc workaround lâu dài mà chưa được ghi ở nguồn chuẩn khác. Nếu thông tin đã có, sửa đúng file hiện tại. Không tạo bản sao cho một task hay một lần triển khai.

## Cách viết

Dùng tiêu đề mô tả chủ đề và các phần phù hợp:

- **Context:** vấn đề hoặc ranh giới liên quan.
- **Decision/Rule:** điều đã chốt và cách áp dụng.
- **Reason:** lý do/đánh đổi nếu không hiển nhiên.
- **Impact:** module, consumer hoặc công việc tương lai bị ảnh hưởng.
- **Status/Source:** chỉ khi quyết định còn đề xuất, có thể thay đổi, hoặc cần trỏ tới nguồn chuẩn.

Viết ngắn, cụ thể, không lưu giả thuyết như sự thật. Bỏ lịch sử commit, output test, tiến độ tạm thời và nội dung đã nằm trong changelog/issue log.

## Sửa, gộp và xóa

1. Tìm tiêu đề và tham chiếu tới file trong repository.
2. So nội dung với code/config và các tài liệu có thẩm quyền.
3. Gộp phần còn hiệu lực vào memory chuẩn của cùng miền; sửa mục lục và liên kết.
4. Xóa file trùng/lỗi thời khi không còn nội dung độc lập cần giữ. Không xóa dữ kiện nghiệp vụ đang áp dụng chỉ vì tài liệu cũ hoặc dài.
5. Ghi việc thêm/sửa/xóa vào root `CHANGELOG.md`; không sửa các entry lịch sử.

## Danh mục

Mỗi file dưới đây là tri thức theo miền; mở file khi task chạm chủ đề đó:

- API/error: `api-response-and-error-codes.md`
- Backend enum: `backend-enum-convention.md`
- Browser test: `browser-testing.md`
- Chatbot: `chatbot-compositional-condition-engine.md`
- Compensation/payroll: `compensation-policy.md`, `payroll-disbursement-retry.md`, `overtime-interval.md`
- Demo/runtime/storage: `demo-data-baseline.md`, `docker-local-runtime.md`, `minio-object-storage-architecture.md`
- Face verification: `face-verification-policy.md`
- Frontend: `frontend-display-conventions.md`
- Idempotency/architecture: `idempotency-key-architecture.md`, `modular-package-architecture.md`
- Issue Loop: `.agent/ISSUE_LOOP/README.md` và `.agent/ISSUE_LOOP/issue-log.md`
- Leave/approval: `leave-cancellation.md`, `pending-approval-read-projection.md`
- Permissions/organization/tenant: `permission-grant-runtime.md`, `single-organization-unit-scope.md`, `tenant-data-scope.md`, `tenant-membership-migration.md`
- Repository publishing: `repository-publishing.md`

Danh mục chỉ định tuyến. Nếu file không còn tồn tại, sửa liên kết; không tạo lại file thay cho việc kiểm tra nội dung.
