-- Ngày chốt của file số dư HR nhập (số dư "tính đến hết ngày này").
-- NULL = file được coi là chốt đúng lúc nhập (hành vi cũ, dùng imported_at).
ALTER TABLE leave_balance_snapshot ADD COLUMN IF NOT EXISTS cutoff_date date;

COMMENT ON COLUMN leave_balance_snapshot.cutoff_date IS
    'Số dư trong file tính đến hết ngày này; bút toán từ ngày kế tiếp mới được cộng/trừ tiếp. NULL = lấy mốc imported_at.';
