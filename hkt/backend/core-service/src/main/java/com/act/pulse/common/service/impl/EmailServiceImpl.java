package com.act.pulse.common.service.impl;

import com.act.pulse.common.entity.SystemConfig;
import com.act.pulse.common.repository.SystemConfigRepository;
import com.act.pulse.common.service.EmailService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.internet.MimeMessage;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Properties;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;
    private final SystemConfigRepository systemConfigRepository;
    private final com.act.pulse.common.service.SystemConfigService systemConfigService;
    private final ObjectMapper objectMapper;

    @Value("${spring.mail.username:}")
    private String senderEmail;

    @Value("${spring.mail.host:smtp.gmail.com}")
    private String mailHost;

    /**
     * Chế độ dev: chưa cấu hình SMTP thì in email ra log và vẫn coi là đã gửi.
     * Bật qua {@code MAIL_DEV_LOG=true} (run-local.sh) — mặc định tắt để production
     * không âm thầm bỏ qua email.
     */
    @Value("${app.mail.dev-log:false}")
    private boolean devLogMail;

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss dd/MM/yyyy");
    private static final String SMTP_CONFIG_KEY = "SMTP_CONFIG";

    private String lastConfiguredAt = null;
    private String lastConfiguredBy = null;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SmtpConfigDto {
        private String host;
        private int port;
        private String username;
        private String password;
        private String lastConfiguredAt;
        private String lastConfiguredBy;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initPersistedConfigFromDb() {
        try {
            java.util.Optional<SystemConfig> opt = systemConfigRepository.findByConfigKey(SMTP_CONFIG_KEY);
            if (opt.isPresent() && opt.get().getConfigValue() != null && !opt.get().getConfigValue().isBlank()) {
                SmtpConfigDto dto = objectMapper.readValue(opt.get().getConfigValue(), SmtpConfigDto.class);
                applySmtpDto(dto);
                log.info("Đã nạp lại cấu hình SMTP từ Database (table system_configs): sender={}, host={}, port={}, configuredBy={}",
                        dto.getUsername(), dto.getHost(), dto.getPort(), dto.getLastConfiguredBy());
                return;
            }

            // Fallback & Auto-migration: nếu DB chưa có nhưng có file properties cũ thì nạp và migrate vào DB
            File oldFile = new File(".smtp-config.properties");
            if (oldFile.exists() && oldFile.isFile()) {
                Properties props = new Properties();
                try (FileInputStream in = new FileInputStream(oldFile)) {
                    props.load(in);
                }
                String host = props.getProperty("mail.host", "smtp.gmail.com");
                int port = Integer.parseInt(props.getProperty("mail.port", "587"));
                String username = props.getProperty("mail.username", "");
                String password = props.getProperty("mail.password", "");
                String configuredAt = props.getProperty("mail.configuredAt", "");
                String configuredBy = props.getProperty("mail.configuredBy", "HR_ADMIN");

                if (username != null && !username.isBlank() && password != null && !password.isBlank()) {
                    SmtpConfigDto dto = SmtpConfigDto.builder()
                            .host(host)
                            .port(port)
                            .username(username)
                            .password(password)
                            .lastConfiguredAt(configuredAt)
                            .lastConfiguredBy(configuredBy)
                            .build();
                    applySmtpDto(dto);
                    persistSmtpConfigToDb(host, port, username, password, configuredAt, configuredBy);
                    try {
                        oldFile.delete();
                    } catch (Exception ignored) {}
                    log.info("Đã tự động migrate cấu hình SMTP từ file cũ vào Database thành công!");
                }
            }
        } catch (Exception ex) {
            log.warn("Lỗi khi nạp lại cấu hình SMTP từ Database: {}", ex.getMessage());
        }
    }

    private void applySmtpDto(SmtpConfigDto dto) {
        if (dto.getUsername() != null && !dto.getUsername().isBlank() && dto.getPassword() != null && !dto.getPassword().isBlank()) {
            if (mailSender instanceof JavaMailSenderImpl impl) {
                impl.setHost(dto.getHost() != null && !dto.getHost().isBlank() ? dto.getHost() : "smtp.gmail.com");
                impl.setPort(dto.getPort() > 0 ? dto.getPort() : 587);
                impl.setUsername(dto.getUsername());
                impl.setPassword(dto.getPassword());
                Properties mailProps = impl.getJavaMailProperties();
                mailProps.put("mail.transport.protocol", "smtp");
                mailProps.put("mail.smtp.auth", "true");
                mailProps.put("mail.smtp.starttls.enable", "true");
                mailProps.put("mail.smtp.starttls.required", "true");
                mailProps.put("mail.smtp.ssl.trust", impl.getHost());
                mailProps.put("mail.smtp.connectiontimeout", "8000");
                mailProps.put("mail.smtp.timeout", "8000");
                mailProps.put("mail.smtp.writetimeout", "8000");
            }
            this.senderEmail = dto.getUsername();
            this.mailHost = dto.getHost();
            this.lastConfiguredAt = dto.getLastConfiguredAt();
            this.lastConfiguredBy = dto.getLastConfiguredBy();
        }
    }

    private void persistSmtpConfigToDb(String host, int port, String username, String password, String configuredAt, String configuredBy) {
        try {
            SmtpConfigDto dto = SmtpConfigDto.builder()
                    .host(host != null ? host : "smtp.gmail.com")
                    .port(port)
                    .username(username != null ? username : "")
                    .password(password != null ? password : "")
                    .lastConfiguredAt(configuredAt != null ? configuredAt : "")
                    .lastConfiguredBy(configuredBy != null ? configuredBy : "")
                    .build();
            String json = objectMapper.writeValueAsString(dto);

            SystemConfig config = systemConfigRepository.findByConfigKey(SMTP_CONFIG_KEY)
                    .orElseGet(() -> SystemConfig.builder().configKey(SMTP_CONFIG_KEY).build());
            config.setConfigValue(json);
            config.setDescription("Cấu hình tài khoản gửi Gmail SMTP Doanh Nghiệp");
            config.setUpdatedBy(configuredBy != null ? configuredBy : "HR_ADMIN");
            systemConfigRepository.save(config);

            log.info("Đã lưu cấu hình SMTP bền vững vào Database (table system_configs)");
        } catch (Exception ex) {
            log.warn("Không thể lưu cấu hình SMTP vào Database: {}", ex.getMessage());
        }
    }

    @Override
    public boolean configureSmtp(String host, int port, String username, String password) {
        return configureSmtp(host, port, username, password, "HR_ADMIN");
    }

    @Override
    public boolean configureSmtp(String host, int port, String username, String password, String configuredBy) {
        try {
            if (mailSender instanceof JavaMailSenderImpl impl) {
                impl.setHost(host != null && !host.isBlank() ? host : "smtp.gmail.com");
                impl.setPort(port > 0 ? port : 587);
                impl.setUsername(username);
                impl.setPassword(password);

                Properties props = impl.getJavaMailProperties();
                props.put("mail.transport.protocol", "smtp");
                props.put("mail.smtp.auth", "true");
                props.put("mail.smtp.starttls.enable", "true");
                props.put("mail.smtp.starttls.required", "true");
                props.put("mail.smtp.ssl.trust", impl.getHost());
                props.put("mail.smtp.connectiontimeout", "8000");
                props.put("mail.smtp.timeout", "8000");
                props.put("mail.smtp.writetimeout", "8000");

                this.senderEmail = username;
                this.mailHost = impl.getHost();
                this.lastConfiguredAt = LocalDateTime.now().format(TIME_FORMATTER);
                this.lastConfiguredBy = (configuredBy != null && !configuredBy.isBlank()) ? configuredBy : "HR_ADMIN";

                persistSmtpConfigToDb(impl.getHost(), impl.getPort(), username, password, this.lastConfiguredAt, this.lastConfiguredBy);

                log.info("Cập nhật cấu hình SMTP vào Database thành công: host={}, port={}, sender={} bởi {}", host, port, username, this.lastConfiguredBy);
                return true;
            }
            return false;
        } catch (Exception e) {
            log.error("Lỗi khi cấu hình SMTP: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean resetSmtpConfig(String resetBy) {
        try {
            if (mailSender instanceof JavaMailSenderImpl impl) {
                impl.setUsername(null);
                impl.setPassword(null);
                impl.setHost("smtp.gmail.com");
                impl.setPort(587);
                impl.getJavaMailProperties().clear();
            }
            this.senderEmail = null;
            this.mailHost = null;
            this.lastConfiguredAt = null;
            this.lastConfiguredBy = null;

            systemConfigRepository.findByConfigKey(SMTP_CONFIG_KEY).ifPresent(systemConfigRepository::delete);

            try {
                File oldFile = new File(".smtp-config.properties");
                if (oldFile.exists() && oldFile.isFile()) {
                    oldFile.delete();
                }
            } catch (Exception ignored) {}

            log.info("Đã reset cấu hình Gmail SMTP gửi thông báo về trạng thái chưa thiết lập bởi {}", resetBy);
            return true;
        } catch (Exception e) {
            log.error("Lỗi khi reset cấu hình SMTP: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean isSmtpConfigured() {
        if (mailSender instanceof JavaMailSenderImpl impl) {
            return impl.getUsername() != null && !impl.getUsername().isBlank()
                    && impl.getPassword() != null && !impl.getPassword().isBlank();
        }
        return senderEmail != null && !senderEmail.isBlank();
    }

    @Override
    public boolean isMailDeliverable() {
        return isSmtpConfigured() || devLogMail;
    }

    @Override
    public String getSenderEmail() {
        if (mailSender instanceof JavaMailSenderImpl impl && impl.getUsername() != null && !impl.getUsername().isBlank()) {
            return impl.getUsername();
        }
        return senderEmail != null ? senderEmail : "Chưa cấu hình";
    }

    @Override
    public String getLastConfiguredAt() {
        return lastConfiguredAt;
    }

    @Override
    public String getLastConfiguredBy() {
        return lastConfiguredBy;
    }

    // =========================================================================
    // 1. ACCOUNT ACTIVATION & FIRST LOGIN PASSWORD CHANGE
    // =========================================================================
    @Override
    public boolean sendAccountActivationEmail(String toEmail, String fullName, String employeeCode, String temporaryPassword) {
        String subject = "[Ascend Tech] Thông Báo Khởi Tạo Tài Khoản Nhân Viên & Kích Hoạt Lần Đầu";
        String preheader = "Kính gửi " + fullName + ", tài khoản làm việc tại Ascend Tech của bạn đã được khởi tạo. Vui lòng đăng nhập và kích hoạt ngay.";

        String profileUrl = systemConfigService.buildAbsoluteUrl("/profile");
        String loginUrl = systemConfigService.buildAbsoluteUrl("/login");

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Kính gửi <strong>%s</strong>,</p>
            <p style="color: #334155;">Bộ phận Nhân sự trân trọng thông báo: Tài khoản làm việc của Anh/Chị trên hệ thống quản trị nhân sự tập trung <strong style="color: #E31D1A;">Ascend Tech</strong> đã được khởi tạo thành công.</p>
            
            <!-- Credentials Card -->
            <div style="background-color: #f8fafc; border: 1px solid #e2e8f0; border-left: 4px solid #E31D1A; border-radius: 12px; padding: 20px; margin: 24px 0;">
                <div style="font-size: 11px; font-weight: 800; color: #E31D1A; text-transform: uppercase; letter-spacing: 0.8px; margin-bottom: 12px; border-bottom: 1px solid #e2e8f0; padding-bottom: 8px;">
                    📋 THÔNG TIN ĐĂNG NHẬP KHỞI TẠO
                </div>
                <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%" style="font-size: 14px;">
                    <tr>
                        <td style="padding: 7px 0; color: #64748b; width: 140px;">Mã nhân viên:</td>
                        <td style="padding: 7px 0; font-family: 'JetBrains Mono', Consolas, Monaco, monospace; font-weight: 800; color: #E31D1A; font-size: 16px;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 7px 0; color: #64748b;">Email đăng nhập:</td>
                        <td style="padding: 7px 0; font-weight: 600; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 7px 0; color: #64748b;">Mật khẩu tạm thời:</td>
                        <td style="padding: 7px 0;">
                            <span style="font-family: 'JetBrains Mono', Consolas, Monaco, monospace; font-weight: 800; background-color: #fee2e2; color: #991b1b; padding: 4px 10px; border-radius: 6px; font-size: 15px; letter-spacing: 1px; border: 1px solid #fecaca;">%s</span>
                        </td>
                    </tr>
                    <tr>
                        <td style="padding: 7px 0; color: #64748b;">Trạng thái tài khoản:</td>
                        <td style="padding: 7px 0;">
                            <span style="background-color: #fef3c7; color: #92400e; font-size: 11px; font-weight: 700; padding: 3px 8px; border-radius: 12px; border: 1px solid #fde68a;">Chờ đổi mật khẩu lần đầu</span>
                        </td>
                    </tr>
                </table>
            </div>

            <!-- Security Notice Box -->
            <div style="background-color: #fff1f2; border: 1px solid #fecdd3; border-left: 4px solid #E31D1A; border-radius: 8px; padding: 14px 16px; margin: 20px 0; font-size: 13px; color: #881337; line-height: 1.5;">
                <strong style="color: #991b1b;">🛡️ Yêu cầu bảo mật bắt buộc tại Ascend Tech:</strong><br>
                Nhằm tuân thủ tiêu chuẩn an toàn thông tin doanh nghiệp, ngay sau khi đăng nhập Anh/Chị sẽ được hệ thống tự động hướng dẫn:
                <ul style="margin: 6px 0 0 0; padding-left: 20px;">
                    <li><strong>Bước 1:</strong> Thiết lập mật khẩu mới (tối thiểu 8 ký tự, gồm chữ hoa, số &amp; ký tự đặc biệt).</li>
                    <li><strong>Bước 2:</strong> Hoàn tất đăng ký khuôn mặt sinh trắc học (Face Biometric) tại <a href="%s" style="color: #E31D1A; font-weight: 700; text-decoration: underline;">Cổng Hồ Sơ Cá Nhân</a> để sẵn sàng chấm công ca làm việc.</li>
                </ul>
            </div>
            """, fullName, employeeCode, toEmail, temporaryPassword, profileUrl);

        String htmlContent = buildMasterHtml(
                preheader,
                "linear-gradient(135deg, #7F1D1D 0%%, #B91C1C 45%%, #E31D1A 100%%)",
                "ONBOARDING",
                "Chào Mừng Thành Viên Mới!",
                "Kích hoạt tài khoản nhân viên & Đổi mật khẩu lần đầu",
                body,
                "ĐĂNG NHẬP & KÍCH HOẠT TÀI KHOẢN NGAY →",
                loginUrl
        );

        return sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // 2. PASSWORD RESET OTP VIA GMAIL
    // =========================================================================
    @Override
    public boolean sendPasswordResetEmail(String toEmail, String fullName, String resetToken) {
        String subject = "[Ascend Tech] Mã Xác Thực OTP Đặt Lại Mật Khẩu Tài Khoản";
        String preheader = "Mã OTP xác thực đặt lại mật khẩu là " + resetToken + " (hiệu lực 15 phút) hoặc bấm liên kết 1-click trong thư.";

        String encodedEmail;
        try {
            encodedEmail = java.net.URLEncoder.encode(toEmail, java.nio.charset.StandardCharsets.UTF_8.toString());
        } catch (Exception e) {
            encodedEmail = toEmail;
        }

        String directResetUrl = systemConfigService.buildAbsoluteUrl(
                "/forgot-password?email=" + encodedEmail + "&token=" + resetToken
        );

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Kính gửi <strong>%s</strong>,</p>
            <p style="color: #334155;">Hệ thống <strong style="color: #E31D1A;">Ascend Tech</strong> vừa tiếp nhận yêu cầu đặt lại mật khẩu cho tài khoản liên kết với địa chỉ email <strong>%s</strong>.</p>
            
            <p style="color: #334155; font-size: 13.5px;">Anh/Chị có thể lựa chọn <strong>1 trong 2 phương thức thuận tiện</strong> dưới đây để hoàn tất việc thiết lập mật khẩu mới ngay lập tức:</p>

            <!-- Method 1: Direct 1-Click Link (Recommended) -->
            <div style="background-color: #fff1f2; border: 1.5px solid #fecdd3; border-radius: 14px; padding: 20px; margin: 20px 0; text-align: center;">
                <div style="font-size: 12px; font-weight: 800; color: #991b1b; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 6px;">
                    ⚡ PHƯƠNG THỨC 1: ĐẶT LẠI MẬT KHẨU 1-CLICK (KHUYÊN DÙNG)
                </div>
                <p style="font-size: 12.5px; color: #475569; margin: 0 0 14px 0; line-height: 1.5;">
                    Không cần gõ lại mã OTP hay lo lắng bị reload trang — chỉ cần bấm nút bên dưới, hệ thống Ascend Tech sẽ tự động xác thực và mở ngay màn hình nhập mật khẩu mới:
                </p>
                <a href="%s" style="display: inline-block; background: linear-gradient(135deg, #E31D1A 0%%, #b91c1c 100%%); color: #ffffff; text-decoration: none; padding: 13px 30px; border-radius: 10px; font-weight: 700; font-size: 14px; letter-spacing: 0.3px; box-shadow: 0 4px 12px rgba(227,29,26,0.3);">
                    XÁC THỰC OTP &amp; ĐỔI MẬT KHẨU NGAY (1-CLICK) →
                </a>
            </div>

            <!-- Method 2: Manual OTP Code -->
            <div style="text-align: center; margin: 24px 0 16px 0;">
                <div style="font-size: 11.5px; font-weight: 700; color: #64748b; text-transform: uppercase; letter-spacing: 1px; margin-bottom: 8px;">
                    🔑 PHƯƠNG THỨC 2: NHẬP MÃ OTP THỦ CÔNG
                </div>
                <div style="background-color: #fff1f2; border: 2px dashed #fecdd3; border-radius: 14px; padding: 18px 24px; text-align: center; display: inline-block; min-width: 280px;">
                    <div style="font-family: 'JetBrains Mono', Consolas, Monaco, monospace; font-size: 38px; font-weight: 900; letter-spacing: 10px; color: #E31D1A;">
                        %s
                    </div>
                    <div style="display: inline-block; background-color: #ffe4e6; color: #991b1b; font-size: 11.5px; font-weight: 700; padding: 4px 12px; border-radius: 20px; margin-top: 8px;">
                        ⏳ Hiệu lực trong vòng 15 phút
                    </div>
                </div>
            </div>

            <!-- Caution Note -->
            <div style="background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 14px; font-size: 12px; color: #64748b; line-height: 1.6; margin-top: 20px;">
                <strong style="color: #E31D1A;">⚠️ Khuyến cáo an toàn thông tin:</strong><br>
                • Tuyệt đối <strong>không chia sẻ</strong> mã OTP hoặc đường dẫn 1-click này cho bất kỳ ai.<br>
                • Nếu Anh/Chị không gửi yêu cầu này, vui lòng bỏ qua email và thông báo ngay cho Quản trị viên hệ thống để phong tỏa tài khoản kịp thời.
            </div>
            """, fullName, toEmail, directResetUrl, resetToken);

        String htmlContent = buildMasterHtml(
                preheader,
                "linear-gradient(135deg, #7F1D1D 0%%, #B91C1C 45%%, #E31D1A 100%%)",
                "BẢO MẬT",
                "Xác Thực Đặt Lại Mật Khẩu",
                "Mã bảo mật OTP & Đường dẫn xác thực 1-Click từ Ascend Tech",
                body,
                "MỞ TRANG ĐẶT LẠI MẬT KHẨU (1-CLICK) →",
                directResetUrl
        );

        return sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // 2.1. PASSWORD CHANGED / RESET CONFIRMATION VIA GMAIL
    // =========================================================================
    @Override
    public boolean sendPasswordChangedSuccessEmail(String toEmail, String fullName, String changeType) {
        String subject = "[Ascend Tech] Xác Nhận Thay Đổi Mật Khẩu Tài Khoản Thành Công";
        String preheader = "Mật khẩu tài khoản Ascend Tech của " + fullName + " vừa được cập nhật thành công.";
        String timeStr = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss dd/MM/yyyy"));
        String loginUrl = systemConfigService.buildAbsoluteUrl("/login");

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Kính gửi <strong>%s</strong>,</p>
            <p style="color: #334155;">Hệ thống <strong style="color: #E31D1A;">Ascend Tech</strong> xin thông báo: Mật khẩu truy cập hệ thống của Anh/Chị đã được <strong style="color: #E31D1A;">cập nhật thành công</strong>.</p>

            <!-- Success Box -->
            <div style="background-color: #fff1f2; border: 1px solid #fecdd3; border-radius: 12px; padding: 18px 20px; margin: 20px 0;">
                <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%" style="font-size: 13px;">
                    <tr>
                        <td style="padding: 6px 0; color: #881337; width: 150px; font-weight: 600;">Hình thức thay đổi:</td>
                        <td style="padding: 6px 0; font-weight: 700; color: #E31D1A;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 6px 0; color: #881337; font-weight: 600;">Thời điểm ghi nhận:</td>
                        <td style="padding: 6px 0; font-weight: 600; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 6px 0; color: #881337; font-weight: 600;">Hộp thư nhận thông báo:</td>
                        <td style="padding: 6px 0; font-weight: 600; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 6px 0; color: #881337; font-weight: 600;">Trạng thái phiên làm việc:</td>
                        <td style="padding: 6px 0;">
                            <span style="background-color: #fee2e2; color: #991b1b; font-size: 11px; font-weight: 700; padding: 3px 8px; border-radius: 10px;">Đã thu hồi tất cả phiên cũ</span>
                        </td>
                    </tr>
                </table>
            </div>

            <!-- Session Revocation Notice -->
            <div style="background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 14px; font-size: 12px; color: #64748b; line-height: 1.6;">
                <strong>🔒 Cơ chế bảo vệ phiên đăng nhập:</strong><br>
                Theo chính sách bảo mật của Ascend Tech, khi mật khẩu thay đổi, <strong>toàn bộ các phiên làm việc cũ</strong> trên các thiết bị và trình duyệt khác đều tự động bị vô hiệu hóa và thu hồi. Vui lòng sử dụng mật khẩu mới để đăng nhập lại.
            </div>

            <div style="background-color: #fff1f2; border: 1px solid #fecdd3; border-radius: 8px; padding: 12px 16px; margin-top: 14px; font-size: 12px; color: #991b1b; line-height: 1.5;">
                <strong>⚠️ Cảnh báo an ninh:</strong> Nếu Anh/Chị <strong>KHÔNG</strong> thực hiện yêu cầu thay đổi mật khẩu này, hãy liên hệ ngay lập tức với Quản trị viên hệ thống hoặc Bộ phận Nhân sự qua hotline <strong style="color: #E31D1A;">1900 6868</strong> để khóa tài khoản khẩn cấp.
            </div>
            """, fullName, changeType != null ? changeType : "Đổi mật khẩu người dùng", timeStr, toEmail);

        String htmlContent = buildMasterHtml(
                preheader,
                "linear-gradient(135deg, #7F1D1D 0%%, #B91C1C 45%%, #E31D1A 100%%)",
                "BẢO MẬT",
                "Mật Khẩu Đã Được Thay Đổi",
                "Xác nhận cập nhật bảo mật tài khoản thành công tại Ascend Tech",
                body,
                "ĐĂNG NHẬP BẰNG MẬT KHẨU MỚI →",
                loginUrl
        );

        return sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // 3. REQUEST DECISION NOTIFICATION (APPROVED / REJECTED)
    // =========================================================================
    @Override
    public void sendRequestDecisionNotification(String toEmail, String fullName, String requestId, String requestType, String decision, String approverName, String approverComment) {
        boolean isApproved = "APPROVED".equalsIgnoreCase(decision);
        String statusText = isApproved ? "ĐÃ ĐƯỢC PHÊ DUYỆT" : "BỊ TỪ CHỐI";
        String statusColor = isApproved ? "#047857" : "#E31D1A";
        String statusBg = isApproved ? "#ecfdf5" : "#fff1f2";
        String statusBorder = isApproved ? "#a7f3d0" : "#fecdd3";
        String headerGradient = "linear-gradient(135deg, #7F1D1D 0%%, #B91C1C 45%%, #E31D1A 100%%)";

        String subject = String.format("[Ascend Tech] Kết Quả Phê Duyệt Đơn: %s — %s", requestId, statusText);
        String preheader = "Đơn yêu cầu " + requestId + " (" + requestType + ") của bạn đã " + (isApproved ? "được phê duyệt thành công." : "bị từ chối bởi cấp quản lý.");

        String requestsPortalUrl = systemConfigService.buildAbsoluteUrl("/attendance/requests");
        String todoPortalUrl = systemConfigService.buildAbsoluteUrl("/todo");

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Kính gửi <strong>%s</strong>,</p>
            <p style="color: #334155;">Cấp quản lý đã tiến hành xem xét và đưa ra kết quả xử lý đối với đơn yêu cầu của Anh/Chị trên hệ thống <strong style="color: #E31D1A;">Ascend Tech</strong>:</p>

            <!-- Status Pill Banner -->
            <div style="background-color: %s; border: 1.5px solid %s; border-radius: 10px; padding: 14px 18px; margin: 20px 0; text-align: center;">
                <span style="font-size: 16px; font-weight: 800; color: %s; letter-spacing: 0.5px;">
                    %s %s
                </span>
            </div>

            <!-- Details Card -->
            <div style="background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 12px; padding: 18px 20px; margin: 20px 0; font-size: 13px;">
                <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%">
                    <tr>
                        <td style="padding: 6px 0; color: #64748b; width: 140px;">Mã số đơn:</td>
                        <td style="padding: 6px 0; font-family: 'JetBrains Mono', Consolas, Monaco, monospace; font-weight: 800; color: #E31D1A; font-size: 14px;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 6px 0; color: #64748b;">Loại yêu cầu:</td>
                        <td style="padding: 6px 0; font-weight: 600; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 6px 0; color: #64748b;">Người phê duyệt:</td>
                        <td style="padding: 6px 0; font-weight: 600; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 6px 0; color: #64748b;">Thời gian xử lý:</td>
                        <td style="padding: 6px 0; color: #475569;">%s</td>
                    </tr>
                </table>
            </div>

            <!-- Approver Comment Card -->
            <div style="margin: 20px 0;">
                <div style="font-size: 12px; font-weight: 700; color: #475569; margin-bottom: 6px;">Ý KIẾN / LÝ DO TỪ NGƯỜI DUYỆT:</div>
                <div style="background-color: #ffffff; border-left: 4px solid %s; border: 1px solid #e2e8f0; border-left-width: 4px; border-left-color: %s; padding: 14px 18px; border-radius: 0 8px 8px 0; font-style: italic; color: #1e293b; font-size: 13px; line-height: 1.6;">
                    "%s"
                </div>
            </div>

            <p style="font-size: 13px; color: #64748b;">Dữ liệu bảng công và quỹ phép cá nhân liên quan đã được tự động đồng bộ hóa tương ứng với kết quả này.</p>
            
            <p style="font-size: 13px; color: #64748b;">Anh/Chị cũng có thể theo dõi danh sách việc cần xử lý khác tại <a href="%s" style="color: #E31D1A; font-weight: 700; text-decoration: underline;">Cổng Việc Cần Làm (Todo Inbox)</a>.</p>
            """,
                fullName,
                statusBg, statusBorder, statusColor,
                (isApproved ? "✓" : "✕"), statusText,
                requestId, requestType, approverName, LocalDateTime.now().format(TIME_FORMATTER),
                statusColor, statusColor,
                approverComment != null && !approverComment.isBlank() ? approverComment : "Không có ghi chú thêm từ người duyệt.",
                todoPortalUrl
        );

        String htmlContent = buildMasterHtml(
                preheader,
                headerGradient,
                isApproved ? "PHÊ DUYỆT" : "TỪ CHỐI",
                "Thông Báo Kết Quả Xử Lý Đơn",
                "Đơn yêu cầu: " + requestId + " (" + requestType + ")",
                body,
                "XEM CHI TIẾT ĐƠN TẠI CỔNG ĐƠN TỪ →",
                requestsPortalUrl
        );

        sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // 3b. THÔNG BÁO SỰ KIỆN TỔNG QUÁT (kênh email của tuỳ chỉnh S36)
    // =========================================================================
    @Override
    public boolean sendEventEmail(String toEmail, String fullName, String title, String content, String actionUrl) {
        if (toEmail == null || toEmail.isBlank()) return false;
        String subject = "[Ascend Tech] " + (title == null ? "Thông báo mới" : title);
        String preheader = (fullName != null ? "Kính gửi " + fullName + ": " : "") + (content != null ? content : "");
        if (preheader.length() > 140) {
            preheader = preheader.substring(0, 137) + "...";
        }

        String targetUrl = (actionUrl != null && !actionUrl.isBlank())
                ? systemConfigService.buildAbsoluteUrl(actionUrl)
                : systemConfigService.buildAbsoluteUrl("/todo");

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Kính gửi <strong>%s</strong>,</p>
            <p style="color: #334155;">Hệ thống <strong style="color: #E31D1A;">Ascend Tech</strong> vừa phát sinh thông báo quan trọng liên quan đến công việc của Anh/Chị:</p>

            <div style="background-color: #f8fafc; border: 1px solid #e2e8f0; border-left: 4px solid #E31D1A; border-radius: 8px; padding: 18px 20px; margin: 20px 0; font-size: 14px; color: #1e293b; line-height: 1.65;">
                <div style="font-weight: 700; color: #0f172a; margin-bottom: 8px; font-size: 15px;">
                    %s
                </div>
                <div>%s</div>
            </div>

            <p style="font-size: 13px; color: #64748b; margin-top: 16px;">
                Vui lòng nhấn nút điều hướng bên dưới để truy cập trực tiếp trang liên quan trên Cổng thông tin Ascend Tech và xử lý nội dung này ngay.
            </p>
            """,
                fullName != null ? fullName : "Cán bộ nhân viên",
                title != null ? title : "Thông báo",
                content != null ? content : "");

        String htmlContent = buildMasterHtml(
                preheader,
                "linear-gradient(135deg, #7F1D1D 0%%, #B91C1C 45%%, #E31D1A 100%%)",
                "THÔNG BÁO",
                title != null ? title : "Thông Báo Hệ Thống",
                "Cập nhật tự động từ Cổng thông tin Ascend Tech",
                body,
                "TRUY CẬP VÀ XỬ LÝ TRÊN CỔNG THÔNG TIN →",
                targetUrl
        );

        return sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // 4. DAILY MORNING DIGEST (08:00 AM)
    // =========================================================================
    @Override
    public boolean sendDailyDigestEmail(String toEmail, String fullName, List<Map<String, Object>> tasks, Map<String, Object> leaveSummary) {
        String subject = "[Ascend Tech] Bản Tin Công Việc Buổi Sáng · 08:00 AM";
        String preheader = "Bản tin 08:00 Ascend Tech: Bạn có " + (tasks != null ? tasks.size() : 0) + " việc cần xử lý và số dư phép năm hiện tại.";

        StringBuilder tasksHtml = new StringBuilder();
        if (tasks == null || tasks.isEmpty()) {
            tasksHtml.append("""
                <div style="text-align: center; padding: 24px; background: #fff1f2; border-radius: 8px; border: 1px solid #fecdd3; color: #881337; font-size: 13px;">
                    🎉 Hôm nay bạn không có công việc nào tồn đọng cần xử lý! Chúc bạn một ngày làm việc tràn đầy năng lượng tại Ascend Tech.
                </div>
            """);
        } else {
            tasksHtml.append("<div style=\"margin: 16px 0;\">");
            for (Map<String, Object> t : tasks) {
                String title = String.valueOf(t.getOrDefault("title", "Nhiệm vụ"));
                String desc = String.valueOf(t.getOrDefault("description", ""));
                String urgency = String.valueOf(t.getOrDefault("urgency", "today"));
                String badgeColor = "overdue".equals(urgency) ? "#E31D1A" : "soon".equals(urgency) ? "#d97706" : "#059669";
                String badgeBg = "overdue".equals(urgency) ? "#ffe4e6" : "soon".equals(urgency) ? "#fef3c7" : "#dcfce7";
                String badgeText = "overdue".equals(urgency) ? "Quá hạn" : "soon".equals(urgency) ? "Sắp hạn" : "Hôm nay";

                tasksHtml.append(String.format("""
                    <div style="border-left: 3px solid %s; background-color: #f8fafc; padding: 12px 14px; margin-bottom: 10px; border-radius: 0 8px 8px 0; border: 1px solid #e2e8f0; border-left-width: 3px; border-left-color: %s;">
                        <div style="display: flex; justify-content: space-between; align-items: center;">
                            <span style="font-weight: 700; font-size: 13px; color: #0f172a;">%s</span>
                            <span style="background-color: %s; color: %s; font-size: 10px; font-weight: 700; padding: 2px 8px; border-radius: 10px; text-transform: uppercase;">%s</span>
                        </div>
                        <div style="font-size: 12px; color: #475569; margin-top: 4px;">%s</div>
                    </div>
                """, badgeColor, badgeColor, title, badgeBg, badgeColor, badgeText, desc));
            }
            tasksHtml.append("</div>");
        }

        String leaveHtml = "";
        // Chỉ hiển thị khi có số dư thật — trước đây job truyền số 0 nên email hiện
        // "0 ngày", còn nếu map rỗng thì lộ số mẫu 10,5 / 3,5 / 7,0 của năm cũ.
        if (leaveSummary != null && !leaveSummary.isEmpty()
                && leaveSummary.get("totalRemaining") != null) {
            Object total = leaveSummary.getOrDefault("totalRemaining", 0);
            Object carried = leaveSummary.getOrDefault("carriedRemaining", 0);
            Object annual = leaveSummary.getOrDefault("annualRemaining", 0);
            Object carriedYear = leaveSummary.getOrDefault("carriedYear", java.time.LocalDate.now().getYear() - 1);
            Object annualYear = leaveSummary.getOrDefault("annualYear", java.time.LocalDate.now().getYear());
            leaveHtml = String.format("""
                <div style="background-color: #fff1f2; border: 1px solid #fecdd3; border-radius: 10px; padding: 14px 18px; margin: 20px 0;">
                    <div style="font-size: 11px; font-weight: 800; color: #991b1b; text-transform: uppercase;">🌴 THÔNG TIN PHÉP NĂM CÁ NHÂN</div>
                    <div style="font-size: 18px; font-weight: 800; color: #E31D1A; margin-top: 4px;">
                        %s ngày phép khả dụng
                    </div>
                    <div style="font-size: 12px; color: #881337; margin-top: 2px;">
                        (Phép tồn %s: <strong>%s</strong> ngày · Phép năm %s: <strong>%s</strong> ngày)
                    </div>
                </div>
            """, total, carriedYear, carried, annualYear, annual);
        }

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Chào buổi sáng <strong>%s</strong>,</p>
            <p style="color: #334155;">Đây là bản tin tổng hợp tự động lúc 08:00 sáng từ <strong style="color: #E31D1A;">Ascend Tech</strong>, giúp bạn nắm bắt nhanh các nhiệm vụ chấm công, đơn từ và cập nhật OKR cần xử lý trong ngày:</p>
            
            %s
            %s
            
            <p style="font-size: 12px; color: #64748b;">Chính sách bảo vệ tập trung: Hệ thống chỉ gửi tối đa 1 email digest mỗi ngày vào 08:00 sáng.</p>
            """, fullName, tasksHtml, leaveHtml);

        String htmlContent = buildMasterHtml(
                preheader,
                "linear-gradient(135deg, #7F1D1D 0%%, #991B1B 50%%, #B91C1C 100%%)",
                "BẢN TIN 08:00",
                "Bản Tin Công Việc Buổi Sáng",
                "Nhiệm vụ trong ngày & Số dư phép năm tại Ascend Tech",
                body,
                "MỞ TRANG CẦN LÀM (TODO INBOX) →",
                systemConfigService.buildAbsoluteUrl("/todo")
        );

        return sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // 5. SLA ESCALATION EMAIL (> 48 HOURS)
    // =========================================================================
    @Override
    public void sendSlaEscalationEmail(String toEmail, String managerName, String requestId, String employeeName, String requestType, long elapsedHours) {
        String subject = String.format("[Ascend Tech - KHẨN] Cảnh Báo Quá Hạn Phê Duyệt Đơn %s (> %dh)", requestId, elapsedHours);
        String preheader = "Cảnh báo khẩn: Đơn " + requestId + " của " + employeeName + " đã quá hạn SLA " + elapsedHours + " giờ tại Ascend Tech.";

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Kính gửi Quản lý <strong>%s</strong>,</p>
            <p style="color: #334155;">Hệ thống <strong style="color: #E31D1A;">Ascend Tech</strong> phát hiện đơn yêu cầu dưới đây đã chờ phê duyệt quá thời hạn cam kết dịch vụ (SLA &gt; 48 giờ) và cần được xử lý khẩn cấp:</p>

            <!-- Alert Card -->
            <div style="background-color: #fff1f2; border: 1px solid #fecdd3; border-left: 4px solid #E31D1A; border-radius: 8px; padding: 16px; margin: 20px 0;">
                <div style="font-size: 12px; font-weight: 800; color: #991b1b; text-transform: uppercase;">
                    ⚠️ CẢNH BÁO QUÁ HẠN SLA PHÊ DUYỆT
                </div>
                <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%" style="font-size: 13px; margin-top: 10px;">
                    <tr>
                        <td style="padding: 4px 0; color: #881337; width: 140px;">Mã đơn:</td>
                        <td style="padding: 4px 0; font-family: 'JetBrains Mono', Consolas, Monaco, monospace; font-weight: 800; color: #E31D1A;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 4px 0; color: #881337;">Nhân viên gửi:</td>
                        <td style="padding: 4px 0; font-weight: 700; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 4px 0; color: #881337;">Loại yêu cầu:</td>
                        <td style="padding: 4px 0; font-weight: 600; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 4px 0; color: #881337;">Thời gian chờ duyệt:</td>
                        <td style="padding: 4px 0; font-weight: 800; color: #E31D1A;">%d giờ (Quá SLA 48h)</td>
                    </tr>
                </table>
            </div>

            <p style="font-size: 13px; color: #475569;">Theo Quy định của Ascend Tech (Quy tắc luồng duyệt &amp; SLA), nếu đơn tiếp tục quá hạn sau mốc 72 giờ, hệ thống sẽ tự động chuyển tiếp hồ sơ lên Cấp trên trực tiếp (Manager + 1) và thông báo tới Phòng Nhân sự.</p>
            """, managerName, requestId, employeeName, requestType, elapsedHours);

        String htmlContent = buildMasterHtml(
                preheader,
                "linear-gradient(135deg, #7F1D1D 0%%, #991B1B 50%%, #E31D1A 100%%)",
                "CẢNH BÁO SLA",
                "Cảnh Báo Quá Hạn Phê Duyệt Đơn",
                "Yêu cầu cấp bách: Đơn chờ xử lý quá hạn SLA 48h",
                body,
                "PHÊ DUYỆT ĐƠN NÀY NGAY TRÊN CỔNG PHÊ DUYỆT →",
                systemConfigService.buildAbsoluteUrl("/attendance/approvals")
        );

        sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // 6. SMTP CONNECTION TEST EMAIL
    // =========================================================================
    @Override
    public boolean sendTestEmail(String toEmail, String message) {
        String subject = "[Ascend Tech] Kiểm Tra Kết Nối Gmail Doanh Nghiệp Thành Công";
        String preheader = "Xác nhận kết nối máy chủ gửi thư Gmail SMTP của Ascend Tech hoạt động hoàn hảo.";

        String body = String.format("""
            <p style="font-size: 15px; margin-top: 0;">Xin chào Quản trị viên,</p>
            <p style="color: #334155;">Thư này được gửi trực tiếp từ máy chủ <strong style="color: #E31D1A;">Ascend Tech (Spring Boot 3)</strong> nhằm kiểm tra tính tương thích và độ tin cậy của cấu hình gửi thư qua giao thức Gmail SMTP Doanh nghiệp.</p>

            <!-- Diagnostics Card -->
            <div style="background-color: #fff1f2; border: 1px solid #fecdd3; border-radius: 12px; padding: 20px; margin: 24px 0;">
                <div style="font-size: 11px; font-weight: 800; color: #991b1b; text-transform: uppercase; letter-spacing: 0.8px; margin-bottom: 12px; border-bottom: 1px solid #fecdd3; padding-bottom: 8px;">
                    ✓ THÔNG SỐ CHẨN ĐOÁN KẾT NỐI
                </div>
                <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%" style="font-size: 13px;">
                    <tr>
                        <td style="padding: 5px 0; color: #881337; width: 140px;">Địa chỉ nhận kiểm thử:</td>
                        <td style="padding: 5px 0; font-weight: 700; color: #E31D1A;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 5px 0; color: #881337;">Máy chủ SMTP:</td>
                        <td style="padding: 5px 0; font-family: monospace; color: #0f172a;">%s:587 (TLS v1.3)</td>
                    </tr>
                    <tr>
                        <td style="padding: 5px 0; color: #881337;">Thông điệp thử nghiệm:</td>
                        <td style="padding: 5px 0; font-style: italic; color: #0f172a;">"%s"</td>
                    </tr>
                    <tr>
                        <td style="padding: 5px 0; color: #881337;">Thời điểm gửi:</td>
                        <td style="padding: 5px 0; color: #0f172a;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding: 5px 0; color: #881337;">Trạng thái dịch vụ:</td>
                        <td style="padding: 5px 0;">
                            <span style="background-color: #fee2e2; color: #991b1b; font-size: 11px; font-weight: 800; padding: 2px 8px; border-radius: 10px;">HOẠT ĐỘNG HOÀN HẢO (ONLINE)</span>
                        </td>
                    </tr>
                </table>
            </div>

            <p style="font-size: 13px; color: #334155; line-height: 1.6;">
                Kể từ thời điểm này, tất cả các luồng thông báo tự động (Cấp tài khoản mới, Gửi OTP đặt lại mật khẩu, Phê duyệt đơn từ, Bản tin 08:00 sáng) sẽ được chuyển giao tức thời và an toàn vào hòm thư Gmail của cán bộ nhân viên.
            </p>
            """, toEmail, mailHost, message, LocalDateTime.now().format(TIME_FORMATTER));

        String htmlContent = buildMasterHtml(
                preheader,
                "linear-gradient(135deg, #7F1D1D 0%%, #B91C1C 45%%, #E31D1A 100%%)",
                "KIỂM THỬ KẾT NỐI",
                "Kết Nối Gmail SMTP Thành Công",
                "Hệ thống gửi thư tự động Ascend Tech đã sẵn sàng",
                body,
                "TRUY CẬP TRANG QUẢN TRỊ ASCEND TECH →",
                systemConfigService.buildAbsoluteUrl("/admin/users")
        );

        return sendHtmlEmail(toEmail, subject, htmlContent);
    }

    // =========================================================================
    // MASTER HTML EMAIL BUILDER (Clean, Responsive, Corporate Identity)
    // =========================================================================
    private String buildMasterHtml(String preheader, String headerGradient, String categoryPill,
                                   String heroTitle, String heroSubtitle, String bodyHtml,
                                   String ctaText, String ctaUrl) {

        String ctaBlock = "";
        if (ctaText != null && !ctaText.isBlank() && ctaUrl != null && !ctaUrl.isBlank()) {
            ctaBlock = String.format("""
                <div style="text-align: center; margin: 32px 0 16px 0;">
                    <a href="%s" style="background: linear-gradient(135deg, #E31D1A 0%%, #B91C1C 100%%); color: #ffffff; padding: 14px 34px; text-decoration: none; border-radius: 10px; font-weight: 700; font-size: 14px; display: inline-block; box-shadow: 0 4px 14px rgba(227, 29, 26, 0.35); letter-spacing: 0.3px;">
                        %s
                    </a>
                </div>
            """, ctaUrl, ctaText);
        }

        String todoUrl = systemConfigService.buildAbsoluteUrl("/todo");
        String requestsUrl = systemConfigService.buildAbsoluteUrl("/attendance/requests");
        String approvalsUrl = systemConfigService.buildAbsoluteUrl("/attendance/approvals");
        String profileUrl = systemConfigService.buildAbsoluteUrl("/profile");

        return String.format("""
            <!DOCTYPE html>
            <html lang="vi">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>Ascend Tech Enterprise</title>
            </head>
            <body style="margin: 0; padding: 0; background-color: #f1f5f9; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; -webkit-font-smoothing: antialiased; line-height: 1.6;">
                <!-- Preheader snippet -->
                <div style="display: none; max-height: 0px; overflow: hidden; mso-hide: all;">
                    %s
                </div>

                <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%" style="background-color: #f1f5f9; padding: 32px 12px;">
                    <tr>
                        <td align="center">
                            <!-- Main Container Card -->
                            <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%" style="max-width: 600px; background-color: #ffffff; border-radius: 16px; overflow: hidden; box-shadow: 0 10px 25px -5px rgba(15, 23, 42, 0.08), 0 8px 10px -6px rgba(15, 23, 42, 0.04); border: 1px solid #e2e8f0;">
                                <!-- Header Banner -->
                                <tr>
                                    <td style="background: %s; padding: 32px 36px; color: #ffffff;">
                                        <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%">
                                            <tr>
                                                <td>
                                                    <div style="display: inline-block; font-size: 22px; font-weight: 900; letter-spacing: 0.5px; color: #ffffff;">
                                                        ASCEND <span style="color: #fca5a5;">TECH</span>
                                                    </div>
                                                    <span style="display: inline-block; margin-left: 10px; background: rgba(255, 255, 255, 0.2); color: #ffffff; font-size: 10px; font-weight: 800; padding: 3px 9px; border-radius: 20px; text-transform: uppercase; letter-spacing: 0.8px; vertical-align: middle;">
                                                        %s
                                                    </span>
                                                </td>
                                                <td align="right" style="font-size: 11px; opacity: 0.9; font-family: monospace; color: #fecdd3;">
                                                    🔒 NỘI BỘ BẢO MẬT
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="2" style="padding-top: 18px;">
                                                    <h1 style="margin: 0; font-size: 21px; font-weight: 800; line-height: 1.35; color: #ffffff;">%s</h1>
                                                    <p style="margin: 6px 0 0 0; font-size: 13px; opacity: 0.92; color: #ffe4e6;">%s</p>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>

                                <!-- Body Content -->
                                <tr>
                                    <td style="padding: 32px 36px 28px 36px; color: #1e293b; font-size: 14px; line-height: 1.65;">
                                        %s
                                        %s
                                    </td>
                                </tr>

                                <!-- Corporate Footer -->
                                <tr>
                                    <td style="background-color: #f8fafc; border-top: 1px solid #e2e8f0; padding: 24px 36px; font-size: 12px; color: #64748b; line-height: 1.6;">
                                        <table role="presentation" border="0" cellpadding="0" cellspacing="0" width="100%%">
                                            <tr>
                                                <td>
                                                    <strong style="color: #E31D1A; font-size: 14px; text-transform: uppercase; letter-spacing: 0.3px;">CÔNG TY CỔ PHẦN CÔNG NGHỆ ASCEND (ASCEND TECH)</strong>
                                                    <div style="margin-top: 3px; color: #334155; font-weight: 600; font-size: 12.5px;">Hệ Thống Quản Trị Nhân Sự &amp; Hiệu Suất Doanh Nghiệp</div>
                                                    <div style="margin-top: 2px; color: #64748b;">Trụ sở chính: Tòa nhà Ascend Tower, Phố Duy Tân, Cầu Giấy, Hà Nội</div>
                                                </td>
                                            </tr>
                                            <!-- Quick Portal Navigation Bar -->
                                            <tr>
                                                <td style="padding-top: 14px;">
                                                    <div style="background-color: #fff1f2; border: 1px solid #fecdd3; border-radius: 8px; padding: 10px 14px; font-size: 12px; color: #881337;">
                                                        <strong style="color: #991b1b;">Truy cập nhanh Cổng thông tin Ascend Tech:</strong><br>
                                                        <div style="margin-top: 6px;">
                                                            <a href="%s" style="color: #E31D1A; font-weight: 700; text-decoration: none;">📋 Việc Cần Làm (Todo)</a> &nbsp;•&nbsp; 
                                                            <a href="%s" style="color: #E31D1A; font-weight: 700; text-decoration: none;">📝 Quản Lý Đơn Từ</a> &nbsp;•&nbsp; 
                                                            <a href="%s" style="color: #E31D1A; font-weight: 700; text-decoration: none;">✓ Cổng Phê Duyệt</a> &nbsp;•&nbsp; 
                                                            <a href="%s" style="color: #E31D1A; font-weight: 700; text-decoration: none;">👤 Hồ Sơ Nhân Viên</a>
                                                        </div>
                                                    </div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td style="padding-top: 14px; border-top: 1px dashed #cbd5e1; margin-top: 14px;">
                                                    <div style="font-size: 11px; color: #94a3b8; line-height: 1.5;">
                                                        • Thư điện tử tự động từ máy chủ nội bộ Ascend Tech. Vui lòng không trả lời thư này (No-reply).<br>
                                                        • Cần hỗ trợ khẩn cấp? Phòng Nhân sự: <a href="mailto:hr@ascendtech.vn" style="color: #E31D1A; font-weight: 700; text-decoration: none;">hr@ascendtech.vn</a> · Hotline kỹ thuật: <strong style="color: #E31D1A;">1900 6868</strong>.<br>
                                                        • Cam kết an toàn thông tin: Ascend Tech không bao giờ yêu cầu nhân viên cung cấp mật khẩu hoặc mã OTP qua điện thoại hoặc tin nhắn.
                                                    </div>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </body>
            </html>
            """,
                preheader != null ? preheader : "Thông báo từ Ascend Tech",
                headerGradient != null && !headerGradient.isBlank() ? headerGradient : "linear-gradient(135deg, #7F1D1D 0%, #B91C1C 45%, #E31D1A 100%)",
                categoryPill,
                heroTitle,
                heroSubtitle,
                bodyHtml,
                ctaBlock,
                todoUrl,
                requestsUrl,
                approvalsUrl,
                profileUrl
        );
    }

    private boolean sendHtmlEmail(String toEmail, String subject, String htmlContent) {
        if (toEmail == null || toEmail.isBlank()) {
            log.error("Không thể gửi email: Địa chỉ người nhận trống");
            return false;
        }

        if (!isSmtpConfigured()) {
            if (!devLogMail) {
                log.warn("Bỏ qua email tới {} ({}): SMTP chưa cấu hình và MAIL_DEV_LOG đang tắt.",
                        toEmail, subject);
                return false;
            }
            // Dev-log: không gửi thật, in nội dung để kiểm thử luồng mà không cần SMTP.
            log.info("[MAIL DEV-LOG] Tới: {} | Tiêu đề: {}\n{}", toEmail, subject, htmlContent);
            return true;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            String sender = getSenderEmail();
            String from = (sender != null && !sender.isBlank() && !"Chưa cấu hình".equalsIgnoreCase(sender))
                    ? sender
                    : "notifications@ascendtech.vn";
            helper.setFrom(from, "Ascend Tech Notification System");
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);

            mailSender.send(message);
            log.info("Email đã được gửi thành công tới: {} qua Gmail SMTP với tiêu đề: {}", toEmail, subject);
            return true;
        } catch (Exception e) {
            log.error("Lỗi khi gửi email tới {}: {}", toEmail, e.getMessage());
            // Log fallback so QA can still inspect email content in logs if needed
            log.info("NỘI DUNG EMAIL GỬI TỚI {}: {}", toEmail, htmlContent);
            return false;
        }
    }
}
