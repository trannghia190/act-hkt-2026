package com.act.pulse.modules.auth.dto.response;

import com.act.pulse.modules.auth.entity.FaceEnrollmentRequest;
import com.act.pulse.modules.auth.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

/** Một yêu cầu đăng ký khuôn mặt trả về cho màn HR duyệt (S27b). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FaceEnrollmentRequestDto {

    private UUID id;
    private UUID userId;
    private String employeeCode;
    private String fullName;
    private String email;
    private String teamName;
    private String departmentName;
    private String status;
    private LocalDateTime submittedAt;
    private UUID reviewedBy;
    private String reviewerName;
    private LocalDateTime reviewedAt;
    private String rejectReason;

    /** Ảnh chụp lúc đăng ký (data URL) — chỉ còn khi yêu cầu đang chờ duyệt. */
    private String frontalPhoto;
    private String leftPhoto;
    private String rightPhoto;

    public static FaceEnrollmentRequestDto of(FaceEnrollmentRequest r, User owner,
                                              String teamName, String departmentName, User reviewer) {
        return FaceEnrollmentRequestDto.builder()
                .id(r.getId())
                .userId(r.getUserId())
                .employeeCode(owner != null ? owner.getEmployeeCode() : null)
                .fullName(owner != null ? owner.getFullName() : null)
                .email(owner != null ? owner.getEmail() : null)
                .teamName(teamName)
                .departmentName(departmentName)
                .status(r.getStatus() != null ? r.getStatus().toUpperCase(Locale.ROOT) : null)
                .submittedAt(r.getSubmittedAt())
                .reviewedBy(r.getReviewedBy())
                .reviewerName(reviewer != null ? reviewer.getFullName() : null)
                .reviewedAt(r.getReviewedAt())
                .rejectReason(r.getRejectReason())
                .frontalPhoto(r.getFrontalPhoto())
                .leftPhoto(r.getLeftPhoto())
                .rightPhoto(r.getRightPhoto())
                .build();
    }
}
