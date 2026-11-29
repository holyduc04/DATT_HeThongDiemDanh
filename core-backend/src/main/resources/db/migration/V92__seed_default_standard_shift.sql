-- Seed ca sáng hành chính chuẩn mặc định (08:00 - 17:00, nghỉ trưa 12:00 - 13:00 = 8 giờ công chuẩn)
-- áp dụng tự động cho mọi nhân viên vào ngày làm việc khi chưa có phân ca riêng.

INSERT INTO shifts (
    shift_code,
    shift_name,
    start_time,
    end_time,
    break_start_time,
    break_end_time,
    break_duration_minutes,
    is_overnight,
    is_split_shift,
    status,
    max_slots
)
SELECT
    'CA_HANH_CHINH',
    'Ca hành chính',
    '08:00:00',
    '17:00:00',
    '12:00:00',
    '13:00:00',
    60,
    0,
    0,
    'ACTIVE',
    0
WHERE NOT EXISTS (
    SELECT 1 FROM shifts WHERE shift_code = 'CA_HANH_CHINH'
);
