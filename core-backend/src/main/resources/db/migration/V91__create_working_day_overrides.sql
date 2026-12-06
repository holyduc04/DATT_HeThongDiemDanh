-- Tạo bảng working_day_overrides lưu các ngày đi làm bù / làm việc Thứ 7 (hoặc ngày nghỉ bù đặc biệt)
-- được HR review và đồng bộ từ Thông báo / Quy chế (source_policy_id -> policies.id ON DELETE CASCADE)
-- hoặc cấu hình thủ công (source_policy_id IS NULL).

CREATE TABLE IF NOT EXISTS working_day_overrides (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    work_date DATE NOT NULL,
    is_working_day TINYINT(1) NOT NULL DEFAULT 1,
    reason VARCHAR(255) NULL,
    source_policy_id BIGINT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_working_day_overrides_date (work_date),
    INDEX idx_working_day_overrides_policy (source_policy_id),
    CONSTRAINT fk_working_day_overrides_policy
        FOREIGN KEY (source_policy_id) REFERENCES policies(id)
        ON DELETE CASCADE
);
