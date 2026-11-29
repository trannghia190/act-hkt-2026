-- V77 — Thiết bị đã duyệt không còn thời hạn: chỉ máy chưa được duyệt mới bị chặn
-- chấm công. Máy ngừng dùng thì nhân viên/HR xoá khỏi danh sách; xoá là mất hiệu lực
-- tức thì. Vì vậy bỏ hai cột hạn dùng của thiết bị.
ALTER TABLE devices DROP COLUMN IF EXISTS expires_at;
ALTER TABLE devices DROP COLUMN IF EXISTS grant_days;
