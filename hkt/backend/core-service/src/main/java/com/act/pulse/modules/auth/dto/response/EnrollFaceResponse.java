package com.act.pulse.modules.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Kết quả gửi yêu cầu đăng ký khuôn mặt — luôn là trạng thái chờ HR duyệt. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EnrollFaceResponse {
    public static final String PENDING_APPROVAL = "PENDING_APPROVAL";

    private String status;
    private UUID requestId;
    private String message;
}
