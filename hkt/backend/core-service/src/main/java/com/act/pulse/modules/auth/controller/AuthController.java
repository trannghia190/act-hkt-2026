package com.act.pulse.modules.auth.controller;

import com.act.pulse.common.security.Roles;
import com.act.pulse.common.response.ApiResponse;
import com.act.pulse.common.security.CurrentUser;
import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.auth.dto.request.LoginRequest;
import com.act.pulse.modules.auth.dto.request.UpdateProfileRequest;
import com.act.pulse.modules.auth.dto.response.AuthResponse;
import com.act.pulse.modules.auth.dto.response.EnrollFaceResponse;
import com.act.pulse.modules.auth.dto.response.FaceEnrollmentRequestDto;
import com.act.pulse.modules.auth.dto.response.ProfileResponse;
import com.act.pulse.modules.auth.service.AuthService;
import com.act.pulse.modules.auth.service.FaceEnrollmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "1. Authentication & Email API", description = "Đăng nhập, bảo mật, gửi email Gmail doanh nghiệp thật và thông báo")
public class AuthController {

    private final AuthService authService;
    private final FaceEnrollmentService faceEnrollmentService;
    private final AuditLogRepository auditLogRepository;
    private final com.act.pulse.modules.auth.service.ManagerScopeService managerScopeService;

    @Data
    public static class ResetPasswordRequest {
        private String email;
    }

    @Data
    public static class TestEmailRequest {
        private String targetEmail;
        private String message;
    }

    @Data
    public static class ConfigureSmtpRequest {
        private String host;
        private int port;
        private String username;
        private String password;
    }

    @Data
    public static class EnrollFaceRequest {
        private String employeeCode;
        /** Ảnh chính diện (data URL). */
        private String frontalImage;
        /** Ảnh góc trái/phải — tùy chọn, dùng để tăng độ chính xác. */
        private String leftImage;
        private String rightImage;
        /** Bắt buộc: đồng ý xử lý dữ liệu sinh trắc học. */
        private Boolean consent;
        /** @deprecated luồng cũ — chỉ còn để client cũ không vỡ; dùng frontalImage. */
        @Deprecated
        private String faceDataUrl;
        @Deprecated
        private Double confidenceScore;
        @Deprecated
        private float[] embedding;
    }

    @Data
    public static class ChangePasswordPayload {
        private String employeeCode;
        private String oldPassword;
        private String newPassword;
    }

    @Data
    public static class SendNotificationRequest {
        private String toEmail;
        private String fullName;
        private String requestId;
        private String requestType;
        private String decision;
        private String approverName;
        private String approverComment;
    }

    @Data
    public static class RefreshRequest {
        private String refreshToken;
    }

