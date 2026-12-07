package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.service.DashboardDataService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;

@Controller
@RequestMapping("/categories")
public class CategoryController {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final DashboardDataService dashboardDataService;

    public CategoryController(
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            DashboardDataService dashboardDataService) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.dashboardDataService = dashboardDataService;
    }

    @GetMapping
    public String listCategories(HttpSession session, Model model) {
        String username = (String) session.getAttribute("username");
        if (username == null) {
            return "redirect:/login";
        }
        if (!dashboardDataService.populate(username, model, "categories")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return "dashboard";
    }

    @PostMapping("/add")
    public String addCategory(
            @RequestParam String name,
            @RequestParam(required = false, defaultValue = "bi-tag") String icon,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        requireAdmin(session);

        if (name == null || name.trim().isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Category name cannot be empty");
            return "redirect:/categories";
        }

        String trimmedName = name.trim();
        if (categoryRepository.findByNameIgnoreCase(trimmedName).isPresent()) {
            redirectAttributes.addFlashAttribute("error", "Category \"" + trimmedName + "\" already exists");
            return "redirect:/categories";
        }

        Category category = new Category(trimmedName, "0 Items", icon);
        categoryRepository.save(category);
        redirectAttributes.addFlashAttribute("success", "Category \"" + trimmedName + "\" created successfully!");
        return "redirect:/categories";
    }

    @PostMapping("/edit/{id}")
    @Transactional
    public String editCategory(
            @PathVariable Long id,
            @RequestParam String name,
            @RequestParam(required = false, defaultValue = "bi-tag") String icon,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        requireAdmin(session);

        if (name == null || name.trim().isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Category name cannot be empty");
            return "redirect:/categories";
        }

        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));

        String trimmedName = name.trim();
        Optional<Category> duplicate = categoryRepository.findByNameIgnoreCase(trimmedName);
        if (duplicate.isPresent() && !duplicate.get().getId().equals(id)) {
            redirectAttributes.addFlashAttribute("error", "Category \"" + trimmedName + "\" already exists");
            return "redirect:/categories";
        }

        String oldName = category.getName();
        category.setName(trimmedName);
        category.setIcon(icon == null || icon.isBlank() ? "bi-tag" : icon.trim());

        List<Product> linkedById = productRepository.findByCategoryId(id);
        linkedById.forEach(product -> product.setCategory(trimmedName));
        productRepository.saveAll(linkedById);

        List<Product> legacyProducts = productRepository.findByCategoryIgnoreCase(oldName);
        legacyProducts.forEach(product -> {
            product.setCategory(trimmedName);
            if (product.getCategoryId() == null) {
                product.setCategoryId(id);
            }
        });
        productRepository.saveAll(legacyProducts);

        categoryRepository.save(category);
        redirectAttributes.addFlashAttribute("success", "Category \"" + trimmedName + "\" updated successfully!");
        return "redirect:/categories";
    }

    @PostMapping("/delete/{id}")
    public String deleteCategory(
            @PathVariable Long id,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        requireAdmin(session);

        Category category = categoryRepository.findById(id).orElse(null);
        if (category != null && (productRepository.existsByCategoryId(id)
                || !productRepository.findByCategoryIgnoreCase(category.getName()).isEmpty())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category still has products");
        }
        categoryRepository.findById(id).ifPresent(cat -> {
            categoryRepository.delete(cat);
            redirectAttributes.addFlashAttribute("success", "Category \"" + cat.getName() + "\" deleted successfully!");
        });
        return "redirect:/categories";
    }

    private void requireAdmin(HttpSession session) {
        String username = (String) session.getAttribute("username");
        if (username == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        if (!dashboardDataService.isAdmin(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }
}
