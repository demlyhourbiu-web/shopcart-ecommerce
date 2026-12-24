package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.service.DashboardDataService;
import com.example.myproject.twd.service.OrderLifecycleService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(OrderController.class)
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardDataService dashboardDataService;

    @MockitoBean
    private OrderLifecycleService orderLifecycleService;

    @Test
    void adminCanUpdateOrderStatusFromOrdersPage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        Order updated = new Order();
        updated.setId(7L);
        updated.setOrderNumber("ORD-TEST0007");
        updated.setStatus("PROCESSING");
        when(orderLifecycleService.updateOrderStatus(7L, "PROCESSING")).thenReturn(updated);

        mockMvc.perform(post("/orders/7/status")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("status", "PROCESSING"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders"))
                .andExpect(flash().attributeExists("success"));
    }

    @Test
    void invalidOrderStatusTransitionRedirectsWithErrorFlash() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        when(orderLifecycleService.updateOrderStatus(7L, "COMPLETED"))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Invalid order status transition"));

        mockMvc.perform(post("/orders/7/status")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("status", "COMPLETED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders"))
                .andExpect(flash().attribute("error", "Invalid order status transition"));
    }
}
