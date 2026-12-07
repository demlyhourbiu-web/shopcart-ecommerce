package com.example.myproject.twd.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

/**
 * Generates, emails, and verifies 6-digit one-time passcodes (OTP) for Google sign-in verification.
 */
@Service
public class OtpVerificationService {

    private static final int MAX_ATTEMPTS = 5;

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${spring.mail.password:}")
    private String mailPassword;

    @Value("${app.mail.from:}")
    private String mailFrom;

    @Value("${app.otp.expiration-seconds:300}")
    private long expirationSeconds;

    @Value("${app.otp.resend-cooldown-seconds:30}")
    private long resendCooldownSeconds;

    public OtpVerificationService(ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.mailSenderProvider = mailSenderProvider;
    }

    public boolean isMailConfigured() {
        return mailSenderProvider.getIfAvailable() != null
                && mailUsername != null && !mailUsername.isBlank()
                && mailPassword != null && !mailPassword.isBlank();
    }

    public PendingGoogleOtp createAndSendGoogleOtp(String googleSub, String email, String fullName, String source) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || mailUsername == null || mailUsername.isBlank()
                || mailPassword == null || mailPassword.isBlank()) {
            throw new IllegalStateException(
                    "Email OTP service is not configured yet. Set MAIL_USERNAME and MAIL_PASSWORD (Gmail App Password).");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String otpCode = String.format("%06d", secureRandom.nextInt(1_000_000));
        byte[] saltBytes = new byte[16];
        secureRandom.nextBytes(saltBytes);
        String salt = Base64.getEncoder().encodeToString(saltBytes);
        byte[] otpHash = hashOtp(salt, otpCode);

        sendOtpEmail(mailSender, normalizedEmail, fullName, otpCode);

        Instant now = Instant.now();
        return new PendingGoogleOtp(
                googleSub,
                normalizedEmail,
                fullName,
                source,
                salt,
                otpHash,
                now.plusSeconds(Math.max(60, expirationSeconds)),
                now,
                MAX_ATTEMPTS
        );
    }

    public OtpCheckResult verifyOtp(PendingGoogleOtp pending, String submittedCode) {
        if (pending == null) {
            return OtpCheckResult.MISSING;
        }
        if (Instant.now().isAfter(pending.getExpiresAt())) {
            return OtpCheckResult.EXPIRED;
        }
        if (pending.getAttemptsLeft() <= 0) {
            return OtpCheckResult.LOCKED;
        }
        String normalized = submittedCode != null ? submittedCode.trim() : "";
        if (!normalized.matches("\\d{6}")) {
            pending.decrementAttempts();
            return pending.getAttemptsLeft() <= 0 ? OtpCheckResult.LOCKED : OtpCheckResult.INVALID;
        }

        byte[] candidateHash = hashOtp(pending.getSalt(), normalized);
        if (MessageDigest.isEqual(candidateHash, pending.getOtpHash())) {
            return OtpCheckResult.VERIFIED;
        }

        pending.decrementAttempts();
        return pending.getAttemptsLeft() <= 0 ? OtpCheckResult.LOCKED : OtpCheckResult.INVALID;
    }

    public long getRemainingResendSeconds(PendingGoogleOtp pending) {
        if (pending == null || pending.getLastSentAt() == null) {
            return 0;
        }
        Instant allowedAt = pending.getLastSentAt().plusSeconds(Math.max(0, resendCooldownSeconds));
        long remaining = Duration.between(Instant.now(), allowedAt).getSeconds();
        return Math.max(0, remaining);
    }

    public String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "";
        }
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String domain = email.substring(at);
        if (local.length() <= 2) {
            return local.charAt(0) + "***" + domain;
        }
        return local.substring(0, 2) + "***" + local.charAt(local.length() - 1) + domain;
    }

    private void sendOtpEmail(JavaMailSender mailSender, String recipientEmail, String fullName, String otpCode) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            String senderAddress = (mailFrom != null && !mailFrom.isBlank()) ? mailFrom.trim() : mailUsername.trim();
            helper.setFrom(senderAddress);
            helper.setTo(recipientEmail);
            helper.setSubject("Your Shopcart Verification Code: " + otpCode);

            long minutes = Math.max(1, expirationSeconds / 60);
            String greetingName = (fullName != null && !fullName.isBlank()) ? escapeHtml(fullName.trim()) : "there";
            String html = """
                    <div style="font-family: 'Segoe UI', Arial, sans-serif; max-width: 520px; margin: 0 auto; padding: 28px; border: 1px solid #e2e9e5; border-radius: 16px; background: #ffffff; color: #172b24;">
                        <div style="font-size: 20px; font-weight: 800; color: #07875d; margin-bottom: 16px;">Shopcart</div>
                        <p style="margin: 0 0 12px; font-size: 15px;">Hi %s,</p>
                        <p style="margin: 0 0 20px; font-size: 14px; color: #4b5b54; line-height: 1.6;">
                            Use the one-time verification code below to complete signing in with your Google account:
                        </p>
                        <div style="text-align: center; padding: 18px; margin: 20px 0; border-radius: 12px; background: #f4f7f5; border: 1px dashed #07875d;">
                            <span style="font-size: 32px; font-weight: 800; letter-spacing: 8px; color: #003d29;">%s</span>
                        </div>
                        <p style="margin: 0; font-size: 13px; color: #74817b; line-height: 1.6;">
                            This code expires in %d minutes. If you did not try to sign in to Shopcart, you can ignore this email.
                        </p>
                    </div>
                    """.formatted(greetingName, otpCode, minutes);
            helper.setText(html, true);
            mailSender.send(message);
        } catch (MessagingException | MailException ex) {
            throw new IllegalStateException("Failed to send OTP email to " + recipientEmail + ".", ex);
        }
    }

    private byte[] hashOtp(String salt, String otpCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest((salt + ":" + otpCode).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String escapeHtml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public enum OtpCheckResult {
        VERIFIED, INVALID, EXPIRED, LOCKED, MISSING
    }

    public static final class PendingGoogleOtp implements Serializable {
        private final String googleSub;
        private final String email;
        private final String fullName;
        private final String source;
        private final String salt;
        private final byte[] otpHash;
        private final Instant expiresAt;
        private final Instant lastSentAt;
        private int attemptsLeft;

        public PendingGoogleOtp(
                String googleSub,
                String email,
                String fullName,
                String source,
                String salt,
                byte[] otpHash,
                Instant expiresAt,
                Instant lastSentAt,
                int attemptsLeft) {
            this.googleSub = googleSub;
            this.email = email;
            this.fullName = fullName;
            this.source = source;
            this.salt = salt;
            this.otpHash = otpHash;
            this.expiresAt = expiresAt;
            this.lastSentAt = lastSentAt;
            this.attemptsLeft = attemptsLeft;
        }

        public String getGoogleSub() {
            return googleSub;
        }

        public String getEmail() {
            return email;
        }

        public String getFullName() {
            return fullName;
        }

        public String getSource() {
            return source;
        }

        public String getSalt() {
            return salt;
        }

        public byte[] getOtpHash() {
            return otpHash;
        }

        public Instant getExpiresAt() {
            return expiresAt;
        }

        public Instant getLastSentAt() {
            return lastSentAt;
        }

        public int getAttemptsLeft() {
            return attemptsLeft;
        }

        public void decrementAttempts() {
            if (attemptsLeft > 0) {
                attemptsLeft--;
            }
        }
    }
}
