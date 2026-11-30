-- Phân biệt nhân viên thử việc / chính thức.
-- Dữ liệu cũ để NULL và được coi là chính thức (OFFICIAL) ở tầng ứng dụng.
ALTER TABLE users ADD COLUMN IF NOT EXISTS employment_type VARCHAR(20);
ALTER TABLE users ADD COLUMN IF NOT EXISTS official_date DATE;

-- Backfill: mọi nhân sự hiện hữu đều đang chính thức.
UPDATE users SET employment_type = 'OFFICIAL' WHERE employment_type IS NULL;
