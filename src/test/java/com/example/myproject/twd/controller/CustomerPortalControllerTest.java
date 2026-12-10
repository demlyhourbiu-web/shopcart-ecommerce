package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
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

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
                        .param("fullName", "Buyer")
                        .param("email", "buyer@example.com")
                        .param("phoneNumber", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("profileSuccess", "Profile updated successfully."));

        assertTrue(String.valueOf(session.getAttribute("profileImageUrl")).startsWith("/uploads/avatars/"));

        mockMvc.perform(post("/account/avatar/delete").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account"))
                .andExpect(flash().attribute("profileSuccess", "Profile image removed successfully."));

        assertNull(session.getAttribute("profileImageUrl"));
    }
}
