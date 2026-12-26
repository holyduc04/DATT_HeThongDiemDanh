-- Bo sung moc thoi gian updated_at cho user_shift_schedules de phan giai LIFO (Last-Write-Wins)
-- giua phan ca thu cong va ngoai le lich (calendar_exceptions):
-- + Ca tu dong sinh mac dinh: updated_at = NULL (nam duoi cac thong bao/ngoai le ban hanh sau)
-- + Phan ca thu cong / doi ca: updated_at = NOW() (de len ngoai le nghi neu duoc phan sau ngoai le)
ALTER TABLE user_shift_schedules
    ADD COLUMN updated_at TIMESTAMP NULL DEFAULT NULL AFTER assigned_by;
