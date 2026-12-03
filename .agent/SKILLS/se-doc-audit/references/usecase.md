# Checklist audit Use Case

Mỗi mục có mã (UC-A1…) để trích dẫn trong báo cáo. Ví dụ (nhân sự, chấm công, lương…) chỉ để minh họa; áp dụng theo miền đề tài của người dùng.

## 1. Ranh giới hệ thống và Actor
- **UC-A1 Actor nghiệp vụ:** Actor là vai trò tương tác trực tiếp với phần mềm (Nhân viên, Kế toán lương, Quản trị viên), có phân quyền cụ thể. Không dùng danh từ chung chung.
- **UC-A2 Kế thừa Actor (`--|>`):** Chỉ dùng khi Actor con kế thừa toàn bộ thẩm quyền của Actor cha và có thêm quyền mở rộng (Trưởng phòng kế thừa Nhân viên; Giám đốc kế thừa Trưởng phòng).
- **UC-A3 Không biến Menu/Module thành Use Case:** Khung chữ nhật là ranh giới hệ thống/phân hệ. Không vẽ elip mang tên phân hệ ("Quản lý đơn từ", "Quản lý tiền lương") rồi nối bừa. Mỗi Use Case là một mục tiêu nghiệp vụ hoàn chỉnh (goal-driven).

## 2. Quan hệ `<<include>>` (bắt buộc)
- **UC-B1 Tính tất yếu:** Khi ca A chạy, 100% phải đi qua các bước của ca B thì A mới hoàn thành.
- **UC-B2 Đúng ngữ cảnh:** Dùng để tái sử dụng logic xác thực/tính toán chung giữa nhiều ca (kiểm tra vị trí GPS, xác thực khuôn mặt, kiểm tra quỹ phép, kiểm tra hạn mức, xác thực chữ ký số) và kiểm tra phân quyền/phạm vi dữ liệu (quyền theo Domain).
- **UC-B3 Không include Đăng nhập:** Đăng nhập là tiền điều kiện (precondition), không vẽ include vào các UC nghiệp vụ.

## 3. Quan hệ `<<extend>>` (mở rộng / ngoại lệ)
- **UC-C1 Ca cơ sở độc lập:** Base use case phải là luồng hoàn chỉnh, có nghĩa mà không cần ca mở rộng.
- **UC-C2 Đúng bản chất:**
  - Hành vi tùy chọn: người dùng có thể làm hoặc không (xuất file UNC khi lập lệnh chi; gửi phản hồi khi xem phiếu lương).
  - Ngoại lệ/đường thay thế: chỉ kích hoạt khi thỏa điều kiện phát sinh (yêu cầu tháo phụ kiện khi quét mặt bị che; khôi phục cấu hình mặc định khi tinh chỉnh thông số AI).
- **UC-C3 Không extend cho CRUD:** Không dùng extend để mô tả cây Thêm - Sửa - Xóa gắn vào màn hình cha.

## 4. Đặc tả Use Case (đủ trường)
- **UC-D1** Có: Mã, Tên, Actor, Mô tả, Tiền điều kiện, Hậu điều kiện, Luồng chính, Luồng thay thế, Luồng ngoại lệ (mẫu: `assets/uc-spec-template.md`).
- **UC-D2** Tên UC là động từ + đối tượng ("Đặt hàng"), không phải danh từ chung ("Quản lý").
- **UC-D3** Luồng chính đánh số, mỗi bước là một hành động rõ ràng của actor hoặc hệ thống; không lẫn chi tiết giao diện/cài đặt.
- **UC-D4** Có luồng ngoại lệ cho dữ liệu sai, mất kết nối, không đủ quyền.
