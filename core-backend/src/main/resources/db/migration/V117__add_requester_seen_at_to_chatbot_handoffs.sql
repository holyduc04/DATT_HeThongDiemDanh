-- Bổ sung mốc thời gian người gửi đã xem kết quả xử lý yêu cầu hỗ trợ (để catch-up khi offline)

ALTER TABLE chatbot_handoffs
    ADD COLUMN requester_seen_at DATETIME NULL AFTER resolved_at;

CREATE INDEX idx_chatbot_handoffs_requester_unseen
    ON chatbot_handoffs (requester_id, status, requester_seen_at);
