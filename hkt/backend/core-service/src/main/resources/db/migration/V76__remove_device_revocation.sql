-- V76 — "Thu hồi thiết bị" đổi thành "Xoá thiết bị": xoá = trả máy về trạng thái
-- chưa đăng ký (định danh duy nhất là deviceKey). Nhân viên thêm lại máy là một lần
-- đăng ký mới, chịu hạn mức như bình thường.
--
-- Hàng từng bị thu hồi trước đây được coi là đã xoá nên dọn khỏi bảng; nhật ký kiểm
-- toán vẫn giữ lịch sử thao tác theo entityId.
DELETE FROM devices WHERE revoked_at IS NOT NULL;

ALTER TABLE devices DROP COLUMN IF EXISTS revoked_at;

-- Xoá thiết bị không được kéo theo lịch sử chấm công: giữ bản ghi, bỏ tham chiếu.
ALTER TABLE attendance_logs DROP CONSTRAINT IF EXISTS attendance_logs_device_id_fkey;
ALTER TABLE attendance_logs
    ADD CONSTRAINT attendance_logs_device_id_fkey
    FOREIGN KEY (device_id) REFERENCES devices(id) ON DELETE SET NULL;
