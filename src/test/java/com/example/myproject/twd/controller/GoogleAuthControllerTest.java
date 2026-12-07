package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.GoogleAuthService;
import com.example.myproject.twd.service.GoogleAuthService.GoogleUserProfile;
import com.example.myproject.twd.service.OtpVerificationService;
import com.example.myproject.twd.service.OtpVerificationService.OtpCheckResult;
import com.example.myproject.twd.service.OtpVerificationService.PendingGoogleOtp;
import com.example.myproject.twd.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(GoogleAuthController.class)
class GoogleAuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GoogleAuthService googleAuthService;

    @MockitoBean
    private OtpVerificationService otpVerificationService;

    @MockitoBean
    private UserService userService;

    @Test
    void startGoogleAuthRedirectsBackWhenNotConfigured() throws Exception {
        when(googleAuthService.isConfigured()).thenReturn(false);

        mockMvc.perform(get("/auth/google").param("source", "register"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    void startGoogleAuthRedirectsToGoogleWhenConfigured() throws Exception {
        when(googleAuthService.isConfigured()).thenReturn(true);
        when(otpVerificationService.isMailConfigured()).thenReturn(true);
        when(googleAuthService.generateStateToken()).thenReturn("state-abc");
        when(googleAuthService.buildAuthorizationUrl("state-abc"))
                .thenReturn("https://accounts.google.com/o/oauth2/v2/auth?state=state-abc");

        mockMvc.perform(get("/auth/google").param("source", "login"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("https://accounts.google.com/o/oauth2/v2/auth?state=state-abc"));
    }

    @Test
    void googleCallbackSendsOtpAndRedirectsToVerifyPage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GoogleAuthController.SESSION_OAUTH_STATE, "state-xyz");
        session.setAttribute(GoogleAuthController.SESSION_OAUTH_SOURCE, "login");

        GoogleUserProfile profile = new GoogleUserProfile("sub-999", "alice@gmail.com", "Alice");
        PendingGoogleOtp pending = new PendingGoogleOtp(
                "sub-999", "alice@gmail.com", "Alice", "login",
                "salt", new byte[]{1, 2, 3}, Instant.now().plusSeconds(300), Instant.now(), 5);

        when(googleAuthService.fetchGoogleUserProfile("auth-code-1")).thenReturn(profile);
        when(otpVerificationService.createAndSendGoogleOtp("sub-999", "alice@gmail.com", "Alice", "login"))
                .thenReturn(pending);
        when(otpVerificationService.maskEmail("alice@gmail.com")).thenReturn("al***e@gmail.com");

        mockMvc.perform(get("/auth/google/callback")
                        .param("code", "auth-code-1")
                        .param("state", "state-xyz")
                        .session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/auth/google/verify-otp"));
    }

    @Test
    void verifyOtpLogsInUserAndRedirectsToShop() throws Exception {
        PendingGoogleOtp pending = new PendingGoogleOtp(
                "sub-999", "alice@gmail.com", "Alice", "login",
                "salt", new byte[]{1, 2, 3}, Instant.now().plusSeconds(300), Instant.now(), 5);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GoogleAuthController.SESSION_PENDING_OTP, pending);

        User user = new User("alice", "alice@gmail.com", "encoded");
        user.setId(42L);
        user.setRole("ROLE_USER");

        when(otpVerificationService.verifyOtp(pending, "123456")).thenReturn(OtpCheckResult.VERIFIED);
        when(userService.findOrCreateGoogleUser("sub-999", "alice@gmail.com", "Alice")).thenReturn(user);

        mockMvc.perform(post("/auth/google/verify-otp")
                        .param("otp", "123456")
                        .session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shop"));
    }
}
