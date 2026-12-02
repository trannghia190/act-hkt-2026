package com.act.pulse.modules.notification.service;

import com.act.pulse.modules.attendance.entity.Notification;
import com.act.pulse.modules.attendance.repository.NotificationRepository;
import com.act.pulse.modules.notification.repository.NotificationDeliveryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Hồi quy lỗi FK {@code notification_deliveries_notification_id_fkey}: push/email
 * chạy {@code @Async} nên nếu bắn ngay trong transaction của dispatcher, thread nền
 * có thể INSERT delivery trước khi dòng {@code notifications} commit.
 */
@ExtendWith(MockitoExtension.class)
class NotificationDispatcherTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock private NotificationRepository notificationRepository;
    @Mock private NotificationDeliveryRepository deliveryRepository;
    @Mock private NotificationPreferenceService preferenceService;
    @Mock private NotificationChannelSender channelSender;

    private NotificationDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new NotificationDispatcher(notificationRepository, deliveryRepository,
                preferenceService, channelSender);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void pushAndEmailWaitForCommitWhenTransactionActive() {
        // WEB + PUSH cùng bật → vừa tạo dòng notifications vừa bắn push nền.
        stubPrefs(true, true, true);
        UUID notificationId = UUID.randomUUID();
        stubNotificationSave(notificationId);

        TransactionSynchronizationManager.initSynchronization();
        NotificationDispatcher.DispatchResult result = dispatcher.dispatch(
                "OKR_DEADLINE_SETUP", USER_ID, "Tiêu đề", "Nội dung", "OKR_DEADLINE_SETUP",
                "MEDIUM", "/okr/my-okr", null);

        // Chưa commit thì chưa được gửi — nếu gửi sớm, FK notification_id sẽ lỗi.
        verify(channelSender, never()).sendPush(any(), any(), any(), any(), any(), any(), any());
        verify(channelSender, never()).sendEmail(any(), any(), any(), any(), any(), any(), any());
        assertEquals(notificationId.toString(), result.notificationId());

        var synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(2, synchronizations.size());
        synchronizations.forEach(TransactionSynchronization::afterCommit);

        verify(channelSender).sendPush(USER_ID, "OKR_DEADLINE_SETUP", notificationId, null,
                "Tiêu đề", "Nội dung", "/okr/my-okr");
        verify(channelSender).sendEmail(USER_ID, "OKR_DEADLINE_SETUP", notificationId, null,
                "Tiêu đề", "Nội dung", "/okr/my-okr");
    }

    @Test
    void pushSentImmediatelyOutsideTransaction() {
        stubPrefs(false, true, false);

        dispatcher.dispatch("OKR_DEADLINE_SETUP", USER_ID, "Tiêu đề", "Nội dung",
                "OKR_DEADLINE_SETUP", "MEDIUM", "/okr/my-okr", null);

        // Không có web → không có dòng notifications → delivery ghi notification_id = null.
        verify(channelSender).sendPush(USER_ID, "OKR_DEADLINE_SETUP", null, null,
                "Tiêu đề", "Nội dung", "/okr/my-okr");
    }

    private void stubPrefs(boolean web, boolean push, boolean email) {
        Map<String, Boolean> channels = Map.of("web", web, "push", push, "email", email);
        when(preferenceService.resolve(eq(USER_ID), isNull())).thenReturn(
                new NotificationPreferenceService.ResolvedPrefs(USER_ID, false, (LocalTime) null, null,
                        100, 0, push, Map.of("OKR_DEADLINE_SETUP", channels)));
    }

    private void stubNotificationSave(UUID notificationId) {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(notificationId);
            return notification;
        });
    }
}
