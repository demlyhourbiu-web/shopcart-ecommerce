package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.AuctionRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ShoppingCartItemRepository;
import com.example.myproject.twd.service.DashboardDataService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mock.web.MockHttpSession;

import java.math.BigDecimal;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductApiController.class)
class ProductApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductRepository productRepository;

    @MockitoBean
    private CategoryRepository categoryRepository;

    @MockitoBean
    private ShoppingCartItemRepository cartItemRepository;

    @MockitoBean
    private AuctionRepository auctionRepository;

    @MockitoBean
    private DashboardDataService dashboardDataService;

    @Test
    void getByIdReturnsNotFoundWhenProductDoesNotExist() throws Exception {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/products/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void searchReturnsProductFieldsRequiredByTheRestContract() throws Exception {
        Product product = new Product("Phone", "Smart phone", new BigDecimal("199.00"), 4, "Electronics");
        product.setId(3L);
        product.setImageUrl("/uploads/phone.png");
        product.setCategoryId(2L);
        when(productRepository.findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase("phone", "phone"))
                .thenReturn(java.util.List.of(product));

        mockMvc.perform(get("/api/products/search").param("keyword", "phone"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].quantity").value(4))
                .andExpect(jsonPath("$[0].image").value("/uploads/phone.png"))
                .andExpect(jsonPath("$[0].categoryId").value(2))
                .andExpect(jsonPath("$[0].status").value(true));
    }

    @Test
    void searchExcludesInactiveProducts() throws Exception {
        Product inactive = new Product("Phone", "Smart phone", new BigDecimal("199.00"), 4, "Electronics");
        inactive.setStatus(false);
        when(productRepository.findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase("phone", "phone"))
                .thenReturn(java.util.List.of(inactive));

        mockMvc.perform(get("/api/products/search").param("keyword", "phone"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void insertReturnsCreatedProduct() throws Exception {
        Product savedProduct = new Product("Keyboard", "Mechanical keyboard",
                new BigDecimal("49.99"), 10, "Accessories");
        savedProduct.setId(7L);
        when(productRepository.save(any(Product.class))).thenReturn(savedProduct);
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        mockMvc.perform(post("/api/products")
                        .session(adminSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Keyboard",
                                  "price": 49.99,
                                  "qty": 10
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.name").value("Keyboard"))
                .andExpect(jsonPath("$.qty").value(10));
    }

    @Test
    void insertAcceptsQuantityAliasForStock() throws Exception {
        Product savedProduct = new Product("Keyboard", null, new BigDecimal("49.99"), 6);
        savedProduct.setId(8L);
        when(productRepository.save(any(Product.class))).thenReturn(savedProduct);
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        mockMvc.perform(post("/api/products")
                        .session(adminSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Keyboard",
                                  "price": 49.99,
                                  "quantity": 6
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantity").value(6))
                .andExpect(jsonPath("$.qty").value(6));
    }

    @Test
    void updateChangesExistingProduct() throws Exception {
        Product existingProduct = new Product("Old name", "Old description",
                new BigDecimal("10.00"), 2, "Accessories");
        existingProduct.setId(7L);
        when(productRepository.findById(7L)).thenReturn(Optional.of(existingProduct));
        when(productRepository.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        mockMvc.perform(put("/api/products/7")
                        .session(adminSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "New name",
                                  "price": 25.50,
                                  "qty": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.name").value("New name"))
                .andExpect(jsonPath("$.qty").value(5));
    }

    @Test
    void deleteReturnsNotFoundWhenProductDoesNotExist() throws Exception {
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);
        when(productRepository.existsById(99L)).thenReturn(false);

        mockMvc.perform(delete("/api/products/99").session(adminSession()))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteRemovesExistingProduct() throws Exception {
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);
        when(productRepository.existsById(7L)).thenReturn(true);

        mockMvc.perform(delete("/api/products/7").session(adminSession()))
                .andExpect(status().isNoContent());

        verify(productRepository).deleteById(7L);
    }

    @Test
    void insertRequiresAdministratorSession() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Keyboard",
                                  "price": 49.99,
                                  "qty": 10
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpSession adminSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");
        return session;
    }
}
