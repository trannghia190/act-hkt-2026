package com.act.pulse.modules.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfileResponse {
    private String employeeCode;
    private String fullName;
    private String email;
    private String phone;
    private String avatarUrl;
    /** Template giao diện: ascend-clean | midnight-rail | bento-studio. */
    private String theme;
    private String role;
    private String teamName;
    private String departmentName;
    private String positionName;
    private String managerCode;
    private String managerName;
    private String hireDate;
    /** OFFICIAL | PROBATION — nhân viên thử việc chưa có phép năm & chưa tham gia OKR. */
    private String employmentType;
    private String officialDate;
    private String status;
    private Boolean faceEnrolled;
    /** Có yêu cầu đăng ký khuôn mặt đang chờ HR duyệt (khác với faceEnrolled = đã active). */
    private Boolean facePending;
    private Boolean mustChangePassword;
    private Boolean hasPasskey;
}
