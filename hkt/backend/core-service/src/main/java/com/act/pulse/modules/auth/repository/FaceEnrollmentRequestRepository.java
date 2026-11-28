package com.act.pulse.modules.auth.repository;

import com.act.pulse.modules.auth.entity.FaceEnrollmentRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FaceEnrollmentRequestRepository extends JpaRepository<FaceEnrollmentRequest, UUID> {

    List<FaceEnrollmentRequest> findByStatusOrderBySubmittedAtAsc(String status);

    List<FaceEnrollmentRequest> findByStatusOrderBySubmittedAtDesc(String status);

    Optional<FaceEnrollmentRequest> findFirstByUserIdAndStatusOrderBySubmittedAtDesc(UUID userId, String status);

    Optional<FaceEnrollmentRequest> findFirstByUserIdOrderBySubmittedAtDesc(UUID userId);

    List<FaceEnrollmentRequest> findByUserIdAndStatus(UUID userId, String status);

    boolean existsByUserIdAndStatus(UUID userId, String status);

    long countByStatus(String status);
}
