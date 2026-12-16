package com.webapp.bankingportal;

import java.util.Arrays;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import com.jayway.jsonpath.JsonPath;
import com.webapp.bankingportal.dto.LoginRequest;
import com.webapp.bankingportal.dto.OtpRequest;
import com.webapp.bankingportal.dto.OtpVerificationRequest;
import com.webapp.bankingportal.dto.ResetPasswordRequest;
import com.webapp.bankingportal.util.ApiMessages;
import com.webapp.bankingportal.util.JsonUtil;

import jakarta.mail.internet.MimeMessage;
import lombok.val;

// Covers AuthController password reset (send-otp, verify-otp, reset) and WebSecurityConfig/JWT 401s through the real API.
public class AuthControllerTests extends BaseTest {

    private String latestOtpFor(String email) throws Exception {
        val otpMessages = Arrays.stream(GreenMailJavaMailSender.getReceivedMessagesForDomain(email))
                .filter(m -> {
                    try {
                        return ApiMessages.EMAIL_SUBJECT_OTP.getMessage().equals(m.getSubject());
                    } catch (Exception e) {
                        return false;
                    }
                })
                .toArray(MimeMessage[]::new);
        Assertions.assertTrue(otpMessages.length > 0, "no OTP email received for " + email);
        return getOtpFromEmail(otpMessages[otpMessages.length - 1]);
    }

    private String sendOtpAndVerify(String identifier, String email) throws Exception {
        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset/send-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpRequest(identifier))))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.content()
                        .string(String.format(ApiMessages.OTP_SENT_SUCCESS.getMessage(), email)));

        val result = mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset/verify-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpVerificationRequest(identifier, latestOtpFor(email)))))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andReturn();

        return JsonPath.read(result.getResponse().getContentAsString(), "$.passwordResetToken");
    }

    @Test
    public void test_send_reset_otp_emails_otp_to_registered_user() throws Exception {
        val user = createAndRegisterUser();

        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset/send-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpRequest(user.getEmail()))))
                .andExpect(MockMvcResultMatchers.status().isOk());

        Assertions.assertTrue(latestOtpFor(user.getEmail()).matches("\\d{6}"));
    }

    @Test
    public void test_send_reset_otp_for_unknown_identifier_returns_400() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset/send-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpRequest("nobody@example.com"))))
                .andExpect(MockMvcResultMatchers.status().isBadRequest())
                .andExpect(MockMvcResultMatchers.content().string(
                        String.format(ApiMessages.USER_NOT_FOUND_BY_IDENTIFIER.getMessage(), "nobody@example.com")));
    }

    @Test
    public void test_verify_reset_otp_with_wrong_otp_returns_401() throws Exception {
        val user = createAndRegisterUser();
        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset/send-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpRequest(user.getEmail()))))
                .andExpect(MockMvcResultMatchers.status().isOk());
        val wrongOtp = latestOtpFor(user.getEmail()).equals("111111") ? "222222" : "111111";

        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset/verify-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpVerificationRequest(user.getEmail(), wrongOtp))))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized())
                .andExpect(MockMvcResultMatchers.content().string(ApiMessages.OTP_INVALID_ERROR.getMessage()));
    }

    @Test
    public void test_verify_reset_otp_without_otp_returns_400() throws Exception {
        val user = createAndRegisterUser();

        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset/verify-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpVerificationRequest(user.getEmail(), ""))))
                .andExpect(MockMvcResultMatchers.status().isBadRequest())
                .andExpect(MockMvcResultMatchers.content().string(ApiMessages.OTP_MISSING_ERROR.getMessage()));
    }

    @Test
    public void test_reset_password_with_unknown_token_returns_401() throws Exception {
        val user = createAndRegisterUser();

        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new ResetPasswordRequest(user.getEmail(),
                        "00000000-0000-0000-0000-000000000000", getRandomPassword()))))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized())
                .andExpect(MockMvcResultMatchers.content().string(ApiMessages.TOKEN_INVALID_ERROR.getMessage()));
    }

    @Test
    public void test_protected_endpoint_without_token_returns_401() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/dashboard/user"))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());
    }

    @Test
    public void test_protected_endpoint_with_non_bearer_header_returns_401() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/dashboard/user")
                .header("Authorization", "Basic dXNlcjpwYXNz"))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized())
                .andExpect(MockMvcResultMatchers.status().reason("Token must start with 'Bearer '"));
    }

    @Test
    public void test_protected_endpoint_with_unknown_token_returns_401() throws Exception {
        val unsavedToken = generateToken(getRandomAccountNumber(), getRandomPassword());

        mockMvc.perform(MockMvcRequestBuilders.get("/api/dashboard/user")
                .header("Authorization", "Bearer " + unsavedToken))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized())
                .andExpect(MockMvcResultMatchers.status().reason(ApiMessages.TOKEN_NOT_FOUND_ERROR.getMessage()));
    }

    // End-to-end: register -> log in -> forgot password (OTP by email) -> reset -> old password fails -> log out -> new password works.
    @Test
    public void test_e2e_register_login_reset_password_and_login_again() throws Exception {
        val userDetails = createAndLoginUser();
        val email = userDetails.get("email");
        val accountNumber = userDetails.get("accountNumber");
        val oldPassword = userDetails.get("password");
        val newPassword = getRandomPassword();

        mockMvc.perform(MockMvcRequestBuilders.get("/api/dashboard/user")
                .header("Authorization", "Bearer " + userDetails.get("token")))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.email").value(email));

        val resetToken = sendOtpAndVerify(accountNumber, email);

        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new ResetPasswordRequest(email, resetToken, newPassword))))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.content().string(ApiMessages.PASSWORD_RESET_SUCCESS.getMessage()));

        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/auth/password-reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new ResetPasswordRequest(email, resetToken, getRandomPassword()))))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());

        mockMvc.perform(MockMvcRequestBuilders
                .post("/api/users/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new LoginRequest(accountNumber, oldPassword))))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());

        // JWTs carry second-precision timestamps, so log out first: a re-login in the same second
        // would mint the identical token and be rejected as "Token already exists".
        mockMvc.perform(MockMvcRequestBuilders.get("/api/users/logout")
                .header("Authorization", "Bearer " + userDetails.get("token")))
                .andExpect(MockMvcResultMatchers.status().is3xxRedirection());

        mockMvc.perform(MockMvcRequestBuilders.get("/api/dashboard/user")
                .header("Authorization", "Bearer " + userDetails.get("token")))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());

        val login = mockMvc.perform(MockMvcRequestBuilders
                .post("/api/users/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new LoginRequest(email, newPassword))))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andReturn();
        String newToken = JsonPath.read(login.getResponse().getContentAsString(), "$.token");

        mockMvc.perform(MockMvcRequestBuilders.get("/api/dashboard/user")
                .header("Authorization", "Bearer " + newToken))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.accountNumber").value(accountNumber));
    }
}
