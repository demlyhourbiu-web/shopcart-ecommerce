package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Bid;
import com.example.myproject.twd.entity.Customer;
import com.example.myproject.twd.entity.Payment;
import com.example.myproject.twd.repository.BidRepository;
import com.example.myproject.twd.repository.CustomerRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.repository.UserRepository;
import com.example.myproject.twd.service.AuctionService;
import com.example.myproject.twd.service.DashboardDataService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.Model;

import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(DashboardModulesController.class)
class DashboardModulesControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardDataService dashboardDataService;

    @MockitoBean
    private CustomerRepository customerRepository;

    @MockitoBean
    private PaymentRepository paymentRepository;

    @MockitoBean
    private AuctionService auctionService;

    @MockitoBean
    private BidRepository bidRepository;

    @MockitoBean
    private UserRepository userRepository;

    @BeforeEach
    void setUp() {
        doAnswer(invocation -> {
            Model model = invocation.getArgument(1);
            Product p = new Product("Studio Pro", "HiFi", new BigDecimal("199.00"), 10, "Headphone");
            p.setId(1L);
            p.setImageUrl("/images/studio.png");
            model.addAttribute("user", new User("admin", "admin@example.com", "encoded"));
            model.addAttribute("categories", List.of());
            model.addAttribute("products", List.of(p));
            model.addAttribute("recentOrders", List.of());
            model.addAttribute("totalProductsCount", 1);
            model.addAttribute("totalOrdersCount", 0);
            model.addAttribute("totalCategoriesCount", 0);
            return true;
        }).when(dashboardDataService).populate(anyString(), any(Model.class), anyString());

        Customer customer = new Customer();
        customer.setId(1L);
        customer.setFullName("Test Buyer");
        customer.setEmail("buyer@example.com");
        when(customerRepository.findAll()).thenReturn(List.of(customer));

        User sampleUser = new User("buyer", "buyer@example.com", "encoded");
        sampleUser.setId(5L);
        sampleUser.setFullName("Test Buyer");
        when(userRepository.findAll()).thenReturn(List.of(sampleUser));

        Payment payment = new Payment();
        payment.setId(2L);
        payment.setOrderId(1L);
        payment.setProvider("COD");
        payment.setAmount(new BigDecimal("25.00"));
        payment.setStatus("PENDING");
        when(paymentRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(payment));

        Auction auction = new Auction();
        auction.setId(3L);
        auction.setProductId(1L);
        auction.setStartingPrice(new BigDecimal("10.00"));
        auction.setCurrentPrice(new BigDecimal("12.00"));
        auction.setStartsAt(LocalDateTime.now().minusMinutes(1));
        auction.setEndsAt(LocalDateTime.now().plusMinutes(10));
        auction.setStatus("ACTIVE");
        when(auctionService.getAuctions()).thenReturn(List.of(auction));

        Bid bid = new Bid();
        bid.setId(4L);
        bid.setAuctionId(3L);
        bid.setUserId(5L);
        bid.setAmount(new BigDecimal("12.00"));
        when(bidRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(bid));

        AuctionWinner winner = new AuctionWinner();
        winner.setId(6L);
        winner.setAuctionId(3L);
        winner.setBidId(4L);
        winner.setUserId(5L);
        winner.setAmount(new BigDecimal("12.00"));
        when(auctionService.getWinners()).thenReturn(List.of(winner));
    }

    @Test
    void rendersAllManagementModulePagesForAnAdministrator() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");

        for (String module : List.of("customers", "payments", "auctions", "winners", "rest-api")) {
            mockMvc.perform(get("/admin/modules/" + module).session(session))
                    .andExpect(status().isOk())
                    .andExpect(view().name("dashboard-modules"))
                    .andExpect(model().attribute("module", module));
        }

        mockMvc.perform(get("/admin/modules/bids").session(session))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/admin/modules/customers").session(session))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("managedCustomers", "registeredUsers"));

        mockMvc.perform(get("/admin/modules/auctions").session(session))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("managedAuctions", "serverNowIso", "serverZoneId",
                        "productImagesById", "bidCountByAuctionId", "highestBidderByAuctionId"))
                .andExpect(content().string(containsString("auctionProductPreviewBox")))
                .andExpect(content().string(containsString("/images/studio.png")))
                .andExpect(content().string(containsString("Test Buyer")))
                .andExpect(content().string(not(containsString("/admin/modules/bids"))));

        mockMvc.perform(get("/admin/modules/winners").session(session))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("managedWinners", "winnerUsersById", "winnerAuctionsById", "winnerProductsById"))
                .andExpect(content().string(containsString("buyer@example.com")))
                .andExpect(content().string(containsString("Studio Pro")))
                .andExpect(content().string(containsString("/images/studio.png")));

        mockMvc.perform(get("/admin/modules/payments").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"DELIVERED\"")))
                .andExpect(content().string(containsString("paymentStatusForm")));
    }

    @Test
    void redirectsBaseAdminModulesUrlToCustomersModuleForAdministrator() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        mockMvc.perform(get("/admin/modules").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/modules/customers"));
    }

    @Test
    void redirectsUnauthenticatedVisitorsToLogin() throws Exception {
        mockMvc.perform(get("/admin/modules/customers"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
