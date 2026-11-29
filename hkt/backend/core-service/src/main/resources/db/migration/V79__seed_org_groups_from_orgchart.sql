-- =========================================================================
-- V79: Seed nhóm (teams) + manager theo sơ đồ tổ chức ACT
-- Nguồn: doc/06.2025_ACT Org chart Jun 2025.pptx.pdf
--
-- Phạm vi: CHỈ 2 cấp thấp nhất — các nhóm (node lá) và manager quản lý trực
-- tiếp mỗi nhóm. Bỏ qua các cấp cao hơn (CTO, Head of Intl Technology,
-- Head of International Platform, Head of QA/HR/Finance...).
-- Manager được biểu diễn bằng users (role MANAGER) và gán làm leader của team.
--
-- Ánh xạ (nhóm → manager):
--   Nguyễn Thanh Tùng (05ACT - có sẵn):
--       Sirius, Avenger, Optimus, Web
--   Nguyễn Quang Vinh (06ACT):
--       Minions, Zeus, ATS, DevOps
--   Phạm Xuân Hiếu (86ACT):
--       Titans/Infinity, Galaxy, Hades
--   Sopana Thitipariwat (87ACT):
--       Saviors, Power Ranger, iOS
--   Đoàn Thị Như Mai (151ACT):
--       Eagle and Orbit Project, Equator Project
--   Nguyễn Thị Phượng (78ACT):
--       HR+Admin, C&B, Cleaner
--   Trần Nam Trung (91ACT):
--       Finance Manager
--   Vũ Thị Chúc Quỳnh (92ACT):
--       Mgr Accountant
--
-- Idempotent: chạy lại nhiều lần không nhân bản dữ liệu.
-- =========================================================================

-- -------------------------------------------------------------------------
-- 1. Bổ sung manager chưa có trong hệ thống (theo employee_code)
--    Password mặc định: 123456 (cùng hash seed V1).
-- -------------------------------------------------------------------------
INSERT INTO users
    (id, employee_code, full_name, email, password_hash, role, position_name,
     team_id, joined_date, status, must_change_password, face_enrolled, shift_id)
VALUES
    ('d7000000-0000-0000-0000-000000000001', '06ACT', 'Nguyễn Quang Vinh',
     'vinh.nguyen@act-corp.internal',
     '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm', 'MANAGER',
     'Senior Software Development Manager', NULL, '2023-01-01', 'ACTIVE', FALSE, FALSE,
     'c0000000-0000-0000-0000-000000000001'),
    ('d7000000-0000-0000-0000-000000000002', '86ACT', 'Phạm Xuân Hiếu',
     'hieu.pham@act-corp.internal',
     '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm', 'MANAGER',
     'Senior Software Development Manager', NULL, '2023-01-01', 'ACTIVE', FALSE, FALSE,
     'c0000000-0000-0000-0000-000000000001'),
    ('d7000000-0000-0000-0000-000000000003', '151ACT', 'Đoàn Thị Như Mai',
     'mai.doan@act-corp.internal',
     '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm', 'MANAGER',
     'QA Manager', NULL, '2023-01-01', 'ACTIVE', FALSE, FALSE,
     'c0000000-0000-0000-0000-000000000001'),
    ('d7000000-0000-0000-0000-000000000004', '78ACT', 'Nguyễn Thị Phượng',
     'phuong.nguyen@act-corp.internal',
     '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm', 'MANAGER',
     'Head of HR', NULL, '2023-01-01', 'ACTIVE', FALSE, FALSE,
     'c0000000-0000-0000-0000-000000000001'),
    ('d7000000-0000-0000-0000-000000000005', '87ACT', 'Sopana Thitipariwat',
     'sopana.thitipariwat@act-corp.internal',
     '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm', 'MANAGER',
     'Senior Software Development Leader', NULL, '2023-01-01', 'ACTIVE', FALSE, FALSE,
     'c0000000-0000-0000-0000-000000000001'),
    ('d7000000-0000-0000-0000-000000000006', '91ACT', 'Trần Nam Trung',
     'trung.tran@act-corp.internal',
     '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm', 'MANAGER',
     'Head of Accounting (TMN VN)', NULL, '2023-01-01', 'ACTIVE', FALSE, FALSE,
     'c0000000-0000-0000-0000-000000000001'),
    ('d7000000-0000-0000-0000-000000000007', '92ACT', 'Vũ Thị Chúc Quỳnh',
     'quynh.vu@act-corp.internal',
     '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm', 'MANAGER',
     'Manager of Accounting (Ascend Technology)', NULL, '2023-01-01', 'ACTIVE', FALSE, FALSE,
     'c0000000-0000-0000-0000-000000000001')
ON CONFLICT DO NOTHING;

-- Chuẩn hoá tiêu đề cho manager đã có sẵn (Tùng).
UPDATE users SET position_name = 'Senior Software Development Manager'
WHERE employee_code = '05ACT';

-- Bảo đảm mật khẩu manager mới = "123456" (V1 dùng hash placeholder;
-- cùng hash thật như V3 dùng cho tài khoản seed).
UPDATE users
SET password_hash = '$2y$12$u0TSCzNoCF8AEgSJEV6iNOZEq0Ngcvg72zhBKXarVanAi.IeCzCVm'
WHERE employee_code IN ('06ACT', '86ACT', '151ACT', '78ACT', '87ACT', '91ACT', '92ACT');

