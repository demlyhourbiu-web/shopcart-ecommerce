package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Bid;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.UserRepository;
import com.example.myproject.twd.service.AuctionService;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuctionController.class)
class AuctionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuctionService auctionService;

    @MockitoBean
    private ProductRepository productRepository;

    @MockitoBean
    private CategoryRepository categoryRepository;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private ShoppingCartService shoppingCartService;

    @MockitoBean
    private UserService userService;

    @BeforeEach
    void setUp() {
        when(shoppingCartService.resolveWebCart(any())).thenReturn(new CartDto());
        when(categoryRepository.findAll()).thenReturn(List.of());
    }

    @Test
    void rendersAuctionsStorefrontPage() throws Exception {
        Auction active = new Auction();
        active.setId(1L);
        active.setProductId(10L);
        active.setSellerUserId(99L);
        active.setStartingPrice(new BigDecimal("20.00"));
        active.setCurrentPrice(new BigDecimal("35.00"));
        active.setStartsAt(LocalDateTime.now().minusHours(1));
        active.setEndsAt(LocalDateTime.now().plusHours(4));
        active.setStatus("ACTIVE");

        Product product = new Product("Studio Headphones", "Over-ear", new BigDecimal("199.00"), 5, "Headphone");
        product.setId(10L);

        when(auctionService.getAuctions()).thenReturn(List.of(active));
        when(auctionService.getWinners()).thenReturn(List.of());
        when(auctionService.getBids(1L)).thenReturn(List.of());
        when(productRepository.findAll()).thenReturn(List.of(product));

        var mvcResult = mockMvc.perform(get("/auctions"))
                .andExpect(status().isOk())
                .andExpect(view().name("auctions"))
                .andExpect(model().attributeExists("auctions"))
                .andExpect(model().attribute("activeCount", 1L))
                .andExpect(content().string(containsString("data-remaining-seconds=")))
                .andReturn();
        @SuppressWarnings("unchecked")
        List<AuctionController.AuctionCardView> cards =
                (List<AuctionController.AuctionCardView>) mvcResult.getModelAndView().getModel().get("auctions");
        assertTrue(cards.get(0).remainingSeconds() > 0L);
    }

    @Test
    void rendersAuctionDetailWithWinnerAndBids() throws Exception {
        Auction ended = new Auction();
        ended.setId(2L);
        ended.setProductId(10L);
        ended.setSellerUserId(99L);
        ended.setStartingPrice(new BigDecimal("20.00"));
        ended.setCurrentPrice(new BigDecimal("50.00"));
        ended.setStartsAt(LocalDateTime.now().minusDays(2));
        ended.setEndsAt(LocalDateTime.now().minusHours(1));
        ended.setStatus("ENDED");

        Product product = new Product("Studio Headphones", "Over-ear", new BigDecimal("199.00"), 5, "Headphone");
        product.setId(10L);

        Bid bid = new Bid();
        bid.setId(5L);
        bid.setAuctionId(2L);
        bid.setUserId(7L);
        bid.setAmount(new BigDecimal("50.00"));

        AuctionWinner winner = new AuctionWinner();
        winner.setId(3L);
        winner.setAuctionId(2L);
        winner.setBidId(5L);
        winner.setUserId(7L);
        winner.setAmount(new BigDecimal("50.00"));

        User buyer = new User("buyer", "buyer@example.com", "encoded");
        buyer.setId(7L);
        buyer.setFullName("Buyer One");

        when(auctionService.getAuction(2L)).thenReturn(ended);
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(auctionService.getBids(2L)).thenReturn(List.of(bid));
        when(auctionService.getWinner(2L)).thenReturn(Optional.of(winner));
        when(userRepository.findAllById(any())).thenReturn(List.of(buyer));

        mockMvc.perform(get("/auctions/2"))
                .andExpect(status().isOk())
                .andExpect(view().name("auction-detail"))
                .andExpect(model().attribute("effectiveStatus", "ENDED"))
                .andExpect(model().attribute("remainingSeconds", 0L))
                .andExpect(model().attribute("winnerName", "Buyer One (@buyer)"));
    }

    @Test
    void unauthenticatedBidRedirectsToLogin() throws Exception {
        mockMvc.perform(post("/auctions/1/bid")
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("amount", "40.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    void loggedInUserCanPlaceBidFromStorefront() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 7L);
        session.setAttribute("username", "buyer");

        Bid placed = new Bid();
        placed.setId(11L);
        placed.setAuctionId(1L);
        placed.setUserId(7L);
        placed.setAmount(new BigDecimal("45.00"));
        when(auctionService.placeBid(1L, 7L, new BigDecimal("45.00"))).thenReturn(placed);

        mockMvc.perform(post("/auctions/1/bid")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("amount", "45.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/auctions/1"))
                .andExpect(flash().attributeExists("success"));
    }

    @Test
    void rejectedBidRedirectsWithErrorMessage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 7L);
        session.setAttribute("username", "buyer");

        when(auctionService.placeBid(1L, 7L, new BigDecimal("10.00")))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Bid must exceed the current price"));

        mockMvc.perform(post("/auctions/1/bid")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("amount", "10.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/auctions/1"))
                .andExpect(flash().attribute("error", "Bid must exceed the current price"));
    }
}
