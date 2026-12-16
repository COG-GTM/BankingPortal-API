package com.webapp.bankingportal.site.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.server.ResponseStatusException;

// Covers SiteExceptionHandler: JSON {"message"} errors, generic text for framework and unexpected failures.
class SiteExceptionHandlerTest {

    private final SiteExceptionHandler handler = new SiteExceptionHandler();

    @Test
    void unexpectedFailureIsGeneric500WithoutDetails() {
        ResponseEntity<Map<String, String>> r = handler.handleUnexpected(new IllegalStateException("SQL state 42S02"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, r.getStatusCode());
        assertEquals(Map.of("message", "Erro interno"), r.getBody());
    }

    @Test
    void frameworkErrorKeepsItsStatusWithGenericMessage() {
        ResponseEntity<Map<String, String>> r = handler.handleUnexpected(
                new HttpRequestMethodNotSupportedException(HttpMethod.POST.name()));
        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, r.getStatusCode());
        assertEquals(Map.of("message", "Requisição inválida"), r.getBody());
    }

    @Test
    void responseStatusKeepsStatusAndReason() {
        ResponseEntity<Map<String, String>> r = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Banner não encontrado"));
        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals(Map.of("message", "Banner não encontrado"), r.getBody());
    }
}
