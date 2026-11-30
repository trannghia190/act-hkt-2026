package com.act.pulse.modules.auth.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Hồ sơ sinh trắc học đang active trong AI Face Service — chỉ trả cho HR/ADMIN
 * ở màn quản lý. Nhân viên không bao giờ nhận được danh sách này.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FaceIdentityDto {
    private String employeeCode;
    private String fullName;
    private String department;
    private boolean hasFaceVector;
    private String enrolledAt;
}
