-- V9: Chuẩn hóa hash BCrypt của các tài khoản demo để đăng nhập local được.
UPDATE users
SET password = '$2a$10$2x52U4LRFLl.M7m1vXil..HiCrLcLaHk9wRxv1dD3wDSXjf.QcjL6'
WHERE tenant_id = 1 AND id BETWEEN 2 AND 7;
