package com.webapp.bankingportal.site.config;

import org.springframework.boot.web.server.Compression;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.server.ConfigurableServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

import lombok.val;

@Configuration
public class SitePerformanceConfig {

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

    /** gzip JSON responses above 1 KB, unless {@code server.compression.*} is configured explicitly. */
    @Bean
    WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> jsonCompression(Environment env) {
        return factory -> {
            if (Binder.get(env).bind("server.compression", Bindable.mapOf(String.class, Object.class)).isBound()) {
                return;
            }
            val compression = new Compression();
            compression.setEnabled(true);
            compression.setMimeTypes(new String[] { "application/json" });
            compression.setMinResponseSize(DataSize.ofKilobytes(1));
            factory.setCompression(compression);
        };
    }
}
