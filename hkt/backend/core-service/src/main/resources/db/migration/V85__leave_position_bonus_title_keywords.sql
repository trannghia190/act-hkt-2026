-- Phép chức vụ tính theo CHỨC DANH (position_name) thay vì cây quản lý:
-- cây quản lý chỉ quyết định quyền duyệt/menu, còn phúc lợi đi theo chức danh.
-- Thêm danh sách từ khoá nhận diện chức danh quản lý để HR chỉnh ở màn Bộ quy tắc.
-- "lead" cố ý không có trong danh sách: "Team Lead" chỉ là nhãn tổ chức.
UPDATE rules
SET current_value = current_value::jsonb || jsonb_build_object(
        'manager_title_keywords',
        '["manager","leader","head","trưởng","giám đốc","director","chief"]'::jsonb)
WHERE rule_key = 'leave_position_bonus'
  AND NOT (current_value::jsonb ? 'manager_title_keywords');
