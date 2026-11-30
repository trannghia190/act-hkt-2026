package com.act.pulse;

import org.junit.jupiter.api.Test;

import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Hồi quy cho múi giờ nghiệp vụ: toàn hệ thống mặc định UTC+7 (Asia/Ho_Chi_Minh),
 * không phụ thuộc múi giờ của máy chủ/container.
 */
class PulseApplicationTimeZoneTest {

    private static final int PLUS_7_MILLIS = 7 * 60 * 60 * 1000;

    @Test
    void businessTimezoneIsUtcPlus7() {
        TimeZone tz = PulseApplication.resolveTimeZone(PulseApplication.DEFAULT_TIMEZONE);

        assertEquals(PLUS_7_MILLIS, tz.getRawOffset());
        assertFalse(tz.useDaylightTime(), "Việt Nam không có giờ mùa hè");
    }

    @Test
    void invalidTimezoneFallsBackToUtcPlus7() {
        TimeZone tz = PulseApplication.resolveTimeZone("Not/A-Timezone");

        assertEquals(PulseApplication.DEFAULT_TIMEZONE, tz.getID());
        assertEquals(PLUS_7_MILLIS, tz.getRawOffset());
    }
}
