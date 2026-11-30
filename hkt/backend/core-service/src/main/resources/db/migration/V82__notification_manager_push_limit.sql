-- Hạn mức push riêng cho người có phạm vi quản lý.
--
-- Bối cảnh: `notification.max_push_per_day` là MỘT giá trị chung cho mọi người, nên
-- nhánh "người có phạmvi quản lý nhận hạn mức cao hơn" (mặc định 5 so với 3) không
-- bao giờ chạy — RuleService.getInt trả về giá trị đã cấu hình trong rule.
--
-- Thêm field `manager_max_push_per_day` để HR cấu hình riêng cho sếp, theo đúng
-- nguyên tắc "mọi luật phải có giao diện để cấu hình".
--
-- Phạm vi quản lý suy ra từ CÂY QUẢN LÝ (có cấp dưới trực tiếp hoặc dẫn nhóm),
-- không đọc từ `users.role` — nên HR vừa là trưởng phòng cũng nhận hạn mức này.

UPDATE rules
SET current_value = (current_value::jsonb
                      || jsonb_build_object('manager_max_push_per_day', 5))::text
WHERE rule_key = 'notification'
  AND current_value::jsonb ->> 'manager_max_push_per_day' IS NULL;
