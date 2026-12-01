-- V90: gộp các chế độ thai sản cho gọn danh mục loại nghỉ.
-- • Nam: bỏ "Thai sản nam" + các biến thể 5/7/10/14 ngày → chỉ còn "Nghỉ khi có vợ sinh" (PL).
-- • Nữ: gộp "Thai sản" (ML) và "Thai sản nữ" (ML_NU) → "Thai sản nữ (hưởng BHXH)" (giữ mã ML
--   vì bảng công tính cột thai sản theo ký hiệu ML).
-- Chuyển dữ liệu lịch sử về mã còn lại TRƯỚC khi xóa để đơn từ / sổ phép / khiếu nại / bảng công
-- vẫn đọc đúng loại nghỉ.

-- 1) Nam: ML_NAM* → PL
UPDATE requests SET leave_type = 'PL'
WHERE leave_type IN ('ML_NAM', 'ML_NAM_5', 'ML_NAM_7', 'ML_NAM_10', 'ML_NAM_14');
UPDATE leave_ledger SET leave_type = 'PL'
WHERE leave_type IN ('ML_NAM', 'ML_NAM_5', 'ML_NAM_7', 'ML_NAM_10', 'ML_NAM_14');
UPDATE timesheet_disputes SET requested_leave_type = 'PL'
WHERE requested_leave_type IN ('ML_NAM', 'ML_NAM_5', 'ML_NAM_7', 'ML_NAM_10', 'ML_NAM_14');

-- 2) Nữ: ML_NU → ML
UPDATE requests SET leave_type = 'ML' WHERE leave_type = 'ML_NU';
UPDATE leave_ledger SET leave_type = 'ML' WHERE leave_type = 'ML_NU';
UPDATE timesheet_disputes SET requested_leave_type = 'ML' WHERE requested_leave_type = 'ML_NU';

-- 3) Đồng bộ mã loại nghỉ trong snapshot tham số của đơn (nếu có).
UPDATE requests
SET applied_parameters = jsonb_set(applied_parameters, '{leave_type}', to_jsonb('PL'::text))
WHERE applied_parameters ? 'leave_type'
  AND applied_parameters->>'leave_type' IN ('ML_NAM', 'ML_NAM_5', 'ML_NAM_7', 'ML_NAM_10', 'ML_NAM_14');
UPDATE requests
SET applied_parameters = jsonb_set(applied_parameters, '{leave_type}', to_jsonb('ML'::text))
WHERE applied_parameters ? 'leave_type'
  AND applied_parameters->>'leave_type' = 'ML_NU';

-- 4) Chốt lại 2 loại nghỉ còn lại đúng nghiệp vụ.
-- Thai sản nữ: 6 tháng (180 ngày), BHXH chi trả, bắt buộc giấy tờ.
UPDATE leave_types
SET name = 'Thai sản nữ (hưởng BHXH)',
    default_days = 180,
    requires_attachment = TRUE,
    deducts_annual_leave = FALSE,
    config = '{"bhxh":true}'::jsonb
WHERE code = 'ML';

-- Nghỉ khi có vợ sinh: gộp cả các chế độ 5/7/10/14 ngày, không hưởng lương công ty (BHXH chi trả).
UPDATE leave_types
SET name = 'Nghỉ khi có vợ sinh',
    default_days = 5,
    requires_attachment = TRUE,
    is_paid = FALSE,
    deducts_annual_leave = FALSE,
    config = '{"male_maternity":true}'::jsonb
WHERE code = 'PL';

-- 5) Xóa các loại đã gộp khỏi danh mục (dữ liệu lịch sử đã chuyển sang PL/ML ở trên).
DELETE FROM leave_types
WHERE code IN ('ML_NU', 'ML_NAM', 'ML_NAM_5', 'ML_NAM_7', 'ML_NAM_10', 'ML_NAM_14');
