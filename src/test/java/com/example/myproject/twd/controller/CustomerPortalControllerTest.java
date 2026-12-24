package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CustomerPortalController.class)
@TestPropertySource(properties = "app.upload-dir=${java.io.tmpdir}/twd-portal-test-uploads")
class CustomerPortalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private OrderRepository orderRepository;

    @MockitoBean
    private ShoppingCartService shoppingCartService;

    @Test
    void accountPageRedirectsGuestsToLogin() throws Exception {
        mockMvc.perform(get("/account"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void accountPageRendersForLoggedInUser() throws Exception {
        User user = new User("buyer", "buyer@example.com", "encoded");
        user.setId(5L);
        user.setFullName("Buyer One");
        when(userService.findById(5L)).thenReturn(Optional.of(user));
        when(shoppingCartService.resolveWebCart(any())).thenReturn(new CartDto());
        when(orderRepository.findCustomerOrders(5L, "buyer@example.com")).thenReturn(List.of());

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 5L);

        mockMvc.perform(get("/account").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("account"))
                .andExpect(model().attribute("username", "buyer"))
                .andExpect(model().attribute("ordersCount", 0));
    }

    @Test
    void myOrdersDisplaysCustomerOrdersByEmail() throws Exception {
        User user = new User("buyer", "buyer@example.com", "encoded");
        user.setId(5L);
        Order order = new Order();
        order.setId(12L);
        order.setOrderNumber("ORD-TEST-123");
        order.setCustomerName("Buyer One");
        order.setEmail("buyer@example.com");
        order.setAddress("123 St");
        order.setCity("Phnom Penh");
        order.setZipCode("12000");
        order.setPaymentMethod("Cash on Delivery");
        order.setPaymentStatus("UNPAID");
        order.setStatus("PLACED");
        order.setSubtotal(new BigDecimal("89.00"));
        order.setTotalAmount(new BigDecimal("89.00"));
        order.setCreatedAt(LocalDateTime.now());

        when(userService.findById(5L)).thenReturn(Optional.of(user));
        when(shoppingCartService.resolveWebCart(any())).thenReturn(new CartDto());
        when(orderRepository.findCustomerOrders(5L, "buyer@example.com"))
                .thenReturn(List.of(order));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 5L);

        mockMvc.perform(get("/my-orders").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("my-orders"))
                .andExpect(model().attribute("orders", List.of(order)));
    }

    @Test
    void profileUpdateRedirectsWithSuccessFlash() throws Exception {
        User user = new User("buyer", "buyer@example.com", "encoded");
        user.setId(5L);
        when(userService.findById(5L)).thenReturn(Optional.of(user));
        when(userService.updateProfile(5L, "Updated Buyer", "updated@example.com", "012345678")).thenReturn(user);

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 5L);

        mockMvc.perform(post("/account/profile")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("fullName", "Updated Buyer")
                        .param("email", "updated@example.com")
                        .param("phoneNumber", "012345678"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("profileSuccess", "Profile updated successfully."));
    }

    @Test
    void profileAvatarUploadAndDeleteUpdateSessionAndUser() throws Exception {
        User user = new User("buyer", "buyer@example.com", "encoded");
        user.setId(5L);
        User withAvatar = new User("buyer", "buyer@example.com", "encoded");
        withAvatar.setId(5L);
        withAvatar.setProfileImageUrl("/uploads/avatars/avatar.png");

        when(userService.findById(5L)).thenReturn(Optional.of(user));
        when(userService.updateProfile(5L, "Buyer", "buyer@example.com", "")).thenReturn(user);
        when(userService.updateProfileImage(eq(5L), any())).thenReturn(withAvatar);
        when(userService.removeProfileImage(5L)).thenReturn(user);

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 5L);

        MockMultipartFile imageFile = new MockMultipartFile(
                "image", "avatar.png", "image/png", new byte[]{1, 2, 3, 4});

        mockMvc.perform(multipart("/account/profile")
                        .file(imageFile)
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("fullName", "Buyer")
                        .param("email", "buyer@example.com")
                        .param("phoneNumber", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("profileSuccess", "Profile updated successfully."));

        assertTrue(String.valueOf(session.getAttribute("profileImageUrl")).startsWith("/uploads/avatars/"));

        mockMvc.perform(post("/account/avatar/delete")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("profileSuccess", "Profile image removed successfully."));

        assertNull(session.getAttribute("profileImageUrl"));
    }

    @Test
    void accountPageShowsSetPasswordFormWhenUserHasNoPassword() throws Exception {
        User googleOnlyUser = new User("alice", "alice@gmail.com", "placeholder");
        googleOnlyUser.setId(9L);
        googleOnlyUser.setAuthProvider("GOOGLE");
        googleOnlyUser.setHasPassword(false);

        when(userService.findById(9L)).thenReturn(Optional.of(googleOnlyUser));
        when(shoppingCartService.resolveWebCart(any())).thenReturn(new CartDto());
        when(orderRepository.findCustomerOrders(9L, "alice@gmail.com")).thenReturn(List.of());

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 9L);

        mockMvc.perform(get("/account").session(session))
                .andExpect(status().isOk())
                .andExpect(model().attribute("hasPassword", false))
                .andExpect(content().string(containsString("id=\"setPasswordForm\"")))
                .andExpect(content().string(not(containsString("name=\"currentPassword\""))));
    }

    @Test
    void setPasswordEndpointRequiresCsrfAndUpdatesSessionUser() throws Exception {
        User otpUser = new User("bob", "bob@example.com", "placeholder");
        otpUser.setId(11L);
        otpUser.setAuthProvider("EMAIL_OTP");
        otpUser.setHasPassword(false);

        User updatedUser = new User("bob", "bob@example.com", "encoded-new");
        updatedUser.setId(11L);
        updatedUser.setAuthProvider("EMAIL_OTP");
        updatedUser.setHasPassword(true);

        when(userService.findById(11L)).thenReturn(Optional.of(otpUser));
        when(userService.setPassword(11L, "Secret123", "Secret123")).thenReturn(updatedUser);

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 11L);

        mockMvc.perform(post("/account/set-password")
                        .session(session)
                        .param("newPassword", "Secret123")
                        .param("confirmPassword", "Secret123"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/account/set-password")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("newPassword", "Secret123")
                        .param("confirmPassword", "Secret123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute(
                        "passwordSuccess",
                        "Password set successfully! You can now sign in with your email and password."));

        verify(userService).setPassword(eq(11L), eq("Secret123"), eq("Secret123"));
        assertTrue(((User) session.getAttribute("user")).isHasPassword());
    }

    @Test
    void updatePasswordEndpointSucceedsWhenUserHasPassword() throws Exception {
        User localUser = new User("carol", "carol@example.com", "encoded-old");
        localUser.setId(15L);
        localUser.setHasPassword(true);

        when(userService.findById(15L)).thenReturn(Optional.of(localUser));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 15L);

        mockMvc.perform(post("/account/password")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("currentPassword", "OldPass123")
                        .param("newPassword", "NewPass123")
                        .param("confirmPassword", "NewPass123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("passwordSuccess", "Password changed successfully."));

        verify(userService).changePassword(15L, "OldPass123", "NewPass123", "NewPass123");
    }
}
