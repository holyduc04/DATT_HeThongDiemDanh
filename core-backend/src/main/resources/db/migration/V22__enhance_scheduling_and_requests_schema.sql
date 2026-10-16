-- ==============================================================================
-- Flyway Migration V22: Enhance Scheduling & Approval Decisions Schema
-- ==============================================================================

-- 1. Bổ sung các trường đổi ca 2 người (Peer-to-Peer Shift Swap)
ALTER TABLE shift_change_requests 
    ADD COLUMN target_user_id BIGINT NULL AFTER user_id,
    ADD COLUMN target_schedule_id BIGINT NULL AFTER requested_shift_id,
    ADD COLUMN peer_accepted BOOLEAN NOT NULL DEFAULT FALSE AFTER status,
    ADD COLUMN peer_accepted_at TIMESTAMP NULL AFTER peer_accepted;

-- 2. Bảng Lưu Vết Quyết Định Phê Duyệt (Approval Decisions)
-- Lưu vết người duyệt thực tế và nguồn ủy quyền cho mọi quy trình duyệt đơn
CREATE TABLE IF NOT EXISTS approval_decisions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    request_type VARCHAR(32) NOT NULL, -- LEAVE, ATTENDANCE_CORRECTION, SHIFT_SWAP
    request_id BIGINT NOT NULL,
    approver_id BIGINT NOT NULL,
    decision VARCHAR(24) NOT NULL, -- APPROVED, REJECTED
    delegated_from_user_id BIGINT NULL,
    reason TEXT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_approval_decision_req (tenant_id, request_type, request_id),
    INDEX idx_approval_decision_approver (tenant_id, approver_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
