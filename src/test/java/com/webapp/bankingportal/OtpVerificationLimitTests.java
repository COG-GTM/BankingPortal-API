package com.webapp.bankingportal;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import com.webapp.bankingportal.dto.OtpRequest;
import com.webapp.bankingportal.dto.OtpVerificationRequest;
import com.webapp.bankingportal.repository.OtpInfoRepository;
import com.webapp.bankingportal.service.OtpServiceImpl;
import com.webapp.bankingportal.util.ApiMessages;
import com.webapp.bankingportal.util.JsonUtil;

import lombok.val;

public class OtpVerificationLimitTests extends BaseTest {

    private static final String LOGIN_GENERATE_OTP_URL = "/api/users/generate-otp";
    private static final String LOGIN_VERIFY_OTP_URL = "/api/users/verify-otp";
    private static final String RESET_SEND_OTP_URL = "/api/auth/password-reset/send-otp";
    private static final String RESET_VERIFY_OTP_URL = "/api/auth/password-reset/verify-otp";

    @Autowired
    private OtpInfoRepository otpInfoRepository;

    private String sendOtp(String sendOtpUrl, String clientAddress, String accountNumber) throws Exception {
        mockMvc.perform(MockMvcRequestBuilders
                .post(sendOtpUrl)
                .with(request -> {
                    request.setRemoteAddr(clientAddress);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpRequest(accountNumber))))
                .andExpect(MockMvcResultMatchers.status().isOk());

        val email = userRepository.findByAccountAccountNumber(accountNumber).get().getEmail();
        val messages = GreenMailJavaMailSender.getReceivedMessagesForDomain(email);
        return getOtpFromEmail(messages[messages.length - 1]);
    }

