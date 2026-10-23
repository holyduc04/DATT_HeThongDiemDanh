# Bộ tài khoản demo gọn cho database local

## Context

Database local từng chứa hơn 1.200 người dùng và dữ liệu chấm công/lương sinh hàng loạt. Việc này làm khó kiểm tra UI theo vai trò và có một tài khoản kế toán trưởng được gán nhầm quyền Executive.

## Decision

- Giữ bảy tài khoản để đại diện sáu vai trò: Admin (`admin@congty.com`), Executive (`ceo@demo.local`), Line Manager (`manager.hn@demo.local`), HR Officer (`nhung.dh@demo.local`), Payroll Officer Maker (`cb.specialist@demo.local`), Payroll Officer Checker (`chief.accountant@demo.local`) và Employee (`employee.hn@demo.local`).
- Tên hiển thị là họ tên tiếng Việt; `users.role`, `user_roles` và permission grant phải thống nhất theo vai trò chuẩn. Maker và Checker là hai tài khoản khác nhau trong cùng vai trò Payroll Officer.
- Database demo mặc định chỉ giữ hồ sơ đăng nhập, grant và cấu hình tham chiếu tối thiểu. Không tự nạp lại dữ liệu chấm công, đơn từ hoặc bảng lương hàng loạt. `scripts/seed_rich_enterprise_data.py` yêu cầu cờ `ALLOW_RICH_DEMO_SEED=1` khi chủ động tạo lại dữ liệu lớn.
- `job_titles.default_role` không phải nguồn phân quyền. Schema V30 còn constraint legacy cho HR/Payroll; xem IL-039 trước khi chỉnh metadata này.

## Impact

Khi tạo lại môi trường demo, đối chiếu đủ sáu vai trò và quyền runtime thay vì dựa vào `users.role` hoặc chức danh. Mật khẩu demo có thể thay đổi, không lưu giá trị cố định ở memory này.
