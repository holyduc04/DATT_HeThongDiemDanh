-- Cho phep tinh luong cac ky truoc khi quy dinh phu cap vai tro co hieu luc (allowance = 0, ghi chu Khong ap dung)
ALTER TABLE payroll_line_segments
    MODIFY COLUMN allowance_rule_id BIGINT NULL;

ALTER TABLE payroll_lines
    ADD COLUMN allowance_note VARCHAR(255) NULL AFTER allowance_rule_id;
