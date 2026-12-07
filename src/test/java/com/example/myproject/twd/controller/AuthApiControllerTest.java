package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthApiController.class)
class AuthApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    void registerReturnsCreatedUserWithoutPassword() throws Exception {
        User user = new User("buyer", "buyer@example.com", "$2a$hash");
        user.setId(5L);
        when(userService.register(any(User.class))).thenReturn("success");
        when(userService.findByUsername("buyer")).thenReturn(Optional.of(user));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "buyer",
                                  "email": "buyer@example.com",
                                  "password": "secure-pass-123"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void loginEstablishesSessionAndDoesNotReturnPassword() throws Exception {
        User user = new User("buyer", "buyer@example.com", "$2a$hash");
        user.setId(5L);
        when(userService.login("buyer", "secure-pass-123")).thenReturn(user);
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(post("/api/auth/login")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "buyer",
                                  "password": "secure-pass-123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("buyer"))
                .andExpect(jsonPath("$.password").doesNotExist());

        org.junit.jupiter.api.Assertions.assertEquals(5L, session.getAttribute("userId"));
        org.junit.jupiter.api.Assertions.assertEquals("buyer", session.getAttribute("username"));
    }
}
