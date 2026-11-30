-- Tách role nhân sự thành 2 mức và bỏ cờ phép chức vụ thủ công.
--
-- 1) HR_ADMIN cũ gộp 2 nhóm người khác nhau: trưởng/phó phòng nhân sự (quản lý con
--    người, hưởng phép chức vụ) và nhân viên nghiệp vụ nhân sự. Nay role quyết định
--    phép chức vụ nên phải tách: HR (nghiệp vụ) / HR_MANAGER (trưởng/phó phòng).
--    HR_ADMIN cũ là QUYỀN TRUY CẬP, không phải chức danh: có người là trưởng phòng
--    nhưng cũng có nhân viên nghiệp vụ từng được cấp quyền này. Vì role mới quyết
--    định phép chức vụ, chỉ nâng HR_MANAGER khi có bằng chứng quản lý con người:
--    có cấp dưới trực tiếp hoặc đang là trưởng nhóm. Còn lại về HR để không cộng
--    phép chức vụ oan; HR có thể nâng thủ công trong Hồ sơ nhân viên nếu cần.
UPDATE users u
SET role = CASE
        WHEN EXISTS (SELECT 1 FROM users s WHERE s.manager_id = u.id)
          OR EXISTS (SELECT 1 FROM teams t WHERE t.leader_id = u.id)
        THEN 'HR_MANAGER'
        ELSE 'HR'
    END
WHERE u.role = 'HR_ADMIN';

-- 2) Bỏ danh sách từ khoá dò chức danh: phép chức vụ giờ tính theo role.
UPDATE rules
SET current_value = (current_value::jsonb - 'manager_title_keywords')::text
WHERE rule_key = 'leave_position_bonus';

-- 3) Rule tự duyệt có thể còn ghi role cũ — quy về HR_MANAGER để giữ nguyên quyền.
UPDATE rules
SET current_value = replace(current_value, 'HR_ADMIN', 'HR_MANAGER')
WHERE current_value LIKE '%HR_ADMIN%';
