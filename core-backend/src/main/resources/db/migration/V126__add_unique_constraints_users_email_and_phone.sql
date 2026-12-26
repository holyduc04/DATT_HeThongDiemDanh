-- V126: Bổ sung ràng buộc UNIQUE cho email công vụ và số điện thoại cá nhân trên bảng users
-- Idempotent & làm sạch dữ liệu trùng lặp hiện hữu trước khi tạo UNIQUE INDEX.

-- 1. Chuẩn hóa chuỗi rỗng sang NULL để MySQL UNIQUE cho phép nhiều nhân sự chưa cập nhật SĐT
UPDATE users SET phone_number = NULL WHERE phone_number IS NOT NULL AND TRIM(phone_number) = '';

-- 2. Nếu có SĐT trùng lặp trong dữ liệu cũ, giữ lại bản ghi id nhỏ nhất và đặt NULL cho bản ghi trùng sau
UPDATE users u
JOIN (
    SELECT phone_number, MIN(id) AS keep_id
    FROM users
    WHERE phone_number IS NOT NULL
    GROUP BY phone_number
    HAVING COUNT(*) > 1
) dup ON u.phone_number = dup.phone_number AND u.id > dup.keep_id
SET u.phone_number = NULL;

-- 3. Tạo UNIQUE INDEX cho users.email (nếu chưa có)
SET @has_email_uk := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'users'
      AND COLUMN_NAME = 'email'
      AND NON_UNIQUE = 0
);
SET @sql_email := IF(@has_email_uk = 0,
    'ALTER TABLE users ADD CONSTRAINT uk_users_email UNIQUE (email)',
    'SELECT 1'
);
PREPARE stmt_email FROM @sql_email;
EXECUTE stmt_email;
DEALLOCATE PREPARE stmt_email;

-- 4. Tạo UNIQUE INDEX cho users.phone_number (nếu chưa có)
SET @has_phone_uk := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'users'
      AND COLUMN_NAME = 'phone_number'
      AND NON_UNIQUE = 0
);
SET @sql_phone := IF(@has_phone_uk = 0,
    'ALTER TABLE users ADD CONSTRAINT uk_users_phone_number UNIQUE (phone_number)',
    'SELECT 1'
);
PREPARE stmt_phone FROM @sql_phone;
EXECUTE stmt_phone;
DEALLOCATE PREPARE stmt_phone;
