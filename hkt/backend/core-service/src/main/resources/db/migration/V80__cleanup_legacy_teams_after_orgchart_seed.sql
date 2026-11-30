-- =========================================================================
-- V80: Dọn các nhóm cũ KHÔNG có trong sơ đồ tổ chức, sau khi V79 đã seed
-- 21 nhóm theo doc/06.2025_ACT Org chart Jun 2025.pptx.pdf.
--
-- Hợp nhất rồi xoá: BO, CA, Mobile, Sirius Core, Sirius Backend Architecture,
-- Sirius UI/UX Team.
--   Sirius Core / Sirius Backend Architecture → Sirius
--   Sirius UI/UX Team                          → Web
--   Mobile                                     → Saviors
--   BO / CA                                    → chưa phân nhóm (NULL)
-- Đồng thời gỡ CA/Mobile khỏi rule duyệt đặc biệt (hr_approval).
--
-- Idempotent: chạy lại không lỗi (các UPDATE/DELETE đã áp dụng thì no-op).
-- =========================================================================

-- 1. Chuyển thành viên (mọi trạng thái) về nhóm đích trong sơ đồ.
UPDATE users
SET team_id = (SELECT id FROM teams WHERE lower(name) = 'sirius' LIMIT 1)
WHERE team_id IN (
    SELECT id FROM teams WHERE lower(name) IN ('sirius core', 'sirius backend architecture')
);

UPDATE users
SET team_id = (SELECT id FROM teams WHERE lower(name) = 'web' LIMIT 1)
WHERE team_id IN (
    SELECT id FROM teams WHERE lower(name) = 'sirius ui/ux team'
);

UPDATE users
SET team_id = (SELECT id FROM teams WHERE lower(name) = 'saviors' LIMIT 1)
WHERE team_id IN (
    SELECT id FROM teams WHERE lower(name) = 'mobile'
);

UPDATE users
SET team_id = NULL
WHERE team_id IN (
    SELECT id FROM teams WHERE lower(name) IN ('bo', 'ca')
);

-- 2. Bỏ liên kết cha (FK tự tham chiếu) trước khi xoá.
UPDATE teams
SET parent_id = NULL
WHERE lower(name) IN ('bo', 'ca', 'mobile', 'sirius core',
                      'sirius backend architecture', 'sirius ui/ux team');

-- 3. Chốt an toàn: mọi user còn trỏ tới nhóm sắp xoá → bỏ trống nhóm.
UPDATE users
SET team_id = NULL
WHERE team_id IN (
    SELECT id FROM teams WHERE lower(name) IN ('bo', 'ca', 'mobile', 'sirius core',
                                               'sirius backend architecture', 'sirius ui/ux team')
);

-- 4. Xoá các nhóm cũ.
DELETE FROM teams
WHERE lower(name) IN ('bo', 'ca', 'mobile', 'sirius core',
                      'sirius backend architecture', 'sirius ui/ux team');

-- 5. Gỡ CA/Mobile khỏi rule "Nhóm có bước HR duyệt thêm".
UPDATE rules
SET current_value = '{"teams":[],"request_types":["LATE_EARLY","ADJUST","WFH"]}'
WHERE rule_key = 'hr_approval';
