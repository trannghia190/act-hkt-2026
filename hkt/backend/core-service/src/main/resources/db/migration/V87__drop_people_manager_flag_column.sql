-- Cờ is_people_manager chỉ tồn tại nhờ Hibernate ddl-auto, không có migration tạo.
-- Phép chức vụ nay suy ra từ role (MANAGER / HR_MANAGER) nên bỏ hẳn cột để không
-- còn nguồn sự thật thứ hai. IF EXISTS để DB mới (chưa từng chạy app) vẫn chạy được.
ALTER TABLE users DROP COLUMN IF EXISTS is_people_manager;
