package com.example.myproject.twd.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.http.HttpClient;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * Handles Google OAuth 2.0 authorization URL generation, token exchange, and verified profile retrieval.
 */
@Service
public class GoogleAuthService {

    private static final String GOOGLE_AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String GOOGLE_USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo";

    private final RestClient restClient;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.google.client-id:}")
    private String clientId;

    @Value("${app.google.client-secret:}")
    private String clientSecret;

    @Value("${app.google.redirect-uri:http://localhost:8080/auth/google/callback}")
    private String redirectUri;

    public GoogleAuthService() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(15));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public boolean isConfigured() {
        return clientId != null && !clientId.isBlank()
                && clientSecret != null && !clientSecret.isBlank();
    }

    public String generateStateToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String buildAuthorizationUrl(String state) {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "Google Sign-In is not configured yet. Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET.");
        }
        return UriComponentsBuilder.fromUriString(GOOGLE_AUTH_URL)
                .queryParam("client_id", clientId.trim())
                .queryParam("redirect_uri", redirectUri.trim())
                .queryParam("response_type", "code")
                .queryParam("scope", "openid email profile")
                .queryParam("state", state)
                .queryParam("prompt", "select_account")
                .build()
                .encode()
                .toUriString();
    }

    public GoogleUserProfile fetchGoogleUserProfile(String authorizationCode) {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "Google Sign-In is not configured yet. Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET.");
        }
        if (authorizationCode == null || authorizationCode.isBlank()) {
            throw new IllegalArgumentException("Missing Google authorization code.");
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("code", authorizationCode.trim());
        form.add("client_id", clientId.trim());
        form.add("client_secret", clientSecret.trim());
        form.add("redirect_uri", redirectUri.trim());
        form.add("grant_type", "authorization_code");

        Map<String, Object> tokenResponse;
        try {
            tokenResponse = restClient.post()
                    .uri(GOOGLE_TOKEN_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
        } catch (RestClientException ex) {
            throw new IllegalStateException("Failed to verify authorization code with Google.", ex);
        }

        String accessToken = tokenResponse != null ? asString(tokenResponse.get("access_token")) : null;
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalStateException("Google did not return an access token.");
        }

        Map<String, Object> userInfo;
        try {
            userInfo = restClient.get()
                    .uri(GOOGLE_USERINFO_URL)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
        } catch (RestClientException ex) {
            throw new IllegalStateException("Failed to fetch Google user profile.", ex);
        }

        if (userInfo == null) {
            throw new IllegalStateException("Google user profile response was empty.");
        }

        String sub = asString(userInfo.get("sub"));
        String email = asString(userInfo.get("email"));
        String name = asString(userInfo.get("name"));
        String picture = asString(userInfo.get("picture"));
        boolean emailVerified = asBoolean(userInfo.get("email_verified"));

        if (sub == null || sub.isBlank() || email == null || email.isBlank()) {
            throw new IllegalStateException("Google account did not provide a valid email.");
        }
        if (!emailVerified) {
            throw new IllegalStateException("Your Google email address is not verified.");
        }

        return new GoogleUserProfile(sub, email, name != null ? name : "", picture);
    }

    private String asString(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    private boolean asBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        return value != null && Boolean.parseBoolean(String.valueOf(value));
    }

    public record GoogleUserProfile(String sub, String email, String fullName, String pictureUrl) {
        public GoogleUserProfile(String sub, String email, String fullName) {
            this(sub, email, fullName, null);
        }
    }
}
