package com.example.myproject.twd.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.Serializable;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared email delivery and OTP hashing utilities for Google sign-in OTP
 * and password-reset OTP flows.
 */
@Service
public class EmailService {

    private static final String BREVO_EMAIL_URL = "https://api.brevo.com/v3/smtp/email";

    private final RestClient restClient;
    private final JavaMailSender mailSender;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.mail.brevo-api-key:${BREVO_API_KEY:}}")
    private String brevoApiKey;

    @Value("${app.mail.from:${MAIL_FROM:${MAIL_USERNAME:${spring.mail.username:}}}}")
    private String mailFrom;

    @Value("${spring.mail.username:${MAIL_USERNAME:}}")
    private String smtpUsername;

    @Value("${spring.mail.password:${MAIL_PASSWORD:}}")
    private String smtpPassword;

    @Value("${app.mail.sender-name:Shopcart}")
    private String senderName;

    @Value("${app.otp.expiration-seconds:300}")
    private long expirationSeconds;

    @Value("${app.otp.resend-cooldown-seconds:30}")
    private long resendCooldownSeconds;

    public EmailService(RestClient.Builder restClientBuilder) {
        this(restClientBuilder, (JavaMailSender) null);
    }

    @Autowired
    public EmailService(
            RestClient.Builder restClientBuilder,
            ObjectProvider<JavaMailSender> mailSenderProvider) {
        this(restClientBuilder, mailSenderProvider != null ? mailSenderProvider.getIfAvailable() : null);
    }

    public EmailService(RestClient.Builder restClientBuilder, JavaMailSender mailSender) {
        this.restClient = restClientBuilder
                .baseUrl(BREVO_EMAIL_URL)
                .build();
        this.mailSender = mailSender;
    }

    private String resolveFromAddress() {
        if (mailFrom != null && !mailFrom.isBlank()) {
            return mailFrom.trim();
        }
        if (smtpUsername != null && !smtpUsername.isBlank()) {
            return smtpUsername.trim();
        }
        return "";
    }

    public boolean isBrevoConfigured() {
        return brevoApiKey != null && !brevoApiKey.isBlank()
                && !resolveFromAddress().isBlank();
    }

    public boolean isSmtpConfigured() {
        return mailSender != null
                && smtpUsername != null && !smtpUsername.isBlank()
                && smtpPassword != null && !smtpPassword.isBlank();
    }

    public boolean isMailConfigured() {
        return isBrevoConfigured() || isSmtpConfigured();
    }

    public long getResendCooldownSeconds() {
        return Math.max(0, resendCooldownSeconds);
    }

    public long getExpirationSeconds() {
        return Math.max(60, expirationSeconds);
    }

    public long getRemainingResendSeconds(Instant lastSentAt) {
        if (lastSentAt == null) {
            return 0;
        }
        Instant allowedAt = lastSentAt.plusSeconds(getResendCooldownSeconds());
        long remaining = Duration.between(Instant.now(), allowedAt).getSeconds();
        return Math.max(0, remaining);
    }

    public long getRemainingResendSeconds(LocalDateTime lastSentAt) {
        if (lastSentAt == null) {
            return 0;
        }
        LocalDateTime allowedAt = lastSentAt.plusSeconds(getResendCooldownSeconds());
        long remaining = Duration.between(LocalDateTime.now(), allowedAt).getSeconds();
        return Math.max(0, remaining);
    }

    public String generateOtp() {
        return String.format("%06d", secureRandom.nextInt(1_000_000));
    }

    public String generateSalt() {
        byte[] saltBytes = new byte[16];
        secureRandom.nextBytes(saltBytes);
        return Base64.getEncoder().encodeToString(saltBytes);
    }

    public String hashOtp(String salt, String otpCode) {
        return hashToken(salt, otpCode);
    }

    public boolean matchesOtp(String salt, String otpHash, String otpCode) {
        if (salt == null || otpHash == null || otpCode == null) {
            return false;
        }
        String candidateHash = hashToken(salt, otpCode);
        return MessageDigest.isEqual(
                candidateHash.getBytes(StandardCharsets.UTF_8),
                otpHash.getBytes(StandardCharsets.UTF_8));
    }

    public String hashToken(String salt, String token) {
        if (token == null || token.isBlank()) {
            return "";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] digestBytes = digest.digest((salt + ":" + token).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digestBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public void sendOtpEmail(String recipientEmail, String fullName, String otpCode) {
        long minutes = Math.max(1, getExpirationSeconds() / 60);
        String greetingName = (fullName != null && !fullName.isBlank()) ? escapeHtml(fullName.trim()) : "there";
        String recipientName = (fullName != null && !fullName.isBlank()) ? fullName.trim() : recipientEmail;
        String fromAddress = resolveFromAddress();
        String fromName = (senderName != null && !senderName.isBlank()) ? senderName.trim() : "Shopcart";

        String html = """
                <div style="font-family: 'Segoe UI', Arial, sans-serif; max-width: 520px; margin: 0 auto; padding: 28px; border: 1px solid #e2e9e5; border-radius: 16px; background: #ffffff; color: #172b24;">
                    <div style="font-size: 20px; font-weight: 800; color: #07875d; margin-bottom: 16px;">Shopcart</div>
                    <p style="margin: 0 0 12px; font-size: 15px;">Hi %s,</p>
                    <p style="margin: 0 0 20px; font-size: 14px; color: #4b5b54; line-height: 1.6;">
                        Use the one-time verification code below to continue with your Shopcart account:
                    </p>
                    <div style="text-align: center; padding: 18px; margin: 20px 0; border-radius: 12px; background: #f4f7f5; border: 1px dashed #07875d;">
                        <span style="font-size: 32px; font-weight: 800; letter-spacing: 8px; color: #003d29;">%s</span>
                    </div>
                    <p style="margin: 0; font-size: 13px; color: #74817b; line-height: 1.6;">
                        This code expires in %d minutes. If you did not request it, you can ignore this email and
                        make sure your password is safe.
                    </p>
                </div>
                """.formatted(greetingName, otpCode, minutes);

        String subject = "Your Shopcart verification code: " + otpCode;

        if (isBrevoConfigured()) {
            Map<String, Object> payload = Map.of(
                    "sender", Map.of("name", fromName, "email", fromAddress),
                    "to", List.of(Map.of("email", recipientEmail, "name", recipientName)),
                    "subject", subject,
                    "htmlContent", html
            );

            try {
                restClient.post()
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("api-key", brevoApiKey.trim())
                        .header("accept", "application/json")
                        .body(payload)
                        .retrieve()
                        .toBodilessEntity();
                return;
            } catch (RestClientException ex) {
                if (!isSmtpConfigured()) {
                    throw new IllegalStateException("Failed to send OTP email to " + recipientEmail + ".", ex);
                }
            }
        }

        if (isSmtpConfigured()) {
            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
                helper.setFrom(new InternetAddress(fromAddress, fromName, "UTF-8"));
                helper.setTo(recipientEmail);
                helper.setSubject(subject);
                helper.setText(html, true);
                mailSender.send(message);
                return;
            } catch (MailException | MessagingException | UnsupportedEncodingException ex) {
                throw new IllegalStateException("Failed to send OTP email to " + recipientEmail + ".", ex);
            }
        }

        throw new IllegalStateException(
                "Email OTP service is not configured yet. Set Gmail SMTP (spring.mail.username / spring.mail.password) or BREVO_API_KEY.");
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

    private String escapeHtml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}