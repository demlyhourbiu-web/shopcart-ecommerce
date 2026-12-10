package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.ProductReview;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ProductReviewRepository;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.stream.Collectors;

@Controller
public class ShopController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductReviewRepository productReviewRepository;
    private final ShoppingCartService shoppingCartService;
    private final UserService userService;

    public ShopController(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ProductReviewRepository productReviewRepository,
            ShoppingCartService shoppingCartService,
            UserService userService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productReviewRepository = productReviewRepository;
        this.shoppingCartService = shoppingCartService;
        this.userService = userService;
    }

    private CartDto getCart(HttpSession session) {
        return shoppingCartService.resolveWebCart(session);
    }

    @GetMapping("/")
    public String index() {
        return "redirect:/shop";
    }

    @GetMapping("/shop")
    public String shop(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String color,
            @RequestParam(required = false) String material,
            @RequestParam(required = false) String offer,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String sort,
            @RequestHeader(value = "X-Requested-With", required = false) String requestedWith,
            HttpSession session,
            Model model) {

        List<Product> allProducts = productRepository.findAll().stream()
                .filter(product -> !Boolean.FALSE.equals(product.getStatus()))
                .toList();
        List<Product> products = new ArrayList<>(allProducts);

        // Filter by Category if provided
        if (category != null && !category.isBlank() && !"all".equalsIgnoreCase(category)) {
            products = products.stream()
                    .filter(p -> category.equalsIgnoreCase(p.getCategory()))
                    .collect(Collectors.toList());
        }

        // Filter by Type (Wireless, Over-Ear, In-Ear, Wired, Noise Canceling)
        if (type != null && !type.isBlank() && !"all".equalsIgnoreCase(type)) {
            products = products.stream()
                    .filter(p -> p.getType() != null && p.getType().equalsIgnoreCase(type))
                    .collect(Collectors.toList());
        }

        // Filter by Color
        if (color != null && !color.isBlank() && !"all".equalsIgnoreCase(color)) {
            products = products.stream()
                    .filter(p -> p.getColor() != null && p.getColor().toLowerCase().contains(color.toLowerCase()))
                    .collect(Collectors.toList());
        }

        // Filter by Material
        if (material != null && !material.isBlank() && !"all".equalsIgnoreCase(material)) {
            products = products.stream()
                    .filter(p -> p.getMaterial() != null && p.getMaterial().toLowerCase().contains(material.toLowerCase()))
                    .collect(Collectors.toList());
        }

        // Filter by Offer / Badge
        if (offer != null && !offer.isBlank() && !"all".equalsIgnoreCase(offer)) {
            String selectedOffer = "50".equals(offer) ? "50% Off" : offer.trim();
            products = products.stream()
                    .filter(p -> p.getBadge() != null && p.getBadge().equalsIgnoreCase(selectedOffer))
                    .collect(Collectors.toList());
        }

        // Search Keyword
        if (search != null && !search.isBlank()) {
            String q = search.toLowerCase();
            products = products.stream()
                    .filter(p -> (p.getName() != null && p.getName().toLowerCase().contains(q)) ||
                                 (p.getDescription() != null && p.getDescription().toLowerCase().contains(q)))
                    .collect(Collectors.toList());
        }

        // Sorting
        if ("price-asc".equals(sort)) {
            products.sort(Comparator.comparing(Product::getPrice));
        } else if ("price-desc".equals(sort)) {
            products.sort(Comparator.comparing(Product::getPrice).reversed());
        } else if ("rating".equals(sort)) {
            products.sort(Comparator.comparing(Product::getRating).reversed());
        }

        List<Category> categories = categoryRepository.findAll();
        Map<String, Long> categoryCounts = allProducts.stream()
                .filter(product -> product.getCategory() != null)
                .collect(Collectors.groupingBy(Product::getCategory, Collectors.counting()));
        CartDto cart = getCart(session);

        model.addAttribute("products", products);
        model.addAttribute("categories", categories);
        model.addAttribute("categoryCounts", categoryCounts);
        model.addAttribute("cart", cart);
        model.addAttribute("cartCount", cart.getTotalQuantity());
        model.addAttribute("selectedCategory", category);
        model.addAttribute("selectedType", type);
        model.addAttribute("selectedColor", color);
        model.addAttribute("selectedMaterial", material);
        model.addAttribute("selectedOffer", offer);
        model.addAttribute("searchQuery", search);
        model.addAttribute("selectedSort", sort);
        model.addAttribute("username", session.getAttribute("username"));
        model.addAttribute("profileImageUrl", AuthSessionSupport.resolveProfileImageUrl(session, userService));
        model.addAttribute("isAdmin", userService.isAdmin((String) session.getAttribute("username")));

        // If AJAX request, return only the product catalog fragment without re-rendering the whole page
        if ("XMLHttpRequest".equalsIgnoreCase(requestedWith)) {
            return "shop :: productCatalogSection";
        }

        return "shop";
    }

    @GetMapping("/shop/product/{id}")
    public String productDetail(@PathVariable Long id, HttpSession session, Model model) {
        Product product = productRepository.findById(id)
                .filter(candidate -> !Boolean.FALSE.equals(candidate.getStatus()))
                .orElse(null);
        if (product == null) {
            return "redirect:/shop";
        }

        List<Product> relatedProducts = productRepository.findAll().stream()
                .filter(candidate -> !Boolean.FALSE.equals(candidate.getStatus()))
                .filter(p -> !p.getId().equals(id))
                .limit(5)
                .collect(Collectors.toList());

        CartDto cart = getCart(session);
        List<ProductReview> reviews = productReviewRepository.findByProductIdOrderByCreatedAtDesc(id);

        model.addAttribute("product", product);
        model.addAttribute("relatedProducts", relatedProducts);
        model.addAttribute("reviews", reviews);
        model.addAttribute("loggedIn", session.getAttribute("userId") instanceof Long);
        model.addAttribute("cart", cart);
        model.addAttribute("cartCount", cart.getTotalQuantity());
        model.addAttribute("username", session.getAttribute("username"));
        model.addAttribute("profileImageUrl", AuthSessionSupport.resolveProfileImageUrl(session, userService));
        model.addAttribute("isAdmin", userService.isAdmin((String) session.getAttribute("username")));

        return "product-detail";
    }

    @PostMapping("/shop/product/{id}/review")
    public String submitReview(
            @PathVariable Long id,
            @RequestParam Integer rating,
            @RequestParam String comment,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        Object rawUserId = session.getAttribute("userId");
        if (!(rawUserId instanceof Long userId)) {
            redirectAttributes.addFlashAttribute("error", "Please sign in before writing a review.");
            return "redirect:/login";
        }
        Product product = productRepository.findById(id)
                .filter(candidate -> !Boolean.FALSE.equals(candidate.getStatus()))
                .orElse(null);
        if (product == null) {
            return "redirect:/shop";
        }

        String trimmedComment = comment != null ? comment.trim() : "";
        if (rating == null || rating < 1 || rating > 5 || trimmedComment.isEmpty()) {
            redirectAttributes.addFlashAttribute("reviewError", "Please select a rating (1-5) and enter your review.");
            return "redirect:/shop/product/" + id;
        }

        User user = userService.findById(userId).orElse(null);
        String reviewerName = user != null && user.getFullName() != null && !user.getFullName().isBlank()
                ? user.getFullName()
                : (user != null ? user.getUsername() : String.valueOf(session.getAttribute("username")));

        ProductReview review = new ProductReview();
        review.setProductId(id);
        review.setUserId(userId);
        review.setReviewerName(reviewerName);
        review.setRating(rating);
        review.setComment(trimmedComment.length() > 1000 ? trimmedComment.substring(0, 1000) : trimmedComment);
        review.setCreatedAt(LocalDateTime.now());
        productReviewRepository.save(review);

        List<ProductReview> allReviews = productReviewRepository.findByProductIdOrderByCreatedAtDesc(id);
        double average = allReviews.stream().mapToInt(ProductReview::getRating).average().orElse(5.0);
        product.setReviewsCount(allReviews.size());
        product.setRating(Math.round(average * 10.0) / 10.0);
        productRepository.save(product);

        redirectAttributes.addFlashAttribute("reviewSuccess", "Thank you for your review!");
        return "redirect:/shop/product/" + id;
    }
}
