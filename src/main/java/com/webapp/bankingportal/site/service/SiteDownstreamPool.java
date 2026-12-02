package com.webapp.bankingportal.site.service;

import java.util.concurrent.Executor;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Bounded pool for the BFF's downstream fan-out. Deliberately not an {@link Executor} bean, so
 * Spring's {@code @Async} executor (used for OTP email) stays separate.
 */
@Component
public class SiteDownstreamPool implements DisposableBean {

    private final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

    public SiteDownstreamPool() {
        executor.setCorePoolSize(32);
        executor.setMaxPoolSize(64);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("site-downstream-");
        executor.initialize();
    }

    public Executor executor() {
        return executor;
    }

    @Override
    public void destroy() {
        executor.shutdown();
    }
}
