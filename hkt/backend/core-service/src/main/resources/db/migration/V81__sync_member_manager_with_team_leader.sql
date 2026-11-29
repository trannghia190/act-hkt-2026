-- Bất biến tổ chức: sếp trực tiếp của thành viên = trưởng nhóm của nhóm.
-- Đồng bộ dữ liệu cũ bị lệch do tính năng "đổi sếp" (change-manager) trước đây.
-- Không đụng: người chưa có nhóm, nhóm chưa có trưởng, chính trưởng nhóm, người đã nghỉ.
UPDATE users u
SET manager_id = t.leader_id
FROM teams t
WHERE u.team_id = t.id
  AND t.leader_id IS NOT NULL
  AND u.id <> t.leader_id
  AND u.status <> 'INACTIVE'
  AND u.manager_id IS DISTINCT FROM t.leader_id;

-- Đơn đang chờ: bàn giao cho sếp mới để hiển thị/người duyệt khớp bất biến.
-- (Hộp thư duyệt vẫn tính động theo manager_id; cập nhật decided_by để đồng bộ hiển thị/quyền xem.)
UPDATE requests r
SET decided_by = t.leader_id
FROM users u
JOIN teams t ON u.team_id = t.id
WHERE r.user_id = u.id
  AND r.status = 'PENDING_APPROVAL'
  AND t.leader_id IS NOT NULL
  AND u.id <> t.leader_id
  AND r.decided_by IS DISTINCT FROM t.leader_id;
