package com.webapp.bankingportal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.dao.DataAccessResourceFailureException;

import com.webapp.bankingportal.GreenMailJavaMailSender;
import com.webapp.bankingportal.dto.GeolocationResponse;
import com.webapp.bankingportal.dto.LoginRequest;
import com.webapp.bankingportal.dto.OtpRequest;
import com.webapp.bankingportal.dto.OtpVerificationRequest;
import com.webapp.bankingportal.entity.Account;
import com.webapp.bankingportal.entity.User;
import com.webapp.bankingportal.exception.PasswordResetException;
import com.webapp.bankingportal.exception.UnauthorizedException;
import com.webapp.bankingportal.exception.UserInvalidException;
import com.webapp.bankingportal.mapper.UserMapper;
import com.webapp.bankingportal.repository.UserRepository;
import com.webapp.bankingportal.util.ApiMessages;
import com.webapp.bankingportal.util.ValidationUtil;

import jakarta.mail.internet.MimeMessage;
import lombok.val;

// Covers UserServiceImpl: OTP login, identifier lookup, password reset and the login-notification email.
@ExtendWith(MockitoExtension.class)
class UserServiceImplTests {

    private static final String ACCOUNT_NUMBER = "a1b2c3";

    @Mock
    private AccountService accountService;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private GeolocationService geolocationService;
    @Mock
    private OtpService otpService;
    @Mock
    private TokenService tokenService;
    @Mock
    private UserDetailsService userDetailsService;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ValidationUtil validationUtil;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private UserServiceImpl userService;
    private User user;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(accountService, authenticationManager,
                new EmailServiceImpl(new GreenMailJavaMailSender()), geolocationService, otpService,
                passwordEncoder, tokenService, userDetailsService, userMapper, userRepository, validationUtil);

        user = new User();
        user.setName("Jane Doe");
        user.setEmail("jane@" + UUID.randomUUID() + ".example.com");
        user.setPassword(passwordEncoder.encode("Old!Passw0rd"));
        val account = new Account();
        account.setAccountNumber(ACCOUNT_NUMBER);
        user.setAccount(account);

