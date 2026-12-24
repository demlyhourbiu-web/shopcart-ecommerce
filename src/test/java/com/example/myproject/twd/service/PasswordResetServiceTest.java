package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.PasswordResetToken;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.PasswordResetTokenRepository;
import com.example.myproject.twd.repository.UserRepository;
import com.example.myproject.twd.service.PasswordResetService.ResetApplyResult;
import com.example.myproject.twd.service.PasswordResetService.ResetApplyStatus;
import com.example.myproject.twd.service.PasswordResetService.ResetCheckResult;
import com.example.myproject.twd.service.PasswordResetService.ResetCheckStatus;
import com.example.myproject.twd.service.PasswordResetService.ResetRequestResult;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {

    private PasswordResetTokenRepository tokenRepository;
    private UserRepository userRepository;
    private EmailService emailService;
    private JavaMailSender mailSender;
    private PasswordResetService service;
    private AtomicReference<PasswordResetToken> activeOtpHolder;
    private AtomicReference<PasswordResetToken> activeResetHolder;
    private MimeMessage mimeMessage;

    @BeforeEach
    void setUp() {
        tokenRepository = mock(PasswordResetTokenRepository.class);
        userRepository = mock(UserRepository.class);
        mailSender = mock(JavaMailSender.class);
        mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        emailService = new EmailService(RestClient.builder(), mailSender);
        ReflectionTestUtils.setField(emailService, "smtpUsername", "shopcart.owner@gmail.com");
        ReflectionTestUtils.setField(emailService, "smtpPassword", "abcd efgh ijkl mnop");
        ReflectionTestUtils.setField(emailService, "senderName", "Shopcart");
        ReflectionTestUtils.setField(emailService, "expirationSeconds", 300L);
        ReflectionTestUtils.setField(emailService, "resendCooldownSeconds", 30L);

        service = new PasswordResetService(tokenRepository, userRepository, emailService);
        ReflectionTestUtils.setField(service, "otpExpirationSeconds", 300L);
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 30L);

        activeOtpHolder = new AtomicReference<>();
        activeResetHolder = new AtomicReference<>();

        when(tokenRepository.save(any(PasswordResetToken.class))).thenAnswer(inv -> {
            PasswordResetToken t = inv.getArgument(0);
            if ("OTP".equals(t.getPurpose()) && !t.isUsed()) {
                activeOtpHolder.set(t);
            } else if ("RESET".equals(t.getPurpose()) && !t.isUsed()) {
                activeResetHolder.set(t);
            }
            return t;
        });

        when(tokenRepository.findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(anyString(), eq("OTP")))
                .thenAnswer(inv -> {
                    PasswordResetToken t = activeOtpHolder.get();
                    if (t != null && !t.isUsed() && inv.getArgument(0).equals(t.getEmail())) {
                        return Optional.of(t);
                    }
                    return Optional.empty();
                });

        when(tokenRepository.findByResetTokenHashAndPurposeAndUsedFalse(anyString(), eq("RESET")))
                .thenAnswer(inv -> {
                    PasswordResetToken t = activeResetHolder.get();
                    if (t != null && !t.isUsed() && inv.getArgument(0).equals(t.getResetTokenHash())) {
                        return Optional.of(t);
                    }
                    return Optional.empty();
                });

        doAnswer(inv -> {
            if (activeOtpHolder.get() != null) activeOtpHolder.get().setUsed(true);
            if (activeResetHolder.get() != null) activeResetHolder.get().setUsed(true);
            return null;
        }).when(tokenRepository).markAllUsed(anyString());
    }

    @Test
    void fullOtpToResetPasswordFlowUpdatesBcryptHashAndInvalidatesTokens() throws Exception {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        User user = new User("alice", "alice@example.com", encoder.encode("OldPass123"));
        user.setFullName("Alice");
        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Request OTP via Spring Mail
        ResetRequestResult reqResult = service.requestOtp("Alice@Example.com");
        assertEquals(ResetRequestResult.SENT, reqResult);
        verify(mailSender).send(mimeMessage);

        // Cooldown prevents immediate second request
        assertEquals(ResetRequestResult.COOLDOWN, service.requestOtp("alice@example.com"));

        // Extract OTP from email content
        Matcher m = Pattern.compile("\\b(\\d{6})\\b").matcher(String.valueOf(mimeMessage.getContent()));
        assertTrue(m.find());
        String otpCode = m.group(1);

        // Wrong OTP decrements attempts
        assertEquals(ResetCheckStatus.INVALID, service.verifyOtp("alice@example.com", "000000").status());
        assertEquals(4, activeOtpHolder.get().getAttemptsLeft());

        // Correct OTP creates a one-time PURPOSE_RESET record
        ResetCheckResult check = service.verifyOtp("alice@example.com", otpCode);
        assertEquals(ResetCheckStatus.VERIFIED, check.status());
        assertNotNull(check.resetToken());
        assertNotNull(check.resetSalt());
        assertNotNull(activeResetHolder.get());
        assertFalse(activeResetHolder.get().isUsed());

        // Reusing old password is rejected
        ResetApplyResult samePass = service.applyReset(check.resetToken(), check.resetSalt(), "OldPass123");
        assertEquals(ResetApplyStatus.SAME_PASSWORD, samePass.status());

        // Weak password is rejected
        ResetApplyResult weakPass = service.applyReset(check.resetToken(), check.resetSalt(), "onlyletters");
        assertEquals(ResetApplyStatus.INVALID, weakPass.status());

        // Valid new password updates BCrypt hash and marks reset token used
        ResetApplyResult applied = service.applyReset(check.resetToken(), check.resetSalt(), "NewPass123");
        assertEquals(ResetApplyStatus.SUCCESS, applied.status());
        assertTrue(encoder.matches("NewPass123", user.getPassword()));
        assertEquals(Boolean.TRUE, user.getEmailVerified());
        assertTrue(activeResetHolder.get().isUsed());

        // Token replay fails
        assertEquals(ResetApplyStatus.INVALID,
                service.applyReset(check.resetToken(), check.resetSalt(), "AnotherPass123").status());
    }

    @Test
    void googleOnlyAndUnknownAccountsHandledSafely() {
        User googleUser = new User("guser", "guser@gmail.com", "");
        googleUser.setAuthProvider("GOOGLE");
        googleUser.setHasPassword(false);
        when(userRepository.findByEmailIgnoreCase("guser@gmail.com")).thenReturn(Optional.of(googleUser));
        when(userRepository.findByEmailIgnoreCase("nobody@example.com")).thenReturn(Optional.empty());

        assertEquals(ResetRequestResult.GOOGLE_ONLY, service.requestOtp("guser@gmail.com"));
        assertEquals(ResetRequestResult.NEUTRAL, service.requestOtp("nobody@example.com"));
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void lockOutAfterFiveIncorrectOtpAttemptsAndRejectExpiredOtp() {
        User user = new User("bob", "bob@example.com", new BCryptPasswordEncoder().encode("Secret123"));
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(user));

        assertEquals(ResetRequestResult.SENT, service.requestOtp("bob@example.com"));
        for (int i = 0; i < 4; i++) {
            assertEquals(ResetCheckStatus.INVALID, service.verifyOtp("bob@example.com", "999999").status());
        }
        assertEquals(ResetCheckStatus.LOCKED, service.verifyOtp("bob@example.com", "999999").status());
        assertTrue(activeOtpHolder.get().isUsed());

        // Expired token returns EXPIRED
        PasswordResetToken expired = new PasswordResetToken();
        expired.setEmail("bob@example.com");
        expired.setPurpose("OTP");
        expired.setSalt("salt");
        expired.setTokenHash("hash");
        expired.setAttemptsLeft(5);
        expired.setCreatedAt(LocalDateTime.now().minusMinutes(10));
        expired.setLastSentAt(LocalDateTime.now().minusMinutes(10));
        expired.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        expired.setUsed(false);
        activeOtpHolder.set(expired);
        assertEquals(ResetCheckStatus.EXPIRED, service.verifyOtp("bob@example.com", "123456").status());
    }
}
