-- Bỏ các cấu hình luồng duyệt chưa từng có hiệu lực (rà 01/12/2026):
--  · approval_flow.default_steps / allow_withdraw — luồng duyệt đang hard-code 1 cấp trong
--    RequestController.resolveActiveApprover (quản lý trực tiếp → trưởng nhóm → HR);
--    backend không đọc hai field này ở bất kỳ đâu, giữ lại chỉ gây hiểu nhầm cho HR.
--  · rule hr_approval — bước HR bổ sung cho CA/Mobile chưa từng được triển khai;
--    bỏ hẳn khỏi catalog thay vì để một rule không ai đọc.
-- Gỡ cả trong lịch sử phiên bản để rollback về bản cũ không làm sống lại cấu hình chết.

UPDATE rules
SET current_value = (current_value::jsonb - 'default_steps' - 'allow_withdraw')::text,
    updated_at = NOW()
WHERE rule_key = 'approval_flow';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'default_steps' - 'allow_withdraw')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'approval_flow';

DELETE FROM rule_versions
WHERE rule_id IN (SELECT id FROM rules WHERE rule_key = 'hr_approval');

DELETE FROM rules WHERE rule_key = 'hr_approval';
