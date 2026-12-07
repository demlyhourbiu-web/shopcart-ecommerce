package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ShoppingCartItemRepository;
import com.example.myproject.twd.repository.AuctionRepository;
import com.example.myproject.twd.service.DashboardDataService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@Controller
@RequestMapping("/products")
public class ProductController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final DashboardDataService dashboardDataService;
    private final ShoppingCartItemRepository cartItemRepository;
    private final AuctionRepository auctionRepository;
    private final Path uploadDirectory;

    public ProductController(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            DashboardDataService dashboardDataService,
            ShoppingCartItemRepository cartItemRepository,
            AuctionRepository auctionRepository,
            @Value("${app.upload-dir:${user.dir}/uploads}") String uploadDirectory) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.dashboardDataService = dashboardDataService;
        this.cartItemRepository = cartItemRepository;
        this.auctionRepository = auctionRepository;
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
    }

    @GetMapping
    public String listProducts(
            @RequestParam(required = false) String category,
            HttpSession session,
            Model model) {
        String username = (String) session.getAttribute("username");
            if (username == null) {
            return "redirect:/login";
        }
            if (!dashboardDataService.populate(username, model, "products")) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
        if (category != null && !category.trim().isEmpty()) {
            model.addAttribute("selectedCategory", category.trim());
        }
        return "dashboard";
    }

    @PostMapping("/add")
    public String addProduct(
            @RequestParam String name,
            @RequestParam String description,
            @RequestParam BigDecimal price,
            @RequestParam Integer stock,
            @RequestParam String category,
            @RequestParam(required = false) String badge,
            @RequestParam(required = false) MultipartFile image,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        requireAdmin(session);

        com.example.myproject.twd.entity.Category selectedCategory = categoryRepository.findByNameIgnoreCase(category)
                .orElseThrow(() -> new IllegalArgumentException("Unknown product category: " + category));
        Product product = new Product(name, description, price, stock, selectedCategory.getName());
        product.setCategoryId(selectedCategory.getId());
        if (badge != null && !badge.isBlank()) {
            product.setBadge(badge);
        }
        if (image != null && !image.isEmpty()) {
            product.setImageUrl(saveImage(image));
        }
        productRepository.save(product);
        redirectAttributes.addFlashAttribute("success", "Product \"" + name + "\" added successfully!");
        return "redirect:/products";
    }

    @PostMapping("/edit/{id}")
    public String editProduct(
            @PathVariable Long id,
            @RequestParam String name,
            @RequestParam(required = false) String description,
            @RequestParam BigDecimal price,
            @RequestParam Integer stock,
            @RequestParam String category,
            @RequestParam(required = false) String badge,
            @RequestParam(required = false) MultipartFile image,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        requireAdmin(session);

        Product product = productRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + id));
        com.example.myproject.twd.entity.Category selectedCategory = categoryRepository.findByNameIgnoreCase(category)
                .orElseThrow(() -> new IllegalArgumentException("Unknown product category: " + category));

        product.setName(name);
        product.setDescription(description);
        product.setPrice(price);
        product.setStock(stock);
        product.setCategory(selectedCategory.getName());
        product.setCategoryId(selectedCategory.getId());
        product.setBadge(badge != null && !badge.isBlank() ? badge : null);
        if (image != null && !image.isEmpty()) {
            product.setImageUrl(saveImage(image));
        }
        productRepository.save(product);
        redirectAttributes.addFlashAttribute("success", "Product \"" + name + "\" updated successfully!");
        return "redirect:/products";
    }

    private String saveImage(MultipartFile image) {
        if (image.getSize() > 5 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image must be 5 MB or smaller");
        }

        String extension = switch (image.getContentType() == null ? "" : image.getContentType().toLowerCase()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Only JPEG, PNG, WebP, or GIF images are allowed");
        };

        String fileName = UUID.randomUUID() + extension;
        try {
            Files.createDirectories(uploadDirectory);
            image.transferTo(uploadDirectory.resolve(fileName));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to save product image", e);
        }
        return "/uploads/" + fileName;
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

    @PostMapping("/delete/{id}")
    public String deleteProduct(@PathVariable Long id, HttpSession session, RedirectAttributes redirectAttributes) {
        requireAdmin(session);

        if (cartItemRepository.existsByProductId(id) || auctionRepository.existsByProductId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Product is referenced by a cart or auction");
        }
        productRepository.findById(id).ifPresent(p -> {
            productRepository.delete(p);
            redirectAttributes.addFlashAttribute("success", "Product \"" + p.getName() + "\" deleted successfully!");
        });
        return "redirect:/products";
    }
}
