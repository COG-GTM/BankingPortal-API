package com.webapp.bankingportal.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

import com.webapp.bankingportal.exception.InvalidTokenException;
import com.webapp.bankingportal.service.TokenService;
import com.webapp.bankingportal.util.ApiMessages;

import jakarta.servlet.http.HttpServletResponse;
import lombok.val;

// Covers JwtAuthenticationFilter: Bearer header parsing, token validation and SecurityContext population.
@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTests {

    @Mock
    private TokenService tokenService;

    @Mock
    private UserDetailsService userDetailsService;

    private JwtAuthenticationFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthenticationFilter(userDetailsService, tokenService);
        request = new MockHttpServletRequest("GET", "/api/dashboard/user");
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validBearerToken_authenticatesRequestAndContinuesChain() throws Exception {
        request.addHeader("Authorization", "Bearer good-token");
        request.setRemoteAddr("10.0.0.1");
        when(tokenService.getUsernameFromToken("good-token")).thenReturn("a1b2c3");
        when(userDetailsService.loadUserByUsername("a1b2c3"))
                .thenReturn(User.withUsername("a1b2c3").password("x").authorities("ROLE_USER").build());

        filter.doFilter(request, response, chain);

        val authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getName()).isEqualTo("a1b2c3");
        assertThat(authentication.isAuthenticated()).isTrue();
        assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("ROLE_USER");
        assertThat(((WebAuthenticationDetails) authentication.getDetails()).getRemoteAddress()).isEqualTo("10.0.0.1");
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void missingHeader_continuesChainUnauthenticated() throws Exception {
        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    void headerWithoutBearerPrefix_isRejectedWith401() throws Exception {
        request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(response.getErrorMessage()).isEqualTo("Token must start with 'Bearer '");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void invalidToken_isRejectedWith401AndReason() throws Exception {
        request.addHeader("Authorization", "Bearer expired-token");
        doThrow(new InvalidTokenException(ApiMessages.TOKEN_EXPIRED_ERROR.getMessage()))
                .when(tokenService).validateToken("expired-token");

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(response.getErrorMessage()).isEqualTo(ApiMessages.TOKEN_EXPIRED_ERROR.getMessage());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void alreadyAuthenticatedRequest_skipsTokenChecks() throws Exception {
        val existing = new TestingAuthenticationToken("a1b2c3", null, "ROLE_USER");
        SecurityContextHolder.getContext().setAuthentication(existing);
        request.addHeader("Authorization", "not-a-bearer-header");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(existing);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(chain.getRequest()).isSameAs(request);
    }
}
