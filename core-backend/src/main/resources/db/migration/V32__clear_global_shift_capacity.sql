-- Mẫu ca là khung giờ dùng chung; hạn mức nhân sự không áp dụng trên toàn doanh nghiệp.
-- Dữ liệu định biên cũ chỉ dùng cho quota toàn cục nên đưa về không giới hạn.
UPDATE `shifts` SET `max_slots` = 0 WHERE `max_slots` <> 0;
