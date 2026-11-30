-- =========================================================================
-- ACT PULSE 2026 - Flyway V70: Ngày hiệu lực của dòng sổ phép
-- =========================================================================
-- Trước đây số dư lọc theo created_at (thời điểm ghi sổ), nên đơn nghỉ 31/12
-- duyệt sang 02/01 bị trừ vào quỹ năm sau. effective_date = ngày nghỉ với dòng
-- USED, còn lại = ngày ghi sổ.
ALTER TABLE leave_ledger ADD COLUMN IF NOT EXISTS effective_date DATE;

-- Mặc định lấy ngày ghi sổ (đúng cho GRANT/ADJUST/EXPIRED và dữ liệu cũ).
UPDATE leave_ledger
SET effective_date = COALESCE(created_at::date, CURRENT_DATE)
WHERE effective_date IS NULL;

-- Dòng USED lấy ngày nghỉ trong lý do: "ngày 2026-12-31" hoặc "ngày 2026-12-31 → 2027-01-02".
UPDATE leave_ledger
SET effective_date = substring(reason from '(\d{4}-\d{2}-\d{2})')::date
WHERE action = 'USED'
  AND reason ~ '\d{4}-\d{2}-\d{2}';
