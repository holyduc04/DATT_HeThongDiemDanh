ALTER TABLE policies
    ADD COLUMN document_type VARCHAR(20) NOT NULL DEFAULT 'POLICY' AFTER category;

UPDATE policies
SET document_type = 'ANNOUNCEMENT'
WHERE id = 8 OR LOWER(title) LIKE 'thông báo%';