    private ResultActions verifyOtp(String verifyUrl, String clientAddress, String accountNumber, String otp)
            throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders
                .post(verifyUrl)
                .with(request -> {
                    request.setRemoteAddr(clientAddress);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtil.toJson(new OtpVerificationRequest(accountNumber, otp))));
    }

    private void assertCorrectOtpRejectedAfterMaxFailedAttempts(String sendOtpUrl, String verifyUrl)
            throws Exception {
        val clientAddress = faker.internet().ipV4Address();
        val user = createAndRegisterUser();
        val accountNumber = userRepository.findByEmail(user.getEmail()).get().getAccount().getAccountNumber();
        val otp = sendOtp(sendOtpUrl, clientAddress, accountNumber);
        val wrongOtp = String.valueOf(100_000 + (Integer.parseInt(otp) - 99_999) % 900_000);

        for (int i = 0; i < OtpServiceImpl.OTP_MAX_VERIFICATION_ATTEMPTS; i++) {
            verifyOtp(verifyUrl, clientAddress, accountNumber, wrongOtp)
                    .andExpect(MockMvcResultMatchers.status().isUnauthorized())
                    .andExpect(MockMvcResultMatchers.content().string(ApiMessages.OTP_INVALID_ERROR.getMessage()));
        }

        verifyOtp(verifyUrl, faker.internet().ipV4Address(), accountNumber, otp)
                .andExpect(MockMvcResultMatchers.status().isUnauthorized())
                .andExpect(MockMvcResultMatchers.content().string(ApiMessages.OTP_INVALID_ERROR.getMessage()));
    }

    private void assertOtpCannotBeReused(String sendOtpUrl, String verifyUrl) throws Exception {
        val clientAddress = faker.internet().ipV4Address();
        val user = createAndRegisterUser();
        val accountNumber = userRepository.findByEmail(user.getEmail()).get().getAccount().getAccountNumber();
        val otp = sendOtp(sendOtpUrl, clientAddress, accountNumber);

        verifyOtp(verifyUrl, clientAddress, accountNumber, otp)
                .andExpect(MockMvcResultMatchers.status().isOk());

        verifyOtp(verifyUrl, clientAddress, accountNumber, otp)
                .andExpect(MockMvcResultMatchers.status().isUnauthorized())
                .andExpect(MockMvcResultMatchers.content().string(ApiMessages.OTP_INVALID_ERROR.getMessage()));
    }

    @Test
    public void test_login_verify_otp_rejected_after_max_failed_attempts() throws Exception {
        assertCorrectOtpRejectedAfterMaxFailedAttempts(LOGIN_GENERATE_OTP_URL, LOGIN_VERIFY_OTP_URL);
    }

    @Test
    public void test_password_reset_verify_otp_rejected_after_max_failed_attempts() throws Exception {
        assertCorrectOtpRejectedAfterMaxFailedAttempts(RESET_SEND_OTP_URL, RESET_VERIFY_OTP_URL);
    }

    @Test
    public void test_login_verify_otp_cannot_be_reused() throws Exception {
        assertOtpCannotBeReused(LOGIN_GENERATE_OTP_URL, LOGIN_VERIFY_OTP_URL);
    }

    @Test
    public void test_password_reset_verify_otp_cannot_be_reused() throws Exception {
        assertOtpCannotBeReused(RESET_SEND_OTP_URL, RESET_VERIFY_OTP_URL);
    }

    @Test
    public void test_new_otp_accepted_after_previous_otp_locked() throws Exception {
        val clientAddress = faker.internet().ipV4Address();
        val user = createAndRegisterUser();
        val accountNumber = userRepository.findByEmail(user.getEmail()).get().getAccount().getAccountNumber();
        val lockedOtp = sendOtp(LOGIN_GENERATE_OTP_URL, clientAddress, accountNumber);
        val wrongOtp = String.valueOf(100_000 + (Integer.parseInt(lockedOtp) - 99_999) % 900_000);

        for (int i = 0; i < OtpServiceImpl.OTP_MAX_VERIFICATION_ATTEMPTS; i++) {
            verifyOtp(LOGIN_VERIFY_OTP_URL, clientAddress, accountNumber, wrongOtp)
                    .andExpect(MockMvcResultMatchers.status().isUnauthorized());
        }

        val newClientAddress = faker.internet().ipV4Address();
        val newOtp = sendOtp(LOGIN_GENERATE_OTP_URL, newClientAddress, accountNumber);

        verifyOtp(LOGIN_VERIFY_OTP_URL, newClientAddress, accountNumber, newOtp)
                .andExpect(MockMvcResultMatchers.status().isOk());
    }

    @Test
    public void test_verify_otp_blocked_after_max_failed_attempts_from_same_client() throws Exception {
        val clientAddress = faker.internet().ipV4Address();
        val perAccountGuesses = OtpServiceImpl.OTP_MAX_VERIFICATION_ATTEMPTS - 1;
        var remainingGuesses = OtpServiceImpl.OTP_MAX_FAILED_VERIFICATIONS_PER_CLIENT;

        while (remainingGuesses > 0) {
            val user = createAndRegisterUser();
            val accountNumber = userRepository.findByEmail(user.getEmail()).get().getAccount().getAccountNumber();
            val otp = sendOtp(LOGIN_GENERATE_OTP_URL, clientAddress, accountNumber);
            val wrongOtp = String.valueOf(100_000 + (Integer.parseInt(otp) - 99_999) % 900_000);
            for (int i = 0; i < perAccountGuesses && remainingGuesses > 0; i++, remainingGuesses--) {
                verifyOtp(LOGIN_VERIFY_OTP_URL, clientAddress, accountNumber, wrongOtp)
                        .andExpect(MockMvcResultMatchers.status().isUnauthorized());
            }
        }

        val victim = createAndRegisterUser();

        val victimAccountNumber = userRepository.findByEmail(victim.getEmail()).get().getAccount().getAccountNumber();
        val victimOtp = sendOtp(RESET_SEND_OTP_URL, faker.internet().ipV4Address(), victimAccountNumber);

        verifyOtp(RESET_VERIFY_OTP_URL, clientAddress, victimAccountNumber, victimOtp)
                .andExpect(MockMvcResultMatchers.status().isBadRequest())
                .andExpect(MockMvcResultMatchers.content().string(String.format(
                        ApiMessages.OTP_VERIFICATION_LIMIT_EXCEEDED.getMessage(),
                        OtpServiceImpl.OTP_CLIENT_LOCKOUT_MINUTES)));

        verifyOtp(RESET_VERIFY_OTP_URL, faker.internet().ipV4Address(), victimAccountNumber, victimOtp)
                .andExpect(MockMvcResultMatchers.status().isOk());
    }

    @Test
    public void test_verify_otp_keeps_expired_code_for_generation_limit() throws Exception {
        val clientAddress = faker.internet().ipV4Address();
        val user = createAndRegisterUser();
        val accountNumber = userRepository.findByEmail(user.getEmail()).get().getAccount().getAccountNumber();
        val otp = sendOtp(LOGIN_GENERATE_OTP_URL, clientAddress, accountNumber);
        val wrongOtp = String.valueOf(100_000 + (Integer.parseInt(otp) - 99_999) % 900_000);

        val otpInfo = otpInfoRepository.findByAccountNumber(accountNumber);
        otpInfo.setGeneratedAt(LocalDateTime.now().minusMinutes(OtpServiceImpl.OTP_EXPIRY_MINUTES + 1));
        otpInfoRepository.saveAndFlush(otpInfo);

        verifyOtp(LOGIN_VERIFY_OTP_URL, clientAddress, accountNumber, wrongOtp)
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());

        Assertions.assertNotNull(otpInfoRepository.findByAccountNumber(accountNumber));
    }

}
