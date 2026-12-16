package com.webapp.bankingportal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;

import com.sun.net.httpserver.HttpServer;
import com.webapp.bankingportal.exception.GeolocationException;
import com.webapp.bankingportal.service.GeolocationServiceImpl;

import lombok.val;

// Covers GeolocationServiceImpl against a local stub of the geo API: URL/token format, parsed response, empty response, HTTP error, invalid IP.
public class GeolocationServiceTests {

    private static final String IP = "203.0.113.7";

    private HttpServer server;
    private final AtomicReference<String> requestedUri = new AtomicReference<>();
    private volatile int status;
    private volatile String body;
    private GeolocationServiceImpl service;

    @BeforeEach
    public void startStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestedUri.set(exchange.getRequestURI().toString());
            val bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();

        service = new GeolocationServiceImpl();
        ReflectionTestUtils.setField(service, "apiUrl", "http://127.0.0.1:" + server.getAddress().getPort());
        ReflectionTestUtils.setField(service, "apiKey", "test-key");
    }

    @AfterEach
    public void stopStub() {
        server.stop(0);
    }

    @Test
    public void test_successful_lookup_calls_api_with_ip_and_token_and_parses_body() throws Exception {
        status = 200;
        body = """
                {"city":{"geoname_id":5128581,"names":{"en":"New York"}},
                 "country":{"iso_code":"US","is_in_european_union":false,"names":{"en":"United States"}},
                 "location":{"latitude":40.71,"longitude":-74.01,"time_zone":"America/New_York"}}
                """;

        val response = service.getGeolocation(IP).get(5, TimeUnit.SECONDS);

        assertEquals("/" + IP + "/?token=test-key", requestedUri.get());
        assertEquals("New York", response.getCity().getNames().get("en"));
        assertEquals(5128581, response.getCity().getGeonameId());
        assertEquals("US", response.getCountry().getIsoCode());
        assertEquals("America/New_York", response.getLocation().getTimeZone());
        assertEquals(40.71, response.getLocation().getLatitude());
    }

    @Test
    public void test_empty_response_completes_with_geolocation_exception() {
        status = 204;
        body = null;

        val ex = assertThrows(ExecutionException.class, () -> service.getGeolocation(IP).get(5, TimeUnit.SECONDS));

        assertInstanceOf(GeolocationException.class, ex.getCause());
        assertEquals("Failed to get geolocation for IP: " + IP, ex.getCause().getMessage());
    }

    @Test
    public void test_server_error_completes_exceptionally() {
        status = 500;
        body = "{\"error\":\"boom\"}";

        val ex = assertThrows(ExecutionException.class, () -> service.getGeolocation(IP).get(5, TimeUnit.SECONDS));

        assertInstanceOf(HttpServerErrorException.class, ex.getCause());
    }

    @Test
    public void test_invalid_ip_fails_without_calling_api() {
        val ex = assertThrows(ExecutionException.class,
                () -> service.getGeolocation("[not-an-ip]").get(5, TimeUnit.SECONDS));

        assertInstanceOf(UnknownHostException.class, ex.getCause());
        assertNull(requestedUri.get());
    }

}
