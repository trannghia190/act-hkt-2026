-- Chỉnh dữ liệu cho các môi trường đã chạy bản V86 đầu tiên (map toàn bộ
-- HR_ADMIN → HR_MANAGER). Bản V86 hiện tại đã phân loại theo cấp dưới/trưởng
-- nhóm; migration này đưa các môi trường đã chạy bản cũ về cùng kết quả.
--
-- Chỉ hạ người không quản lý ai: không có cấp dưới trực tiếp và không là
-- trưởng nhóm. Ở giai đoạn chuyển đổi, HR_MANAGER chỉ được sinh ra từ V86 nên
-- không đụng tới người được HR gán HR_MANAGER sau này.
UPDATE users u
SET role = 'HR'
WHERE u.role = 'HR_MANAGER'
  AND NOT EXISTS (SELECT 1 FROM users s WHERE s.manager_id = u.id)
  AND NOT EXISTS (SELECT 1 FROM teams t WHERE t.leader_id = u.id);
