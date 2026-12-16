package com.webapp.bankingportal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;

import com.webapp.bankingportal.dto.OtpRequest;
import com.webapp.bankingportal.dto.OtpVerificationRequest;
import com.webapp.bankingportal.dto.ResetPasswordRequest;
import com.webapp.bankingportal.entity.Account;
import com.webapp.bankingportal.entity.PasswordResetToken;
import com.webapp.bankingportal.entity.User;
import com.webapp.bankingportal.exception.PasswordResetException;
import com.webapp.bankingportal.repository.PasswordResetTokenRepository;
import com.webapp.bankingportal.util.ApiMessages;

import lombok.val;

// Covers AuthServiceImpl: password-reset token lifecycle (24h expiry, reuse, one-time use) and the OTP reset flow.
@ExtendWith(MockitoExtension.class)
class AuthServiceImplTests {

    private static final String ACCOUNT_NUMBER = "a1b2c3";
    private static final String EMAIL = "jane.doe@example.com";

    @Mock
    private OtpService otpService;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private UserService userService;

    @InjectMocks
    private AuthServiceImpl authService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setName("Jane Doe");
        user.setEmail(EMAIL);
        val account = new Account();
        account.setAccountNumber(ACCOUNT_NUMBER);
        user.setAccount(account);
    }

    @Test
    void generatePasswordResetToken_createsUuidTokenValidFor24Hours() {
        when(passwordResetTokenRepository.findByUser(user)).thenReturn(null);

        val token = authService.generatePasswordResetToken(user);

        val saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(passwordResetTokenRepository).save(saved.capture());
        assertThat(UUID.fromString(token).toString()).isEqualTo(token);
        assertThat(saved.getValue().getToken()).isEqualTo(token);
        assertThat(saved.getValue().getUser()).isSameAs(user);
        assertThat(saved.getValue().getExpiryDateTime())
                .isBetween(LocalDateTime.now().plusHours(23).plusMinutes(59), LocalDateTime.now().plusHours(24));
    }

    @Test
    void generatePasswordResetToken_reusesTokenThatIsStillValid() {
        val existing = new PasswordResetToken("existing-token", user, LocalDateTime.now().plusHours(1));
        when(passwordResetTokenRepository.findByUser(user)).thenReturn(existing);

        assertThat(authService.generatePasswordResetToken(user)).isEqualTo("existing-token");
        verify(passwordResetTokenRepository, never()).save(any());
    }

    @Test
    void generatePasswordResetToken_replacesTokenExpiringWithinFiveMinutes() {
        val existing = new PasswordResetToken("almost-expired", user, LocalDateTime.now().plusMinutes(4));
        when(passwordResetTokenRepository.findByUser(user)).thenReturn(existing);

        val token = authService.generatePasswordResetToken(user);

        assertThat(token).isNotEqualTo("almost-expired");
        verify(passwordResetTokenRepository).save(any(PasswordResetToken.class));
    }

    @Test
    void verifyPasswordResetToken_acceptsMatchingUnexpiredTokenAndConsumesIt() {
        val token = new PasswordResetToken("t1", user, LocalDateTime.now().plusHours(1));
        when(passwordResetTokenRepository.findByToken("t1")).thenReturn(Optional.of(token));

        assertThat(authService.verifyPasswordResetToken("t1", user)).isTrue();
        verify(passwordResetTokenRepository).deleteByToken("t1");
    }

    @Test
    void verifyPasswordResetToken_rejectsExpiredToken() {
        val token = new PasswordResetToken("t1", user, LocalDateTime.now().minusMinutes(1));
        when(passwordResetTokenRepository.findByToken("t1")).thenReturn(Optional.of(token));

        assertThat(authService.verifyPasswordResetToken("t1", user)).isFalse();
    }

    @Test
    void verifyPasswordResetToken_rejectsTokenIssuedToAnotherUser() {
        val otherUser = new User();
        otherUser.setId(2L);
        otherUser.setEmail("someone.else@example.com");
        val token = new PasswordResetToken("t1", otherUser, LocalDateTime.now().plusHours(1));
        when(passwordResetTokenRepository.findByToken("t1")).thenReturn(Optional.of(token));

        assertThat(authService.verifyPasswordResetToken("t1", user)).isFalse();
    }

    @Test
    void verifyPasswordResetToken_rejectsUnknownToken() {
        when(passwordResetTokenRepository.findByToken("nope")).thenReturn(Optional.empty());

        assertThat(authService.verifyPasswordResetToken("nope", user)).isFalse();
        verify(passwordResetTokenRepository, never()).deleteByToken(anyString());
    }

    @Test
    void sendOtpForPasswordReset_returnsSuccessMessageWhenEmailIsSent() {
        when(userService.getUserByIdentifier(EMAIL)).thenReturn(user);
        when(otpService.generateOTP(ACCOUNT_NUMBER)).thenReturn("123456");
        when(otpService.sendOTPByEmail(EMAIL, "Jane Doe", ACCOUNT_NUMBER, "123456"))
                .thenReturn(CompletableFuture.completedFuture(null));

        val response = authService.sendOtpForPasswordReset(new OtpRequest(EMAIL));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(String.format(ApiMessages.OTP_SENT_SUCCESS.getMessage(), EMAIL));
    }

    @Test
    void sendOtpForPasswordReset_returns500WhenEmailFails() {
        when(userService.getUserByIdentifier(EMAIL)).thenReturn(user);
        when(otpService.generateOTP(ACCOUNT_NUMBER)).thenReturn("123456");
        when(otpService.sendOTPByEmail(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new MailSendException("smtp down")));

        val response = authService.sendOtpForPasswordReset(new OtpRequest(EMAIL));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isEqualTo(String.format(ApiMessages.OTP_SENT_FAILURE.getMessage(), EMAIL));
    }

    @Test
    void verifyOtpAndIssueResetToken_issuesTokenForValidOtp() {
        when(userService.getUserByIdentifier(ACCOUNT_NUMBER)).thenReturn(user);
        when(otpService.validateOTP(ACCOUNT_NUMBER, "123456")).thenReturn(true);

        val response = authService.verifyOtpAndIssueResetToken(new OtpVerificationRequest(ACCOUNT_NUMBER, "123456"));

        val saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(passwordResetTokenRepository).save(saved.capture());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(
                String.format(ApiMessages.PASSWORD_RESET_TOKEN_ISSUED.getMessage(), saved.getValue().getToken()));
    }

    @Test
    void verifyOtpAndIssueResetToken_returns401ForExpiredOtp() {
        when(userService.getUserByIdentifier(ACCOUNT_NUMBER)).thenReturn(user);
        when(otpService.validateOTP(ACCOUNT_NUMBER, "123456")).thenReturn(false);

        val response = authService.verifyOtpAndIssueResetToken(new OtpVerificationRequest(ACCOUNT_NUMBER, "123456"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isEqualTo(ApiMessages.OTP_INVALID_ERROR.getMessage());
        verify(passwordResetTokenRepository, never()).save(any());
    }

    @Test
    void verifyOtpAndIssueResetToken_requiresIdentifierAndOtp() {
        assertThatThrownBy(() -> authService.verifyOtpAndIssueResetToken(new OtpVerificationRequest("", "123456")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(ApiMessages.IDENTIFIER_MISSING_ERROR.getMessage());
        assertThatThrownBy(() -> authService.verifyOtpAndIssueResetToken(new OtpVerificationRequest(null, "123456")))
                .hasMessage(ApiMessages.IDENTIFIER_MISSING_ERROR.getMessage());
        assertThatThrownBy(() -> authService.verifyOtpAndIssueResetToken(new OtpVerificationRequest(ACCOUNT_NUMBER, "")))
                .hasMessage(ApiMessages.OTP_MISSING_ERROR.getMessage());
        assertThatThrownBy(() -> authService.verifyOtpAndIssueResetToken(new OtpVerificationRequest(ACCOUNT_NUMBER, null)))
                .hasMessage(ApiMessages.OTP_MISSING_ERROR.getMessage());
    }

    @Test
    void resetPassword_succeedsWithValidToken() {
        val token = new PasswordResetToken("t1", user, LocalDateTime.now().plusHours(1));
        when(userService.getUserByIdentifier(EMAIL)).thenReturn(user);
        when(passwordResetTokenRepository.findByToken("t1")).thenReturn(Optional.of(token));
        when(userService.resetPassword(user, "N3w!Passw0rd")).thenReturn(true);

        val response = authService.resetPassword(new ResetPasswordRequest(EMAIL, "t1", "N3w!Passw0rd"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(ApiMessages.PASSWORD_RESET_SUCCESS.getMessage());
    }

    @Test
    void resetPassword_returns401AndKeepsPasswordForInvalidToken() {
        when(userService.getUserByIdentifier(EMAIL)).thenReturn(user);
        when(passwordResetTokenRepository.findByToken("bad")).thenReturn(Optional.empty());

        val response = authService.resetPassword(new ResetPasswordRequest(EMAIL, "bad", "N3w!Passw0rd"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isEqualTo(ApiMessages.TOKEN_INVALID_ERROR.getMessage());
        verify(userService, never()).resetPassword(any(), anyString());
    }

    @Test
    void resetPassword_returns500WhenPasswordUpdateFails() {
        when(userService.getUserByIdentifier(EMAIL)).thenReturn(user);
        when(passwordResetTokenRepository.findByToken(anyString()))
                .thenAnswer(inv -> Optional.of(new PasswordResetToken(inv.getArgument(0), user,
                        LocalDateTime.now().plusHours(1))));
        when(userService.resetPassword(user, "fails")).thenReturn(false);
        when(userService.resetPassword(user, "throws"))
                .thenThrow(new PasswordResetException("db down", new RuntimeException()));

        val notSaved = authService.resetPassword(new ResetPasswordRequest(EMAIL, "t1", "fails"));
        val threw = authService.resetPassword(new ResetPasswordRequest(EMAIL, "t2", "throws"));

        assertThat(notSaved.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(notSaved.getBody()).isEqualTo(ApiMessages.PASSWORD_RESET_FAILURE.getMessage());
        assertThat(threw.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(threw.getBody()).isEqualTo(ApiMessages.PASSWORD_RESET_FAILURE.getMessage());
    }
}
