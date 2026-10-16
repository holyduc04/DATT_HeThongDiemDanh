-- ============================================================================
-- V14: BỔ SUNG ĐỊNH BIÊN CA LÀM VIỆC (MAX_SLOTS) VÀ BẢO VỆ CHỊU TẢI CAO
-- ============================================================================

SET NAMES utf8mb4;

-- Thêm trường max_slots vào bảng shifts (0: Không giới hạn định biên)
ALTER TABLE `shifts` 
ADD `max_slots` INT NOT NULL DEFAULT 0 COMMENT 'Số lượng nhân sự tối đa cho phép đăng ký ca (0: không giới hạn)';
