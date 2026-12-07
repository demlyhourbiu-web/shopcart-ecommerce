package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.AuctionRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ShoppingCartItemRepository;
import com.example.myproject.twd.service.DashboardDataService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import com.fasterxml.jackson.annotation.JsonAlias;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/products")
public class ProductApiController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ShoppingCartItemRepository cartItemRepository;
    private final AuctionRepository auctionRepository;
    private final DashboardDataService dashboardDataService;

    public ProductApiController(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ShoppingCartItemRepository cartItemRepository,
            AuctionRepository auctionRepository,
            DashboardDataService dashboardDataService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.cartItemRepository = cartItemRepository;
        this.auctionRepository = auctionRepository;
        this.dashboardDataService = dashboardDataService;
    }

    @GetMapping
    public List<ProductResponse> getAll() {
        return productRepository.findAll().stream()
                .filter(product -> !Boolean.FALSE.equals(product.getStatus()))
                .map(ProductResponse::from)
                .toList();
    }

    @GetMapping("/search")
    public List<ProductResponse> search(@RequestParam String keyword) {
        String query = keyword.trim();
        if (query.isEmpty()) {
            return List.of();
        }
        return productRepository.findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase(query, query)
                .stream()
                .filter(product -> !Boolean.FALSE.equals(product.getStatus()))
                .map(ProductResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getById(@PathVariable Long id) {
        return productRepository.findById(id)
                .filter(product -> !Boolean.FALSE.equals(product.getStatus()))
                .map(ProductResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<ProductResponse> insert(
            @Valid @RequestBody ProductRequest request,
            HttpSession session) {
        requireAdmin(session);
        Product product = new Product(request.name(), null, request.price(), request.qty());
        product.setDescription(request.description());
        product.setImageUrl(request.image());
        product.setStatus(request.status() == null || request.status());
        if (request.categoryId() != null) {
            Category category = categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category not found"));
            product.setCategoryId(category.getId());
            product.setCategory(category.getName());
        } else if (request.category() != null && !request.category().isBlank()) {
            product.setCategory(request.category().trim());
        }
        Product savedProduct = productRepository.save(product);
        return ResponseEntity.status(HttpStatus.CREATED).body(ProductResponse.from(savedProduct));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody ProductRequest request,
            HttpSession session) {
        requireAdmin(session);
        return productRepository.findById(id)
                .map(existingProduct -> {
                    existingProduct.setName(request.name());
                    existingProduct.setPrice(request.price());
                    existingProduct.setStock(request.qty());
                    if (request.description() != null) existingProduct.setDescription(request.description());
                    if (request.image() != null) existingProduct.setImageUrl(request.image());
                    if (request.status() != null) existingProduct.setStatus(request.status());
                    if (request.categoryId() != null) {
                        Category category = categoryRepository.findById(request.categoryId())
                                .orElseThrow(() -> new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST, "Category not found"));
                        existingProduct.setCategoryId(category.getId());
                        existingProduct.setCategory(category.getName());
                    } else if (request.category() != null && !request.category().isBlank()) {
                        existingProduct.setCategory(request.category().trim());
                        existingProduct.setCategoryId(null);
                    }
                    return ResponseEntity.ok(
                            ProductResponse.from(productRepository.save(existingProduct)));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpSession session) {
        requireAdmin(session);
        if (!productRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        if (cartItemRepository.existsByProductId(id) || auctionRepository.existsByProductId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Product is referenced by a cart or auction");
        }

        productRepository.deleteById(id);
        return ResponseEntity.noContent().build();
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

    public record ProductRequest(
            @NotBlank String name,
            @NotNull @DecimalMin("0.0") BigDecimal price,
            @JsonAlias("quantity") @NotNull @Min(0) Integer qty,
            String description,
            String image,
            String category,
            Long categoryId,
            Boolean status) {
    }

    public record ProductResponse(
            Long id, String name, String description, BigDecimal price, Integer qty,
            Integer quantity, String image, Long categoryId, String category, Boolean status) {
        private static ProductResponse from(Product product) {
            return new ProductResponse(
                    product.getId(),
                    product.getName(),
                    product.getDescription(),
                    product.getPrice(),
                    product.getStock(),
                    product.getStock(),
                    product.getImageUrl(),
                    product.getCategoryId(),
                    product.getCategory(),
                    product.getStatus());
        }
    }
}
