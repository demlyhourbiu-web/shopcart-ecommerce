package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.service.DashboardDataService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CategoryController.class)
class CategoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CategoryRepository categoryRepository;

    @MockitoBean
    private ProductRepository productRepository;

    @MockitoBean
    private DashboardDataService dashboardDataService;

    @Test
    void adminCanEditCategoryAndSyncLinkedProducts() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        Category existing = new Category("Audio", "0 Items", "bi-headphones");
        existing.setId(5L);
        Product linked = new Product("Studio Headphones", "Over-ear", new BigDecimal("199.00"), 10, "Audio");
        linked.setCategoryId(5L);

        when(categoryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(categoryRepository.findByNameIgnoreCase("Audio Gear")).thenReturn(Optional.empty());
        when(productRepository.findByCategoryId(5L)).thenReturn(List.of(linked));
        when(productRepository.findByCategoryIgnoreCase("Audio")).thenReturn(List.of());

        mockMvc.perform(post("/categories/edit/5")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("name", "Audio Gear")
                        .param("icon", "bi-speaker"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/categories"))
                .andExpect(flash().attributeExists("success"));

        assertEquals("Audio Gear", existing.getName());
        assertEquals("bi-speaker", existing.getIcon());
        assertEquals("Audio Gear", linked.getCategory());
        verify(categoryRepository).save(existing);
    }

    @Test
    void rejectsDuplicateCategoryNameOnEdit() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("username", "admin");
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);

        Category existing = new Category("Audio", "0 Items", "bi-headphones");
        existing.setId(5L);
        Category other = new Category("Laptop", "0 Items", "bi-laptop");
        other.setId(2L);

        when(categoryRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(categoryRepository.findByNameIgnoreCase("Laptop")).thenReturn(Optional.of(other));

        mockMvc.perform(post("/categories/edit/5")
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "test-csrf"))
                        .param("_csrf", "test-csrf")
                        .param("name", "Laptop"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/categories"))
                .andExpect(flash().attributeExists("error"));
    }
}
