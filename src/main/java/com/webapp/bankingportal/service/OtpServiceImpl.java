package com.webapp.bankingportal.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import com.webapp.bankingportal.entity.OtpInfo;
import com.webapp.bankingportal.exception.AccountDoesNotExistException;
import com.webapp.bankingportal.exception.InvalidOtpException;
import com.webapp.bankingportal.exception.OtpRetryLimitExceededException;
import com.webapp.bankingportal.repository.OtpInfoRepository;
import com.webapp.bankingportal.util.ValidationUtil;
import com.webapp.bankingportal.util.ApiMessages;

import lombok.RequiredArgsConstructor;
import lombok.val;

@Service
@RequiredArgsConstructor
public class OtpServiceImpl implements OtpService {

    public static final int OTP_ATTEMPTS_LIMIT = 3;
    public static final int OTP_EXPIRY_MINUTES = 5;
    public static final int OTP_RESET_WAITING_TIME_MINUTES = 10;
    public static final int OTP_RETRY_LIMIT_WINDOW_MINUTES = 15;
    public static final int OTP_MAX_VERIFICATION_ATTEMPTS = 5;
    public static final int OTP_MAX_FAILED_VERIFICATIONS_PER_CLIENT = 10;
    public static final int OTP_CLIENT_LOCKOUT_MINUTES = 15;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Cache<String, Integer> failedVerificationsByClient = Caffeine.newBuilder()
            .expireAfterWrite(OTP_CLIENT_LOCKOUT_MINUTES, TimeUnit.MINUTES)
            .maximumSize(100_000)
            .build();

    private final CacheManager cacheManager;
    private final EmailService emailService;
    private final OtpInfoRepository otpInfoRepository;
    private final ValidationUtil validationUtil;

    private LocalDateTime otpLimitReachedTime = null;

    @Override
    public String generateOTP(String accountNumber) {
        if (!validationUtil.doesAccountExist(accountNumber)) {
            throw new AccountDoesNotExistException(ApiMessages.ACCOUNT_NOT_FOUND.getMessage());
        }

        val existingOtpInfo = otpInfoRepository.findByAccountNumber(accountNumber);
        if (existingOtpInfo == null) {
            incrementOtpAttempts(accountNumber);
            return generateNewOTP(accountNumber);
        }

        validateOtpWithinRetryLimit(existingOtpInfo);

        if (isOtpExpired(existingOtpInfo)) {
            return generateNewOTP(accountNumber);
        }

        // Existing OTP was already used or locked after too many verification attempts
        if (existingOtpInfo.getOtp() == null
                || existingOtpInfo.getVerificationAttempts() >= OTP_MAX_VERIFICATION_ATTEMPTS) {
            val otp = String.valueOf(100_000 + SECURE_RANDOM.nextInt(900_000));
            existingOtpInfo.setOtp(otp);
            existingOtpInfo.setVerificationAttempts(0);
            existingOtpInfo.setGeneratedAt(LocalDateTime.now());
            otpInfoRepository.save(existingOtpInfo);
            incrementOtpAttempts(accountNumber);
            return otp;
        }

        // Existing OTP is not expired
        existingOtpInfo.setGeneratedAt(LocalDateTime.now());
        incrementOtpAttempts(accountNumber);

        return existingOtpInfo.getOtp();
    }

    private void validateOtpWithinRetryLimit(OtpInfo otpInfo) {
        if (!isOtpRetryLimitExceeded(otpInfo)) {
            return;
        }

        val now = LocalDateTime.now();

        if (otpLimitReachedTime == null) {
            otpLimitReachedTime = now;
        }

        val waitingMinutes = OTP_RESET_WAITING_TIME_MINUTES - otpLimitReachedTime.until(now, ChronoUnit.MINUTES);

        throw new OtpRetryLimitExceededException(
                String.format(ApiMessages.OTP_GENERATION_LIMIT_EXCEEDED.getMessage(), waitingMinutes));
    }

    private boolean isOtpRetryLimitExceeded(OtpInfo otpInfo) {
        val attempts = getOtpAttempts(otpInfo.getAccountNumber());
        if (attempts < OTP_ATTEMPTS_LIMIT) {
            return false;
        }

        if (isOtpResetWaitingTimeExceeded()) {
            resetOtpAttempts(otpInfo.getAccountNumber());
            return false;
        }

        val now = LocalDateTime.now();

        return otpInfo.getGeneratedAt().isAfter(now.minusMinutes(OTP_RETRY_LIMIT_WINDOW_MINUTES));
    }

