# Checklist audit Sequence Diagram

Kiểm tra ở cả hai mức: **phân tích (Analysis)** và **thiết kế (Design)**. Hỏi người dùng đang ở mức nào nếu chưa rõ.

## 1. Cấu trúc 3 lớp (Boundary - Control - Entity / MVC)
- **SD-A1 Đúng chiều gọi:** Actor → Boundary (View/UI/Controller API) → Control (Service/Handler) → Entity (Model/Database).
- **SD-A2 Không gọi tắt (anti-pattern):**
  - Actor không tương tác trực tiếp với Control hoặc Entity.
  - Boundary không gọi thẳng Database/Entity; bắt buộc qua Control/Service.
  - Entity chỉ chứa dữ liệu, không chủ động gọi ngược lên Boundary.

## 2. Lifeline và thông điệp
- **SD-B1 Tên phương thức thực tế:** Sync message ghi tên hàm kèm tham số (`verifyFace(image, employeeId)`, `calculateNetSalary(month, year)`), không ghi văn xuôi chung chung. (Ngoại lệ: message từ Actor sang Boundary có thể ghi hành động của người dùng.)
- **SD-B2 Thông điệp trả về:** Mũi tên nét đứt (`-->`), ghi rõ giá trị trả về (`return boolean`, `return List<AttendanceRecord>`, `return TokenDTO`).
- **SD-B3 Combined fragment đúng ngữ pháp:**
  - `alt`: rẽ nhánh IF/ELSE (hợp lệ thì lưu và trả thành công; không hợp lệ thì ném lỗi, hiển thị thông báo).
  - `opt`: hành vi tùy chọn, khớp chính xác với quan hệ `<<extend>>` ở Use Case.
  - `loop`: duyệt danh sách nhiều phần tử (duyệt chấm công từng nhân viên để tính lương).
- **SD-B4** Mỗi sequence ghi rõ mã UC tương ứng; không có lifeline "mồ côi" (có mặt nhưng không gửi/nhận gì).

## Tự động hóa
SD-A1/A2 cần đọc hiểu nghiệp vụ nên làm thủ công. SD-B1, SD-B2 và phần khớp tên lifeline/method với class diagram có thể chạy bằng `scripts/check_consistency.py` khi tài liệu viết bằng Mermaid.
