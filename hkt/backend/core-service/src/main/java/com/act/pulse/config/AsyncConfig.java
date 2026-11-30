package com.act.pulse.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Executor cho các việc không cần chặn phản hồi người dùng (email SMTP, web push).
 *
 * <p>Tách riêng pool thay vì dùng executor mặc định để tránh một việc nền chậm
 * (SMTP Gmail ~4–5 giây/lần) chiếm hết luồng của các tác vụ nền khác. Hàng đợi
 * 500 và CallerRunsPolicy chỉ kích hoạt khi quá tải kéo dài — lúc đó chấp nhận
 * chậm còn hơn mất thông báo.</p>
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "notificationExecutor")
    public Executor notificationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("notify-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
