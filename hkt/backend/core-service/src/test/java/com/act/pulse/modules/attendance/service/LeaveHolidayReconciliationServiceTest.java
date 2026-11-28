package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.RequestEntity;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.notification.service.NotificationDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Đối soát sổ phép khi lịch ngày lễ thêm/sửa/xóa. */
@ExtendWith(MockitoExtension.class)
class LeaveHolidayReconciliationServiceTest {

    @Mock private RequestRepository requestRepository;
    @Mock private LeaveLedgerRepository leaveLedgerRepository;
    @Mock private LeaveQuotaService leaveQuotaService;
    @Mock private NotificationDispatcher notificationDispatcher;

    private LeaveHolidayReconciliationService service;

    private final UUID userId = UUID.randomUUID();
    private final UUID requestId = UUID.randomUUID();
    private final LocalDate start = LocalDate.of(2026, 11, 27);
    private final LocalDate end = LocalDate.of(2026, 11, 30);

    @BeforeEach
    void setUp() {
        service = new LeaveHolidayReconciliationService(
                requestRepository, leaveLedgerRepository, leaveQuotaService, notificationDispatcher);
        when(requestRepository.findApprovedLeavesOverlapping(any(), any())).thenReturn(List.of(request()));
        org.mockito.Mockito.lenient().when(leaveLedgerRepository.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void holidayAddedWritesRefundAdjustment() {
        when(leaveQuotaService.dayCount(any(), any(), any())).thenReturn(3.0);
        when(leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of());

        int adjusted = service.reconcile(List.of(start), "thêm ngày lễ 27/11/2026");

        assertEquals(1, adjusted);
        verify(leaveLedgerRepository).save(org.mockito.ArgumentMatchers.argThat(e ->
                "ADJUST".equals(e.getAction())
                        && e.getRequestId().equals(requestId)
                        && e.getAmount().compareTo(new BigDecimal("-3.00")) == 0));
        verify(notificationDispatcher).dispatch(eq("LEAVE_LEDGER_ADJUSTED"), eq(userId),
                anyString(), anyString(), eq("REQUEST"), eq("MEDIUM"), anyString(), any());
    }

    @Test
    void secondRunIsIdempotent() {
        when(leaveQuotaService.dayCount(any(), any(), any())).thenReturn(3.0);
        when(leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(
                entry("USED", new BigDecimal("-3.00"), requestId, start)));

        int adjusted = service.reconcile(List.of(start), "thêm ngày lễ");

        assertEquals(0, adjusted);
        verify(leaveLedgerRepository, never()).save(any());
    }

    @Test
    void partialHolidayOnlyWritesDifference() {
        when(leaveQuotaService.dayCount(any(), any(), any())).thenReturn(2.0);
        when(leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of(
                entry("USED", new BigDecimal("-3.00"), requestId, start)));

        service.reconcile(List.of(start), "bớt ngày lễ");

        verify(leaveLedgerRepository).save(org.mockito.ArgumentMatchers.argThat(e ->
                e.getAmount().compareTo(new BigDecimal("1.00")) == 0));
    }

    @Test
    void halfDayOnWorkdayCountsHalfDay() {
        when(leaveQuotaService.dayCount(any(), any(), any())).thenReturn(0.5);
        when(leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.reconcile(List.of(start), "sửa ngày lễ");

        verify(leaveLedgerRepository).save(org.mockito.ArgumentMatchers.argThat(e ->
                e.getAmount().compareTo(new BigDecimal("-0.50")) == 0));
    }

    @Test
    void nonAnnualLeaveIsStillReconciledForReporting() {
        RequestEntity sick = request();
        sick.setLeaveType("S");
        when(requestRepository.findApprovedLeavesOverlapping(any(), any())).thenReturn(List.of(sick));
        when(leaveQuotaService.dayCount(any(), any(), any())).thenReturn(1.0);
        when(leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());

        service.reconcile(List.of(start), "thêm ngày lễ");

        verify(leaveLedgerRepository).save(org.mockito.ArgumentMatchers.argThat(e ->
                "S".equals(e.getLeaveType()) && e.getAmount().compareTo(new BigDecimal("-1.00")) == 0));
    }

    @Test
    void legacyEntryOnSameWorkdayIsLinkedThenAdjusted() {
        when(leaveQuotaService.dayCount(any(), any(), any())).thenReturn(3.0);
        when(leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                entry("USED", new BigDecimal("-3.00"), null, start)));

        int adjusted = service.reconcile(List.of(start), "thêm ngày lễ");

        assertEquals(0, adjusted);
        verify(leaveLedgerRepository).save(org.mockito.ArgumentMatchers.argThat(e ->
                e.getRequestId() != null && "USED".equals(e.getAction())));
        verify(leaveLedgerRepository, never()).save(org.mockito.ArgumentMatchers.argThat(e ->
                "ADJUST".equals(e.getAction())));
    }

    @Test
    void ambiguousLegacyEntrySkipsReconciliation() {
        when(leaveQuotaService.dayCount(any(), any(), any())).thenReturn(3.0);
        when(leaveLedgerRepository.findByRequestIdOrderByCreatedAtAsc(requestId)).thenReturn(List.of());
        // effective_date lệch work_date nhưng vẫn nằm trong khoảng nghỉ.
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                entry("USED", new BigDecimal("-3.00"), null, start.plusDays(1))));

        int adjusted = service.reconcile(List.of(start), "thêm ngày lễ");

        assertEquals(0, adjusted);
        verify(leaveLedgerRepository, never()).save(any());
    }

    private RequestEntity request() {
        RequestEntity r = new RequestEntity();
        r.setId(requestId);
        r.setUserId(userId);
        r.setWorkDate(start);
        r.setEndDate(end);
        r.setLeaveType("AL");
        r.setRequestType("LEAVE");
        r.setStatus("APPROVED");
        r.setReason("Nghỉ phép");
        return r;
    }

    private LeaveLedgerEntry entry(String action, BigDecimal amount, UUID linkedRequest, LocalDate effective) {
        return LeaveLedgerEntry.builder()
                .userId(userId)
                .requestId(linkedRequest)
                .leaveType("AL")
                .action(action)
                .amount(amount)
                .effectiveDate(effective)
                .reason("test")
                .build();
    }
}
