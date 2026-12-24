package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.PasswordResetToken;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.PasswordResetTokenRepository;
import com.example.myproject.twd.repository.UserRepository;
import com.example.myproject.twd.service.EmailOtpAuthService.SendOtpStatus;
import com.example.myproject.twd.service.EmailOtpAuthService.VerifyOtpOutcome;
import com.example.myproject.twd.service.EmailOtpAuthService.VerifyOtpStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailOtpAuthServiceTest {

    @Mock
    private PasswordResetTokenRepository tokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserService userService;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private EmailOtpAuthService emailOtpAuthService;

    @Test
    void sendLoginOrRegisterOtpStoresHashedTokenAndSendsEmail() {
        when(tokenRepository.findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(
                "user@example.com", EmailOtpAuthService.PURPOSE_EMAIL_AUTH))
                .thenReturn(Optional.empty());
        when(emailService.isMailConfigured()).thenReturn(true);
        when(emailService.generateOtp()).thenReturn("654321");
        when(emailService.generateSalt()).thenReturn("random-salt");
        when(emailService.hashOtp("random-salt", "654321")).thenReturn("hashed-654321");

        SendOtpStatus status = emailOtpAuthService.sendLoginOrRegisterOtp("User@Example.com", "Test User");

        assertEquals(SendOtpStatus.SENT, status);

        ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(tokenCaptor.capture());
        PasswordResetToken saved = tokenCaptor.getValue();
        assertEquals("user@example.com", saved.getEmail());
        assertEquals(EmailOtpAuthService.PURPOSE_EMAIL_AUTH, saved.getPurpose());
        assertEquals("hashed-654321", saved.getTokenHash());
        assertNotEquals("654321", saved.getTokenHash());
        assertEquals(5, saved.getAttemptsLeft());
        verify(emailService).sendOtpEmail("user@example.com", "Test User", "654321");
    }

    @Test
    void sendLoginOrRegisterOtpEnforcesCooldown() {
        PasswordResetToken recent = new PasswordResetToken();
        recent.setLastSentAt(LocalDateTime.now().minusSeconds(10));
        when(tokenRepository.findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(
                "user@example.com", EmailOtpAuthService.PURPOSE_EMAIL_AUTH))
                .thenReturn(Optional.of(recent));
        when(emailService.getRemainingResendSeconds(recent.getLastSentAt())).thenReturn(45L);

        SendOtpStatus status = emailOtpAuthService.sendLoginOrRegisterOtp("user@example.com", null);

        assertEquals(SendOtpStatus.COOLDOWN, status);
    }

    @Test
    void verifyAndAuthenticateReturnsUserWhenValidAndHandlesWrongAttemptAndExpiry() {
        PasswordResetToken token = new PasswordResetToken();
        token.setEmail("user@example.com");
        token.setPurpose(EmailOtpAuthService.PURPOSE_EMAIL_AUTH);
        token.setSalt("salt");
        token.setTokenHash("hash");
        token.setAttemptsLeft(2);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(5));
        token.setUsed(false);

        when(tokenRepository.findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(
                "user@example.com", EmailOtpAuthService.PURPOSE_EMAIL_AUTH))
                .thenReturn(Optional.of(token));
        when(emailService.matchesOtp("salt", "hash", "000000")).thenReturn(false);

        VerifyOtpOutcome invalid = emailOtpAuthService.verifyAndAuthenticate("user@example.com", "000000", "User");
        assertEquals(VerifyOtpStatus.INVALID, invalid.status());
        assertEquals(1, invalid.attemptsLeft());

        when(emailService.matchesOtp("salt", "hash", "654321")).thenReturn(true);
        User linkedUser = new User("user", "user@example.com", "placeholder");
        linkedUser.setId(77L);
        when(userService.findOrCreateEmailOtpUser("user@example.com", "User")).thenReturn(linkedUser);

        VerifyOtpOutcome verified = emailOtpAuthService.verifyAndAuthenticate("user@example.com", "654321", "User");
        assertEquals(VerifyOtpStatus.VERIFIED, verified.status());
        assertNotNull(verified.user());
        assertEquals(77L, verified.user().getId());
        assertTrue(token.isUsed());

        PasswordResetToken expiredToken = new PasswordResetToken();
        expiredToken.setEmail("expired@example.com");
        expiredToken.setPurpose(EmailOtpAuthService.PURPOSE_EMAIL_AUTH);
        expiredToken.setExpiresAt(LocalDateTime.now().minusSeconds(1));
        expiredToken.setAttemptsLeft(5);
        expiredToken.setUsed(false);
        when(tokenRepository.findFirstByEmailAndPurposeAndUsedFalseOrderByCreatedAtDesc(
                eq("expired@example.com"), eq(EmailOtpAuthService.PURPOSE_EMAIL_AUTH)))
                .thenReturn(Optional.of(expiredToken));

        VerifyOtpOutcome expired = emailOtpAuthService.verifyAndAuthenticate("expired@example.com", "123456", null);
        assertEquals(VerifyOtpStatus.EXPIRED, expired.status());
        assertTrue(expiredToken.isUsed());
    }
}
