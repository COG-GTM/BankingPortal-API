package com.webapp.bankingportal.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import lombok.val;

// Covers JwtAuthenticationEntryPoint: unauthenticated requests get 401 with an "Access Denied" message.
class JwtAuthenticationEntryPointTests {

    @Test
    void commence_returns401WithReason() throws Exception {
        val response = new MockHttpServletResponse();

        new JwtAuthenticationEntryPoint().commence(new MockHttpServletRequest(), response,
                new InsufficientAuthenticationException("Full authentication is required"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString().trim())
                .isEqualTo("Access Denied !! Full authentication is required");
    }
}
