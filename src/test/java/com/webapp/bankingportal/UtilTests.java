package com.webapp.bankingportal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;

import com.webapp.bankingportal.exception.NotFoundException;
import com.webapp.bankingportal.util.JsonUtil;
import com.webapp.bankingportal.util.LoggedinUser;

import lombok.val;

// Covers LoggedinUser.getAccountNumber (security context principal) and JsonUtil.toJson (NON_NULL output, null on failure).
public class UtilTests {

    record Sample(String accountNumber, String note) {
    }

    @AfterEach
    public void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    public void test_logged_in_user_returns_principal_username() {
        val principal = User.withUsername("a1b2c3").password("unused").authorities(List.of()).build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        assertEquals("a1b2c3", LoggedinUser.getAccountNumber());
    }

    @Test
    public void test_logged_in_user_without_authentication_throws_not_found() {
        val ex = assertThrows(NotFoundException.class, LoggedinUser::getAccountNumber);
        assertEquals("No user is currently logged in.", ex.getMessage());
    }

    @Test
    public void test_to_json_omits_null_fields() {
        assertEquals("{\"accountNumber\":\"a1b2c3\"}", JsonUtil.toJson(new Sample("a1b2c3", null)));
        assertEquals("{\"accountNumber\":\"a1b2c3\",\"note\":\"hi\"}", JsonUtil.toJson(new Sample("a1b2c3", "hi")));
    }

    @Test
    public void test_to_json_returns_null_for_unserializable_object() {
        assertNull(JsonUtil.toJson(new Object()));
    }

}
