package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Order;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class HostedPaymentService {

    private static final DateTimeFormatter PAYWAY_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final SecureRandom secureRandom = new SecureRandom();
    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Value("${payments.payway.merchant-id:}")
    private String paywayMerchantId;

    @Value("${payments.payway.api-key:}")
    private String paywayApiKey;

    @Value("${payments.payway.base-url:https://checkout-sandbox.payway.com.kh}")
    private String paywayBaseUrl;

    @Value("${payments.stripe.secret-key:}")
    private String stripeSecretKey;

    @Value("${payments.stripe.webhook-secret:}")
    private String stripeWebhookSecret;

    @Value("${payments.stripe.api-url:https://api.stripe.com}")
    private String stripeApiUrl;

    @Value("${payments.paypal.client-id:}")
    private String paypalClientId;

    @Value("${payments.paypal.client-secret:}")
    private String paypalClientSecret;

    @Value("${payments.paypal.base-url:https://api-m.sandbox.paypal.com}")
    private String paypalBaseUrl;

    public HostedPaymentService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public boolean isConfigured(String provider) {
        return switch (provider) {
            case "PAYWAY" -> !paywayMerchantId.isBlank() && !paywayApiKey.isBlank();
            case "STRIPE" -> !stripeSecretKey.isBlank() && !stripeWebhookSecret.isBlank();
            case "PAYPAL" -> !paypalClientId.isBlank() && !paypalClientSecret.isBlank();
            default -> false;
        };
    }

    public PaymentStart startPayment(Order order) {
        return switch (order.getPaymentProvider()) {
            case "PAYWAY" -> startPayWay(order);
            case "STRIPE" -> startStripe(order);
            case "PAYPAL" -> startPayPal(order);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment provider");
        };
    }

    public void verifyPayWayPayment(Order order, String transactionId) {
        requireReference(order, transactionId);
        String requestTime = PAYWAY_TIME.format(Instant.now());
        String hash = hmacBase64(requestTime + paywayMerchantId + transactionId, paywayApiKey);
        Map<String, String> request = Map.of(
                "req_time", requestTime,
                "merchant_id", paywayMerchantId,
                "tran_id", transactionId,
                "hash", hash);
        Map<?, ?> response = restClient.post()
                .uri(URI.create(trimSlash(paywayBaseUrl) + "/api/payment-gateway/v1/payments/check-transaction-2"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        Map<?, ?> data = nestedMap(response, "data");
        Map<?, ?> status = nestedMap(data, "status");
        boolean approved = "APPROVED".equals(text(data, "payment_status"))
                && "0".equals(text(data, "payment_status_code"))
                && "00".equals(text(status, "code"))
                && "USD".equalsIgnoreCase(text(data, "payment_currency"))
                && amountEquals(data.get("total_amount"), order.getTotalAmount());
        if (!approved) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "ABA PayWay has not confirmed the full order payment");
        }
    }

    public void verifyStripePayment(Order order, String sessionId) {
        requireReference(order, sessionId);
        Map<?, ?> session = restClient.get()
                .uri(URI.create(trimSlash(stripeApiUrl) + "/v1/checkout/sessions/" + sessionId))
                .headers(headers -> headers.setBasicAuth(stripeSecretKey, ""))
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        Map<?, ?> metadata = nestedMap(session, "metadata");
        boolean paid = "paid".equals(text(session, "payment_status"))
                && "USD".equalsIgnoreCase(text(session, "currency"))
                && String.valueOf(order.getId()).equals(text(session, "client_reference_id"))
                && String.valueOf(order.getId()).equals(text(metadata, "order_id"))
                && amountInCentsEquals(session.get("amount_total"), order.getTotalAmount());
        if (!paid) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stripe has not confirmed the full order payment");
        }
    }

    public StripeWebhookEvent verifyStripeWebhook(String payload, String signatureHeader) {
        if (stripeWebhookSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stripe webhook is not configured");
        }

        String timestamp = null;
        List<String> signatures = new java.util.ArrayList<>();
        for (String part : signatureHeader.split(",")) {
            String[] entry = part.split("=", 2);
            if (entry.length == 2 && "t".equals(entry[0])) {
                timestamp = entry[1];
            } else if (entry.length == 2 && "v1".equals(entry[0])) {
                signatures.add(entry[1]);
            }
        }
        if (timestamp == null || signatures.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Stripe signature header");
        }

        long signedAt;
        try {
            signedAt = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Stripe signature timestamp", e);
        }
        if (Math.abs(Instant.now().getEpochSecond() - signedAt) > 300) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expired Stripe webhook signature");
        }

        String expected = hmacHex(timestamp + "." + payload, stripeWebhookSecret);
        boolean valid = signatures.stream().anyMatch(signature ->
                MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.US_ASCII),
                        signature.getBytes(StandardCharsets.US_ASCII)));
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Stripe webhook signature");
        }

        try {
            JsonNode root = objectMapper.readTree(payload);
            String eventType = root.path("type").asText("");
            JsonNode session = root.path("data").path("object");
            if (!"checkout.session.completed".equals(eventType)
                    && !"checkout.session.async_payment_succeeded".equals(eventType)) {
                return new StripeWebhookEvent(eventType, "", "");
            }
            String orderId = session.path("metadata").path("order_id").asText("");
            String sessionId = session.path("id").asText("");
            if (orderId.isBlank() || sessionId.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stripe event is missing order details");
            }
            return new StripeWebhookEvent(eventType, orderId, sessionId);
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Stripe webhook payload", e);
        }
    }

    public void captureAndVerifyPayPal(Order order, String token) {
        requireReference(order, token);
        String accessToken = getPayPalAccessToken();
        Map<?, ?> response = restClient.post()
                .uri(URI.create(trimSlash(paypalBaseUrl) + "/v2/checkout/orders/" + token + "/capture"))
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of())
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        List<?> units = list(response.get("purchase_units"));
        Map<?, ?> unit = firstMap(units);
        Map<?, ?> payments = nestedMap(unit, "payments");
        Map<?, ?> capture = firstMap(list(payments.get("captures")));
        Map<?, ?> amount = nestedMap(capture, "amount");
        boolean paid = "COMPLETED".equals(text(response, "status"))
                && "COMPLETED".equals(text(capture, "status"))
                && String.valueOf(order.getId()).equals(text(unit, "custom_id"))
                && "USD".equalsIgnoreCase(text(amount, "currency_code"))
                && amountEquals(amount.get("value"), order.getTotalAmount());
        if (!paid) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "PayPal has not confirmed the full order payment");
        }
    }

    private PaymentStart startPayWay(Order order) {
        String transactionId = String.format("%013d%07d",
                System.currentTimeMillis(), secureRandom.nextInt(10_000_000));
        String requestTime = PAYWAY_TIME.format(Instant.now());
        String amount = order.getTotalAmount().setScale(2).toPlainString();
        String shipping = "0.00";
        String[] nameParts = splitName(order.getCustomerName());
        String items = base64Json(order.getItems().stream()
                .map(item -> Map.of(
                        "name", item.getProductName(),
                        "quantity", item.getQuantity(),
                        "price", item.getPrice()))
                .toList());
        String returnUrl = base64(appUrl("/checkout/payment/payway/notify"));
        String cancelUrl = appUrl("/checkout/payment/cancel/" + order.getId()
                + "/" + order.getPaymentCancelToken());
        String successUrl = appUrl("/checkout/payment/payway/success?orderId=" + order.getId());
        String returnParams = base64Json(Map.of("order_id", order.getId()));

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("req_time", requestTime);
        fields.put("merchant_id", paywayMerchantId);
        fields.put("tran_id", transactionId);
        fields.put("amount", amount);
        fields.put("items", items);
        fields.put("shipping", shipping);
        fields.put("firstname", nameParts[0]);
        fields.put("lastname", nameParts[1]);
        fields.put("email", order.getEmail());
        fields.put("phone", order.getPhoneNumber());
        fields.put("type", "purchase");
        fields.put("payment_option", "");
        fields.put("return_url", returnUrl);
        fields.put("cancel_url", cancelUrl);
        fields.put("continue_success_url", successUrl);
        fields.put("return_deeplink", "");
        fields.put("currency", "USD");
        fields.put("custom_fields", "");
        fields.put("return_params", returnParams);
        fields.put("payout", "");
        fields.put("lifetime", "30");
        fields.put("additional_params", "");
        fields.put("google_pay_token", "");
        fields.put("skip_success_page", "1");

        String dataToHash = String.join("", List.of(
                "req_time", "merchant_id", "tran_id", "amount", "items", "shipping",
                "firstname", "lastname", "email", "phone", "type", "payment_option",
                "return_url", "cancel_url", "continue_success_url", "return_deeplink",
                "currency", "custom_fields", "return_params", "payout", "lifetime",
                "additional_params", "google_pay_token", "skip_success_page"
        ).stream().map(fields::get).toList());
        fields.put("hash", hmacBase64(dataToHash, paywayApiKey));

        return new PaymentStart(
                transactionId,
                null,
                trimSlash(paywayBaseUrl) + "/api/payment-gateway/v1/payments/purchase",
                fields);
    }

    private PaymentStart startStripe(Order order) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("mode", "payment");
        form.add("success_url", appUrl("/checkout/payment/stripe/success?orderId="
                + order.getId() + "&session_id={CHECKOUT_SESSION_ID}"));
        form.add("cancel_url", appUrl("/checkout/payment/cancel/" + order.getId()
                + "/" + order.getPaymentCancelToken()));
        form.add("client_reference_id", String.valueOf(order.getId()));
        form.add("line_items[0][price_data][currency]", "usd");
        form.add("line_items[0][price_data][unit_amount]", order.getTotalAmount().movePointRight(2).toBigIntegerExact().toString());
        form.add("line_items[0][price_data][product_data][name]", "Shopcart order " + order.getOrderNumber());
        form.add("line_items[0][quantity]", "1");
        form.add("metadata[order_id]", String.valueOf(order.getId()));
        form.add("expires_at", String.valueOf(Instant.now().plus(Duration.ofMinutes(30)).plusSeconds(30).getEpochSecond()));

        Map<?, ?> response = restClient.post()
                .uri(URI.create(trimSlash(stripeApiUrl) + "/v1/checkout/sessions"))
                .headers(headers -> headers.setBasicAuth(stripeSecretKey, ""))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return new PaymentStart(text(response, "id"), text(response, "url"), null, Map.of());
    }

    private PaymentStart startPayPal(Order order) {
        String accessToken = getPayPalAccessToken();
        Map<String, Object> amount = Map.of(
                "currency_code", "USD",
                "value", order.getTotalAmount().setScale(2).toPlainString());
        Map<String, Object> unit = Map.of(
                "reference_id", String.valueOf(order.getId()),
                "custom_id", String.valueOf(order.getId()),
                "description", "Shopcart order " + order.getOrderNumber(),
                "amount", amount);
        Map<String, Object> request = Map.of(
                "intent", "CAPTURE",
                "purchase_units", List.of(unit),
                "application_context", Map.of(
                        "return_url", appUrl("/checkout/payment/paypal/success?orderId=" + order.getId()),
                        "cancel_url", appUrl("/checkout/payment/cancel/" + order.getId()
                                + "/" + order.getPaymentCancelToken()),
                        "user_action", "PAY_NOW"));

        Map<?, ?> response = restClient.post()
                .uri(URI.create(trimSlash(paypalBaseUrl) + "/v2/checkout/orders"))
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        String approvalUrl = list(response.get("links")).stream()
                .map(HostedPaymentService::asMap)
                .filter(link -> "approve".equals(text(link, "rel")))
                .map(link -> text(link, "href"))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY, "PayPal did not provide an approval link"));
        return new PaymentStart(text(response, "id"), approvalUrl, null, Map.of());
    }

    private String getPayPalAccessToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        Map<?, ?> response = restClient.post()
                .uri(URI.create(trimSlash(paypalBaseUrl) + "/v1/oauth2/token"))
                .headers(headers -> headers.setBasicAuth(paypalClientId, paypalClientSecret))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return text(response, "access_token");
    }

    private void requireReference(Order order, String reference) {
        if (reference == null || order.getPaymentReference() == null
                || !order.getPaymentReference().equals(reference)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment reference does not match the order");
        }
    }

    private static boolean amountEquals(Object value, BigDecimal expected) {
        return value != null && new BigDecimal(value.toString()).compareTo(expected) == 0;
    }

    private static boolean amountInCentsEquals(Object value, BigDecimal expected) {
        return value != null && new BigDecimal(value.toString()).compareTo(expected.movePointRight(2)) == 0;
    }

    private static String text(Map<?, ?> map, String key) {
        Object value = map == null ? null : map.get(key);
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider response omitted " + key);
        }
        return value.toString();
    }

    private static Map<?, ?> nestedMap(Map<?, ?> map, String key) {
        return asMap(map == null ? null : map.get(key));
    }

    private static Map<?, ?> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return map;
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider returned an invalid response");
    }

    private static Map<?, ?> firstMap(List<?> values) {
        if (values == null || values.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider response was incomplete");
        }
        return asMap(values.get(0));
    }

    private static List<?> list(Object value) {
        return value instanceof List<?> values ? values : List.of();
    }

    private static String[] splitName(String name) {
        String trimmed = name == null ? "" : name.trim();
        int separator = trimmed.indexOf(' ');
        return separator < 0
                ? new String[]{trimmed, ""}
                : new String[]{trimmed.substring(0, separator), trimmed.substring(separator + 1)};
    }

    private String base64Json(Object value) {
        try {
            return Base64.getEncoder().encodeToString(objectMapper.writeValueAsBytes(value));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not encode payment request", e);
        }
    }

    private static String base64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String hmacBase64(String data, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return Base64.getEncoder().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Could not sign payment request", e);
        }
    }

    private static String hmacHex(String data, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Could not verify Stripe webhook signature", e);
        }
    }

    private static String trimSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private String appUrl(String path) {
        return trimSlash(appBaseUrl) + path;
    }

    public record StripeWebhookEvent(String type, String orderId, String sessionId) {
    }
}
