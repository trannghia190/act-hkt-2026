-- =========================================================================
-- ACT PULSE 2026 - Flyway V69: Giới hạn đặt đơn nghỉ phép năm trước
-- =========================================================================
-- Sổ phép trừ theo thời điểm duyệt đơn. Nếu cho đặt đơn quá xa trong tương lai,
-- một đơn năm 2033 duyệt trong 2026 sẽ bị trừ vào quỹ 2026. Giới hạn này chặn
-- đơn vượt quá N ngày kể từ hôm nay; code còn chặn khác năm với loại nghỉ trừ
-- quỹ phép năm (xem LeaveQuotaService.assertBookableWindow).
UPDATE rules
SET current_value = jsonb_set(current_value::jsonb, '{max_advance_days}', to_jsonb(180), true)::text,
    updated_at = NOW()
WHERE rule_key = 'leave_request'
  AND NOT (current_value::jsonb ? 'max_advance_days');