        lenient().when(validationUtil.doesEmailExist(user.getEmail())).thenReturn(true);
        lenient().when(validationUtil.doesAccountExist(ACCOUNT_NUMBER)).thenReturn(true);
        lenient().when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        lenient().when(userRepository.findByAccountAccountNumber(ACCOUNT_NUMBER)).thenReturn(Optional.of(user));
        lenient().when(tokenService.generateToken(any())).thenReturn("jwt-token");
    }

    private static MimeMessage awaitEmail(String address) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            val messages = GreenMailJavaMailSender.getReceivedMessagesForDomain(address);
            if (messages.length > 0) {
                return messages[0];
            }
            Thread.sleep(50);
        }
        throw new AssertionError("no email received for " + address);
    }

    @Test
    void verifyOtpAndLogin_issuesAndStoresTokenForValidOtp() throws Exception {
        when(otpService.validateOTP(ACCOUNT_NUMBER, "123456")).thenReturn(true);

        val response = userService.verifyOtpAndLogin(new OtpVerificationRequest(ACCOUNT_NUMBER, "123456"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(String.format(ApiMessages.TOKEN_ISSUED_SUCCESS.getMessage(), "jwt-token"));
        verify(tokenService).saveToken("jwt-token");
    }

    @Test
    void verifyOtpAndLogin_rejectsExpiredOtpWithoutIssuingToken() throws Exception {
        when(otpService.validateOTP(ACCOUNT_NUMBER, "123456")).thenReturn(false);

        assertThatThrownBy(() -> userService.verifyOtpAndLogin(new OtpVerificationRequest(ACCOUNT_NUMBER, "123456")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(ApiMessages.OTP_INVALID_ERROR.getMessage());
        verify(tokenService, never()).saveToken(anyString());
    }

    @Test
    void verifyOtpAndLogin_requiresIdentifierAndOtp() {
        assertThatThrownBy(() -> userService.verifyOtpAndLogin(new OtpVerificationRequest(null, "123456")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(ApiMessages.IDENTIFIER_MISSING_ERROR.getMessage());
        assertThatThrownBy(() -> userService.verifyOtpAndLogin(new OtpVerificationRequest(ACCOUNT_NUMBER, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(ApiMessages.OTP_MISSING_ERROR.getMessage());
    }

    @Test
    void getUserByIdentifier_resolvesEmailBeforeAccountNumber() {
        assertThat(userService.getUserByIdentifier(user.getEmail())).isSameAs(user);
        assertThat(userService.getUserByIdentifier(ACCOUNT_NUMBER)).isSameAs(user);
    }

    @Test
    void lookups_reportWhichIdentifierWasNotFound() {
        when(userRepository.findByAccountAccountNumber("zzz999")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUserByIdentifier("unknown"))
                .isInstanceOf(UserInvalidException.class)
                .hasMessage(String.format(ApiMessages.USER_NOT_FOUND_BY_IDENTIFIER.getMessage(), "unknown"));
        assertThatThrownBy(() -> userService.getUserByAccountNumber("zzz999"))
                .hasMessage(String.format(ApiMessages.USER_NOT_FOUND_BY_ACCOUNT.getMessage(), "zzz999"));
        assertThatThrownBy(() -> userService.getUserByEmail("ghost@example.com"))
                .hasMessage(String.format(ApiMessages.USER_NOT_FOUND_BY_EMAIL.getMessage(), "ghost@example.com"));
    }

    @Test
    void resetPassword_storesBcryptHashOfNewPassword() {
        assertThat(userService.resetPassword(user, "N3w!Passw0rd")).isTrue();

        verify(userRepository).save(user);
        assertThat(user.getPassword()).isNotEqualTo("N3w!Passw0rd");
        assertThat(passwordEncoder.matches("N3w!Passw0rd", user.getPassword())).isTrue();
    }

    @Test
    void resetPassword_wrapsStorageFailure() {
        when(userRepository.save(user)).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> userService.resetPassword(user, "N3w!Passw0rd"))
                .isInstanceOf(PasswordResetException.class)
                .hasMessage(ApiMessages.PASSWORD_RESET_FAILURE.getMessage());
    }

    @Test
    void generateOtp_returns500WhenOtpEmailFails() {
        when(otpService.generateOTP(ACCOUNT_NUMBER)).thenReturn("123456");
        when(otpService.sendOTPByEmail(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new MailSendException("smtp down")));

        val response = userService.generateOtp(new OtpRequest(ACCOUNT_NUMBER));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody())
                .isEqualTo(String.format(ApiMessages.OTP_SENT_FAILURE.getMessage(), user.getEmail()));
    }

    @Test
    void login_emailsLoginNotificationWithGeolocatedCity() throws Exception {
        val city = new GeolocationResponse.City();
        city.setNames(Map.of("en", "Lisbon"));
        val country = new GeolocationResponse.Country();
        country.setNames(Map.of("en", "Portugal"));
        val geolocation = new GeolocationResponse();
        geolocation.setCity(city);
        geolocation.setCountry(country);
        when(geolocationService.getGeolocation("203.0.113.7")).thenReturn(CompletableFuture.completedFuture(geolocation));
        val request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.7");

        val response = userService.login(new LoginRequest(user.getEmail(), "Old!Passw0rd"), request);

        assertThat(response.getBody()).isEqualTo(String.format(ApiMessages.TOKEN_ISSUED_SUCCESS.getMessage(), "jwt-token"));
        val email = awaitEmail(user.getEmail());
        assertThat(email.getSubject()).isEqualTo(ApiMessages.EMAIL_SUBJECT_LOGIN.getMessage());
        assertThat(EmailServiceImplTests.htmlOf(email)).contains("Lisbon, Portugal").contains("Jane Doe");
    }

    @Test
    void login_reportsUnknownLocationWhenGeolocationFails() throws Exception {
        when(geolocationService.getGeolocation(anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("geo api down")));

        userService.login(new LoginRequest(ACCOUNT_NUMBER, "Old!Passw0rd"), new MockHttpServletRequest());

        assertThat(EmailServiceImplTests.htmlOf(awaitEmail(user.getEmail()))).contains("Unknown");
    }
}
