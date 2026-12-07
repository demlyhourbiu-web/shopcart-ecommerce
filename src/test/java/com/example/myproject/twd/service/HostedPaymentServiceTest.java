package com.example.myproject.twd.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HostedPaymentServiceTest {

    @Test
    void acceptsValidStripeWebhookSignatureAndRejectsInvalidSignature() throws Exception {
        String secret = "whsec_test_secret";
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String payload = """
                {"type":"checkout.session.completed","data":{"object":{"id":"cs_test_123","metadata":{"order_id":"42"}}}}
                """;
        HostedPaymentService service = new HostedPaymentService(new ObjectMapper());
        ReflectionTestUtils.setField(service, "stripeWebhookSecret", secret);

        String signature = signature(secret, timestamp + "." + payload);
        HostedPaymentService.StripeWebhookEvent event =
                service.verifyStripeWebhook(payload, "t=" + timestamp + ",v1=" + signature);

        assertEquals("42", event.orderId());
        assertEquals("cs_test_123", event.sessionId());
        assertThrows(ResponseStatusException.class,
                () -> service.verifyStripeWebhook(payload, "t=" + timestamp + ",v1=invalid"));
    }

    private static String signature(String secret, String value) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }
}
