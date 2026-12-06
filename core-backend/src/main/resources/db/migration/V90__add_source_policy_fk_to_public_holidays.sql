-- V90: Liên kết tùy chọn (nullable FK) từ bảng public_holidays về văn bản Thông báo nghỉ lễ trong bảng policies.
-- Ngày lễ nhập tay bởi Admin/BGĐ giữ source_policy_id = NULL; ngày lễ sinh từ Thông báo HR gắn source_policy_id = policies.id.

ALTER TABLE public_holidays
    ADD COLUMN source_policy_id BIGINT NULL AFTER status,
    ADD INDEX idx_public_holidays_source_policy (source_policy_id),
    ADD CONSTRAINT fk_public_holidays_source_policy
        FOREIGN KEY (source_policy_id) REFERENCES policies(id)
        ON DELETE CASCADE;
