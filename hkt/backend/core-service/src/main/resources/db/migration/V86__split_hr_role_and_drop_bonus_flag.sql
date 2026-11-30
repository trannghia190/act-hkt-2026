-- Tách role nhân sự thành 2 mức và bỏ cờ phép chức vụ thủ công.
--
-- 1) HR_ADMIN cũ gộp 2 nhóm người khác nhau: trưởng/phó phòng nhân sự (quản lý con
--    người, hưởng phép chức vụ) và nhân viên nghiệp vụ nhân sự. Nay role quyết định
--    phép chức vụ nên phải tách: HR (nghiệp vụ) / HR_MANAGER (trưởng/phó phòng).
--    Người đang giữ HR_ADMIN trên thực tế đều thuộc nhóm quản lý phòng nhân sự
--    (chức danh "Trưởng/Phó phòng Nhân sự") → chuyển sang HR_MANAGER. Nếu HR muốn
--    xếp lại thành HR thì sửa trong Hồ sơ nhân viên.
UPDATE users SET role = 'HR_MANAGER' WHERE role = 'HR_ADMIN';

-- 2) Bỏ danh sách từ khoá dò chức danh: phép chức vụ giờ tính theo role.
UPDATE rules
SET current_value = (current_value::jsonb - 'manager_title_keywords')::text
WHERE rule_key = 'leave_position_bonus';

-- 3) Rule tự duyệt có thể còn ghi role cũ — quy về HR_MANAGER để giữ nguyên quyền.
UPDATE rules
SET current_value = replace(current_value, 'HR_ADMIN', 'HR_MANAGER')
WHERE current_value LIKE '%HR_ADMIN%';
