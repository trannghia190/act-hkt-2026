-- Nâng hạn mức push cho sếp — bản nới điều kiện so với V83.
--
-- V83 dùng điều kiện `created_at = updated_at` để chỉ nâng dòng "chưa từng được
-- chỉnh tay". Nhưng `updated_at` cũng bị đụng mỗi khi lưu BẤT KỲ field nào khác
-- (giờ yên lặng, kênh thông báo...) → hầu hết dòng của sếp bị bỏ sót.
--
-- Cách xác định đúng: giá trị 3 là MẶC ĐỊNH CŨ duy nhất (rule `notification` trước
-- đây chỉ có một giá trị chung = 3 cho mọi người). Giá trị khác (vd 100) là người
-- dùng đã chủ động chọn → giữ nguyên.
--
-- Vì vậy: nâng 3 → 5 cho người có phạm vi quản lý (có cấp dưới trực tiếp hoặc
-- dẫn nhóm), bất kể dòng đó đã từng được lưu field khác hay chưa.

UPDATE notification_preferences p
SET max_push_per_day = 5
WHERE p.max_push_per_day = 3
  AND (
    EXISTS (SELECT 1 FROM users s WHERE s.manager_id = p.user_id)
    OR EXISTS (SELECT 1 FROM teams t WHERE t.leader_id = p.user_id)
  );
