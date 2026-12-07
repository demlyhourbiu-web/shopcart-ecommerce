package com.example.myproject.twd.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OtpVerificationServiceTest {

    @Test
    void createAndVerifyOtpFlowWorks() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mailSender);

        OtpVerificationService service = new OtpVerificationService(provider);
        ReflectionTestUtils.setField(service, "mailUsername", "shopcart.sender@gmail.com");
        ReflectionTestUtils.setField(service, "mailPassword", "app-password-secret");
        ReflectionTestUtils.setField(service, "mailFrom", "shopcart.sender@gmail.com");
        ReflectionTestUtils.setField(service, "expirationSeconds", 300L);
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 30L);

        OtpVerificationService.PendingGoogleOtp pending = service.createAndSendGoogleOtp(
                "google-sub-123",
                "RealUser@Gmail.com",
                "Real User",
                "login");

        verify(mailSender).send(mimeMessage);
        String subject = mimeMessage.getSubject();
        assertNotNull(subject);
        String otpCode = subject.substring(subject.length() - 6);
        assertTrue(otpCode.matches("\\d{6}"));

        assertEquals(OtpVerificationService.OtpCheckResult.INVALID, service.verifyOtp(pending, "000000"));
        assertEquals(4, pending.getAttemptsLeft());
        assertEquals(OtpVerificationService.OtpCheckResult.VERIFIED, service.verifyOtp(pending, otpCode));

        OtpVerificationService.PendingGoogleOtp expired = new OtpVerificationService.PendingGoogleOtp(
                pending.getGoogleSub(),
                pending.getEmail(),
                pending.getFullName(),
                pending.getSource(),
                pending.getSalt(),
                pending.getOtpHash(),
                Instant.now().minusSeconds(5),
                Instant.now().minusSeconds(60),
                5);
        assertEquals(OtpVerificationService.OtpCheckResult.EXPIRED, service.verifyOtp(expired, otpCode));
    }
}