    private boolean isOtpResetWaitingTimeExceeded() {
        val now = LocalDateTime.now();
        return otpLimitReachedTime != null
                && otpLimitReachedTime.isBefore(now.minusMinutes(OTP_RESET_WAITING_TIME_MINUTES));
    }

    private void incrementOtpAttempts(String accountNumber) {
        if (!validationUtil.doesAccountExist(accountNumber)) {
            throw new AccountDoesNotExistException(ApiMessages.ACCOUNT_NOT_FOUND.getMessage());
        }

        val cache = cacheManager.getCache("otpAttempts");
        if (cache != null) {
            cache.put(accountNumber, getOtpAttempts(accountNumber) + 1);
        }
    }

    private void resetOtpAttempts(String accountNumber) {
        otpLimitReachedTime = null;
        val cache = cacheManager.getCache("otpAttempts");
        if (cache != null) {
            cache.put(accountNumber, 0);
        }
    }

    private int getOtpAttempts(String accountNumber) {
        var otpAttempts = 0;
        val cache = cacheManager.getCache("otpAttempts");
        if (cache == null) {
            return otpAttempts;
        }

        val value = cache.get(accountNumber, Integer.class);
        if (value != null) {
            otpAttempts = value;
        }

        return otpAttempts;
    }

    private String generateNewOTP(String accountNumber) {
        val otp = String.valueOf(100_000 + SECURE_RANDOM.nextInt(900_000));

        otpInfoRepository.save(new OtpInfo(accountNumber, otp, LocalDateTime.now()));

        return otp;
    }

    @Override
    public CompletableFuture<Void> sendOTPByEmail(String email, String name, String accountNumber, String otp) {
        val emailText = emailService.getOtpLoginEmailTemplate(name, "xxx" + accountNumber.substring(3), otp);
        return emailService.sendEmail(email, ApiMessages.EMAIL_SUBJECT_OTP.getMessage(), emailText);
    }

    @Override
    @Transactional(noRollbackFor = InvalidOtpException.class)
    public boolean validateOTP(String accountNumber, String otp) {
        val clientAddress = getClientAddress();
        val clientFailures = clientAddress == null ? null : failedVerificationsByClient.getIfPresent(clientAddress);
        if (clientFailures != null && clientFailures >= OTP_MAX_FAILED_VERIFICATIONS_PER_CLIENT) {
            throw new OtpRetryLimitExceededException(String.format(
                    ApiMessages.OTP_VERIFICATION_LIMIT_EXCEEDED.getMessage(), OTP_CLIENT_LOCKOUT_MINUTES));
        }

        val otpInfo = otpInfoRepository.findByAccountNumber(accountNumber);
        if (otpInfo == null || otpInfo.getOtp() == null) {
            throw rejectVerification(clientAddress);
        }

        // Leave expired rows for generateOTP to replace so its generation limit still applies
        if (otpInfo.getGeneratedAt().isBefore(LocalDateTime.now().minusMinutes(OTP_EXPIRY_MINUTES))) {
            return false;
        }

        // Reserve the attempt atomically so concurrent guesses cannot exceed the limit
        val storedOtp = otpInfo.getOtp();
        if (otpInfoRepository.reserveVerificationAttempt(otpInfo.getId(), storedOtp,
                OTP_MAX_VERIFICATION_ATTEMPTS) == 0) {
            throw rejectVerification(clientAddress);
        }

        val matches = MessageDigest.isEqual(
                storedOtp.getBytes(StandardCharsets.UTF_8), otp.getBytes(StandardCharsets.UTF_8));
        if (!matches || otpInfoRepository.consumeOtp(otpInfo.getId(), storedOtp) == 0) {
            throw rejectVerification(clientAddress);
        }

        return true;
    }

    private InvalidOtpException rejectVerification(String clientAddress) {
        if (clientAddress != null) {
            failedVerificationsByClient.asMap().merge(clientAddress, 1, Integer::sum);
        }

        return new InvalidOtpException(ApiMessages.OTP_INVALID_ERROR.getMessage());
    }

    private String getClientAddress() {
        val attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return servletAttributes.getRequest().getRemoteAddr();
        }

        return null;
    }

    private boolean isOtpExpired(OtpInfo otpInfo) {
        val now = LocalDateTime.now();
        val generatedAt = otpInfo.getGeneratedAt();
        val expired = generatedAt.isBefore(now.minusMinutes(OTP_EXPIRY_MINUTES));
        if (expired) {
            otpInfoRepository.delete(otpInfo);
        }

        return expired;
    }

}
