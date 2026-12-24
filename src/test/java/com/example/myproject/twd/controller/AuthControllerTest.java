package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    void regularUserLoginRedirectsToShop() throws Exception {
        User customer = new User("buyer", "buyer@example.com", "encoded");
        customer.setId(10L);
        customer.setRole("ROLE_USER");
        when(userService.login("buyer", "password123")).thenReturn(customer);

        mockMvc.perform(post("/login")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("username", "buyer")
                        .param("password", "password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shop"));
    }

    @Test
    void adminUserLoginRedirectsToDashboard() throws Exception {
        User admin = new User("admin", "admin@example.com", "encoded");
        admin.setId(1L);
        admin.setRole("ROLE_ADMIN");
        when(userService.login("admin", "admin-password-123")).thenReturn(admin);

        mockMvc.perform(post("/login")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("username", "admin")
                        .param("password", "admin-password-123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }

    @Test
    void registerRejectsMissingConfirmPassword() throws Exception {
        mockMvc.perform(post("/register")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("username", "newbuyer")
                        .param("email", "newbuyer@example.com")
                        .param("password", "password123")
                        .param("confirmPassword", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("register"))
                .andExpect(model().attribute("error", "Passwords do not match!"));

        verify(userService, never()).register(any());
    }

    @Test
    void registerSuccessRedirectsToLoginWithFlashMessage() throws Exception {
        when(userService.register(any(User.class))).thenReturn("success");

        mockMvc.perform(post("/register")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("username", "newbuyer")
                        .param("email", "NewBuyer@Example.com")
                        .param("password", "password123")
                        .param("confirmPassword", "password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attribute("success", "Registration successful! Please login."));
    }

    @Test
    void logoutRedirectsToLoginWithLogoutFlag() throws Exception {
        mockMvc.perform(get("/logout"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    void privacyAndTermsPagesRender() throws Exception {
        mockMvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andExpect(view().name("privacy"));

        mockMvc.perform(get("/terms"))
                .andExpect(status().isOk())
                .andExpect(view().name("terms"));
    }
}
