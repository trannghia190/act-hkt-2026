-- Dọn cấu hình chết khỏi catalog Rule Engine (rà 01/12/2026).
--
-- Nguyên tắc: field/rule chỉ tồn tại khi có ít nhất một nơi đọc nó. Các mục dưới đây
-- không được backend lẫn frontend đọc ở bất kỳ luồng nào — chỉ hiện trên trang cấu hình,
-- khiến HR tưởng bật/tắt có tác dụng.
--
--  · shift / shift_times — ca làm việc và khung giờ đang đọc từ bảng shifts
--    (ShiftResolver); đã có trang quản lý ca riêng.
--  · okr_evaluation — thang điểm/chu kỳ OKR đang đọc từ bảng okr_cycles; đã có trang
--    Thiết lập OKR riêng.
--  · share_account — chống dùng chung tài khoản dùng attendance_security.max_devices
--    và luồng duyệt thiết bị; rule này chưa từng được đọc.
--  · late_without_request — cách xử lý đi muộn không đơn nằm trong luồng bảng công;
--    rule chưa từng được đọc.
--  · Các field lẻ: chấm công offline/liveness/ân hạn, chính sách đơn, phép thử việc,
--    email digest/leo thang nhắc việc — đều không có nơi đọc.
--
-- Gỡ cả trong lịch sử phiên bản để rollback về bản cũ không làm sống lại cấu hình chết.

UPDATE rules
SET current_value = (current_value::jsonb - 'require_liveness' - 'allow_offline_punch'
                     - 'offline_max_hours' - 'grace_minutes')::text,
    updated_at = NOW()
WHERE rule_key = 'attendance_security';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'require_liveness' - 'allow_offline_punch'
             - 'offline_max_hours' - 'grace_minutes')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'attendance_security';

UPDATE rules
SET current_value = (current_value::jsonb - 'allow_late_request')::text,
    updated_at = NOW()
WHERE rule_key = 'late_early';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'allow_late_request')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'late_early';

UPDATE rules
SET current_value = (current_value::jsonb - 'allow_overdue_with_approval')::text,
    updated_at = NOW()
WHERE rule_key = 'makeup';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'allow_overdue_with_approval')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'makeup';

UPDATE rules
SET current_value = (current_value::jsonb - 'block_third_day' - 'min_duration_days')::text,
    updated_at = NOW()
WHERE rule_key = 'wfh';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'block_third_day' - 'min_duration_days')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'wfh';

UPDATE rules
SET current_value = (current_value::jsonb - 'probation_days' - 'advance_max_days'
                     - 'on_confirmation')::text,
    updated_at = NOW()
WHERE rule_key = 'leave_accrual';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'probation_days' - 'advance_max_days'
             - 'on_confirmation')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'leave_accrual';

UPDATE rules
SET current_value = (current_value::jsonb - 'accrual_on_anniversary')::text,
    updated_at = NOW()
WHERE rule_key = 'leave_seniority';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'accrual_on_anniversary')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'leave_seniority';

UPDATE rules
SET current_value = (current_value::jsonb - 'submit_within_days' - 'min_lead_days'
                     - 'allow_overdue_with_approval')::text,
    updated_at = NOW()
WHERE rule_key = 'leave_request';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'submit_within_days' - 'min_lead_days'
             - 'allow_overdue_with_approval')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'leave_request';

UPDATE rules
SET current_value = (current_value::jsonb - 'require_attachment'
                     - 'allow_negative_balance')::text,
    updated_at = NOW()
WHERE rule_key = 'leave_type_defaults';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'require_attachment' - 'allow_negative_balance')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'leave_type_defaults';

UPDATE rules
SET current_value = (current_value::jsonb - 'digest_email_at' - 'escalate_after_days')::text,
    updated_at = NOW()
WHERE rule_key = 'notification';

UPDATE rule_versions rv
SET value = (rv.value::jsonb - 'digest_email_at' - 'escalate_after_days')::text
FROM rules r
WHERE rv.rule_id = r.id
  AND r.rule_key = 'notification';

DELETE FROM rule_versions
WHERE rule_id IN (
    SELECT id FROM rules
    WHERE rule_key IN ('late_without_request', 'shift', 'shift_times',
                       'share_account', 'okr_evaluation')
);

DELETE FROM rules
WHERE rule_key IN ('late_without_request', 'shift', 'shift_times',
                   'share_account', 'okr_evaluation');
