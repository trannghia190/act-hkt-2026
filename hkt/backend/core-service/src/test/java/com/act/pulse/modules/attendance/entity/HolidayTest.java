package com.act.pulse.modules.attendance.entity;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Kỳ lễ nhiều ngày phải phủ đúng mọi ngày, kể cả hai đầu. */
class HolidayTest {

    private final LocalDate start = LocalDate.of(2026, 12, 24);
    private final LocalDate end = LocalDate.of(2026, 12, 26);

    @Test
    void singleDayHolidayCoversOnlyThatDay() {
        Holiday h = Holiday.builder().name("Lễ").holidayDate(start).build();

        assertTrue(h.covers(start));
        assertFalse(h.covers(start.minusDays(1)));
        assertFalse(h.covers(start.plusDays(1)));
        assertEquals(List.of(start), h.dates());
    }

    @Test
    void multiDayHolidayCoversInclusiveRange() {
        Holiday h = Holiday.builder().name("Lễ dài").holidayDate(start).endDate(end).build();

        assertTrue(h.covers(start));
        assertTrue(h.covers(start.plusDays(1)));
        assertTrue(h.covers(end));
        assertFalse(h.covers(start.minusDays(1)));
        assertFalse(h.covers(end.plusDays(1)));
        assertEquals(List.of(start, start.plusDays(1), end), h.dates());
    }

    @Test
    void endDateBeforeStartFallsBackToSingleDay() {
        Holiday h = Holiday.builder().name("Nhập nhầm").holidayDate(start).endDate(start.minusDays(2)).build();

        assertEquals(start, h.lastDate());
        assertEquals(List.of(start), h.dates());
    }
}
