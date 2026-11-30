package com.act.pulse.modules.auth.service;

import com.act.pulse.modules.auth.dto.request.LoginRequest;
import com.act.pulse.modules.auth.dto.request.UpdateProfileRequest;
import com.act.pulse.modules.auth.dto.response.AuthResponse;
import com.act.pulse.modules.auth.dto.response.ProfileResponse;
import com.act.pulse.modules.auth.entity.User;

import java.util.Map;
import java.util.UUID;

public interface AuthService {
    AuthResponse login(LoginRequest request);

    /** Đăng nhập bằng passkey — chữ ký WebAuthn đã verify xong, chỉ phát hành phiên. */
    AuthResponse loginWithPasskey(User user);

    /** Làm mới access token từ refresh token còn hiệu lực (bắt buộc — không có đường tắt bằng mã nhân viên). */
    AuthResponse refresh(String refreshToken);

    void changePassword(String currentPassword, String newPassword);

    boolean changePasswordForUser(String employeeCode, String oldPassword, String newPassword);

    /**
     * Cấp phiên mới cho tài khoản ngay sau khi đổi mật khẩu — giữ thiết bị hiện
     * tại đăng nhập trong khi mọi phiên cũ (kể cả token còn scope
     * FORCE_CHANGE_PASSWORD) đã bị thu hồi.
     */
    AuthResponse issueSessionForUser(UUID userId);

    /** Hồ sơ cá nhân của tài khoản đang đăng nhập. */
    ProfileResponse getMyProfile();

    /** Nhân viên tự cập nhật tên hiển thị / số điện thoại / avatar. */
    ProfileResponse updateMyProfile(UpdateProfileRequest request);

    /** Thu hồi toàn bộ phiên của tài khoản (đổi mật khẩu / đăng xuất). */
    void revokeAllSessions(UUID userId, String reason);

    void revokeAllSessionsByEmployeeCode(String employeeCode, String reason);

    void sendPasswordResetOtp(String email);

    boolean resetPasswordWithOtp(String emailOrEmployeeCode, String otp, String newPassword);

    boolean testEmailConnection(String targetEmail, String testMessage);

    boolean configureSmtp(String host, int port, String username, String password);

    boolean resetSmtpConfig();

    Map<String, Object> getSmtpStatus();

    void sendNotification(String toEmail, String fullName, String requestId, String requestType,
                          String decision, String approverName, String approverComment);
}
