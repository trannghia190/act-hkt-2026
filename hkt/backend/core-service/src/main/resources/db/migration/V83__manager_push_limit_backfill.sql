-- Nâng hạn mức push cho sếp đã có sẵn hồ sơ cấu hình từ trước.
--
-- Bối cảnh: trước đây `notification.max_push_per_day` là MỘT giá trị chung cho mọi
-- người, nên khi hồ sơ cấu hình thông báo được tạo, mọi sếp đều nhận giá trị 3.
-- Nay đã tách `manager_max_push_per_day` (mặc định 5) cho người có phạm vi quản lý
-- (suy ra từ cây quản lý — xem ManagerScopeService).
--
-- CHỈ nâng dòng CHƯA TỪNG được người dùng chỉnh tay: created_at = updated_at.
-- Dòng đã có updated_at khác created_at là người dùng đã chủ động chọn giá trị
-- riêng → giữ nguyên, không ghi đè lựa chọn của họ.

UPDATE notification_preferences p
SET max_push_per_day = 5
WHERE p.max_push_per_day = 3
  AND p.created_at = p.updated_at
  AND (
    EXISTS (SELECT 1 FROM users s WHERE s.manager_id = p.user_id)
    OR EXISTS (SELECT 1 FROM teams t WHERE t.leader_id = p.user_id)
  );
