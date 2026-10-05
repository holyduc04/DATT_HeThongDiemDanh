# Frontend Display Conventions

## Context

Backend trả về enum/mã kỹ thuật để phục vụ xử lý và API contract. Người dùng cuối của frontend cần thấy ngữ nghĩa tiếng Việt nhất quán, không cần biết tên enum.

## Decision

Frontend phải map enum từ Backend sang đúng một nhãn tiếng Việt trước khi render. Mapping dùng chung đặt tại `frontend/src/utils/displayLabels.js`.

## Rules

- Không render trực tiếp giá trị enum như `ROLE_*`, `ACTIVE`, `GPS_OR_IP`, `ON_TIME` hoặc action audit trong UI.
- Không hiển thị song song dạng `ENUM (Tiếng Việt)`, tiếng Anh trong ngoặc, hay nhiều biến thể nhãn cho cùng một enum.
- Giá trị chưa có mapping hiển thị `Chưa xác định`, không fallback về mã kỹ thuật.
- Giá trị enum trong request, filter và điều kiện nghiệp vụ vẫn giữ nguyên mã Backend; chỉ phần hiển thị mới dùng label.
- Nội dung tự do dài có thể dùng ellipsis để giữ bố cục, nhưng phải có tooltip/title hoặc vùng xem đầy đủ. Quy tắc này không áp dụng để rút gọn enum.

## Impact

Các page mới phải tái sử dụng mapping dùng chung và bổ sung mapping trước khi hiển thị enum mới. Khi Backend thêm/sửa enum, frontend phải cập nhật utility và kiểm tra toàn bộ nơi render liên quan.
