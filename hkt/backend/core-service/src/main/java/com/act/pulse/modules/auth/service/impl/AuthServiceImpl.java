package com.act.pulse.modules.auth.service.impl;

import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.common.security.JwtService;
import com.act.pulse.common.service.EmailService;
import com.act.pulse.modules.attendance.entity.Team;
import com.act.pulse.modules.attendance.repository.PasskeyCredentialRepository;
import com.act.pulse.modules.attendance.repository.TeamRepository;
import com.act.pulse.modules.auth.dto.request.LoginRequest;
import com.act.pulse.modules.auth.dto.request.UpdateProfileRequest;
import com.act.pulse.modules.auth.dto.response.AuthResponse;
import com.act.pulse.modules.auth.dto.response.ProfileResponse;
import com.act.pulse.modules.auth.entity.LoginAttempt;
import com.act.pulse.modules.auth.entity.RefreshToken;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.entity.FaceProfile;
import com.act.pulse.modules.auth.repository.FaceEnrollmentRequestRepository;
import com.act.pulse.modules.auth.repository.FaceProfileRepository;
import com.act.pulse.modules.auth.repository.LoginAttemptRepository;
import com.act.pulse.modules.auth.repository.RefreshTokenRepository;
import com.act.pulse.modules.auth.repository.UserRepository;
import com.act.pulse.modules.auth.service.AuthService;
import com.act.pulse.modules.auth.service.LoginAttemptService;
import lombok.RequiredArgsConstructor;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Đăng nhập tài khoản nội bộ (Non-SSO) — theo docs/01 §3:
 * HR cấp tài khoản → email kích hoạt → lần đầu **bắt buộc đổi mật khẩu** →
 * **bắt buộc đăng ký khuôn mặt** → vào thẳng "Cần làm".
 *
 * <p>Không dùng Google/Keycloak/OAuth. Vai trò **tự xác định** từ tài khoản — không có màn hình chọn vai trò.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    /** Sai 5 lần → khoá 10 phút. Sai 10 lần → khoá vĩnh viễn (HR mở khóa). */
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int MAX_FAILED_ATTEMPTS_PERMANENT = 10;
    private static final int LOCK_MINUTES = 10;

    /**
     * Template giao diện hợp lệ. Thêm template mới chỉ cần sửa list này ở đây
     * và khai báo thêm CSS trong {@code src/index.css} của frontend.
     */
    private static final List<String> ALLOWED_THEMES = List.of(
            "ascend-clean", "midnight-rail", "bento-studio");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final JwtService jwtService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final LoginAttemptService loginAttemptService;
    private final FaceProfileRepository faceProfileRepository;
    private final FaceEnrollmentRequestRepository faceEnrollmentRequestRepository;
    private final TeamRepository teamRepository;
    private final PasskeyCredentialRepository passkeyCredentialRepository;
    private final com.act.pulse.modules.notification.service.NotificationDispatcher notificationDispatcher;
    private final com.act.pulse.modules.auth.service.ManagerScopeService managerScopeService;

    @Override
    @Transactional
    public AuthResponse login(LoginRequest request) {
        String identifier = request.getEmployeeCodeOrEmail().trim();

        // 1) Kiểm tra trạng thái khoá trước khi xác thực
        LoginAttempt attempt = loginAttemptService.getOrCreate(identifier);
        LocalDateTime now = LocalDateTime.now();
        if (attempt.getPermanentlyLocked()) {
            throw new RuntimeException("Tài khoản đã bị khoá vĩnh viễn — vui lòng liên hệ HR để mở khoá");
        }
        if (attempt.getLockedUntil() != null && attempt.getLockedUntil().isAfter(now)) {
            throw new RuntimeException("Tài khoản đang bị tạm khoá. Vui lòng thử lại sau "
                    + Math.max(1, (int) java.time.Duration.between(now, attempt.getLockedUntil()).toMinutes()) + " phút");
        }

        String altIdentifier = identifier;
        if (identifier.endsWith("@act-corp.internal")) {
            altIdentifier = identifier.replace("@act-corp.internal", "@act.vn");
        } else if (identifier.endsWith("@act.vn")) {
            altIdentifier = identifier.replace("@act.vn", "@act-corp.internal");
        }
        final String searchAlt = altIdentifier;

        // Tìm theo mã nhân viên trước; email có thể trùng giữa người đang hoạt động và người
        // đã nghỉ (email được giải phóng khi nghỉ) → luôn ưu tiên tài khoản ĐANG HOẠT ĐỘNG.
        User user = userRepository.findByEmployeeCodeIgnoreCase(identifier)
                .or(() -> userRepository.findByEmail(identifier))
                .or(() -> userRepository.findByEmployeeCodeIgnoreCase(searchAlt))
                .or(() -> userRepository.findByEmail(searchAlt))
                .orElseThrow(() -> {
                    loginAttemptService.registerFailure(identifier, now);
                    return new RuntimeException("Tài khoản hoặc mật khẩu không chính xác");
                });

        if ("LOCKED".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đã bị tạm khóa, vui lòng liên hệ HR hoặc Quản trị viên");
        }
        if ("INACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đã ngừng hoạt động — vui lòng liên hệ HR");
        }

        String reqPass = request.getPassword();
        boolean passwordMatched = passwordEncoder.matches(reqPass, user.getPasswordHash());
        if (!passwordMatched) {
            loginAttemptService.registerFailure(identifier, now);
            throw new RuntimeException("Tài khoản hoặc mật khẩu không chính xác");
        }

        // 2) Đăng nhập thành công → xoá bộ đếm lần sai
        loginAttemptService.reset(identifier);

        return issueSession(user);
    }

    /**
     * Đăng nhập bằng passkey: chữ ký đã được WebAuthnService verify trước khi gọi,
     * ở đây chỉ phát hành phiên giống đăng nhập mật khẩu.
     */
    @Override
    @Transactional
    public AuthResponse loginWithPasskey(User user) {
        if ("LOCKED".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đang bị tạm khóa — vui lòng liên hệ HR hoặc Quản trị viên.");
        }
        if ("INACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đã ngừng hoạt động — vui lòng liên hệ HR.");
        }
        return issueSession(user);
    }

    /** Phát hành JWT + phiên refresh dùng chung cho đăng nhập mật khẩu và passkey. */
    private AuthResponse issueSession(User user) {
        boolean forceChangePassword = Boolean.TRUE.equals(user.getMustChangePassword());
        String accessToken = jwtService.issueAccessToken(
                user.getId(), user.getEmployeeCode(), user.getRole(), forceChangePassword);
        String refreshToken = jwtService.issueRefreshToken(user.getId());

        RefreshToken session = RefreshToken.builder()
                .userId(user.getId())
                .jti(UUID.fromString(jwtService.parse(refreshToken).getId()))
                .tokenHash(jwtService.hashToken(refreshToken))
                .issuedAt(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plus(jwtService.getRefreshTtl()))
                .build();
        refreshTokenRepository.save(session);

        if (user.getActivatedAt() == null) {
            user.setActivatedAt(LocalDateTime.now());
            user.setStatus("ACTIVE");
            userRepository.save(user);
        }

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .employeeCode(user.getEmployeeCode())
                .fullName(user.getFullName())
                .role(user.getRole())
                .managerScope(managerScopeService.isManagerScope(user.getId()))
                .avatarUrl(user.getAvatarUrl())
                .mustChangePassword(forceChangePassword)
                // Hồ sơ active là nguồn sự thật; yêu cầu chờ duyệt được tách riêng.
                .faceEnrolled(faceProfileRepository.existsByUserIdAndStatus(user.getId(), "active"))
                .facePending(faceEnrollmentRequestRepository.existsByUserIdAndStatus(user.getId(), "pending"))
                .build();
    }

    @Override
    @Transactional
    public AuthResponse refresh(String refreshToken) {
        LocalDateTime now = LocalDateTime.now();
        User user;

        if (refreshToken != null && !refreshToken.isBlank()) {
            String hash = jwtService.hashToken(refreshToken);
            RefreshToken session = refreshTokenRepository.findByTokenHash(hash)
                    .orElseThrow(() -> new RuntimeException("Phiên đăng nhập không hợp lệ — vui lòng đăng nhập lại"));

            if (!session.isActive(now)) {
                throw new RuntimeException("Phiên đăng nhập đã hết hạn — vui lòng đăng nhập lại");
            }

            user = userRepository.findById(session.getUserId())
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy người dùng"));

            // Xoay vòng phiên: thu hồi phiên cũ
            session.setRevokedAt(now);
            session.setRevokedReason("ROTATED");
            refreshTokenRepository.save(session);
        } else {
            throw new RuntimeException("Thiếu refresh token hợp lệ — vui lòng đăng nhập lại");
        }

        // Defense in depth: không cấp access token mới cho tài khoản đã ngừng hoạt động / bị khóa,
        // kể cả khi refresh token cũ chưa kịp bị thu hồi.
        if ("LOCKED".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đã bị tạm khóa — vui lòng liên hệ HR hoặc Quản trị viên");
        }
        if ("INACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đã ngừng hoạt động — vui lòng liên hệ HR");
        }

        boolean forceChangePassword = Boolean.TRUE.equals(user.getMustChangePassword());
        String newAccess = jwtService.issueAccessToken(
                user.getId(), user.getEmployeeCode(), user.getRole(), forceChangePassword);
        String newRefresh = jwtService.issueRefreshToken(user.getId());
        RefreshToken newSession = RefreshToken.builder()
                .userId(user.getId())
                .jti(UUID.fromString(jwtService.parse(newRefresh).getId()))
                .tokenHash(jwtService.hashToken(newRefresh))
                .issuedAt(now)
                .expiresAt(now.plus(jwtService.getRefreshTtl()))
                .build();
        refreshTokenRepository.save(newSession);

        return AuthResponse.builder()
                .accessToken(newAccess)
                .refreshToken(newRefresh)
                .employeeCode(user.getEmployeeCode())
                .fullName(user.getFullName())
                .role(user.getRole())
                .managerScope(managerScopeService.isManagerScope(user.getId()))
                .avatarUrl(user.getAvatarUrl())
                .mustChangePassword(forceChangePassword)
                // Hồ sơ active là nguồn sự thật; yêu cầu chờ duyệt được tách riêng.
                .faceEnrolled(faceProfileRepository.existsByUserIdAndStatus(user.getId(), "active"))
                .facePending(faceEnrollmentRequestRepository.existsByUserIdAndStatus(user.getId(), "pending"))
                .build();
    }



    @Override
    @Transactional
    public void changePassword(String currentPassword, String newPassword) {
        throw new UnsupportedOperationException("Dùng changePasswordForUser");
    }

    @Override
    @Transactional
    public boolean changePasswordForUser(String employeeCode, String oldPassword, String newPassword) {
        User user = userRepository.findByEmployeeCodeIgnoreCaseOrEmailIgnoreCase(employeeCode)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy nhân viên: " + employeeCode));

        boolean isBcryptMatched = passwordEncoder.matches(oldPassword, user.getPasswordHash());
        if (!isBcryptMatched) {
            if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
                log.info("Mật khẩu đã được cập nhật trước đó cho nhân viên: {}", employeeCode);
                return true;
            }
            throw new RuntimeException("Mật khẩu hiện tại không chính xác");
        }
        validatePasswordPolicy(newPassword);

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        userRepository.save(user);

        // Đổi mật khẩu → thu hồi TOÀN BỘ phiên đang có
        revokeAllSessions(user.getId(), "PASSWORD_CHANGED");

        // Gửi email xác nhận thay đổi mật khẩu thành công qua Gmail
        try {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                emailService.sendPasswordChangedSuccessEmail(user.getEmail(), user.getFullName(), "ĐỔI MẬT KHẨU LẦN ĐẦU / CÁ NHÂN");
            }
        } catch (Exception e) {
            log.warn("Không thể gửi email xác nhận đổi mật khẩu cho {}: {}", user.getEmail(), e.getMessage());
        }

        // Bắn thông báo nội bộ và push notification qua dispatcher
        try {
            notificationDispatcher.dispatch(
                    "SECURITY_ALERT",
                    user.getId(),
                    "Mật khẩu tài khoản đã được thay đổi",
                    "Mật khẩu tài khoản của bạn đã được thay đổi thành công vào lúc "
                            + LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"))
                            + ". Nếu không phải bạn thực hiện, vui lòng liên hệ ngay với HR/Admin.",
                    "SECURITY",
                    "HIGH",
                    "/account/profile",
                    "password-changed:" + user.getId() + ":" + System.currentTimeMillis()
            );
        } catch (Exception ignored) {}

        log.info("Đã đổi mật khẩu thành công cho nhân viên: {}", employeeCode);
        return true;
    }

    @Override
    @Transactional
    public AuthResponse issueSessionForUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản"));
        if ("LOCKED".equalsIgnoreCase(user.getStatus()) || "INACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản không còn hiệu lực — vui lòng liên hệ HR.");
        }
        return issueSession(user);
    }

    /** Chính sách mật khẩu (docs/01 §3.2): ≥ 8 ký tự, hoa + thường + số + ký tự đặc biệt, không trùng mật khẩu cũ. */
    private void validatePasswordPolicy(String newPassword) {
        if (newPassword == null || newPassword.length() < 8) {
            throw new RuntimeException("Mật khẩu phải có tối thiểu 8 ký tự");
        }
        boolean hasUpper = newPassword.chars().anyMatch(Character::isUpperCase);
        boolean hasLower = newPassword.chars().anyMatch(Character::isLowerCase);
        boolean hasDigit = newPassword.chars().anyMatch(Character::isDigit);
        boolean hasSpecial = newPassword.chars().anyMatch(c -> !Character.isLetterOrDigit(c));
        if (!(hasUpper && hasLower && hasDigit && hasSpecial)) {
            throw new RuntimeException("Mật khẩu phải có ít nhất 1 chữ hoa, 1 chữ thường, 1 chữ số và 1 ký tự đặc biệt");
        }
    }

    @Override
    @Transactional
    public void revokeAllSessions(UUID userId, String reason) {
        if (userId == null) return;
        long revoked = refreshTokenRepository.deleteByUserIdAndRevokedAtIsNull(userId);
        log.info("Đã thu hồi {} phiên của người dùng {} (lý do: {})", revoked, userId, reason);
    }

    @Override
    @Transactional
    public void revokeAllSessionsByEmployeeCode(String employeeCode, String reason) {
        if (employeeCode == null || employeeCode.isBlank()) return;
        userRepository.findByEmployeeCodeIgnoreCaseOrEmailIgnoreCase(employeeCode)
                .ifPresent(u -> revokeAllSessions(u.getId(), reason));
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class PasswordResetOtpInfo {
        private String otp;
        private LocalDateTime expiresAt;
        private UUID userId;
        private String email;
    }

    private static final Map<String, PasswordResetOtpInfo> OTP_STORE = new java.util.concurrent.ConcurrentHashMap<>();
    /** Số lần nhập sai OTP tối đa cho mỗi email/mã nhân viên trước khi buộc xin mã mới. */
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final Map<String, Integer> OTP_FAILED_ATTEMPTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.security.SecureRandom OTP_RANDOM = new java.security.SecureRandom();

    @Override
    @Transactional(readOnly = true)
    public void sendPasswordResetOtp(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập Email hoặc Mã nhân viên.");
        }
        String target = email.trim();
        User user = userRepository.findByEmail(target).orElse(null);
        if (user == null) {
            user = userRepository.findByEmployeeCodeIgnoreCaseOrEmailIgnoreCase(target).orElse(null);
        }
        if (user == null) {
            throw new IllegalArgumentException("Email hoặc mã nhân viên '" + target + "' không tồn tại trong hệ thống.");
        }
        if (user.getEmail() == null || user.getEmail().isBlank()) {
            throw new IllegalArgumentException("Tài khoản '" + target + "' chưa được cấu hình email liên kết để nhận mã OTP.");
        }
        String otp = String.format("%06d", OTP_RANDOM.nextInt(900000) + 100000);
        PasswordResetOtpInfo info = new PasswordResetOtpInfo(otp, LocalDateTime.now().plusMinutes(15), user.getId(), user.getEmail());
        OTP_STORE.put(user.getEmail().toLowerCase().trim(), info);
        if (user.getEmployeeCode() != null) {
            OTP_STORE.put(user.getEmployeeCode().toLowerCase().trim(), info);
        }
        emailService.sendPasswordResetEmail(user.getEmail(), user.getFullName(), otp);
        log.info("Đã tạo OTP đặt lại mật khẩu cho tài khoản {} ({})", user.getEmployeeCode(), user.getEmail());
    }

    @Override
    @Transactional
    public boolean resetPasswordWithOtp(String emailOrEmployeeCode, String otp, String newPassword) {
        if (emailOrEmployeeCode == null || emailOrEmployeeCode.isBlank()) {
            throw new RuntimeException("Email hoặc mã nhân viên không được để trống");
        }
        if (otp == null || otp.isBlank()) {
            throw new RuntimeException("Mã xác thực OTP là bắt buộc");
        }
        validatePasswordPolicy(newPassword);

        String key = emailOrEmployeeCode.trim().toLowerCase();
        PasswordResetOtpInfo info = OTP_STORE.get(key);

        User user = userRepository.findByEmail(emailOrEmployeeCode.trim())
                .orElseGet(() -> userRepository.findByEmployeeCodeIgnoreCaseOrEmailIgnoreCase(emailOrEmployeeCode.trim())
                        .orElse(null));

        if (user == null && info != null) {
            user = userRepository.findById(info.getUserId()).orElse(null);
        }

        // Chống dò OTP: giới hạn số lần thử và luôn trả lỗi trung tính. Khoá đếm
        // theo user id (ổn định) để không lách được bằng cách đổi giữa email và mã NV.
        String attemptKey = (user != null) ? "uid:" + user.getId() : "id:" + key;
        int failed = OTP_FAILED_ATTEMPTS.getOrDefault(attemptKey, 0);
        if (failed >= MAX_OTP_ATTEMPTS) {
            OTP_STORE.remove(key);
            OTP_FAILED_ATTEMPTS.remove(attemptKey);
            throw new RuntimeException("Bạn đã nhập sai quá số lần cho phép. Vui lòng yêu cầu mã OTP mới.");
        }
        boolean otpMatches = info != null
                && info.getOtp().equals(otp.trim())
                && !info.getExpiresAt().isBefore(LocalDateTime.now());
        if (user == null || !otpMatches) {
            OTP_FAILED_ATTEMPTS.merge(attemptKey, 1, Integer::sum);
            if (info != null && info.getExpiresAt().isBefore(LocalDateTime.now())) {
                OTP_STORE.remove(key);
                throw new RuntimeException("Mã OTP đã hết hiệu lực sau 15 phút. Vui lòng yêu cầu mã mới.");
            }
            throw new RuntimeException("Mã xác thực OTP không chính xác hoặc đã hết hạn");
        }

        // Không cho đặt lại mật khẩu để "hồi sinh" tài khoản đã bị khoá/ngừng hoạt động.
        if ("LOCKED".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đang bị tạm khóa — vui lòng liên hệ HR hoặc Quản trị viên.");
        }
        if ("INACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new RuntimeException("Tài khoản đã ngừng hoạt động — vui lòng liên hệ HR.");
        }

        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new RuntimeException("Mật khẩu mới không được trùng với mật khẩu gần nhất");
        }

        // Cập nhật mật khẩu mới (không tự đổi trạng thái tài khoản)
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        userRepository.save(user);

        // Xoá OTP đã dùng
        OTP_STORE.remove(key);
        OTP_FAILED_ATTEMPTS.remove(attemptKey);
        if (user.getEmail() != null) OTP_STORE.remove(user.getEmail().toLowerCase().trim());
        if (user.getEmployeeCode() != null) OTP_STORE.remove(user.getEmployeeCode().toLowerCase().trim());

        // Thu hồi toàn bộ phiên đăng nhập cũ
        revokeAllSessions(user.getId(), "PASSWORD_RESET_SUCCESS");

        // Gửi email xác nhận đặt lại mật khẩu thành công qua Gmail
        try {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                emailService.sendPasswordChangedSuccessEmail(user.getEmail(), user.getFullName(), "ĐẶT LẠI MẬT KHẨU QUA MÃ OTP");
            }
        } catch (Exception e) {
            log.warn("Không thể gửi email xác nhận đặt lại mật khẩu cho {}: {}", user.getEmail(), e.getMessage());
        }

        // Bắn thông báo nội bộ và push notification qua dispatcher
        try {
            notificationDispatcher.dispatch(
                    "SECURITY_ALERT",
                    user.getId(),
                    "Mật khẩu đã được đặt lại qua mã OTP",
                    "Mật khẩu của bạn đã được đặt lại thành công bằng mã xác thực OTP vào lúc "
                            + LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"))
                            + ". Toàn bộ các phiên đăng nhập cũ đã được thu hồi.",
                    "SECURITY",
                    "HIGH",
                    "/account/profile",
                    "password-reset:" + user.getId() + ":" + System.currentTimeMillis()
            );
        } catch (Exception ignored) {}

        log.info("Đặt lại mật khẩu thành công qua OTP cho nhân viên: {} ({})", user.getEmployeeCode(), user.getEmail());
        return true;
    }

    @Override
    public boolean testEmailConnection(String targetEmail, String testMessage) {
        return emailService.sendTestEmail(targetEmail, testMessage);
    }

    @Override
    public boolean configureSmtp(String host, int port, String username, String password) {
        String actor = CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : CurrentUser.role();
        return emailService.configureSmtp(host, port, username, password, actor != null ? actor : "HR_ADMIN");
    }

    @Override
    public boolean resetSmtpConfig() {
        String actor = CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : CurrentUser.role();
        return emailService.resetSmtpConfig(actor != null ? actor : "HR_ADMIN");
    }

    @Override
    public Map<String, Object> getSmtpStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("configured", emailService.isSmtpConfigured());
        status.put("senderEmail", emailService.getSenderEmail());
        status.put("defaultHost", "smtp.gmail.com");
        status.put("defaultPort", 587);
        status.put("lastConfiguredAt", emailService.getLastConfiguredAt());
        status.put("lastConfiguredBy", emailService.getLastConfiguredBy());
        return status;
    }

    @Override
    public void sendNotification(String toEmail, String fullName, String requestId, String requestType, String decision, String approverName, String approverComment) {
        emailService.sendRequestDecisionNotification(toEmail, fullName, requestId, requestType, decision, approverName, approverComment);
    }

    // ── Hồ sơ cá nhân ────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public ProfileResponse getMyProfile() {
        return toProfileResponse(requireCurrentUser());
    }

    @Override
    @Transactional
    public ProfileResponse updateMyProfile(UpdateProfileRequest req) {
        User user = requireCurrentUser();

        if (req.getFullName() != null) {
            String fullName = req.getFullName().trim();
            if (fullName.isEmpty()) {
                throw new RuntimeException("Họ tên không được để trống");
            }
            if (fullName.length() > 150) {
                throw new RuntimeException("Họ tên không được vượt quá 150 ký tự");
            }
            user.setFullName(fullName);
        }

        if (req.getPhone() != null) {
            String phone = req.getPhone().trim();
            if (phone.length() > 20) {
                throw new RuntimeException("Số điện thoại không được vượt quá 20 ký tự");
            }
            if (!phone.isEmpty() && !phone.matches("[0-9+()\\-\\s.]+")) {
                throw new RuntimeException("Số điện thoại không hợp lệ");
            }
            user.setPhone(phone.isEmpty() ? null : phone);
        }

        if (req.getAvatarUrl() != null) {
            String avatarUrl = req.getAvatarUrl().trim();
            if (avatarUrl.isEmpty()) {
                user.setAvatarUrl(null);
            } else {
                if (!avatarUrl.matches("^data:image/(png|jpeg|jpg|webp);base64,[A-Za-z0-9+/=]+$")) {
                    throw new RuntimeException("Ảnh đại diện không hợp lệ (chỉ nhận PNG/JPEG/WEBP)");
                }
                if (avatarUrl.length() > 400_000) {
                    throw new RuntimeException("Ảnh đại diện quá lớn — vui lòng chọn ảnh nhỏ hơn");
                }
                user.setAvatarUrl(avatarUrl);
            }
        }

        if (req.getTheme() != null) {
            String theme = req.getTheme().trim();
            if (!ALLOWED_THEMES.contains(theme)) {
                throw new RuntimeException("Template giao diện không hợp lệ (chỉ nhận: "
                        + String.join(", ", ALLOWED_THEMES) + ")");
            }
            user.setTheme(theme);
        }

        userRepository.save(user);
        log.info("Nhân viên {} cập nhật hồ sơ cá nhân", user.getEmployeeCode());
        return toProfileResponse(user);
    }

    private User requireCurrentUser() {
        UUID userId = CurrentUser.userId();
        if (userId == null) {
            throw new RuntimeException("Chưa đăng nhập");
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản đang đăng nhập"));
    }

    private ProfileResponse toProfileResponse(User user) {
        String teamName = null;
        String departmentName = null;
        if (user.getTeamId() != null) {
            Team team = teamRepository.findById(user.getTeamId()).orElse(null);
            if (team != null) {
                teamName = team.getName();
                if (team.getParentId() != null) {
                    departmentName = teamRepository.findById(team.getParentId())
                            .map(Team::getName).orElse(null);
                }
            }
        }

        User manager = user.getManagerId() == null ? null
                : userRepository.findById(user.getManagerId()).orElse(null);
        LocalDate hireDate = user.getHireDate() != null ? user.getHireDate() : user.getJoinedDate();

        return ProfileResponse.builder()
                .employeeCode(user.getEmployeeCode())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .avatarUrl(user.getAvatarUrl())
                .theme(user.getTheme())
                .role(user.getRole())
                .teamName(teamName)
                .departmentName(departmentName)
                .positionName(user.getPositionName())
                .managerCode(manager != null ? manager.getEmployeeCode() : null)
                .managerName(manager != null ? manager.getFullName() : null)
                .hireDate(hireDate != null ? hireDate.toString() : null)
                .employmentType(user.getEmploymentType() != null ? user.getEmploymentType() : "OFFICIAL")
                .officialDate(user.getOfficialDate() != null ? user.getOfficialDate().toString() : null)
                .status(user.getStatus())
                // face_profiles là nguồn sự thật: chỉ hồ sơ đã được HR duyệt mới có
                // status='active'; yêu cầu đang chờ được tách riêng ở facePending.
                .faceEnrolled(faceProfileRepository.existsByUserIdAndStatus(user.getId(), "active"))
                .facePending(faceEnrollmentRequestRepository.existsByUserIdAndStatus(user.getId(), "pending"))
                .mustChangePassword(Boolean.TRUE.equals(user.getMustChangePassword()))
                .hasPasskey(passkeyCredentialRepository
                        .countByUserIdAndRevokedAtIsNull(user.getId()) > 0)
                .build();
    }
}