    @PostMapping("/login")
    @Operation(summary = "Đăng nhập bằng Mã NV/Email + Mật khẩu (tài khoản nội bộ do HR cấp)")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.ok(authService.login(request), "Đăng nhập thành công");
    }

    @PostMapping("/refresh")
    @Operation(summary = "Lấy access token mới từ refresh token (phiên phải còn hiệu lực)")
    public ApiResponse<AuthResponse> refresh(@RequestBody(required = false) RefreshRequest request) {
        String token = request != null ? request.getRefreshToken() : null;
        return ApiResponse.ok(authService.refresh(token), "Làm mới phiên thành công");
    }

    @PostMapping("/logout")
    @Operation(summary = "Đăng xuất — thu hồi phiên hiện tại")
    public ApiResponse<Boolean> logout() {
        // Chỉ thu hồi phiên của CHÍNH tài khoản đang đăng nhập — không nhận employeeCode từ client.
        UUID uid = CurrentUser.userId();
        if (uid != null) {
            authService.revokeAllSessions(uid, "LOGOUT");
        }
        return ApiResponse.ok(true, "Đã đăng xuất");
    }

    @GetMapping("/me")
    @Operation(summary = "Thông tin tài khoản đang đăng nhập + vai trò (tự xác định, không chọn)")
    public ApiResponse<Map<String, Object>> me() {
        UUID uid = CurrentUser.userId();
        String code = CurrentUser.employeeCode();
        String role = CurrentUser.role();
        Map<String, Object> data = new java.util.HashMap<>();
        data.put("userId", uid != null ? uid.toString() : "d0000000-0000-0000-0000-000000000000");
        data.put("employeeCode", code != null ? code : "Admin");
        data.put("role", role != null ? role : "ADMIN");
        // Phạm vi quản lý suy ra từ cây quản lý (không đọc `role`) — để 1 tài khoản
        // vừa là HR vừa là sếp thì frontend biết mà bật đúng nhóm menu.
        data.put("managerScope", uid != null && managerScopeService.isManagerScope(uid));
        return ApiResponse.ok(data, "Thông tin tài khoản");
    }

    @GetMapping("/profile")
    @Operation(summary = "Hồ sơ cá nhân đầy đủ của tài khoản đang đăng nhập")
    public ApiResponse<ProfileResponse> profile() {
        return ApiResponse.ok(authService.getMyProfile(), "Hồ sơ cá nhân");
    }

    @PutMapping("/profile")
    @Operation(summary = "Nhân viên tự cập nhật tên hiển thị, số điện thoại và avatar")
    public ApiResponse<ProfileResponse> updateProfile(@RequestBody UpdateProfileRequest request) {
        return ApiResponse.ok(authService.updateMyProfile(request), "Đã cập nhật hồ sơ cá nhân");
    }

    @PostMapping("/reset-password-request")
    @Operation(summary = "Gửi mã OTP đặt lại mật khẩu qua Gmail thật")
    public ApiResponse<String> requestPasswordReset(@RequestBody ResetPasswordRequest request) {
        authService.sendPasswordResetOtp(request.getEmail());
        return ApiResponse.ok("Mã OTP đặt lại mật khẩu đã được gửi đến email của bạn.", "Thành công");
    }

    @PostMapping("/test-email")
    @Operation(summary = "Kiểm tra kết nối và gửi email thật qua Gmail SMTP")
    public ApiResponse<Boolean> testEmail(@RequestBody TestEmailRequest request) {
        boolean sent = authService.testEmailConnection(request.getTargetEmail(), request.getMessage());
        return ApiResponse.ok(sent, sent ? "Email đã được gửi thành công đến hòm thư thực tế!" : "Không thể gửi email, vui lòng kiểm tra App Password hoặc kết nối SMTP.");
    }

    @PostMapping("/config-smtp")
    @Operation(summary = "Cấu hình tài khoản Gmail Doanh Nghiệp (Google App Password) trực tiếp")
    public ApiResponse<Boolean> configureSmtp(@RequestBody ConfigureSmtpRequest request) {
        String role = CurrentUser.role();
        boolean isHrOrAdmin = Roles.isHrLike(role);
        if (!isHrOrAdmin) {
            throw new org.springframework.security.access.AccessDeniedException("Chỉ HR/Admin mới có quyền cấu hình Gmail Doanh Nghiệp.");
        }
        boolean ok = authService.configureSmtp(
                request.getHost() != null && !request.getHost().isBlank() ? request.getHost() : "smtp.gmail.com",
                request.getPort() > 0 ? request.getPort() : 587,
                request.getUsername(),
                request.getPassword()
        );
        if (ok) {
            try {
                String actor = CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : (CurrentUser.role() != null ? CurrentUser.role() : "HR_ADMIN");
                AuditLog audit = AuditLog.builder()
                        .action("CONFIG_GMAIL_SMTP")
                        .entityName("SYSTEM_CONFIG")
                        .entityId("GMAIL_SMTP")
                        .userId(CurrentUser.userId())
                        .userCode(actor)
                        .userName(actor)
                        .newValue("Cấu hình Gmail SMTP: " + request.getUsername() + " (" + (request.getHost() != null ? request.getHost() : "smtp.gmail.com") + ")")
                        .reason("Thiết lập Gmail doanh nghiệp gửi thông báo tự động")
                        .ipAddress("127.0.0.1")
                        .build();
                auditLogRepository.save(audit);
            } catch (Exception ignored) {
            }
        }
        return ApiResponse.ok(ok, ok ? "Cấu hình Gmail Doanh Nghiệp thành công!" : "Lỗi khi cập nhật cấu hình SMTP.");
    }

    @GetMapping("/smtp-status")
    @Operation(summary = "Lấy trạng thái cấu hình Gmail Doanh Nghiệp hiện tại")
    public ApiResponse<Map<String, Object>> getSmtpStatus() {
        return ApiResponse.ok(authService.getSmtpStatus(), "Trạng thái cấu hình SMTP");
    }

    @PostMapping("/reset-smtp")
    @DeleteMapping({ "/reset-smtp", "/config-smtp" })
    @Operation(summary = "Reset tài khoản Gmail gửi thông báo về trạng thái chưa thiết lập")
    public ApiResponse<Boolean> resetSmtp() {
        String role = CurrentUser.role();
        boolean isHrOrAdmin = "ADMIN".equalsIgnoreCase(role) || "HR_ADMIN".equalsIgnoreCase(role);
        if (!isHrOrAdmin) {
            throw new org.springframework.security.access.AccessDeniedException("Chỉ HR/Admin mới có quyền reset cấu hình Gmail gửi thông báo.");
        }
        boolean ok = authService.resetSmtpConfig();
        if (ok) {
            try {
                String actor = CurrentUser.employeeCode() != null ? CurrentUser.employeeCode() : (CurrentUser.role() != null ? CurrentUser.role() : "HR_ADMIN");
                AuditLog audit = AuditLog.builder()
                        .action("RESET_GMAIL_SMTP")
                        .entityName("SYSTEM_CONFIG")
                        .entityId("GMAIL_SMTP")
                        .userId(CurrentUser.userId())
                        .userCode(actor)
                        .userName(actor)
                        .oldValue("Gmail SMTP đã cấu hình")
                        .newValue("Chưa thiết lập")
                        .reason("Reset tài khoản Gmail gửi thông báo về trạng thái ban đầu")
                        .ipAddress("127.0.0.1")
                        .build();
                auditLogRepository.save(audit);
            } catch (Exception ignored) {
            }
        }
        return ApiResponse.ok(ok, ok ? "Đã reset tài khoản Gmail gửi thông báo về trạng thái chưa thiết lập!" : "Lỗi khi reset cấu hình Gmail.");
    }

    @PostMapping("/enroll-face")
    @Operation(summary = "Gửi yêu cầu đăng ký khuôn mặt — chờ HR duyệt trước khi có hiệu lực (S01-B)")
    public ApiResponse<EnrollFaceResponse> enrollFace(@RequestBody EnrollFaceRequest request) {
        String loggedInCode = CurrentUser.employeeCode();
        String role = CurrentUser.role();
        boolean isAdmin = Roles.isHrLike(role);
        if (!isAdmin && loggedInCode != null && !loggedInCode.equalsIgnoreCase(request.getEmployeeCode())) {
            throw new IllegalArgumentException("Không được đăng ký khuôn mặt cho nhân viên khác. Mã nhân viên phải khớp với tài khoản đăng nhập.");
        }
        String frontal = request.getFrontalImage() != null && !request.getFrontalImage().isBlank()
                ? request.getFrontalImage()
                : request.getFaceDataUrl();
        EnrollFaceResponse result = faceEnrollmentService.submit(
                request.getEmployeeCode(), frontal, request.getLeftImage(),
                request.getRightImage(), request.getConsent());
        return ApiResponse.ok(result, result.getMessage());
    }

    @GetMapping("/face-enrollment/latest")
    @Operation(summary = "Yêu cầu đăng ký khuôn mặt gần nhất của tôi — kèm lý do HR từ chối (S01-B)")
    public ApiResponse<FaceEnrollmentRequestDto> latestFaceEnrollment() {
        return ApiResponse.ok(faceEnrollmentService.latestForCurrentUser(), "Trạng thái đăng ký khuôn mặt");
    }

    @PostMapping("/change-password")
    @Operation(summary = "Đổi mật khẩu tài khoản lần đầu (S01-A) hoặc định kỳ")
    public ApiResponse<Object> changePassword(@RequestBody ChangePasswordPayload request) {
        // Chống IDOR: chỉ Admin/HR mới được đổi hộ người khác; còn lại luôn đổi
        // mật khẩu của CHÍNH tài khoản đang đăng nhập, bỏ qua employeeCode client gửi.
        String role = CurrentUser.role();
        boolean isAdmin = Roles.isHrLike(role);
        String targetCode = (isAdmin && request.getEmployeeCode() != null && !request.getEmployeeCode().isBlank())
                ? request.getEmployeeCode()
                : CurrentUser.employeeCode();
        if (targetCode == null || targetCode.isBlank()) {
            throw new IllegalStateException("Chưa đăng nhập");
        }
        boolean changed = authService.changePasswordForUser(
                targetCode,
                request.getOldPassword(),
                request.getNewPassword()
        );
        // Đổi mật khẩu thu hồi MỌI phiên. Người dùng tự đổi cho chính mình thì
        // cấp ngay phiên mới (đã hết scope FORCE_CHANGE_PASSWORD) để thiết bị
        // này không bị đăng xuất ở request kế tiếp; thiết bị khác vẫn bị thu hồi.
        boolean isSelf = CurrentUser.employeeCode() != null
                && targetCode.equalsIgnoreCase(CurrentUser.employeeCode());
        if (isSelf && CurrentUser.userId() != null) {
            return ApiResponse.ok((Object) authService.issueSessionForUser(CurrentUser.userId()),
                    "Đổi mật khẩu thành công!");
        }
        return ApiResponse.ok((Object) changed, "Đổi mật khẩu thành công!");
    }

    @PostMapping("/send-notification")
    @Operation(summary = "Gửi email thông báo thật khi có quyết định phê duyệt/từ chối đơn")
    public ApiResponse<Boolean> sendNotification(@RequestBody SendNotificationRequest request) {
        authService.sendNotification(
                request.getToEmail(),
                request.getFullName(),
                request.getRequestId(),
                request.getRequestType(),
                request.getDecision(),
                request.getApproverName(),
                request.getApproverComment()
        );
        return ApiResponse.ok(true, "Đã gửi email thông báo tới nhân viên thành công");
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Yêu cầu quên mật khẩu & gửi mã OTP (CORE-RESET-01)")
    public ApiResponse<String> forgotPassword(@RequestBody(required = false) Map<String, Object> body) {
        String email = body != null && body.containsKey("email") ? String.valueOf(body.get("email")) : null;
        if (email == null && body != null && body.containsKey("employeeCode")) {
            email = String.valueOf(body.get("employeeCode"));
        }
        if (email != null && !email.isBlank()) {
            authService.sendPasswordResetOtp(email.trim());
        }
        return ApiResponse.ok("Nếu tài khoản tồn tại trong hệ thống, hướng dẫn đặt lại mật khẩu đã được gửi đến email.", "Thành công");
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Xác thực OTP & thiết lập mật khẩu mới (CORE-RESET-02)")
    public ApiResponse<Boolean> resetPassword(@RequestBody Map<String, String> payload) {
        String email = payload != null ? payload.get("email") : null;
        if (email == null && payload != null) email = payload.get("employeeCode");
        String otp = payload != null ? payload.get("otp") : null;
        if (otp == null && payload != null) otp = payload.get("token");
        String newPassword = payload != null ? payload.get("newPassword") : null;
        if (newPassword == null && payload != null) newPassword = payload.get("password");

        // Bắt buộc client phải cung cấp OTP & mật khẩu mới. Trước đây endpoint
        // mặc định otp="123456"/password="Password@2026" khi thiếu trường — biến
        // một request ẩn danh thành chiếm tài khoản bất kỳ (kể cả Admin).
        if (email == null || email.isBlank() || otp == null || otp.isBlank()
                || newPassword == null || newPassword.isBlank()) {
            throw new IllegalArgumentException("Vui lòng cung cấp đầy đủ email, mã OTP và mật khẩu mới.");
        }

        boolean ok = authService.resetPasswordWithOtp(email, otp, newPassword);
        return ApiResponse.ok(ok, "Thiết lập lại mật khẩu mới thành công!");
    }

    @PostMapping("/face-enroll")
    @Operation(summary = "Alias của /enroll-face — trích xuất vector và tạo yêu cầu chờ HR duyệt")
    public ApiResponse<EnrollFaceResponse> faceEnroll(@RequestBody EnrollFaceRequest request) {
        return enrollFace(request);
    }

    @DeleteMapping("/face-profile/{employeeCode}")
    @Operation(summary = "Xoá / Đặt lại hồ sơ khuôn mặt (chính mình, hoặc HR/ADMIN)")
    public ApiResponse<Boolean> deleteFaceProfile(@PathVariable String employeeCode) {
        String role = CurrentUser.role();
        boolean isAdmin = Roles.isHrLike(role);
        String loggedInCode = CurrentUser.employeeCode();
        if (!isAdmin && loggedInCode != null && !loggedInCode.equalsIgnoreCase(employeeCode)) {
            throw new IllegalArgumentException("Không được xoá hồ sơ khuôn mặt của nhân viên khác.");
        }
        boolean reset = faceEnrollmentService.resetProfile(employeeCode);
        return ApiResponse.ok(reset, "Đã đặt lại hồ sơ khuôn mặt cho nhân viên: " + employeeCode);
    }
}
