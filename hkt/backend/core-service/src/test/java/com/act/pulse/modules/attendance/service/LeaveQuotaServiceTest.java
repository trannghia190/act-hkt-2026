package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.Holiday;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.repository.HolidayRepository;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Đơn phép năm được vắt sang năm sau tới mốc 01/01/(năm+1) + max_advance_days (kì cắt phép tồn). */
class LeaveQuotaServiceTest {

    private final LeaveQuotaService service = new LeaveQuotaService(null, null, null, null, null);
    private final LocalDate today = LocalDate.of(2026, 11, 28);
    private final LeaveType annual = LeaveType.builder()
            .code("AL").name("Phép năm").deductsAnnualLeave(true).build();
    private final LeaveType sick = LeaveType.builder()
            .code("S").name("Nghỉ ốm").deductsAnnualLeave(false).build();

    @Test
    void rejectsAnnualLeaveFarBeyondNextYear() {
        // Luật mới: 01/01/(năm+1) + max_advance_days. Với today=2026 + 180 ngày → muộn nhất 2027-06-30.
        // Đơn 2033 vẫn phải bị chặn.
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.assertBookableWindow(
                annual, LocalDate.of(2033, 3, 7), LocalDate.of(2033, 3, 7), 180, today));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("2027-06-30"));
    }

    @Test
    void rejectsAnnualLeaveBeyondAdvanceWindow() {
        // Mốc = 2027-06-30; đơn bắt đầu 2027-07-15 là quá hạn.
        assertThrows(RuntimeException.class, () -> service.assertBookableWindow(
                annual, LocalDate.of(2027, 7, 15), LocalDate.of(2027, 7, 15), 180, today));
    }

    @Test
    void acceptsCrossYearAnnualLeaveWithinCarryWindow() {
        // Đơn vắt sang năm sau nhưng vẫn trước mốc cắt phép tồn → được phép.
        assertDoesNotThrow(() -> service.assertBookableWindow(
                annual, LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2), 180, today));
    }

    @Test
    void acceptsAnnualLeaveUpToLimitInclusive() {
        // Chạm đúng mốc 2027-06-30 vẫn hợp lệ (start == limit).
        assertDoesNotThrow(() -> service.assertBookableWindow(
                annual, LocalDate.of(2027, 6, 30), LocalDate.of(2027, 6, 30), 180, today));
    }

    @Test
    void rejectsWhenEndExceedsLimitThoughStartIsInside() {
        // Bắt đầu trong hạn nhưng ngày kết thúc vượt mốc → chặn.
        assertThrows(RuntimeException.class, () -> service.assertBookableWindow(
                annual, LocalDate.of(2027, 6, 28), LocalDate.of(2027, 7, 3), 180, today));
    }

    @Test
    void acceptsAnnualLeaveInsideWindowAndYear() {
        assertDoesNotThrow(() -> service.assertBookableWindow(
                annual, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2), 180, today));
    }

    @Test
    void nonAnnualLeaveIsNotLimitedByThisRule() {
        assertDoesNotThrow(() -> service.assertBookableWindow(
                sick, LocalDate.of(2033, 3, 7), LocalDate.of(2033, 3, 7), 180, today));
    }

    @Test
    void halfDayOnHolidayConsumesNoLeave() {
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of(
                Holiday.builder().holidayDate(LocalDate.of(2026, 11, 27)).endDate(LocalDate.of(2026, 11, 27)).build()));
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null, null);

        assertEquals(0.0, quota.dayCount(LocalDate.of(2026, 11, 27),
                LocalDate.of(2026, 11, 27), "{\"half_day_period\":\"MORNING\"}"));
    }

    @Test
    void halfDayOnWeekendConsumesNoLeave() {
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of());
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null, null);

        assertEquals(0.0, quota.dayCount(LocalDate.of(2026, 11, 28),
                LocalDate.of(2026, 11, 28), "{\"half_day_period\":\"MORNING\"}"));
    }

    @Test
    void halfDayOnWorkdayConsumesHalfDay() {
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of());
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null, null);

        assertEquals(0.5, quota.dayCount(LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 11, 26), "{\"half_day_period\":\"MORNING\"}"));
    }

    @Test
    void multiDayHolidayIsSkippedInRange() {
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of(
                Holiday.builder().holidayDate(LocalDate.of(2026, 11, 27)).endDate(LocalDate.of(2026, 11, 30)).build()));
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null, null);

        // 26/11 (T5) + 1/12 (T3); 27-30/11 là ngày lễ, 28-29/11 cuối tuần.
        assertEquals(2.0, quota.dayCount(LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 12, 1), null));
    }

    // ── Phép tồn hết hạn 01/07 không dùng được cho đơn nghỉ sau mốc ──────────────

    @Test
    void carryCannotPayForLeaveAfterExpiry() {
        LeaveQuotaService quota = quotaWith(7, 7);

        // Còn 7 ngày nhưng toàn bộ là tồn → nghỉ tháng 8 không còn ngày nào.
        assertEquals(0, quota.availableForLeave(UUID.randomUUID(), null,
                LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 3), null).signum());
    }

    @Test
    void carryPaysForLeaveBeforeExpiry() {
        LeaveQuotaService quota = quotaWith(7, 7);

        assertEquals(0, quota.availableForLeave(UUID.randomUUID(), null,
                LocalDate.of(2026, 6, 30), LocalDate.of(2026, 6, 30), null)
                .compareTo(BigDecimal.valueOf(7)));
    }

    @Test
    void crossExpiryLeaveOnlyUsesCarryForDaysBeforeExpiry() {
        LeaveQuotaService quota = quotaWith(7, 7);

        // 29–30/6 (T2, T3) trước mốc 01/07 → chỉ 2 ngày tồn dùng được; 1–2/7 không.
        assertEquals(0, quota.availableForLeave(UUID.randomUUID(), null,
                LocalDate.of(2026, 6, 29), LocalDate.of(2026, 7, 2), null)
                .compareTo(BigDecimal.valueOf(2)));
    }

    @Test
    void annualOnlyBalanceIsUnaffectedByCarryExpiry() {
        LeaveQuotaService quota = quotaWith(7, 0);

        assertEquals(0, quota.availableForLeave(UUID.randomUUID(), null,
                LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 3), null)
                .compareTo(BigDecimal.valueOf(7)));
    }

    private static LeaveQuotaService quotaWith(int remaining, int carried) {
        LeaveBalanceService balance = mock(LeaveBalanceService.class);
        when(balance.balanceOf(any())).thenReturn(Map.of(
                "remaining", BigDecimal.valueOf(remaining),
                "carriedRemaining", BigDecimal.valueOf(carried)));
        LeaveCarryService carry = mock(LeaveCarryService.class);
        when(carry.rule()).thenReturn(new LeaveCarryCalculator.Rule("01-01", "07-01", 5, true));
        LeaveTypeRepository types = mock(LeaveTypeRepository.class);
        when(types.findAll()).thenReturn(List.of());
        RequestRepository requests = mock(RequestRepository.class);
        when(requests.findByUserIdOrderByCreatedAtDesc(any())).thenReturn(List.of());
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of());
        return new LeaveQuotaService(requests, types, holidays, balance, carry);
    }
}
