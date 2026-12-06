# Quy tắc làm việc và review

## Thực hiện task

- Mỗi thay đổi phải bám yêu cầu, giữ các thay đổi sẵn có và có kiểm tra phù hợp rủi ro.
- Phân biệt chẩn đoán với sửa lỗi: nếu người dùng chỉ yêu cầu tìm nguyên nhân, báo bằng chứng và chưa sửa.
- API integration dựa trên OpenAPI hiện hành. Trước khi sinh lại contract, tìm script cấu hình generator để biết file output; không sửa file generated bằng tay.
- Backend chịu trách nhiệm authorization. Kiểm tra tenant, membership, scope, ownership và SoD tại server boundary.
- Thay đổi role/permission/route/menu phải đối chiếu map role, grant hiệu lực, route, action, API và phạm vi dữ liệu.
- Lỗi mạng/model không được diễn giải thành thành công nghiệp vụ hoặc dữ kiện đã xác minh.

## Review

Khi task là review độc lập, reviewer tự kiểm tra thay đổi và bằng chứng thực thi; không chỉ dựa vào test do người viết thay đổi cung cấp. Với review thay đổi logic quan trọng, kiểm tra cả luồng chuẩn lẫn tình huống đối kháng phù hợp: input thiếu/sai, dữ liệu gây nhiễu, quyền vượt scope, null/blank, concurrency và giữ nguyên trạng thái khi thiếu dữ liệu. Ghi lệnh/kết quả thật; không tuyên bố PASS nếu chưa chạy.

## Giao diện

- Enum backend hiển thị qua `frontend/src/utils/displayLabels.js`; label duy nhất bằng tiếng Việt, giá trị chưa map là `Chưa xác định`.
- Entity có mã và tên hiển thị tên; không ghép mã cạnh tên ngoài input kỹ thuật được yêu cầu.
- Nội dung tự do dài có cách xem đầy đủ; enum không được ellipsis.
- Role UI dùng `frontend/src/config/roleUiMap.tsx` và layout chung; chỉ route có permission grant hiệu lực mới khả dụng.

## An toàn dữ liệu

Không ghi secret, token, password, dữ liệu khuôn mặt hoặc PII thật vào repository/log. Không nới phạm vi dữ liệu cá nhân để giải quyết lỗi hiển thị danh bạ công khai.
