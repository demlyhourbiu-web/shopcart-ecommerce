package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.EmailOtpAuthService;
import com.example.myproject.twd.service.EmailOtpAuthService.SendOtpStatus;
import com.example.myproject.twd.service.EmailOtpAuthService.VerifyOtpOutcome;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EmailOtpAuthController.class)
class EmailOtpAuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmailOtpAuthService emailOtpAuthService;

    @Test
    void sendOtpRequiresCsrfAndRedirectsToVerifyWhenSent() throws Exception {
        mockMvc.perform(post("/auth/email/send-otp")
                        .param("email", "alice@example.com")
                        .param("source", "register"))
                .andExpect(status().isForbidden());

        when(emailOtpAuthService.normalizeEmail("Alice@Example.com")).thenReturn("alice@example.com");
        when(emailOtpAuthService.sendLoginOrRegisterOtp("alice@example.com", "Alice"))
                .thenReturn(SendOtpStatus.SENT);
        when(emailOtpAuthService.maskEmail("alice@example.com")).thenReturn("al***e@example.com");

        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/auth/email/send-otp")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("email", "Alice@Example.com")
                        .param("fullName", "Alice")
                        .param("source", "register"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/auth/email/verify"))
                .andExpect(flash().attributeExists("success"));

        assertEquals("alice@example.com", session.getAttribute(EmailOtpAuthController.SESSION_EMAIL_OTP_EMAIL));
        assertEquals("register", session.getAttribute(EmailOtpAuthController.SESSION_EMAIL_OTP_SOURCE));
    }

    @Test
    void verifyPageAndPostVerifyAuthenticateUserIntoShop() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(EmailOtpAuthController.SESSION_EMAIL_OTP_EMAIL, "alice@example.com");
        session.setAttribute(EmailOtpAuthController.SESSION_EMAIL_OTP_NAME, "Alice");
        session.setAttribute(EmailOtpAuthController.SESSION_EMAIL_OTP_SOURCE, "login");

        when(emailOtpAuthService.maskEmail("alice@example.com")).thenReturn("al***e@example.com");
        when(emailOtpAuthService.getRemainingCooldownSeconds("alice@example.com")).thenReturn(0L);

        mockMvc.perform(get("/auth/email/verify").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("email-otp-verify"));

        User authenticated = new User("alice", "alice@example.com", "placeholder");
        authenticated.setId(55L);
        authenticated.setRole("ROLE_USER");
        authenticated.setHasPassword(false);

        when(emailOtpAuthService.verifyAndAuthenticate("alice@example.com", "123456", "Alice"))
                .thenReturn(VerifyOtpOutcome.verified(authenticated));

        mockMvc.perform(post("/auth/email/verify")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("otp", "123456"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shop"));

        assertEquals(55L, session.getAttribute("userId"));
    }

    @Test
    void resendOtpHandlesCooldown() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(EmailOtpAuthController.SESSION_EMAIL_OTP_EMAIL, "alice@example.com");

        when(emailOtpAuthService.sendLoginOrRegisterOtp("alice@example.com", null))
                .thenReturn(SendOtpStatus.COOLDOWN);
        when(emailOtpAuthService.getRemainingCooldownSeconds("alice@example.com")).thenReturn(35L);

        mockMvc.perform(post("/auth/email/resend")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/auth/email/verify"))
                .andExpect(flash().attribute("error", "Please wait 35 seconds before requesting another code."));
    }
}
