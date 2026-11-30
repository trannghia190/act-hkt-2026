package com.act.pulse.modules.auth.service;

import com.act.pulse.common.security.Roles;
import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.entity.Team;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.TeamRepository;
import com.act.pulse.modules.auth.dto.response.EnrollFaceResponse;
import com.act.pulse.modules.auth.dto.response.FaceEnrollmentRequestDto;
import com.act.pulse.modules.auth.dto.response.FaceIdentityDto;
import com.act.pulse.modules.auth.entity.FaceEnrollmentRequest;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.FaceEnrollmentRequestRepository;
import com.act.pulse.modules.auth.repository.FaceProfileRepository;
import com.act.pulse.modules.auth.repository.UserRepository;
import com.act.pulse.modules.notification.service.NotificationDispatcher;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Đăng ký khuôn mặt có HR duyệt (V72).
 *
 * <p>Nguyên tắc bảo mật:</p>
 * <ul>
 *   <li>Đăng ký <b>không</b> tạo hồ sơ active — chỉ tạo yêu cầu {@code pending} kèm ảnh.</li>
 *   <li>Chỉ HR/ADMIN <b>khác người đăng ký</b> mới được duyệt/từ chối.</li>
 *   <li>Ảnh thô bị set NULL ngay khi có quyết định; chỉ vector còn lại trong face_profiles.</li>
 *   <li>Mẫu cũ đã duyệt vẫn active trong lúc mẫu mới chờ duyệt (không gián đoạn chấm công).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FaceEnrollmentService {

    private static final Set<String> LISTABLE_STATUSES =
            Set.of(FaceEnrollmentRequest.PENDING, FaceEnrollmentRequest.APPROVED,
                    FaceEnrollmentRequest.REJECTED, FaceEnrollmentRequest.SUPERSEDED);

    /** Chặn payload quá lớn (3 ảnh data URL) trước khi gọi AI. */
    private static final int MAX_PHOTO_CHARS = 8_000_000;

    private final FaceEnrollmentRequestRepository requestRepository;
    private final UserRepository userRepository;
    private final FaceProfileRepository faceProfileRepository;
    private final TeamRepository teamRepository;
    private final FaceAiClient faceAiClient;
    private final AuditLogRepository auditLogRepository;
    private final NotificationDispatcher notificationDispatcher;
    private final ObjectMapper objectMapper;

    // ------------------------------------------------------------------ submit

    /**
     * Nhân viên gửi ảnh đăng ký. Embedding do AI trích xuất, ảnh chỉ lưu tạm để HR đối chiếu.
     */
    @Transactional
    public EnrollFaceResponse submit(String employeeCode, String frontalImage, String leftImage,
                                     String rightImage, Boolean consent) {
        if (employeeCode == null || employeeCode.isBlank()) {
            throw new IllegalArgumentException("Thiếu mã nhân viên.");
        }
        User user = userRepository.findByEmployeeCodeIgnoreCase(employeeCode.trim())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy nhân viên với mã " + employeeCode + "."));
        if (!Boolean.TRUE.equals(consent)) {
            throw new IllegalArgumentException(
                    "Bạn cần đồng ý cho phép xử lý dữ liệu sinh trắc học trước khi đăng ký khuôn mặt.");
        }
        if (frontalImage == null || frontalImage.isBlank()) {
            throw new IllegalArgumentException("Thiếu ảnh khuôn mặt chính diện.");
        }
        for (String photo : new String[]{frontalImage, leftImage, rightImage}) {
            if (photo != null && photo.length() > MAX_PHOTO_CHARS) {
                throw new IllegalArgumentException("Ảnh tải lên quá lớn. Vui lòng chụp lại với độ phân giải thấp hơn.");
            }
        }

        String[] teamAndDept = teamAndDepartment(user);
        float[] embedding = faceAiClient.extractEmbedding(
                user.getEmployeeCode(), user.getFullName(), teamAndDept[1],
                frontalImage, leftImage, rightImage);

        // Hibernate xếp INSERT trước UPDATE trong một transaction: phải đánh dấu request
        // pending cũ là superseded và flush NGAY, nếu không unique index (user_id) WHERE
        // status='pending' sẽ chặn request mới.
        supersedePending(user.getId(), true);

        FaceEnrollmentRequest request = FaceEnrollmentRequest.builder()
                .userId(user.getId())
                .embeddingJson(writeEmbedding(embedding))
                .frontalPhoto(frontalImage)
                .leftPhoto(blankToNull(leftImage))
                .rightPhoto(blankToNull(rightImage))
                .status(FaceEnrollmentRequest.PENDING)
                .consentAt(LocalDateTime.now())
                .submittedAt(LocalDateTime.now())
                .build();
        request = requestRepository.save(request);

        audit("FACE_ENROLL_SUBMITTED", request, user, "Gửi yêu cầu đăng ký khuôn mặt");
        notifyHrPending(user, request);
        log.info("Nhân viên {} gửi yêu cầu đăng ký khuôn mặt (request {})",
                user.getEmployeeCode(), request.getId());

        return EnrollFaceResponse.builder()
                .status(EnrollFaceResponse.PENDING_APPROVAL)
                .requestId(request.getId())
                .message("Đã gửi yêu cầu đăng ký khuôn mặt. Vui lòng chờ HR duyệt trước khi chấm công.")
                .build();
    }

    /** Gửi lại/yêu cầu bị huỷ (reset hồ sơ) — chuyển các request pending sang superseded. */
    @Transactional
    public void supersedePending(UUID userId) {
        supersedePending(userId, false);
    }

    @Transactional
    public void supersedePendingByCode(String employeeCode) {
        if (employeeCode == null || employeeCode.isBlank()) {
            return;
        }
        userRepository.findByEmployeeCodeIgnoreCase(employeeCode.trim())
                .ifPresent(u -> supersedePending(u.getId(), false));
    }

    private void supersedePending(UUID userId, boolean flush) {
        List<FaceEnrollmentRequest> pending =
                requestRepository.findByUserIdAndStatus(userId, FaceEnrollmentRequest.PENDING);
        if (pending.isEmpty()) {
            return;
        }
        for (FaceEnrollmentRequest r : pending) {
            r.setStatus(FaceEnrollmentRequest.SUPERSEDED);
            clearPhotos(r);
            r.setReviewedAt(LocalDateTime.now());
        }
        requestRepository.saveAll(pending);
        if (flush) {
            requestRepository.flush();
        }
    }

    // ----------------------------------------------------------------- approve

    /**
     * HR duyệt: AI ghi danh tính active trước, sau đó yêu cầu được đánh dấu approved và ảnh bị xoá.
     * Nếu AI lỗi, transaction rollback → yêu cầu vẫn pending để HR thử lại.
     */
    @Transactional
    public FaceEnrollmentRequestDto approve(UUID requestId) {
        FaceEnrollmentRequest request = requirePending(requestId);
        UUID actorId = requireActor();
        requireDifferentReviewer(request, actorId);

        User owner = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy nhân viên của yêu cầu."));
        String[] teamAndDept = teamAndDepartment(owner);

        faceAiClient.activateIdentity(owner.getEmployeeCode(), owner.getFullName(),
                teamAndDept[1], readEmbedding(request), request.getConsentAt());

        markDecided(request, FaceEnrollmentRequest.APPROVED, null, actorId);
        audit("FACE_ENROLL_APPROVED", request, owner,
                "HR duyệt khuôn mặt cho " + owner.getEmployeeCode());
        notifyOwnerDecision(owner, request, true, null);
        log.info("HR {} duyệt khuôn mặt nhân viên {}", CurrentUser.employeeCode(),
                owner.getEmployeeCode());

        return toDto(request, owner, actorId);
    }

    /**
     * HR từ chối: chỉ đổi trạng thái + lưu lý do, AI không hề biết vector nên không cần đồng bộ.
     */
    @Transactional
    public FaceEnrollmentRequestDto reject(UUID requestId, String reason) {
        FaceEnrollmentRequest request = requirePending(requestId);
        UUID actorId = requireActor();
        requireDifferentReviewer(request, actorId);

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do từ chối.");
        }

        markDecided(request, FaceEnrollmentRequest.REJECTED, reason.trim(), actorId);
        User owner = userRepository.findById(request.getUserId()).orElse(null);
        audit("FACE_ENROLL_REJECTED", request, owner, reason.trim());
        notifyOwnerDecision(owner, request, false, reason.trim());
        log.info("HR {} từ chối khuôn mặt nhân viên {}: {}", CurrentUser.employeeCode(),
                owner != null ? owner.getEmployeeCode() : request.getUserId(), reason.trim());

        return toDto(request, owner, actorId);
    }

    // -------------------------------------------------------------------- list

    @Transactional(readOnly = true)
    public List<FaceEnrollmentRequestDto> list(String status) {
        String normalized = (status == null || status.isBlank())
                ? FaceEnrollmentRequest.PENDING
                : status.trim().toLowerCase(Locale.ROOT);
        if (!LISTABLE_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("Trạng thái yêu cầu không hợp lệ: " + status);
        }

        // Chờ duyệt: cũ nhất trước (FIFO); còn lại: mới nhất trước.
        List<FaceEnrollmentRequest> requests = FaceEnrollmentRequest.PENDING.equals(normalized)
                ? requestRepository.findByStatusOrderBySubmittedAtAsc(normalized)
                : requestRepository.findByStatusOrderBySubmittedAtDesc(normalized);

        Set<UUID> userIds = requests.stream().map(FaceEnrollmentRequest::getUserId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, User> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        Set<UUID> teamIds = users.values().stream().map(User::getTeamId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, Team> teams = teamRepository.findAllById(teamIds).stream()
                .collect(Collectors.toMap(Team::getId, Function.identity()));
        Set<UUID> parentIds = teams.values().stream().map(Team::getParentId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, Team> parents = teamRepository.findAllById(parentIds).stream()
                .collect(Collectors.toMap(Team::getId, Function.identity()));

        Set<UUID> reviewerIds = requests.stream().map(FaceEnrollmentRequest::getReviewedBy)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, User> reviewers = userRepository.findAllById(reviewerIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        List<FaceEnrollmentRequestDto> out = new ArrayList<>(requests.size());
        for (FaceEnrollmentRequest r : requests) {
            User owner = users.get(r.getUserId());
            Team team = owner != null && owner.getTeamId() != null ? teams.get(owner.getTeamId()) : null;
            Team dept = team != null && team.getParentId() != null ? parents.get(team.getParentId()) : null;
            out.add(FaceEnrollmentRequestDto.of(r, owner,
                    team != null ? team.getName() : null,
                    dept != null ? dept.getName() : null,
                    r.getReviewedBy() != null ? reviewers.get(r.getReviewedBy()) : null));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public boolean hasPending(UUID userId) {
        return userId != null
                && requestRepository.existsByUserIdAndStatus(userId, FaceEnrollmentRequest.PENDING);
    }

    /** Đếm nhanh cho badge menu HR — không tải ảnh/kèm thông tin nhân viên. */
    @Transactional(readOnly = true)
    public long pendingCount() {
        return requestRepository.countByStatus(FaceEnrollmentRequest.PENDING);
    }

    /**
     * Yêu cầu đăng ký gần nhất của chính nhân viên đang đăng nhập.
     * Dùng để hiển thị trạng thái chờ duyệt / lý do HR từ chối.
     */
    @Transactional(readOnly = true)
    public FaceEnrollmentRequestDto latestForCurrentUser() {
        String code = CurrentUser.employeeCode();
        if (code == null || code.isBlank()) {
            return null;
        }
        User user = userRepository.findByEmployeeCodeIgnoreCase(code.trim()).orElse(null);
        if (user == null) {
            return null;
        }
        return requestRepository.findFirstByUserIdOrderBySubmittedAtDesc(user.getId())
                .map(r -> toDto(r, user, r.getReviewedBy()))
                .orElse(null);
    }

    // ------------------------------------------------------- quản lý hồ sơ (HR)

    /** Toàn bộ hồ sơ active — chỉ AdminFaceEnrollmentController (HR/ADMIN) gọi. */
    public List<FaceIdentityDto> listActiveProfiles() {
        return faceAiClient.listIdentities().stream()
                .sorted(Comparator.comparing(
                        d -> d.getEmployeeCode() == null ? "" : d.getEmployeeCode(),
                        String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Xoá hồ sơ khuôn mặt (self-service hoặc HR/ADMIN). Xoá bên AI trước để nếu
     * AI lỗi thì DB vẫn giữ hồ sơ active, tránh lệch trạng thái chấm công.
     */
    @Transactional
    public boolean resetProfile(String employeeCode) {
        if (employeeCode == null || employeeCode.isBlank()) {
            throw new IllegalArgumentException("Thiếu mã nhân viên.");
        }
        String code = employeeCode.trim();
        faceAiClient.deleteIdentity(code);

        userRepository.findByEmployeeCodeIgnoreCase(code).ifPresent(user -> {
            user.setFaceEnrolled(false);
            userRepository.save(user);
            faceProfileRepository.findByUserId(user.getId()).ifPresent(fp -> {
                fp.setStatus("reset");
                fp.setResetBy(CurrentUser.userId());
                fp.setResetReason("Xoá hồ sơ khuôn mặt");
                faceProfileRepository.save(fp);
            });
            supersedePending(user.getId(), false);
        });

        AuditLog entry = AuditLog.builder()
                .action("FACE_PROFILE_RESET")
                .entityName("FACE_PROFILE")
                .entityId(code)
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode())
                .reason("Xoá hồ sơ khuôn mặt")
                .build();
        entry.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(entry);
        return true;
    }

    // ----------------------------------------------------------------- helpers

    private FaceEnrollmentRequest requirePending(UUID requestId) {
        FaceEnrollmentRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu đăng ký khuôn mặt."));
        if (!FaceEnrollmentRequest.PENDING.equals(request.getStatus())) {
            throw new IllegalArgumentException("Yêu cầu này đã được xử lý hoặc không còn hiệu lực.");
        }
        return request;
    }

    private UUID requireActor() {
        UUID actorId = CurrentUser.userId();
        if (actorId == null) {
            throw new IllegalStateException("Chưa đăng nhập.");
        }
        return actorId;
    }

    private void requireDifferentReviewer(FaceEnrollmentRequest request, UUID actorId) {
        if (request.getUserId().equals(actorId)) {
            throw new IllegalArgumentException(
                    "Không thể tự duyệt hồ sơ khuôn mặt của chính mình — cần HR/Admin khác duyệt.");
        }
    }

    private void markDecided(FaceEnrollmentRequest request, String status, String reason, UUID actorId) {
        request.setStatus(status);
        request.setReviewedBy(actorId);
        request.setReviewedAt(LocalDateTime.now());
        request.setRejectReason(reason);
        clearPhotos(request);
        requestRepository.save(request);
    }

    /** Xoá ảnh thô ngay khi có quyết định — chính sách "không lưu ảnh thô". */
    private void clearPhotos(FaceEnrollmentRequest request) {
        request.setFrontalPhoto(null);
        request.setLeftPhoto(null);
        request.setRightPhoto(null);
    }

    private float[] readEmbedding(FaceEnrollmentRequest request) {
        try {
            return objectMapper.readValue(request.getEmbeddingJson(), float[].class);
        } catch (Exception e) {
            throw new IllegalStateException("Dữ liệu vector của yêu cầu không hợp lệ.");
        }
    }

    private String writeEmbedding(float[] embedding) {
        try {
            return objectMapper.writeValueAsString(embedding);
        } catch (Exception e) {
            throw new IllegalStateException("Không mã hoá được vector khuôn mặt.");
        }
    }

    /** Trả [tên nhóm, tên phòng ban] — dùng cho metadata gửi AI và màn duyệt. */
    private String[] teamAndDepartment(User user) {
        if (user.getTeamId() == null) {
            return new String[]{null, null};
        }
        Team team = teamRepository.findById(user.getTeamId()).orElse(null);
        if (team == null) {
            return new String[]{null, null};
        }
        String dept = team.getParentId() == null ? null
                : teamRepository.findById(team.getParentId()).map(Team::getName).orElse(null);
        return new String[]{team.getName(), dept};
    }

    private FaceEnrollmentRequestDto toDto(FaceEnrollmentRequest request, User owner, UUID reviewerId) {
        String[] teamAndDept = owner != null ? teamAndDepartment(owner) : new String[]{null, null};
        User reviewer = reviewerId == null ? null : userRepository.findById(reviewerId).orElse(null);
        return FaceEnrollmentRequestDto.of(request, owner, teamAndDept[0], teamAndDept[1], reviewer);
    }

    /**
     * Báo cho toàn bộ HR/ADMIN còn hoạt động rằng có hồ sơ mới cần đối chiếu.
     * Không tự báo cho người gửi (HR đăng ký hộ thì vẫn có người khác duyệt).
     */
    private void notifyHrPending(User owner, FaceEnrollmentRequest request) {
        String title = "Yêu cầu đăng ký khuôn mặt chờ duyệt";
        String content = owner.getFullName() + " (" + owner.getEmployeeCode()
                + ") vừa gửi ảnh đăng ký khuôn mặt. Vào mục Duyệt khuôn mặt để đối chiếu trước khi duyệt.";
        userRepository.findByRoleIn(Roles.HR_LIKE).stream()
                .filter(u -> !"INACTIVE".equalsIgnoreCase(u.getStatus())
                        && !"LOCKED".equalsIgnoreCase(u.getStatus()))
                .filter(u -> !u.getId().equals(owner.getId()))
                .forEach(u -> notificationDispatcher.dispatch(
                        "FACE_ENROLLMENT_SUBMITTED", u.getId(), title, content,
                        "FACE_ENROLLMENT", "MEDIUM", "/admin/face-enrollments",
                        "face-enroll-submitted:" + request.getId()));
    }

    /** Trả kết quả duyệt/từ chối về hộp thư của nhân viên, kèm lý do nếu bị từ chối. */
    private void notifyOwnerDecision(User owner, FaceEnrollmentRequest request,
                                     boolean approved, String reason) {
        if (owner == null) {
            return;
        }
        String eventKey = approved ? "FACE_ENROLLMENT_APPROVED" : "FACE_ENROLLMENT_REJECTED";
        String title = approved ? "Khuôn mặt của bạn đã được duyệt"
                : "Đăng ký khuôn mặt của bạn bị từ chối";
        String content = approved
                ? "HR đã duyệt hồ sơ khuôn mặt của bạn. Bạn có thể chấm công bằng khuôn mặt ngay bây giờ."
                : "HR đã từ chối hồ sơ khuôn mặt của bạn. Lý do: " + reason
                        + ". Bạn có thể chụp lại và gửi yêu cầu mới.";
        notificationDispatcher.dispatch(
                eventKey, owner.getId(), title, content, "FACE_ENROLLMENT",
                approved ? "MEDIUM" : "HIGH", "/auth/enroll-face",
                "face-enroll-decision:" + request.getId());
    }

    private void audit(String action, FaceEnrollmentRequest request, User owner, String reason) {
        AuditLog entry = AuditLog.builder()
                .action(action)
                .entityName("FACE_ENROLLMENT_REQUEST")
                .entityId(String.valueOf(request.getId()))
                .userId(CurrentUser.userId())
                .userCode(CurrentUser.employeeCode())
                .newValue(request.getStatus())
                .reason(reason)
                .build();
        entry.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(entry);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
