package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.ProductReview;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ProductReviewRepository;
import com.example.myproject.twd.service.AuctionService;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Controller
public class ShopController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductReviewRepository productReviewRepository;
    private final ShoppingCartService shoppingCartService;
    private final UserService userService;
    private final AuctionService auctionService;
    private final OrderRepository orderRepository;

    public ShopController(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ProductReviewRepository productReviewRepository,
            ShoppingCartService shoppingCartService,
            UserService userService,
            AuctionService auctionService,
            OrderRepository orderRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productReviewRepository = productReviewRepository;
        this.shoppingCartService = shoppingCartService;
        this.userService = userService;
        this.auctionService = auctionService;
        this.orderRepository = orderRepository;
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
        Map<Long, Long> soldUnitsByProductId = computeSoldUnitsMap();
        List<Product> bestSellers = rankBestSellers(allProducts, soldUnitsByProductId);
        List<Product> products = new ArrayList<>(allProducts);
        boolean hasSearch = search != null && !search.isBlank();
        boolean hasCategory = category != null && !category.isBlank() && !"all".equalsIgnoreCase(category);
        boolean hasColor = color != null && !color.isBlank() && !"all".equalsIgnoreCase(color);
        boolean hasMaterial = material != null && !material.isBlank() && !"all".equalsIgnoreCase(material);
        boolean isFiftyOffer = "50".equals(offer) || "50% Off".equalsIgnoreCase(offer != null ? offer.trim() : "");

        // Filter by Category if provided
        if (hasCategory) {
            products = products.stream()
                    .filter(p -> category.equalsIgnoreCase(p.getCategory()))
                    .collect(Collectors.toList());
        }

        // Filter by Type (Wireless / Deals, Over-Ear / What's New, In-Ear, Wired, Noise Canceling)
        if (type != null && !type.isBlank() && !"all".equalsIgnoreCase(type)) {
            String trimmedType = type.trim();
            List<Product> exactMatches = products.stream()
                    .filter(p -> p.getType() != null && p.getType().equalsIgnoreCase(trimmedType))
                    .collect(Collectors.toList());
            if (!hasSearch && !hasCategory && !hasColor && !hasMaterial && exactMatches.size() < 4) {
                products = padNarrowResults(exactMatches, trimmedType, bestSellers, allProducts, 8);
            } else {
                products = exactMatches;
            }
        }

        // Filter by Color
        if (hasColor) {
            products = products.stream()
                    .filter(p -> p.getColor() != null && p.getColor().toLowerCase().contains(color.toLowerCase()))
                    .collect(Collectors.toList());
        }

        // Filter by Material
        if (hasMaterial) {
            products = products.stream()
                    .filter(p -> p.getMaterial() != null && p.getMaterial().toLowerCase().contains(material.toLowerCase()))
                    .collect(Collectors.toList());
        }

        // Filter by Offer / Badge
        if (offer != null && !offer.isBlank() && !"all".equalsIgnoreCase(offer)) {
            String selectedOffer = "50".equals(offer) ? "50% Off" : offer.trim();
            List<Product> offerMatches = products.stream()
                    .filter(p -> p.getBadge() != null && p.getBadge().equalsIgnoreCase(selectedOffer))
                    .collect(Collectors.toList());
            if (isFiftyOffer && !hasSearch && !hasCategory && !hasColor && !hasMaterial) {
                products = buildFiftyPromoProducts(offerMatches, bestSellers, 8);
            } else {
                products = offerMatches;
            }
        }

        // Search Keyword
        if (hasSearch) {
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

        List<ActiveAuctionPromoCard> activeAuctions = loadActiveAuctionCards(allProducts);
        List<Product> promoProducts = buildFiftyPromoProducts(List.of(), bestSellers, 6);
        List<HeroCategorySlide> heroSlides = buildHeroCategorySlides(categories, bestSellers, soldUnitsByProductId);
        boolean isDefaultHomepage = !hasCategory && (type == null || type.isBlank()) && !hasColor && !hasMaterial
                && (offer == null || offer.isBlank()) && !hasSearch && (sort == null || sort.isBlank());

        model.addAttribute("products", products);
        model.addAttribute("heroSlides", heroSlides);
        model.addAttribute("promoProducts", promoProducts);
        model.addAttribute("activeAuctions", activeAuctions);
        model.addAttribute("isDefaultHomepage", isDefaultHomepage);
        model.addAttribute("isFiftyOffer", isFiftyOffer);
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

    private Map<Long, Long> computeSoldUnitsMap() {
        Map<Long, Long> sold = new HashMap<>();
        try {
            for (Order order : orderRepository.findAllByOrderByCreatedAtDesc()) {
                if ("CANCELLED".equalsIgnoreCase(order.getStatus()) || order.getItems() == null) {
                    continue;
                }
                for (OrderItem item : order.getItems()) {
                    if (item.getProductId() != null) {
                        long qty = item.getQuantity() != null ? item.getQuantity() : 1L;
                        sold.merge(item.getProductId(), qty, Long::sum);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return sold;
    }

    private List<Product> rankBestSellers(List<Product> allProducts, Map<Long, Long> soldUnitsByProductId) {
        return allProducts.stream()
                .sorted(Comparator
                        .comparingLong((Product p) -> soldUnitsByProductId.getOrDefault(p.getId(), 0L)).reversed()
                        .thenComparingInt((Product p) -> promoBadgePriority(p.getBadge())).reversed()
                        .thenComparingInt((Product p) -> p.getReviewsCount() != null ? p.getReviewsCount() : 0).reversed()
                        .thenComparingDouble((Product p) -> p.getRating() != null ? p.getRating() : 0.0).reversed())
                .toList();
    }

    private int promoBadgePriority(String badge) {
        if (badge == null) return 0;
        String lower = badge.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("50%")) return 5;
        if (lower.contains("best seller")) return 4;
        if (lower.contains("hot deal") || lower.contains("sale") || lower.contains("30%")) return 3;
        if (lower.contains("popular") || lower.contains("trending") || lower.contains("new")) return 2;
        return 1;
    }

    private List<Product> buildFiftyPromoProducts(List<Product> seedMatches, List<Product> bestSellers, int limit) {
        List<Product> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Product p : seedMatches) {
            if (p.getId() != null && seen.add(p.getId())) {
                result.add(p);
            }
        }
        for (Product p : bestSellers) {
            if (p.getId() == null || seen.contains(p.getId())) continue;
            if (p.getBadge() != null && (p.getBadge().contains("50%") || p.getBadge().contains("30%")
                    || p.getBadge().equalsIgnoreCase("Hot Deal")
                    || p.getBadge().equalsIgnoreCase("Sale")
                    || p.getBadge().equalsIgnoreCase("Best Seller"))) {
                seen.add(p.getId());
                result.add(p);
                if (result.size() >= limit) return result;
            }
        }
        for (Product p : bestSellers) {
            if (p.getId() != null && seen.add(p.getId())) {
                result.add(p);
                if (result.size() >= limit) break;
            }
        }
        return result;
    }

    private List<Product> padNarrowResults(
            List<Product> exactMatches,
            String requestedType,
            List<Product> bestSellers,
            List<Product> allProducts,
            int targetSize) {
        List<Product> combined = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Product p : exactMatches) {
            if (p.getId() != null && seen.add(p.getId())) {
                combined.add(p);
            }
        }

        List<Product> prioritized = new ArrayList<>(bestSellers);
        if ("Wireless".equalsIgnoreCase(requestedType)) {
            prioritized.sort(Comparator
                    .comparingInt((Product p) -> isDealLike(p) ? 1 : 0).reversed()
                    .thenComparingInt(p -> promoBadgePriority(p.getBadge())).reversed());
        } else if ("Over-Ear".equalsIgnoreCase(requestedType)) {
            prioritized.sort(Comparator
                    .comparingInt((Product p) -> isWhatsNewLike(p) ? 1 : 0).reversed()
                    .thenComparing(Comparator.comparing(Product::getId, Comparator.nullsLast(Comparator.reverseOrder()))));
        }

        for (Product candidate : prioritized) {
            if (combined.size() >= targetSize) break;
            if (candidate.getId() != null && seen.add(candidate.getId())) {
                combined.add(candidate);
            }
        }
        for (Product candidate : allProducts) {
            if (combined.size() >= targetSize) break;
            if (candidate.getId() != null && seen.add(candidate.getId())) {
                combined.add(candidate);
            }
        }
        return combined;
    }

    private boolean isDealLike(Product p) {
        if (p.getBadge() != null) {
            String b = p.getBadge().toLowerCase(Locale.ROOT);
            if (b.contains("off") || b.contains("deal") || b.contains("sale") || b.contains("best") || b.contains("popular")) {
                return true;
            }
        }
        return "Headphone".equalsIgnoreCase(p.getCategory());
    }

    private boolean isWhatsNewLike(Product p) {
        if (p.getBadge() != null) {
            String b = p.getBadge().toLowerCase(Locale.ROOT);
            if (b.contains("new") || b.contains("trending") || b.contains("popular")) {
                return true;
            }
        }
        return p.getType() != null && (p.getType().equalsIgnoreCase("Over-Ear")
                || p.getType().equalsIgnoreCase("Noise Canceling")
                || p.getType().equalsIgnoreCase("Wireless"));
    }

    private List<ActiveAuctionPromoCard> loadActiveAuctionCards(List<Product> allProducts) {
        auctionService.closeExpiredAuctions();
        LocalDateTime now = LocalDateTime.now();
        Map<Long, Product> productsById = allProducts.stream()
                .filter(p -> p.getId() != null)
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        return auctionService.getAuctions().stream()
                .filter(a -> !"ENDED".equalsIgnoreCase(a.getStatus())
                        && a.getStartsAt() != null && !now.isBefore(a.getStartsAt())
                        && a.getEndsAt() != null && now.isBefore(a.getEndsAt()))
                .map(a -> {
                    Product product = productsById.get(a.getProductId());
                    int bidCount = auctionService.getBids(a.getId()).size();
                    long remainingSeconds = Math.max(0L, Duration.between(now, a.getEndsAt()).getSeconds());
                    return new ActiveAuctionPromoCard(
                            a.getId(),
                            a.getProductId(),
                            product != null ? product.getName() : "Auction Item #" + a.getId(),
                            product != null ? product.getImageUrl() : null,
                            product != null ? product.getCategory() : "Auction",
                            product != null ? product.getPrice() : null,
                            a.getStartingPrice(),
                            a.getCurrentPrice(),
                            a.getEndsAt(),
                            remainingSeconds,
                            bidCount);
                })
                .toList();
    }

    private List<HeroCategorySlide> buildHeroCategorySlides(
            List<Category> categories,
            List<Product> bestSellers,
            Map<Long, Long> soldUnitsByProductId) {
        List<HeroCategorySlide> slides = new ArrayList<>();
        Set<String> seenCategories = new HashSet<>();

        for (Category category : categories) {
            if (category.getName() == null || category.getName().isBlank()) continue;
            String normalizedCat = category.getName().trim();
            if (!seenCategories.add(normalizedCat.toLowerCase(Locale.ROOT))) continue;

            Optional<Product> topProduct = bestSellers.stream()
                    .filter(p -> normalizedCat.equalsIgnoreCase(p.getCategory()))
                    .findFirst();
            if (topProduct.isPresent()) {
                Product p = topProduct.get();
                long soldUnits = p.getId() != null ? soldUnitsByProductId.getOrDefault(p.getId(), 0L) : 0L;
                slides.add(new HeroCategorySlide(
                        category.getId(),
                        normalizedCat,
                        category.getIcon() != null ? category.getIcon() : "bi-tag",
                        p.getId(),
                        p.getName(),
                        p.getDescription(),
                        p.getImageUrl(),
                        p.getPrice(),
                        p.getOriginalPrice(),
                        p.getBadge(),
                        p.getRating(),
                        p.getReviewsCount(),
                        soldUnits));
            }
        }
        return slides;
    }

    public record HeroCategorySlide(
            Long categoryId,
            String categoryName,
            String categoryIcon,
            Long productId,
            String productName,
            String productDescription,
            String productImageUrl,
            BigDecimal price,
            BigDecimal originalPrice,
            String badge,
            Double rating,
            Integer reviewsCount,
            long soldUnits) {
    }

    public record ActiveAuctionPromoCard(
            Long id,
            Long productId,
            String productName,
            String productImage,
            String productCategory,
            BigDecimal retailPrice,
            BigDecimal startingPrice,
            BigDecimal currentPrice,
            LocalDateTime endsAt,
            long remainingSeconds,
            int bidCount) {
    }
}
