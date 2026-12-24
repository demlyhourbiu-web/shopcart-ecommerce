package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.PasswordResetToken;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.PasswordResetTokenRepository;
import com.example.myproject.twd.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

/**
 * Form B passwordless Email OTP login and registration service.
 * Stores salted SHA-256 OTP hashes in {@link PasswordResetToken} with expiration,
 * 5-attempt limit, and resend cooldown, and links verified emails without creating duplicates.
 */
@Service
public class EmailOtpAuthService {

    static final String PURPOSE_EMAIL_AUTH = "EMAIL_AUTH_OTP";
    private static final int MAX_OTP_ATTEMPTS = 5;

    private final PasswordResetTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final EmailService emailService;

    @Value("${app.otp.expiration-seconds:300}")
    private long otpExpirationSeconds;

    public EmailOtpAuthService(
            PasswordResetTokenRepository tokenRepository,
            UserRepository userRepository,
            UserService userService,
            EmailService emailService) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.userService = userService;
        this.emailService = emailService;
    }

    public boolean isMailConfigured() {
        return emailService.isMailConfigured();
    }

    public String normalizeEmail(String rawEmail) {
        return rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    public String maskEmail(String rawEmail) {
        return emailService.maskEmail(normalizeEmail(rawEmail));
    }

    public long getRemainingCooldownSeconds(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        if (email.isEmpty()) {
            return 0;
        }
        return tokenRepository.findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(email, PURPOSE_EMAIL_AUTH)
                .map(t -> emailService.getRemainingResendSeconds(t.getLastSentAt()))
                .orElse(0L);
    }

    @Transactional
    public SendOtpStatus sendLoginOrRegisterOtp(String rawEmail, String fullName) {
        String email = normalizeEmail(rawEmail);
        if (email.isEmpty() || !email.contains("@")) {
            return SendOtpStatus.INVALID_EMAIL;
        }

        Optional<PasswordResetToken> existing = tokenRepository
                .findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(email, PURPOSE_EMAIL_AUTH);
        if (existing.isPresent()) {
            long cooldown = emailService.getRemainingResendSeconds(existing.get().getLastSentAt());
            if (cooldown > 0) {
                return SendOtpStatus.COOLDOWN;
            }
        }

        if (!emailService.isMailConfigured()) {
            return SendOtpStatus.MAIL_UNAVAILABLE;
        }

        String greetingName = resolveGreetingName(email, fullName);
        String otpCode = emailService.generateOtp();
        String salt = emailService.generateSalt();
        LocalDateTime now = LocalDateTime.now();

        tokenRepository.markAllUsed(email);

        PasswordResetToken record = new PasswordResetToken();
        record.setEmail(email);
        record.setPurpose(PURPOSE_EMAIL_AUTH);
        record.setSalt(salt);
        record.setTokenHash(emailService.hashOtp(salt, otpCode));
        record.setCreatedAt(now);
        record.setLastSentAt(now);
        record.setExpiresAt(now.plusSeconds(Math.max(60, otpExpirationSeconds)));
        record.setAttemptsLeft(MAX_OTP_ATTEMPTS);
        record.setUsed(false);
        tokenRepository.save(record);

        try {
            emailService.sendOtpEmail(email, greetingName, otpCode);
            return SendOtpStatus.SENT;
        } catch (IllegalStateException ex) {
            throw ex;
        }
    }

    @Transactional
    public VerifyOtpOutcome verifyAndAuthenticate(String rawEmail, String rawOtp, String fullName) {
        String email = normalizeEmail(rawEmail);
        String otp = rawOtp == null ? "" : rawOtp.trim();

        if (email.isEmpty() || !otp.matches("\\d{6}")) {
            return VerifyOtpOutcome.invalid(0);
        }

        PasswordResetToken token = tokenRepository
                .findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(email, PURPOSE_EMAIL_AUTH)
                .orElse(null);
        if (token == null || token.isUsed()) {
            return VerifyOtpOutcome.invalid(0);
        }
        if (token.getExpiresAt().isBefore(LocalDateTime.now())) {
            token.setUsed(true);
            tokenRepository.save(token);
            return VerifyOtpOutcome.expired();
        }
        if (token.getAttemptsLeft() <= 0) {
            token.setUsed(true);
            tokenRepository.save(token);
            return VerifyOtpOutcome.locked();
        }

        if (!emailService.matchesOtp(token.getSalt(), token.getTokenHash(), otp)) {
            int remaining = Math.max(0, token.getAttemptsLeft() - 1);
            token.setAttemptsLeft(remaining);
            if (remaining <= 0) {
                token.setUsed(true);
            }
            tokenRepository.save(token);
            return remaining <= 0 ? VerifyOtpOutcome.locked() : VerifyOtpOutcome.invalid(remaining);
        }

        token.setUsed(true);
        tokenRepository.save(token);
        tokenRepository.markAllUsed(email);

        User authenticatedUser = userService.findOrCreateEmailOtpUser(email, fullName);
        return VerifyOtpOutcome.verified(authenticatedUser);
    }

    private String resolveGreetingName(String email, String providedName) {
        if (providedName != null && !providedName.isBlank()) {
            return providedName.trim();
        }
        return userRepository.findByEmailIgnoreCase(email)
                .map(u -> (u.getFullName() != null && !u.getFullName().isBlank()) ? u.getFullName() : u.getUsername())
                .orElse("");
    }

    public enum SendOtpStatus {
        SENT,
        COOLDOWN,
        INVALID_EMAIL,
        MAIL_UNAVAILABLE
    }

    public enum VerifyOtpStatus {
        VERIFIED,
        INVALID,
        EXPIRED,
        LOCKED
    }

    public record VerifyOtpOutcome(VerifyOtpStatus status, User user, int attemptsLeft) {
        public static VerifyOtpOutcome verified(User user) {
            return new VerifyOtpOutcome(VerifyOtpStatus.VERIFIED, user, 0);
        }

        public static VerifyOtpOutcome invalid(int attemptsLeft) {
            return new VerifyOtpOutcome(VerifyOtpStatus.INVALID, null, attemptsLeft);
        }

        public static VerifyOtpOutcome expired() {
            return new VerifyOtpOutcome(VerifyOtpStatus.EXPIRED, null, 0);
        }

        public static VerifyOtpOutcome locked() {
            return new VerifyOtpOutcome(VerifyOtpStatus.LOCKED, null, 0);
        }
    }
}
