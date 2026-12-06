-- V82: Seed attendance policy document and standardize dynamic calculation metadata
SET NAMES utf8mb4;

-- 1. ĐỒNG BỘ THAM SỐ CẤU HÌNH TÍNH TOÁN VÀO BẢNG SYSTEM_METADATA
INSERT INTO `system_metadata` (`config_group`, `config_key`, `config_name`, `config_value`, `data_type`, `description`, `is_system`)
VALUES
    ('ATTENDANCE_RULES', 'attendance_penalty_per_incident', 'Mức khấu trừ vi phạm đi muộn / về sớm (VNĐ)', '50000', 'NUMBER', 'Số tiền phạt khấu trừ vào kỳ lương cho mỗi lần vi phạm đi muộn hoặc về sớm quá thời gian ân hạn', TRUE),
    ('ATTENDANCE_RULES', 'attendance_grace_period_late_minutes', 'Thời gian ân hạn đi muộn cho phép (phút)', '5', 'NUMBER', 'Số phút nhân viên vào ca trễ mà chưa bị tính là Đi muộn (Mặc định 5 phút)', TRUE),
    ('ATTENDANCE_RULES', 'attendance_standard_work_hours_per_day', 'Số giờ làm việc tiêu chuẩn mỗi ngày (giờ)', '8', 'NUMBER', 'Số giờ làm việc chuẩn mỗi ngày làm căn cứ tính đơn giá lương giờ và OT', TRUE),
    ('PAYROLL_POLICIES', 'payroll_ot_rate_normal', 'Hệ số tăng ca ngày làm việc bình thường', '1.5', 'NUMBER', 'Hệ số nhân lương khi làm thêm giờ vào ngày thường (150% lương giờ)', TRUE)
ON DUPLICATE KEY UPDATE
    `config_name` = VALUES(`config_name`),
    `config_value` = VALUES(`config_value`),
    `data_type` = VALUES(`data_type`),
    `description` = VALUES(`description`);

-- 2. BAN HÀNH VĂN BẢN CHÍNH SÁCH CHÍNH THỨC VÀO BẢNG POLICIES
INSERT INTO `policies` (
    `title`,
    `category`,
    `summary`,
    `content`,
    `visibility`,
    `required_permission_id`,
    `department_id`,
    `effective_from`,
    `effective_to`,
    `is_active`,
    `created_by`,
    `updated_by`
)
SELECT 
    'Quy chế Kiểm soát Thời gian Làm việc, Đi muộn và Làm thêm giờ (OT)',
    'CHẤM CÔNG',
    'Quy định về thời gian làm việc tiêu chuẩn 8 giờ/ngày, thời gian ân hạn 5 phút đầu ca, mức khấu trừ 50.000 VNĐ/lần đi muộn và hệ số tính lương làm thêm giờ (OT).',
    '# QUY CHẾ KIỂM SOÁT THỜI GIAN LÀM VIỆC, ĐI MUỘN VÀ LÀM THÊM GIỜ (OT)\n\n## Điều 1. Mục đích và Phạm vi áp dụng\n1. Quy chế này quy định thời gian làm việc tiêu chuẩn, cơ chế kiểm soát điểm danh và chế độ làm thêm giờ (OT), áp dụng thống nhất cho toàn bộ cán bộ nhân viên trong công ty.\n2. Mọi cán bộ nhân viên có trách nhiệm tuân thủ nghiêm túc thời gian biểu và quy định chấm công nhằm bảo đảm tính kỷ luật và công bằng.\n\n## Điều 2. Thời gian làm việc tiêu chuẩn\n1. Thời gian làm việc tiêu chuẩn được quy định là 08 giờ/ngày (tương đương 48 giờ/tuần hoặc theo phân công ca làm việc được phê duyệt).\n2. Nhân viên có trách nhiệm thực hiện điểm danh khuôn mặt (Check-in/Check-out) đúng giờ vào đầu ca và cuối ca làm việc theo quy định.\n\n## Điều 3. Thời gian ân hạn đầu ca (Grace Period)\n1. Công ty áp dụng thời gian ân hạn vào ca là 05 phút cho mỗi ca làm việc.\n2. Nhân viên thực hiện check-in trong vòng 05 phút kể từ thời điểm ca bắt đầu được hệ thống ghi nhận là ĐÚNG GIỜ và không bị tính là vi phạm.\n\n## Điều 4. Xử lý vi phạm đi muộn và về sớm\n1. Nhân viên check-in sau thời gian ân hạn (từ phút thứ 06 trở đi) bị hệ thống ghi nhận trạng thái ĐI MUỘN.\n2. Mỗi lần vi phạm đi muộn hoặc về sớm không có lý do chính đáng được phê duyệt sẽ áp dụng mức khấu trừ chế tài là 50.000 VNĐ / lần vi phạm vào kỳ lương tương ứng.\n3. Trường hợp có lý do khách quan (tai nạn, sự cố kỹ thuật, công tác đột xuất), nhân viên phải làm đơn giải trình công trong vòng 48 giờ để Quản lý xem xét.\n\n## Điều 5. Chế độ làm thêm giờ (Overtime - OT)\n1. Thời gian làm thêm giờ chỉ được tính lương khi có đơn đăng ký làm thêm giờ được Quản lý trực tiếp phê duyệt trước ca làm việc.\n2. Tiền lương làm thêm giờ vào ngày làm việc bình thường được tính bằng 150% (hệ số 1.5) đơn giá lương giờ tiêu chuẩn.\n3. Tiền lương làm thêm giờ vào ngày nghỉ hàng tuần (Chủ nhật) được tính bằng 200% (hệ số 2.0).\n4. Tiền lương làm thêm giờ vào các ngày Lễ, Tết có hưởng lương được tính bằng 300% (hệ số 3.0).\n\n## Điều 6. Hiệu lực thi hành\nQuy chế này có hiệu lực kể từ ngày ban hành và được phổ biến công khai đến toàn thể cán bộ nhân viên trong hệ thống.',
    'PUBLIC',
    NULL,
    NULL,
    '2026-01-01',
    NULL,
    1,
    u.id,
    u.id
FROM `users` u
WHERE (u.email = 'admin@congty.com' OR u.role = 'ROLE_ADMIN')
  AND NOT EXISTS (
    SELECT 1 FROM `policies` WHERE `title` = 'Quy chế Kiểm soát Thời gian Làm việc, Đi muộn và Làm thêm giờ (OT)'
  )
ORDER BY u.id ASC
LIMIT 1;
