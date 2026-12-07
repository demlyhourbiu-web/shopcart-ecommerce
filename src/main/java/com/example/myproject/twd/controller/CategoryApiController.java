package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.service.ApiAccess;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
public class CategoryApiController {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ApiAccess apiAccess;

    public CategoryApiController(
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            ApiAccess apiAccess) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.apiAccess = apiAccess;
    }

    @GetMapping
    public List<Category> getAll() {
        return categoryRepository.findAll();
    }

    @GetMapping("/{id}")
    public Category getById(@PathVariable Long id) {
        return findCategory(id);
    }

    @PostMapping
    public ResponseEntity<Category> create(
            @Valid @RequestBody CategoryRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        ensureUniqueName(request.name(), null);
        Category category = new Category(request.name().trim(), "0 Items", normalizedIcon(request.icon()));
        return ResponseEntity.status(HttpStatus.CREATED).body(categoryRepository.save(category));
    }

    @PutMapping("/{id}")
    public Category update(
            @PathVariable Long id,
            @Valid @RequestBody CategoryRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        Category category = findCategory(id);
        ensureUniqueName(request.name(), id);
        String oldName = category.getName();
        category.setName(request.name().trim());
        if (request.icon() != null) category.setIcon(normalizedIcon(request.icon()));
        productRepository.findByCategoryId(id).forEach(product -> product.setCategory(category.getName()));
        List<com.example.myproject.twd.entity.Product> legacyProducts =
                productRepository.findByCategoryIgnoreCase(oldName);
        legacyProducts.forEach(product -> {
            product.setCategory(category.getName());
            if (product.getCategoryId() == null) product.setCategoryId(id);
        });
        productRepository.saveAll(legacyProducts);
        productRepository.saveAll(productRepository.findByCategoryId(id));
        return categoryRepository.save(category);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        Category category = findCategory(id);
        if (productRepository.existsByCategoryId(id)
                || !productRepository.findByCategoryIgnoreCase(category.getName()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category still has products");
        }
        categoryRepository.delete(category);
        return ResponseEntity.noContent().build();
    }

    private Category findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));
    }

    private void ensureUniqueName(String name, Long currentId) {
        categoryRepository.findByNameIgnoreCase(name.trim()).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Category name already exists");
            }
        });
    }

    private String normalizedIcon(String icon) {
        return icon == null || icon.isBlank() ? "bi-tag" : icon.trim();
    }

    public record CategoryRequest(@NotBlank @Size(max = 100) String name, @Size(max = 255) String icon) {
    }
}
