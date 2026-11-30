package com.act.pulse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.ZoneId;
import java.util.TimeZone;

/**
 * ACT PULSE Core Service
 * "Nhịp đập Nhân sự & Hiệu suất ACT 2026"
 * Chấm Công, Đơn Từ & Quản Trị Mục Tiêu OKR
 */
@SpringBootApplication
@EnableScheduling
public class PulseApplication {

    /** Múi giờ nghiệp vụ mặc định của toàn hệ thống (UTC+7). */
    public static final String DEFAULT_TIMEZONE = "Asia/Ho_Chi_Minh";

    public static void main(String[] args) {
        configureDefaultTimeZone();
        SpringApplication.run(PulseApplication.class, args);
    }

    /**
     * Toàn hệ thống dùng chung một múi giờ nghiệp vụ (+7). Mọi {@code LocalDate.now()},
     * {@code LocalDateTime.now()}, cron {@code @Scheduled} và chuyển đổi JDBC của Hibernate
     * đều lấy theo JVM default, nên phải đặt trước khi Spring khởi động.
     * Cấu hình qua biến môi trường {@code APP_TIMEZONE} (mặc định Asia/Ho_Chi_Minh).
     */
    static void configureDefaultTimeZone() {
        String zoneId = System.getenv().getOrDefault("APP_TIMEZONE", DEFAULT_TIMEZONE);
        TimeZone.setDefault(resolveTimeZone(zoneId));
    }

    /** Trả múi giờ hợp lệ; id không hợp lệ thì lùi về mặc định +7 thay vì âm thầm thành GMT. */
    static TimeZone resolveTimeZone(String zoneId) {
        try {
            return TimeZone.getTimeZone(ZoneId.of(zoneId));
        } catch (Exception e) {
            System.err.println("[PulseApplication] APP_TIMEZONE không hợp lệ: " + zoneId
                    + " — dùng mặc định " + DEFAULT_TIMEZONE);
            return TimeZone.getTimeZone(DEFAULT_TIMEZONE);
        }
    }
}
