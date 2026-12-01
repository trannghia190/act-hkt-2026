package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.RequestEntity;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.notification.service.NotificationDispatcher;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Đơn chờ duyệt quá tháng của ngày áp dụng thì tự đóng (EXPIRED) và không duyệt được nữa. */
class RequestExpiryServiceTest {

    private final RequestRepository requestRepository = mock(RequestRepository.class);
    private final NotificationDispatcher notificationDispatcher = mock(NotificationDispatcher.class);
    private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
    private final RequestExpiryService service = new RequestExpiryService(
            requestRepository, notificationDispatcher, auditLogRepository);

    @Test
    void closesPendingRequestAfterItsMonthEnds() {
        RequestEntity r = request("PENDING_APPROVAL", LocalDate.of(2026, 11, 15), null);
        when(requestRepository.findByStatus("PENDING_APPROVAL")).thenReturn(List.of(r));

        int expired = service.expireOverdue(LocalDate.of(2026, 12, 1));

        assertEquals(1, expired);
        assertEquals("EXPIRED", r.getStatus());
        assertNotNull(r.getDecidedAt());
        assertNull(r.getDecidedBy(), "Đóng bởi hệ thống nên không gán người duyệt");
        assertTrue(r.getDecisionComment().contains("11/2026"));
        verify(requestRepository).save(r);
        verify(auditLogRepository).save(any());
        verify(notificationDispatcher).dispatch(eq("REQUEST_EXPIRED"), eq(r.getUserId()),
                anyString(), anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void keepsPendingThroughTheLastDayOfItsMonth() {
        RequestEntity r = request("PENDING_APPROVAL", LocalDate.of(2026, 11, 15), null);
        when(requestRepository.findByStatus("PENDING_APPROVAL")).thenReturn(List.of(r));

        int expired = service.expireOverdue(LocalDate.of(2026, 11, 30));

        assertEquals(0, expired);
        assertEquals("PENDING_APPROVAL", r.getStatus());
        verify(requestRepository, never()).save(any());
    }

    @Test
    void keepsPendingRequestWhoseMonthIsStillCurrent() {
        RequestEntity r = request("PENDING_APPROVAL", LocalDate.of(2026, 12, 15), null);
        when(requestRepository.findByStatus("PENDING_APPROVAL")).thenReturn(List.of(r));

        assertEquals(0, service.expireOverdue(LocalDate.of(2026, 12, 1)));
        assertEquals("PENDING_APPROVAL", r.getStatus());
    }

    @Test
    void multiDayRequestIsHeldUntilEndOfMonthOfItsLastDay() {
        RequestEntity r = request("PENDING_APPROVAL", LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 2));

        assertFalse(RequestExpiryService.isOverdue(r, LocalDate.of(2026, 12, 1)));
        assertTrue(RequestExpiryService.isOverdue(r, LocalDate.of(2027, 1, 1)));
    }

    @Test
    void ignoresRequestsThatAreNotWaitingForApproval() {
        RequestEntity approved = request("APPROVED", LocalDate.of(2026, 10, 1), null);
        RequestEntity draft = request("DRAFT", LocalDate.of(2026, 10, 1), null);
        when(requestRepository.findByStatus("PENDING_APPROVAL")).thenReturn(List.of(approved, draft));

        assertEquals(0, service.expireOverdue(LocalDate.of(2026, 12, 1)));
        assertEquals("APPROVED", approved.getStatus());
        assertEquals("DRAFT", draft.getStatus());
        assertFalse(RequestExpiryService.isOverdue(approved, LocalDate.of(2026, 12, 1)));
    }

    private static RequestEntity request(String status, LocalDate workDate, LocalDate endDate) {
        return RequestEntity.builder()
                .userId(UUID.randomUUID())
                .requestType("LEAVE")
                .workDate(workDate)
                .endDate(endDate)
                .reason("Việc gia đình")
                .status(status)
                .payload("{}")
                .build();
    }
}
