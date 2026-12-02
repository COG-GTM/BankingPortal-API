package com.webapp.bankingportal.site.config;

import java.util.concurrent.Executor;

import org.springframework.boot.web.server.Compression;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.server.ConfigurableServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

import lombok.val;

@Configuration
public class SitePerformanceConfig {

    /** Bounded pool for fanning out the BFF's downstream calls in parallel. */
    @Bean
    Executor siteDownstreamExecutor() {
        val executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(32);
        executor.setMaxPoolSize(64);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("site-downstream-");
        executor.initialize();
        return executor;
    }

    /**
     * ETag on public-site responses so browsers and CDNs can revalidate with 304 Not Modified. Weak,
     * because Tomcat skips gzip for responses with a strong ETag.
     */
    @Bean
    FilterRegistrationBean<ShallowEtagHeaderFilter> siteEtagFilter() {
        val filter = new ShallowEtagHeaderFilter();
        filter.setWriteWeakETag(true);
        val registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns("/api/site/*");
        return registration;
    }

    /** gzip JSON responses above 1 KB. */
    @Bean
    WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> jsonCompression() {
        return factory -> {
            val compression = new Compression();
            compression.setEnabled(true);
            compression.setMimeTypes(new String[] { "application/json" });
            compression.setMinResponseSize(DataSize.ofKilobytes(1));
            factory.setCompression(compression);
        };
    }
}
