-- =========================================================================
-- ACT PULSE 2026 - Flyway V73: Snapshot số dư phép nhập từ CSV
-- =========================================================================
-- Sổ phép là append-only và "đã dùng"/"phép tồn" được TỰ TÍNH. HR cần nạp
-- hàng loạt số dư tuyệt đối (đã dùng, tồn năm cũ, tổng còn) và ghi đè dữ
-- liệu cũ — kể cả giảm "đã dùng" hoặc giữ tồn sau mốc 01/07 — nên không thể
-- biểu diễn bằng bút toán ADJUST thường.
--
-- Bảng này là baseline chuẩn theo (nhân viên, năm). LeaveBalanceService lấy
-- số trong đây rồi cộng/trừ tiếp các bút toán PHÁT SINH SAU imported_at
-- (duyệt đơn nghỉ, điều chỉnh HR, cấp phép định kỳ). Sang năm mới, không còn
-- snapshot của năm đó nên hệ thống quay lại tính theo sổ.
-- =========================================================================

CREATE TABLE IF NOT EXISTS leave_balance_snapshot (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users(id),
    year INT NOT NULL,
    -- Ba cột tương ứng file CSV của HR (giá trị tuyệt đối).
    used_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    carried_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    total_remaining_days NUMERIC(6, 2) NOT NULL DEFAULT 0,
    note TEXT,
    imported_by UUID REFERENCES users(id),
    -- Mốc để chỉ cộng/trừ các bút toán tạo SAU lần nhập này.
    imported_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_leave_balance_snapshot_user_year UNIQUE (user_id, year)
);

CREATE INDEX IF NOT EXISTS idx_leave_balance_snapshot_user
    ON leave_balance_snapshot(user_id);
