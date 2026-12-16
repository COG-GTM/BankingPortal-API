package com.webapp.bankingportal.site.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.unit.DataSize;

// Covers SitePerformanceConfig javadoc: weak ETag on /api/site/*, gzip JSON over 1 KB unless server.compression.* is set.
class SitePerformanceConfigTest {

    private final SitePerformanceConfig config = new SitePerformanceConfig();

    @Test
    void gzipsJsonAboveOneKilobyteByDefault() {
        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        config.jsonCompression(new MockEnvironment()).customize(factory);
        assertTrue(factory.getCompression().getEnabled());
        assertArrayEquals(new String[] { "application/json" }, factory.getCompression().getMimeTypes());
        assertEquals(DataSize.ofKilobytes(1), factory.getCompression().getMinResponseSize());
    }

    @Test
    void leavesCompressionAloneWhenAnyServerCompressionPropertyIsSet() {
        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        config.jsonCompression(new MockEnvironment().withProperty("server.compression.min-response-size", "2KB"))
                .customize(factory);
        assertNull(factory.getCompression());
    }

    @Test
    void etagFilterIsScopedToSiteEndpoints() {
        assertEquals(List.of("/api/site/*"), List.copyOf(config.siteEtagFilter().getUrlPatterns()));
    }
}
