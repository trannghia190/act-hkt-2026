-- V75 — Định danh thiết bị bằng device key ngẫu nhiên + fingerprint phần cứng.
--
-- Trước đây `devices.device_fingerprint` chứa hash của UA + màn hình + timezone:
-- hai máy cùng model/màn hình ra cùng mã → chặn nhầm người khác; Chrome update
-- lại đổi mã → phải đăng ký lại. Từ bản này cột giữ **device key** ngẫu nhiên
-- (sinh một lần, lưu ở client) — ổn định và gần như không thể trùng.
--
-- `hardware_fingerprint` là chữ ký cấu hình phần cứng (không phụ thuộc trình
-- duyệt) chỉ dùng để phát hiện "đổi máy / xoá storage" khi đăng ký và bật cờ
-- cho HR — KHÔNG dùng để chặn chấm công.
ALTER TABLE devices ADD COLUMN IF NOT EXISTS hardware_fingerprint VARCHAR(255);
ALTER TABLE devices ADD COLUMN IF NOT EXISTS hardware_mismatch_at TIMESTAMP;
