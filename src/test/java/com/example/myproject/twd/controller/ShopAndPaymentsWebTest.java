package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Payment;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ProductReviewRepository;
import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.AuctionService;
import com.example.myproject.twd.service.DashboardDataService;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({ShopController.class, PaymentApiController.class})
@Import(ApiAccess.class)
class ShopAndPaymentsWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductRepository productRepository;

    @MockitoBean
    private CategoryRepository categoryRepository;

    @MockitoBean
    private ProductReviewRepository productReviewRepository;

    @MockitoBean
    private ShoppingCartService shoppingCartService;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private AuctionService auctionService;

    @MockitoBean
    private OrderRepository orderRepository;

    @MockitoBean
    private PaymentRepository paymentRepository;

    @MockitoBean
    private DashboardDataService dashboardDataService;

    private List<Product> sampleProducts;
    private Auction activeAuction;

    @BeforeEach
    void setUp() {
        when(shoppingCartService.resolveWebCart(any())).thenReturn(new CartDto());
        when(categoryRepository.findAll()).thenReturn(List.of(
                new com.example.myproject.twd.entity.Category("Furniture", "0 Items", "bi-lamp"),
                new com.example.myproject.twd.entity.Category("Headphone", "0 Items", "bi-headphones")
        ));
        when(userService.isAdmin("admin")).thenReturn(true);
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        Product p1 = product(1L, "Wireless Earbuds", "Wireless", "50% Off");
        p1.setCategory("Furniture");
        Product p2 = product(2L, "AirPods Max", "Over-Ear", "Best Seller");
        Product p3 = product(3L, "Sony WH-1000XM5", "Over-Ear", "50% Off");
        Product p4 = product(4L, "Bose QC45", "Noise Canceling", "Hot Deal");
        Product p5 = product(5L, "JBL Tune 600", "On-Ear", "Sale");
        Product p6 = product(6L, "Beats Studio Pro", "Over-Ear", "Trending");
        sampleProducts = List.of(p1, p2, p3, p4, p5, p6);
        when(productRepository.findAll()).thenReturn(sampleProducts);

        Order sampleOrder = new Order();
        sampleOrder.setId(100L);
        sampleOrder.setStatus("PROCESSING");
        OrderItem item = new OrderItem();
        item.setProductId(2L);
        item.setQuantity(10);
        sampleOrder.setItems(List.of(item));
        when(orderRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(sampleOrder));

        activeAuction = new Auction();
        activeAuction.setId(42L);
        activeAuction.setProductId(2L);
        activeAuction.setStartingPrice(new BigDecimal("250.00"));
        activeAuction.setCurrentPrice(new BigDecimal("295.00"));
        activeAuction.setStartsAt(LocalDateTime.now().minusMinutes(10));
        activeAuction.setEndsAt(LocalDateTime.now().plusHours(2));
        activeAuction.setStatus("ACTIVE");
        when(auctionService.getAuctions()).thenReturn(List.of(activeAuction));
        when(auctionService.getBids(42L)).thenReturn(List.of());
    }

    private Product product(Long id, String name, String type, String badge) {
        Product p = new Product(name, name + " desc", new BigDecimal("199.00"), 15, "Headphone");
        p.setId(id);
        p.setType(type);
        p.setBadge(badge);
        p.setRating(4.8);
        p.setReviewsCount(120);
        p.setImageUrl("/images/p" + id + ".png");
        return p;
    }

    @Test
    void shopAdminTopBarHasSingleAdminButtonNoLocationAndNoDeliveryTab() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");

        mockMvc.perform(get("/shop").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"languageToggle\"")))
                .andExpect(content().string(containsString("class=\"top-bar-admin-btn\"")))
                .andExpect(content().string(containsString("Admin Modules")))
                .andExpect(content().string(not(containsString("Finotive Admin"))))
                .andExpect(content().string(not(containsString("locationToggle"))))
                .andExpect(content().string(not(containsString("Delivery</a>"))))
                .andExpect(content().string(containsString("id=\"heroCategoryCarousel\"")))
                .andExpect(content().string(containsString("data-bs-slide=\"prev\"")))
                .andExpect(content().string(containsString("data-bs-slide=\"next\"")))
                .andExpect(content().string(containsString("/auctions/42")));
    }

    @Test
    void shopDealsAndWhatsNewPadNarrowResultsAndOffer50ShowsBestSellersPlusActiveAuctions() throws Exception {
        mockMvc.perform(get("/shop").param("type", "Wireless"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("products", hasSize(greaterThanOrEqualTo(4))));

        mockMvc.perform(get("/shop").param("type", "Over-Ear"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("products", hasSize(greaterThanOrEqualTo(4))));

        mockMvc.perform(get("/shop").param("offer", "50"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("products", hasSize(greaterThanOrEqualTo(4))))
                .andExpect(model().attribute("products", hasSize(lessThanOrEqualTo(10))))
                .andExpect(model().attribute("activeAuctions", hasSize(1)))
                .andExpect(content().string(containsString("id=\"heroCategoryCarousel\"")))
                .andExpect(content().string(containsString("data-bs-slide=\"prev\"")))
                .andExpect(content().string(containsString("data-bs-slide=\"next\"")))
                .andExpect(content().string(containsString("/auctions/42")));
    }

    @Test
    void adminCanUpdateOnlineOrCodPaymentToDeliveredAndSyncOrder() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");

        Payment payment = new Payment();
        payment.setId(55L);
        payment.setOrderId(100L);
        payment.setProvider("PAYWAY");
        payment.setAmount(new BigDecimal("199.00"));
        payment.setStatus("PENDING");

        Order order = new Order();
        order.setId(100L);
        order.setStatus("PROCESSING");
        order.setPaymentStatus("PENDING");

        when(paymentRepository.findById(55L)).thenReturn(Optional.of(payment));
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put("/api/payments/55/status")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));

        assertEquals("PAID", order.getPaymentStatus());
        assertEquals("COMPLETED", order.getStatus());
    }
}
