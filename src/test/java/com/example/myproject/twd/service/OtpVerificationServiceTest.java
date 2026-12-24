package com.example.myproject.twd.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class OtpVerificationServiceTest {

    @Test
    void createAndVerifyOtpFlowWorks() throws IOException {
        AtomicReference<String> capturedBody = new AtomicReference<>("");

        ClientHttpRequestFactory requestFactory = new ClientHttpRequestFactory() {
            @Override
            public ClientHttpRequest createRequest(URI uri, HttpMethod httpMethod) {
                return new MockClientHttpRequest(httpMethod, uri) {
                    @Override
                    protected ClientHttpResponse executeInternal() throws IOException {
                        capturedBody.set(getBodyAsString(StandardCharsets.UTF_8));
                        return new MockClientHttpResponse(new byte[0], HttpStatus.CREATED);
                    }
                };
            }
        };

        RestClient.Builder restClientBuilder = RestClient.builder().requestFactory(requestFactory);

        OtpVerificationService service = new OtpVerificationService(restClientBuilder);
        ReflectionTestUtils.setField(service, "brevoApiKey", "xkeysib-test-secret");
        ReflectionTestUtils.setField(service, "mailFrom", "shopcart.sender@gmail.com");
        ReflectionTestUtils.setField(service, "senderName", "Shopcart");
        ReflectionTestUtils.setField(service, "expirationSeconds", 300L);
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 30L);

        OtpVerificationService.PendingGoogleOtp pending = service.createAndSendGoogleOtp(
                "google-sub-123",
                "RealUser@Gmail.com",
                "Real User",
                "login");

        assertNotNull(pending);
        String payload = capturedBody.get();
        assertNotNull(payload);
        assertFalse(payload.isBlank());

        String otpCode = extractSixDigitOtp(payload);
        assertNotNull(otpCode);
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

    @Test
    void createAndVerifyOtpFlowWorksWithGmailSmtpFallback() throws Exception {
        jakarta.mail.Session mailSession = jakarta.mail.Session.getInstance(new java.util.Properties());
        jakarta.mail.internet.MimeMessage mimeMessage = new jakarta.mail.internet.MimeMessage(mailSession);
        org.springframework.mail.javamail.JavaMailSender mailSender =
                org.mockito.Mockito.mock(org.springframework.mail.javamail.JavaMailSender.class);
        org.mockito.Mockito.when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        OtpVerificationService service = new OtpVerificationService(RestClient.builder(), mailSender);
        ReflectionTestUtils.setField(service, "smtpUsername", "owner@gmail.com");
        ReflectionTestUtils.setField(service, "smtpPassword", "abcd efgh ijkl mnop");
        ReflectionTestUtils.setField(service, "senderName", "Shopcart");
        ReflectionTestUtils.setField(service, "expirationSeconds", 300L);
        ReflectionTestUtils.setField(service, "resendCooldownSeconds", 30L);

        assertTrue(service.isSmtpConfigured());
        assertTrue(service.isMailConfigured());

        OtpVerificationService.PendingGoogleOtp pending = service.createAndSendGoogleOtp(
                "google-sub-456",
                "buyer@gmail.com",
                "Buyer Two",
                "register");

        assertNotNull(pending);
        org.mockito.Mockito.verify(mailSender).send(mimeMessage);
        String html = String.valueOf(mimeMessage.getContent());
        String otpCode = extractSixDigitOtp(html);
        assertNotNull(otpCode);
        assertEquals(OtpVerificationService.OtpCheckResult.VERIFIED, service.verifyOtp(pending, otpCode));
    }

    private String extractSixDigitOtp(String text) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\b(\\d{6})\\b").matcher(text);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }
}