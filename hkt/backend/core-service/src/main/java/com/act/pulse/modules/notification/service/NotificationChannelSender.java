package com.act.pulse.modules.notification.service;

import com.act.pulse.common.service.EmailService;
import com.act.pulse.modules.auth.repository.UserRepository;
import com.act.pulse.modules.notification.entity.NotificationDelivery;
import com.act.pulse.modules.notification.repository.NotificationDeliveryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Gửi các kênh chậm (email SMTP, web push) ở luồng nền.
 *
 * <p>Vì sao tách khỏi {@link NotificationDispatcher}: một lần gửi SMTP Gmail mất
 * ~4–5 giây (bắt tay TLS + xác thực). Trước đây dispatcher gọi đồng bộ ngay trong
 * request tạo đơn, nên người dùng chờ 5–10 giây mới thấy phản hồi và dễ bấm
 * "Gửi" lần hai → tạo trùng đơn. Kênh WEB (in-app) vẫn ghi đồng bộ trong
 * dispatcher vì chỉ là INSERT nội bộ, cần hiện ngay; email/push được đẩy sang
 * executor {@code notificationExecutor} và không ảnh hưởng thời gian phản hồi.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationChannelSender {

    private final EmailService emailService;
    private final NotificationPushService pushService;
    private final NotificationDeliveryRepository deliveryRepository;
    private final UserRepository userRepository;

    /** Gửi email sự kiện nền + ghi nhận delivery (không chặn request của người dùng). */
    @Async("notificationExecutor")
    public void sendEmail(UUID userId, String eventKey, UUID notificationId, String dedupeKey,
                          String title, String content, String actionUrl) {
        String toEmail = null;
        String fullName = null;
        try {
            var user = userRepository.findById(userId).orElse(null);
            if (user != null) {
                toEmail = user.getEmail();
                fullName = user.getFullName();
            }
        } catch (Exception ex) {
            log.warn("Không đọc được người nhận email {}: {}", userId, ex.getMessage());
        }
        try {
            if (toEmail != null && !toEmail.isBlank()) {
                emailService.sendEventEmail(toEmail, fullName, title, content, actionUrl);
            }
        } catch (Exception ex) {
            log.warn("Gửi email nền {} tới {} thất bại: {}", eventKey, userId, ex.getMessage());
        }
        recordDelivery(userId, eventKey, NotificationDispatcher.CHANNEL_EMAIL, notificationId, dedupeKey);
    }

    /** Bắn web push nền tới mọi thiết bị của người dùng + ghi nhận delivery. */
    @Async("notificationExecutor")
    public void sendPush(UUID userId, String eventKey, UUID notificationId, String dedupeKey,
                         String title, String content, String actionUrl) {
        try {
            pushService.send(userId, title, content, actionUrl);
        } catch (Exception ex) {
            log.warn("Bắn push nền {} tới {} thất bại: {}", eventKey, userId, ex.getMessage());
        }
        recordDelivery(userId, eventKey, NotificationDispatcher.CHANNEL_PUSH, notificationId, dedupeKey);
    }

    private void recordDelivery(UUID userId, String eventKey, String channel, UUID notificationId, String dedupeKey) {
        try {
            deliveryRepository.save(NotificationDelivery.builder()
                    .userId(userId)
                    .eventKey(eventKey)
                    .channel(channel)
                    .notificationId(notificationId)
                    .dedupeKey(dedupeKey)
                    .deliveredAt(LocalDateTime.now())
                    .build());
        } catch (Exception ex) {
            log.warn("Ghi nhận delivery {} {} thất bại: {}", channel, eventKey, ex.getMessage());
        }
    }
}
