-- =========================================================================
-- ACT PULSE 2026 - Flyway V72: Yêu cầu đăng ký khuôn mặt chờ HR duyệt
-- =========================================================================
-- Trước đây AI Face Service ghi thẳng face_profiles='active' ngay khi nhân
-- viên bấm đăng ký, nên không ai kiểm tra ảnh — một người có thể đưa mặt
-- người khác vào để chấm công thay.
--
-- Từ V72: mỗi lần đăng ký tạo một face_enrollment_requests(status='pending')
-- kèm ảnh chụp để HR đối chiếu. Chỉ khi HR duyệt thì AI mới ghi
-- face_profiles='active'.
--
-- Chính sách ảnh: ảnh thô CHỈ lưu tạm trong lúc chờ duyệt và bị set NULL
-- ngay khi có quyết định (approved/rejected) — sau đó chỉ còn vector đặc
-- trưng + audit log, đúng docs/01 "không lưu ảnh thô".
-- =========================================================================

CREATE TABLE IF NOT EXISTS face_enrollment_requests (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users(id),
    -- Vector 128D dạng JSON. Core chỉ chuyển tiếp cho AI Face Service lúc
    -- duyệt; AI tự pad 512 khi ghi face_profiles (pgvector) để tránh phải
    -- bind kiểu vector trong Hibernate.
    embedding_json TEXT NOT NULL,
    model_version VARCHAR(30) NOT NULL DEFAULT 'sface-512-v1',
    -- Ảnh chụp lúc đăng ký — NULL sau khi HR đã quyết định.
    frontal_photo TEXT,
    left_photo TEXT,
    right_photo TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'pending',  -- pending | approved | rejected | superseded
    consent_at TIMESTAMP WITH TIME ZONE,
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    reviewed_by UUID REFERENCES users(id),
    reviewed_at TIMESTAMP WITH TIME ZONE,
    reject_reason TEXT,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_face_enroll_req_status
    ON face_enrollment_requests(status, submitted_at);

-- Mỗi nhân viên chỉ có tối đa 1 yêu cầu đang chờ; gửi lại sẽ supersede cái cũ.
CREATE UNIQUE INDEX IF NOT EXISTS uq_face_enroll_req_pending
    ON face_enrollment_requests(user_id) WHERE status = 'pending';
