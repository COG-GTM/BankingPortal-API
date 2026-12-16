package com.webapp.bankingportal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.caffeine.CaffeineCacheManager;

import com.webapp.bankingportal.GreenMailJavaMailSender;
import com.webapp.bankingportal.entity.OtpInfo;
import com.webapp.bankingportal.exception.AccountDoesNotExistException;
import com.webapp.bankingportal.exception.InvalidOtpException;
import com.webapp.bankingportal.exception.OtpRetryLimitExceededException;
import com.webapp.bankingportal.repository.OtpInfoRepository;
import com.webapp.bankingportal.util.ApiMessages;
import com.webapp.bankingportal.util.ValidationUtil;

import lombok.val;

// Covers OtpServiceImpl: 6-digit OTP generation, 5-minute expiry, 3-attempt limit, masked OTP email.
@ExtendWith(MockitoExtension.class)
class OtpServiceImplTests {

    private static final String ACCOUNT_NUMBER = "a1b2c3";

    @Mock
    private OtpInfoRepository otpInfoRepository;

    @Mock
    private ValidationUtil validationUtil;

    private OtpServiceImpl otpService;

    @BeforeEach
    void setUp() {
        val cacheManager = new CaffeineCacheManager("otpAttempts");
        val emailService = new EmailServiceImpl(new GreenMailJavaMailSender());
        otpService = new OtpServiceImpl(cacheManager, emailService, otpInfoRepository, validationUtil);
        lenient().when(validationUtil.doesAccountExist(ACCOUNT_NUMBER)).thenReturn(true);
    }

    @Test
    void generateOTP_createsAndStoresSixDigitOtpForNewAccount() {
        when(otpInfoRepository.findByAccountNumber(ACCOUNT_NUMBER)).thenReturn(null);

        val otp = otpService.generateOTP(ACCOUNT_NUMBER);

        val saved = ArgumentCaptor.forClass(OtpInfo.class);
        verify(otpInfoRepository).save(saved.capture());
        assertThat(otp).matches("[1-9]\\d{5}");
        assertThat(saved.getValue().getAccountNumber()).isEqualTo(ACCOUNT_NUMBER);
        assertThat(saved.getValue().getOtp()).isEqualTo(otp);
    }

    @Test
    void generateOTP_rejectsUnknownAccount() {
        when(validationUtil.doesAccountExist("unknown")).thenReturn(false);

        assertThatThrownBy(() -> otpService.generateOTP("unknown"))
                .isInstanceOf(AccountDoesNotExistException.class)
                .hasMessage(ApiMessages.ACCOUNT_NOT_FOUND.getMessage());
        verify(otpInfoRepository, never()).save(any());
    }

    @Test
    void generateOTP_resendsSameOtpWhileItIsStillValid() {
        val existing = new OtpInfo(ACCOUNT_NUMBER, "654321", LocalDateTime.now().minusMinutes(1));
        when(otpInfoRepository.findByAccountNumber(ACCOUNT_NUMBER)).thenReturn(existing);

        assertThat(otpService.generateOTP(ACCOUNT_NUMBER)).isEqualTo("654321");
        assertThat(existing.getGeneratedAt()).isAfter(LocalDateTime.now().minusSeconds(5));
        verify(otpInfoRepository, never()).save(any());
    }

    @Test
    void generateOTP_replacesOtpOlderThanFiveMinutes() {
        val expired = new OtpInfo(ACCOUNT_NUMBER, "654321",
                LocalDateTime.now().minusMinutes(OtpServiceImpl.OTP_EXPIRY_MINUTES + 1));
        when(otpInfoRepository.findByAccountNumber(ACCOUNT_NUMBER)).thenReturn(expired);

        val otp = otpService.generateOTP(ACCOUNT_NUMBER);

        verify(otpInfoRepository).delete(expired);
        verify(otpInfoRepository).save(any(OtpInfo.class));
        assertThat(otp).matches("\\d{6}");
    }

    @Test
    void generateOTP_blocksFourthRequestWithinRetryWindow() {
        val existing = new OtpInfo(ACCOUNT_NUMBER, "654321", LocalDateTime.now());
        when(otpInfoRepository.findByAccountNumber(ACCOUNT_NUMBER)).thenReturn(null, existing);

        for (int i = 0; i < OtpServiceImpl.OTP_ATTEMPTS_LIMIT; i++) {
            otpService.generateOTP(ACCOUNT_NUMBER);
        }

        assertThatThrownBy(() -> otpService.generateOTP(ACCOUNT_NUMBER))
                .isInstanceOf(OtpRetryLimitExceededException.class)
                .hasMessage(String.format(ApiMessages.OTP_GENERATION_LIMIT_EXCEEDED.getMessage(),
                        OtpServiceImpl.OTP_RESET_WAITING_TIME_MINUTES));
    }

    @Test
    void validateOTP_acceptsFreshOtp() {
        when(otpInfoRepository.findByAccountNumberAndOtp(ACCOUNT_NUMBER, "654321"))
                .thenReturn(new OtpInfo(ACCOUNT_NUMBER, "654321", LocalDateTime.now()));

        assertThat(otpService.validateOTP(ACCOUNT_NUMBER, "654321")).isTrue();
    }

    @Test
    void validateOTP_rejectsAndDeletesExpiredOtp() {
        val expired = new OtpInfo(ACCOUNT_NUMBER, "654321", LocalDateTime.now().minusMinutes(6));
        when(otpInfoRepository.findByAccountNumberAndOtp(ACCOUNT_NUMBER, "654321")).thenReturn(expired);

        assertThat(otpService.validateOTP(ACCOUNT_NUMBER, "654321")).isFalse();
        verify(otpInfoRepository).delete(expired);
    }

    @Test
    void validateOTP_throwsForWrongOtp() {
        when(otpInfoRepository.findByAccountNumberAndOtp(ACCOUNT_NUMBER, "000000")).thenReturn(null);

        assertThatThrownBy(() -> otpService.validateOTP(ACCOUNT_NUMBER, "000000"))
                .isInstanceOf(InvalidOtpException.class)
                .hasMessage(ApiMessages.OTP_INVALID_ERROR.getMessage());
    }

    @Test
    void sendOTPByEmail_deliversOtpWithMaskedAccountNumber() throws Exception {
        val email = "otp-user@" + UUID.randomUUID() + ".example.com";

        otpService.sendOTPByEmail(email, "Jane Doe", "123456", "987654").join();

        val messages = GreenMailJavaMailSender.getReceivedMessagesForDomain(email);
        assertThat(messages).hasSize(1);
        assertThat(messages[0].getSubject()).isEqualTo(ApiMessages.EMAIL_SUBJECT_OTP.getMessage());
        val html = EmailServiceImplTests.htmlOf(messages[0]);
        assertThat(html).contains("987654").contains("xxx456").doesNotContain("123456");
    }
}
