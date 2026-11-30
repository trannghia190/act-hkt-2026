package com.act.pulse.modules.attendance.dto.request;

import lombok.Data;
import java.math.BigDecimal;
import java.util.List;

/**
 * Dữ liệu một lần chấm công.
 * <p>Ảnh khuôn mặt gửi lên dạng **Base64 đầy đủ** (KHÔNG cắt bớt) —
 * AI Face Service cần ảnh để trích vector & kiểm tra liveness.</p>
 */
@Data
public class CheckInRequest {
    private String employeeCode;
    private String faceImageBase64;
    private List<Float> faceEmbedding;
    private String type; // CHECK_IN or CHECK_OUT

    private String wifiBssid;
    private String ipAddress;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private BigDecimal accuracyMeters;

    /**
     * @deprecated Chấm công ngoại tuyến đã bị bỏ. Giữ field để từ chối tường minh
     *             mọi request cũ bằng OFFLINE_NOT_SUPPORTED.
     */
    @Deprecated
    private Boolean isOffline = false;

    /** @deprecated Xem {@link #isOffline}. */
    @Deprecated
    private java.time.LocalDateTime offlinePunchedAt;

    /**
     * Device key ngẫu nhiên lưu ở client — định danh thiết bị chính. Một key chỉ thuộc
     * đúng một tài khoản: đăng nhập tài khoản khác trên cùng browser sẽ bị chặn.
     */
    private String deviceKey;

    /**
     * @deprecated Giữ để tương thích client cũ: chính là device key. Client mới luôn gửi
     * {@link #deviceKey}; server dùng field này làm fallback.
     */
    @Deprecated
    private String deviceFingerprint;

    /**
     * Fingerprint cấu hình phần cứng (không phụ thuộc trình duyệt) — chỉ ghi cờ khi lệch
     * với lúc đăng ký, không chặn chấm công.
     */
    private String hardwareFingerprint;

    /**
     * Fingerprint kiểu cũ (hash UA + màn hình). Chỉ dùng một lần để tự nhận lại thiết bị
     * đã đăng ký trước bản nâng cấp, tránh bắt nhân viên đăng ký lại.
     */
    private String legacyFingerprint;

    /** Danh sách frame liên tiếp để kiểm tra liveness (chuyển động thật). */
    private List<String> livenessFrames;
}
