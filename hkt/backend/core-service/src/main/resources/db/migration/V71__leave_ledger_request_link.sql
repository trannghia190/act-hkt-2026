-- Gắn bút toán sổ phép với đơn nghỉ để có thể điều chỉnh khi lịch ngày lễ thay đổi.
ALTER TABLE leave_ledger ADD COLUMN IF NOT EXISTS request_id uuid;

CREATE INDEX IF NOT EXISTS idx_leave_ledger_request ON leave_ledger(request_id);

-- Backfill các cặp đơn ↔ bút toán rõ ràng (1-1). Dữ liệu cũ có nhiều bút toán
-- trùng cho cùng một đơn thì để trống: không thể xác định chắc chắn bút toán nào
-- thuộc đơn nào, và điều chỉnh nhầm sẽ làm sai quỹ phép.
WITH candidates AS (
    SELECT l.id AS ledger_id,
           r.id AS request_id,
           count(*) OVER (PARTITION BY l.id) AS ledger_matches,
           count(*) OVER (PARTITION BY r.id) AS request_matches
    FROM leave_ledger l
    JOIN requests r
      ON r.user_id = l.user_id
     AND r.request_type = 'LEAVE'
     AND r.status = 'APPROVED'
     AND r.leave_type = l.leave_type
     AND r.work_date = l.effective_date
     AND (r.end_date IS NULL OR r.end_date >= r.work_date)
    WHERE l.action = 'USED'
      AND l.request_id IS NULL
      AND l.effective_date IS NOT NULL
      AND l.reason LIKE 'Duyệt đơn nghỉ %'
)
UPDATE leave_ledger l
SET request_id = c.request_id
FROM candidates c
WHERE l.id = c.ledger_id
  AND c.ledger_matches = 1
  AND c.request_matches = 1;
