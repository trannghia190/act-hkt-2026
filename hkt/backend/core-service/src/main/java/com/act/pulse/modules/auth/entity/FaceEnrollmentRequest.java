package com.act.pulse.modules.auth.entity;

import com.act.pulse.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Yêu cầu đăng ký khuôn mặt chờ HR duyệt (V72).
 * <p>Ảnh thô chỉ tồn tại trong lúc {@code status='pending'}; khi HR duyệt/từ chối,
 * service set NULL các cột ảnh — hồ sơ chỉ còn vector ở {@code face_profiles} và
 * audit log. Vector chờ duyệt lưu dạng JSON để Core không phải bind kiểu pgvector.</p>
 */
@Entity
@Table(name = "face_enrollment_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FaceEnrollmentRequest extends BaseEntity {

    public static final String PENDING = "pending";
    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";
    public static final String SUPERSEDED = "superseded";

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** Vector đặc trưng 128D dạng JSON — AI Face Service pad lên 512 khi ghi face_profiles. */
    @Column(name = "embedding_json", nullable = false, columnDefinition = "text")
    private String embeddingJson;

    @Column(name = "model_version", nullable = false, length = 30)
    @Builder.Default
    private String modelVersion = "sface-512-v1";

    /** Ảnh chụp lúc đăng ký — bị set NULL ngay sau khi HR quyết định. */
    @Column(name = "frontal_photo", columnDefinition = "text")
    private String frontalPhoto;

    @Column(name = "left_photo", columnDefinition = "text")
    private String leftPhoto;

    @Column(name = "right_photo", columnDefinition = "text")
    private String rightPhoto;

    /** pending | approved | rejected | superseded */
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = PENDING;

    @Column(name = "consent_at")
    private LocalDateTime consentAt;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "reject_reason", columnDefinition = "text")
    private String rejectReason;
}