-- -------------------------------------------------------------------------
-- 2. Đồng bộ tên nhóm cũ với sơ đồ (Minion → Minions)
-- -------------------------------------------------------------------------
UPDATE teams SET name = 'Minions'
WHERE lower(name) = 'minion'
  AND NOT EXISTS (SELECT 1 FROM teams x WHERE lower(x.name) = 'minions');

-- -------------------------------------------------------------------------
-- 3. Thêm các nhóm còn thiếu (theo tên) và gán manager làm leader.
--    parent_id = NULL vì chỉ seed 2 cấp thấp nhất.
-- -------------------------------------------------------------------------
INSERT INTO teams (id, name, parent_id, leader_id, is_special_approval)
SELECT v.id, v.team_name, NULL, u.id, FALSE
FROM (VALUES
    ('b7000000-0000-0000-0000-000000000001'::uuid, 'Sirius',                 '05ACT'),
    ('b7000000-0000-0000-0000-000000000002'::uuid, 'Avenger',                '05ACT'),
    ('b7000000-0000-0000-0000-000000000003'::uuid, 'Optimus',                '05ACT'),
    ('b7000000-0000-0000-0000-000000000004'::uuid, 'Web',                    '05ACT'),
    ('b7000000-0000-0000-0000-000000000005'::uuid, 'Minions',                '06ACT'),
    ('b7000000-0000-0000-0000-000000000006'::uuid, 'Zeus',                   '06ACT'),
    ('b7000000-0000-0000-0000-000000000007'::uuid, 'ATS',                    '06ACT'),
    ('b7000000-0000-0000-0000-000000000008'::uuid, 'DevOps',                 '06ACT'),
    ('b7000000-0000-0000-0000-000000000009'::uuid, 'Titans/Infinity',        '86ACT'),
    ('b7000000-0000-0000-0000-00000000000a'::uuid, 'Galaxy',                 '86ACT'),
    ('b7000000-0000-0000-0000-00000000000b'::uuid, 'Hades',                  '86ACT'),
    ('b7000000-0000-0000-0000-00000000000c'::uuid, 'Saviors',                '87ACT'),
    ('b7000000-0000-0000-0000-00000000000d'::uuid, 'Power Ranger',           '87ACT'),
    ('b7000000-0000-0000-0000-00000000000e'::uuid, 'iOS',                    '87ACT'),
    ('b7000000-0000-0000-0000-00000000000f'::uuid, 'Eagle and Orbit Project','151ACT'),
    ('b7000000-0000-0000-0000-000000000010'::uuid, 'Equator Project',        '151ACT'),
    ('b7000000-0000-0000-0000-000000000011'::uuid, 'HR+Admin',               '78ACT'),
    ('b7000000-0000-0000-0000-000000000012'::uuid, 'C&B',                    '78ACT'),
    ('b7000000-0000-0000-0000-000000000013'::uuid, 'Cleaner',                '78ACT'),
    ('b7000000-0000-0000-0000-000000000014'::uuid, 'Finance Manager',        '91ACT'),
    ('b7000000-0000-0000-0000-000000000015'::uuid, 'Mgr Accountant',         '92ACT')
) AS v(id, team_name, manager_code)
JOIN users u ON u.employee_code = v.manager_code
WHERE NOT EXISTS (
    SELECT 1 FROM teams t WHERE lower(t.name) = lower(v.team_name)
)
ON CONFLICT (id) DO NOTHING;

-- -------------------------------------------------------------------------
-- 4. Gán leader cho TẤT CẢ nhóm trong sơ đồ (kể cả nhóm đã tồn tại).
-- -------------------------------------------------------------------------
UPDATE teams t
SET leader_id = u.id, parent_id = NULL
FROM (VALUES
    ('Sirius',                 '05ACT'),
    ('Avenger',                '05ACT'),
    ('Optimus',                '05ACT'),
    ('Web',                    '05ACT'),
    ('Minions',                '06ACT'),
    ('Zeus',                   '06ACT'),
    ('ATS',                    '06ACT'),
    ('DevOps',                 '06ACT'),
    ('Titans/Infinity',        '86ACT'),
    ('Galaxy',                 '86ACT'),
    ('Hades',                  '86ACT'),
    ('Saviors',                '87ACT'),
    ('Power Ranger',           '87ACT'),
    ('iOS',                    '87ACT'),
    ('Eagle and Orbit Project','151ACT'),
    ('Equator Project',        '151ACT'),
    ('HR+Admin',               '78ACT'),
    ('C&B',                    '78ACT'),
    ('Cleaner',                '78ACT'),
    ('Finance Manager',        '91ACT'),
    ('Mgr Accountant',         '92ACT')
) AS m(team_name, manager_code)
JOIN users u ON u.employee_code = m.manager_code
WHERE lower(t.name) = lower(m.team_name);

-- -------------------------------------------------------------------------
-- 5. Đưa manager vào nhóm chính của mình (để có nhóm khi chấm công/hồ sơ).
-- -------------------------------------------------------------------------
UPDATE users u
SET team_id = t.id
FROM (VALUES
    ('06ACT',  'Minions'),
    ('86ACT',  'Titans/Infinity'),
    ('87ACT',  'Saviors'),
    ('151ACT', 'Eagle and Orbit Project'),
    ('78ACT',  'HR+Admin'),
    ('91ACT',  'Finance Manager'),
    ('92ACT',  'Mgr Accountant')
) AS m(manager_code, team_name)
JOIN teams t ON lower(t.name) = lower(m.team_name)
WHERE u.employee_code = m.manager_code;
