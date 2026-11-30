package com.act.pulse.modules.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {
    private String accessToken;
    private String refreshToken;
    private String employeeCode;
    private String fullName;
    private String role;
    /**
     * Có phạm vi quản lý hay không — suy ra từ cây quản lý (có cấp dưới trực tiếp hoặc
     * dẫn nhóm), KHÔNG phải từ {@code role}. Một HR vừa là trưởng phòng
     * ({@code role=HR_ADMIN}) vẫn có {@code managerScope=true} và vẫn thấy menu Quản lý.
     */
    private Boolean managerScope;
    private String avatarUrl;
    private Boolean mustChangePassword;
    private Boolean faceEnrolled;
    /** Có yêu cầu đăng ký khuôn mặt đang chờ HR duyệt (khác với faceEnrolled = đã active). */
    private Boolean facePending;
}
