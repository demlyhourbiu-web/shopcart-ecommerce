package com.example.myproject.twd.controller;

import com.example.myproject.twd.service.PasswordResetService;
import com.example.myproject.twd.service.PasswordResetService.ResetApplyResult;
import com.example.myproject.twd.service.PasswordResetService.ResetApplyStatus;
import com.example.myproject.twd.service.PasswordResetService.ResetCheckResult;
import com.example.myproject.twd.service.PasswordResetService.ResetCheckStatus;
import com.example.myproject.twd.service.PasswordResetService.ResetRequestResult;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(PasswordResetController.class)
class PasswordResetControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PasswordResetService passwordResetService;

    @Test
    void csrfProtectionRejectsPasswordResetPostsWithoutToken() throws Exception {
        mockMvc.perform(post("/forgot-password").param("email", "alice@example.com"))
                .andExpect(status().isForbidden());
    }

    @Test
    void forgotPasswordRendersWithCsrfInputAndRedirectsGoogleUsersToLogin() throws Exception {
        mockMvc.perform(get("/forgot-password"))
                .andExpect(status().isOk())
                .andExpect(view().name("forgot-password"))
                .andExpect(content().string(containsString("name=\"_csrf\"")));

        when(passwordResetService.requestOtp("guser@gmail.com")).thenReturn(ResetRequestResult.GOOGLE_ONLY);

        mockMvc.perform(post("/forgot-password")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("email", "guser@gmail.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attributeExists("info"));
    }

    @Test
    void otpVerificationAndResetPasswordFlowWorkWithCsrfIntact() throws Exception {
        MockHttpSession session = new MockHttpSession();
        when(passwordResetService.requestOtp("alice@example.com")).thenReturn(ResetRequestResult.SENT);
        when(passwordResetService.maskEmailForView("alice@example.com")).thenReturn("al***e@example.com");
        when(passwordResetService.getRemainingCooldownSeconds("alice@example.com")).thenReturn(30L);

        mockMvc.perform(post("/forgot-password")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("email", "alice@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verify-otp"));

        mockMvc.perform(get("/verify-otp").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("forgot-password-otp"))
                .andExpect(content().string(containsString("action=\"/verify-otp\"")));

        when(passwordResetService.verifyOtp("alice@example.com", "123456"))
                .thenReturn(new ResetCheckResult(ResetCheckStatus.VERIFIED, "raw-reset-token", "raw-reset-salt"));

        mockMvc.perform(post("/verify-otp")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("email", "alice@example.com")
                        .param("otp", "123456"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/reset-password"));

        when(passwordResetService.applyReset("raw-reset-token", "raw-reset-salt", "NewPass123"))
                .thenReturn(new ResetApplyResult(ResetApplyStatus.SUCCESS, "Password updated. You can now sign in."));

        mockMvc.perform(post("/reset-password")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("newPassword", "NewPass123")
                        .param("confirmPassword", "NewPass123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attributeExists("success"));
    }
}
