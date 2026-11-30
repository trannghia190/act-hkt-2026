-- V78 — Thiết bị không còn thời hạn nên bỏ 2 khoá cấu hình liên quan khỏi rule
-- share_account (không còn code nào đọc; giữ lại chỉ gây hiểu nhầm trên màn hình C10).
UPDATE rules
SET current_value = (current_value::jsonb - 'device_grant_days' - 'device_expiry_days')::text,
    updated_at = NOW()
WHERE rule_key = 'share_account'
  AND current_value::jsonb ?| array['device_grant_days', 'device_expiry_days'];
