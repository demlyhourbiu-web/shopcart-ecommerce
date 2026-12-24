package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.GoogleAuthService;
import com.example.myproject.twd.service.GoogleAuthService.GoogleUserProfile;
import com.example.myproject.twd.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(GoogleAuthController.class)
class GoogleAuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GoogleAuthService googleAuthService;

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
    void startGoogleAuthRedirectsDirectlyToGoogleWithoutMailConfig() throws Exception {
        when(googleAuthService.isConfigured()).thenReturn(true);
        when(googleAuthService.generateStateToken()).thenReturn("state-abc");
        when(googleAuthService.buildAuthorizationUrl("state-abc"))
                .thenReturn("https://accounts.google.com/o/oauth2/v2/auth?state=state-abc");

        mockMvc.perform(get("/auth/google").param("source", "login"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("https://accounts.google.com/o/oauth2/v2/auth?state=state-abc"));
    }

    @Test
    void googleCallbackAuthenticatesImmediatelyAndRedirectsToShop() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GoogleAuthController.SESSION_OAUTH_STATE, "state-xyz");
        session.setAttribute(GoogleAuthController.SESSION_OAUTH_SOURCE, "login");

        GoogleUserProfile profile = new GoogleUserProfile(
                "sub-999", "alice@gmail.com", "Alice", "https://lh3.googleusercontent.com/alice.jpg");
        User user = new User("alice", "alice@gmail.com", "encoded");
        user.setId(42L);
        user.setRole("ROLE_USER");
        user.setHasPassword(false);

        when(googleAuthService.fetchGoogleUserProfile("auth-code-1")).thenReturn(profile);
        when(userService.findOrCreateGoogleUser(
                "sub-999", "alice@gmail.com", "Alice", "https://lh3.googleusercontent.com/alice.jpg"))
                .thenReturn(user);

        mockMvc.perform(get("/auth/google/callback")
                        .param("code", "auth-code-1")
                        .param("state", "state-xyz")
                        .session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shop"));

        assertEquals(42L, session.getAttribute("userId"));
        assertEquals("alice", session.getAttribute("username"));
    }

    @Test
    void googleCallbackRejectsMismatchedState() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(GoogleAuthController.SESSION_OAUTH_STATE, "expected-state");
        session.setAttribute(GoogleAuthController.SESSION_OAUTH_SOURCE, "register");

        mockMvc.perform(get("/auth/google/callback")
                        .param("code", "auth-code-1")
                        .param("state", "wrong-state")
                        .session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register"))
                .andExpect(flash().attributeExists("error"));
    }
}
