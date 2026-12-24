package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.PasswordResetToken;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.PasswordResetTokenRepository;
import com.example.myproject.twd.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

/**
 * Handles the "forgot password" flow: OTP delivery/verification plus
 * one-time reset-token based password replacement.
 */
@Service
public class PasswordResetService {

    private static final String PURPOSE_OTP = "OTP";
    private static final String PURPOSE_RESET = "RESET";
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final int RESET_TOKEN_TTL_MINUTES = 15;

    private final PasswordResetTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.otp.expiration-seconds:300}")
    private long otpExpirationSeconds;

    @Value("${app.otp.resend-cooldown-seconds:30}")
    private long resendCooldownSeconds;

    public PasswordResetService(
            PasswordResetTokenRepository tokenRepository,
            UserRepository userRepository,
            EmailService emailService) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
    }

    public boolean isMailConfigured() {
        return emailService.isMailConfigured();
    }

    public long getResendCooldownSeconds() {
        return emailService.getResendCooldownSeconds();
    }

    public static String normalizeEmailForView(String email) {
        return normalizeEmail(email);
    }

    public String maskEmailForView(String email) {
        return emailService.maskEmail(normalizeEmail(email));
    }

    /**
     * Starts (or restarts) the reset flow for an email. Returns a neutral result so the
     * controller can never leak whether the account exists.
     */
    @Transactional
    public ResetRequestResult requestOtp(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        Optional<User> maybeUser = userRepository.findByEmailIgnoreCase(email);
        if (maybeUser.isEmpty()) {
            return ResetRequestResult.NEUTRAL;
        }
        User user = maybeUser.get();
        if (isGoogleOnly(user)) {
            return ResetRequestResult.GOOGLE_ONLY;
        }

        Optional<PasswordResetToken> existing = tokenRepository
                .findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(email, PURPOSE_OTP);
        if (existing.isPresent()) {
            long cooldown = emailService.getRemainingResendSeconds(existing.get().getLastSentAt());
            if (cooldown > 0) {
                return ResetRequestResult.COOLDOWN;
            }
        }

        if (!emailService.isMailConfigured()) {
            return ResetRequestResult.MAIL_UNAVAILABLE;
        }

        try {
            sendOtp(user);
            return ResetRequestResult.SENT;
        } catch (IllegalStateException ex) {
            return ResetRequestResult.MAIL_UNAVAILABLE;
        }
    }

    public long getRemainingCooldownSeconds(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        if (email.isEmpty()) {
            return 0;
        }
        return tokenRepository.findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(email, PURPOSE_OTP)
                .map(t -> emailService.getRemainingResendSeconds(t.getLastSentAt()))
                .orElse(0L);
    }

    /**
     * Verifies the OTP and, on success, returns the raw reset token (once) together with its salt.
     * The raw token is never persisted.
     */
    @Transactional
    public ResetCheckResult verifyOtp(String rawEmail, String rawOtp) {
        String email = normalizeEmail(rawEmail);
        String otp = rawOtp == null ? "" : rawOtp.trim();

        if (email.isEmpty() || !otp.matches("\\d{6}")) {
            return ResetCheckResult.of(ResetCheckStatus.INVALID);
        }

        PasswordResetToken token = tokenRepository
                .findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(email, PURPOSE_OTP)
                .orElse(null);
        if (token == null || token.isUsed()) {
            return ResetCheckResult.of(ResetCheckStatus.INVALID);
        }
        if (token.getExpiresAt().isBefore(LocalDateTime.now())) {
            return ResetCheckResult.of(ResetCheckStatus.EXPIRED);
        }
        if (token.getAttemptsLeft() <= 0) {
            token.setUsed(true);
            tokenRepository.save(token);
            return ResetCheckResult.of(ResetCheckStatus.LOCKED);
        }

        if (!emailService.matchesOtp(token.getSalt(), token.getTokenHash(), otp)) {
            token.setAttemptsLeft(token.getAttemptsLeft() - 1);
            if (token.getAttemptsLeft() <= 0) {
                token.setUsed(true);
            }
            tokenRepository.save(token);
            return token.getAttemptsLeft() <= 0
                    ? ResetCheckResult.of(ResetCheckStatus.LOCKED)
                    : ResetCheckResult.of(ResetCheckStatus.INVALID);
        }

        String resetToken = generateResetToken();
        String resetSalt = emailService.generateSalt();
        String resetHash = emailService.hashToken(resetSalt, resetToken);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime resetExpiry = now.plusMinutes(RESET_TOKEN_TTL_MINUTES);

        token.setUsed(true);
        tokenRepository.save(token);
        tokenRepository.markAllUsed(email);

        PasswordResetToken resetRecord = new PasswordResetToken();
        resetRecord.setEmail(email);
        resetRecord.setPurpose(PURPOSE_RESET);
        resetRecord.setSalt(resetSalt);
        resetRecord.setTokenHash(resetHash);
        resetRecord.setResetTokenHash(resetHash);
        resetRecord.setCreatedAt(now);
        resetRecord.setLastSentAt(now);
        resetRecord.setExpiresAt(resetExpiry);
        resetRecord.setResetExpiresAt(resetExpiry);
        resetRecord.setAttemptsLeft(0);
        resetRecord.setUsed(false);
        tokenRepository.save(resetRecord);

        return new ResetCheckResult(ResetCheckStatus.VERIFIED, resetToken, resetSalt);
    }

    @Transactional
    public ResetApplyResult applyReset(String rawResetToken, String resetSalt, String newPassword) {
        if (rawResetToken == null || rawResetToken.isBlank()
                || resetSalt == null || resetSalt.isBlank()) {
            return new ResetApplyResult(ResetApplyStatus.INVALID, "Invalid or expired reset link. Please request a new code.");
        }

        String hash = emailService.hashToken(resetSalt, rawResetToken);
        PasswordResetToken token = tokenRepository
                .findByResetTokenHashAndPurposeAndUsedFalse(hash, PURPOSE_RESET)
                .orElse(null);
        if (token == null || token.isUsed()
                || token.getResetExpiresAt() == null
                || token.getResetExpiresAt().isBefore(LocalDateTime.now())) {
            return new ResetApplyResult(ResetApplyStatus.INVALID, "Invalid or expired reset link. Please request a new code.");
        }

        String validation = validatePasswordPolicy(newPassword);
        if (validation != null) {
            return new ResetApplyResult(ResetApplyStatus.INVALID, validation);
        }

        User user = userRepository.findByEmailIgnoreCase(token.getEmail()).orElse(null);
        if (user == null || isGoogleOnly(user)) {
            return new ResetApplyResult(ResetApplyStatus.INVALID, "Invalid or expired reset link. Please request a new code.");
        }
        if (user.getPassword() != null && !user.getPassword().isBlank()
                && passwordEncoder.matches(newPassword, user.getPassword())) {
            return new ResetApplyResult(ResetApplyStatus.SAME_PASSWORD,
                    "New password must be different from the current password.");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        user.setHasPassword(true);
        user.setEmailVerified(true);
        tokenRepository.markAllUsed(user.getEmail());
        userRepository.save(user);

        return new ResetApplyResult(ResetApplyStatus.SUCCESS, "Password updated. You can now sign in.");
    }

    private boolean isGoogleOnly(User user) {
        return "GOOGLE".equalsIgnoreCase(user.getAuthProvider()) && !user.isHasPassword();
    }

    private void sendOtp(User user) {
        String email = user.getEmail().trim().toLowerCase(Locale.ROOT);
        String otpCode = emailService.generateOtp();
        String salt = emailService.generateSalt();
        LocalDateTime now = LocalDateTime.now();

        tokenRepository.markAllUsed(email);

        PasswordResetToken token = new PasswordResetToken();
        token.setEmail(email);
        token.setPurpose(PURPOSE_OTP);
        token.setSalt(salt);
        token.setTokenHash(emailService.hashOtp(salt, otpCode));
        token.setCreatedAt(now);
        token.setLastSentAt(now);
        token.setExpiresAt(now.plusSeconds(Math.max(60, otpExpirationSeconds)));
        token.setAttemptsLeft(MAX_OTP_ATTEMPTS);
        token.setUsed(false);
        tokenRepository.save(token);

        emailService.sendOtpEmail(email, user.getFullName(), otpCode);
    }

    private String generateResetToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String validatePasswordPolicy(String newPassword) {
        if (newPassword == null || newPassword.length() < 8) {
            return "Password must be at least 8 characters.";
        }
        if (newPassword.length() > 72) {
            return "Password must be at most 72 characters.";
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (char c : newPassword.toCharArray()) {
            if (Character.isLetter(c)) {
                hasLetter = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            }
        }
        if (!hasLetter || !hasDigit) {
            return "Password must contain at least one letter and one digit.";
        }
        return null;
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public enum ResetRequestResult {
        SENT,
        NEUTRAL,
        COOLDOWN,
        GOOGLE_ONLY,
        MAIL_UNAVAILABLE
    }

    public enum ResetCheckStatus {
        VERIFIED,
        INVALID,
        EXPIRED,
        LOCKED
    }

    public record ResetCheckResult(ResetCheckStatus status, String resetToken, String resetSalt) {
        public static ResetCheckResult of(ResetCheckStatus status) {
            return new ResetCheckResult(status, null, null);
        }
    }

    public enum ResetApplyStatus {
        SUCCESS,
        INVALID,
        SAME_PASSWORD
    }

    public record ResetApplyResult(ResetApplyStatus status, String message) {
    }
}