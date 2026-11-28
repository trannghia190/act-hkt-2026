package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.Holiday;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.repository.HolidayRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Đơn phép năm không được vượt năm hiện tại hoặc quá số ngày đặt trước. */
class LeaveQuotaServiceTest {

    private final LeaveQuotaService service = new LeaveQuotaService(null, null, null, null);
    private final LocalDate today = LocalDate.of(2026, 11, 28);
    private final LeaveType annual = LeaveType.builder()
            .code("AL").name("Phép năm").deductsAnnualLeave(true).build();
    private final LeaveType sick = LeaveType.builder()
            .code("S").name("Nghỉ ốm").deductsAnnualLeave(false).build();

    @Test
    void rejectsAnnualLeaveInAnotherYear() {
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.assertBookableWindow(
                annual, LocalDate.of(2033, 3, 7), LocalDate.of(2033, 3, 7), 180, today));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("năm 2026"));
    }

    @Test
    void rejectsAnnualLeaveBeyondAdvanceWindow() {
        assertThrows(RuntimeException.class, () -> service.assertBookableWindow(
                annual, LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 31), 7, today));
    }

    @Test
    void rejectsCrossYearAnnualLeave() {
        assertThrows(RuntimeException.class, () -> service.assertBookableWindow(
                annual, LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2), 180, today));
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
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null);

        assertEquals(0.0, quota.dayCount(LocalDate.of(2026, 11, 27),
                LocalDate.of(2026, 11, 27), "{\"half_day_period\":\"MORNING\"}"));
    }

    @Test
    void halfDayOnWeekendConsumesNoLeave() {
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of());
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null);

        assertEquals(0.0, quota.dayCount(LocalDate.of(2026, 11, 28),
                LocalDate.of(2026, 11, 28), "{\"half_day_period\":\"MORNING\"}"));
    }

    @Test
    void halfDayOnWorkdayConsumesHalfDay() {
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of());
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null);

        assertEquals(0.5, quota.dayCount(LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 11, 26), "{\"half_day_period\":\"MORNING\"}"));
    }

    @Test
    void multiDayHolidayIsSkippedInRange() {
        HolidayRepository holidays = mock(HolidayRepository.class);
        when(holidays.findAll()).thenReturn(List.of(
                Holiday.builder().holidayDate(LocalDate.of(2026, 11, 27)).endDate(LocalDate.of(2026, 11, 30)).build()));
        LeaveQuotaService quota = new LeaveQuotaService(null, null, holidays, null);

        // 26/11 (T5) + 1/12 (T3); 27-30/11 là ngày lễ, 28-29/11 cuối tuần.
        assertEquals(2.0, quota.dayCount(LocalDate.of(2026, 11, 26),
                LocalDate.of(2026, 12, 1), null));
    }
}
