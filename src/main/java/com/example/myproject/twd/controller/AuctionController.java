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
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/auctions")
public class AuctionController {

    private final AuctionService auctionService;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final ShoppingCartService shoppingCartService;
    private final UserService userService;

    public AuctionController(
            AuctionService auctionService,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            UserRepository userRepository,
            ShoppingCartService shoppingCartService,
            UserService userService) {
        this.auctionService = auctionService;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.shoppingCartService = shoppingCartService;
        this.userService = userService;
    }

    @GetMapping
    public String listAuctions(
            @RequestParam(required = false, defaultValue = "all") String status,
            HttpSession session,
            Model model) {
        auctionService.closeExpiredAuctions();
        LocalDateTime now = LocalDateTime.now();
        List<Auction> allAuctions = auctionService.getAuctions();
        Map<Long, Product> productsById = productRepository.findAll().stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        Map<Long, AuctionWinner> winnersByAuctionId = auctionService.getWinners().stream()
                .collect(Collectors.toMap(AuctionWinner::getAuctionId, Function.identity(), (a, b) -> a));

        Set<Long> winnerUserIds = winnersByAuctionId.values().stream()
                .map(AuctionWinner::getUserId)
                .collect(Collectors.toSet());
        Map<Long, String> winnerNames = resolveDisplayNames(winnerUserIds);

        String normalizedStatus = status == null ? "all" : status.trim().toUpperCase(Locale.ROOT);
        List<AuctionCardView> cards = allAuctions.stream()
                .map(auction -> toCardView(
                        auction,
                        productsById.get(auction.getProductId()),
                        winnersByAuctionId.get(auction.getId()),
                        winnerNames,
                        now))
                .filter(card -> "ALL".equals(normalizedStatus) || normalizedStatus.equals(card.status()))
                .toList();

        long activeCount = allAuctions.stream()
                .filter(a -> "ACTIVE".equals(effectiveStatus(a, now)))
                .count();
        long scheduledCount = allAuctions.stream()
                .filter(a -> "SCHEDULED".equals(effectiveStatus(a, now)))
                .count();
        long endedCount = allAuctions.stream()
                .filter(a -> "ENDED".equals(effectiveStatus(a, now)))
                .count();

        addStorefrontModelAttributes(session, model);
        model.addAttribute("auctions", cards);
        model.addAttribute("selectedStatus", normalizedStatus);
        model.addAttribute("activeCount", activeCount);
        model.addAttribute("scheduledCount", scheduledCount);
        model.addAttribute("endedCount", endedCount);
        model.addAttribute("totalAuctionsCount", allAuctions.size());
        return "auctions";
    }

    @GetMapping("/{id}")
    public String auctionDetail(@PathVariable Long id, HttpSession session, Model model) {
        auctionService.closeExpiredAuctions();
        Auction auction = auctionService.getAuction(id);
        Product product = productRepository.findById(auction.getProductId()).orElse(null);
        List<Bid> bids = auctionService.getBids(id);
        AuctionWinner winner = auctionService.getWinner(id).orElse(null);

        Set<Long> userIds = bids.stream().map(Bid::getUserId).collect(Collectors.toSet());
        if (winner != null) {
            userIds.add(winner.getUserId());
        }
        Map<Long, String> bidderNames = resolveDisplayNames(userIds);
        List<BidHistoryView> bidHistory = bids.stream()
                .map(bid -> new BidHistoryView(
                        bid.getId(),
                        bidderNames.getOrDefault(bid.getUserId(), "User #" + bid.getUserId()),
                        bid.getAmount(),
                        bid.getCreatedAt()))
                .toList();

        LocalDateTime now = LocalDateTime.now();
        String status = effectiveStatus(auction, now);
        long remainingSeconds = computeRemainingSeconds(status, auction, now);
        Object rawUserId = session.getAttribute("userId");
        Long currentUserId = rawUserId instanceof Long uid ? uid : null;

        addStorefrontModelAttributes(session, model);
        model.addAttribute("auction", auction);
        model.addAttribute("product", product);
        model.addAttribute("effectiveStatus", status);
        model.addAttribute("remainingSeconds", remainingSeconds);
        model.addAttribute("bids", bidHistory);
        model.addAttribute("highestBidderName", bidHistory.isEmpty() ? null : bidHistory.get(0).bidderName());
        model.addAttribute("winner", winner);
        model.addAttribute("winnerName",
                winner != null ? bidderNames.getOrDefault(winner.getUserId(), "User #" + winner.getUserId()) : null);
        model.addAttribute("suggestedBid", auction.getCurrentPrice().add(BigDecimal.ONE));
        model.addAttribute("loggedIn", currentUserId != null);
        model.addAttribute("isSeller", currentUserId != null && currentUserId.equals(auction.getSellerUserId()));
        model.addAttribute("isWinner", winner != null && currentUserId != null && currentUserId.equals(winner.getUserId()));
        return "auction-detail";
    }

    @PostMapping("/{id}/claim")
    public String claimWonAuction(
            @PathVariable Long id,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        Object rawUserId = session.getAttribute("userId");
        if (!(rawUserId instanceof Long userId)) {
            redirectAttributes.addFlashAttribute("error", "Please sign in to claim your won auction.");
            return "redirect:/login";
        }
        Auction auction = auctionService.getAuction(id);
        AuctionWinner winner = auctionService.getWinner(id).orElse(null);
        if (winner == null || !userId.equals(winner.getUserId())) {
            redirectAttributes.addFlashAttribute("error", "Only the winning bidder can claim this auction item.");
            return "redirect:/auctions/" + id;
        }
        try {
            shoppingCartService.addWonAuctionItem(session, userId, auction.getProductId(), id);
            return "redirect:/checkout";
        } catch (ResponseStatusException e) {
            redirectAttributes.addFlashAttribute("error",
                    e.getReason() != null ? e.getReason() : "Unable to add auction item to checkout.");
            return "redirect:/auctions/" + id;
        }
    }

    @PostMapping("/{id}/bid")
    public String placeBid(
            @PathVariable Long id,
            @RequestParam(required = false) BigDecimal amount,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        Object rawUserId = session.getAttribute("userId");
        if (!(rawUserId instanceof Long userId)) {
            redirectAttributes.addFlashAttribute("error", "Please sign in before placing a bid.");
            return "redirect:/login";
        }
        if (amount == null) {
            redirectAttributes.addFlashAttribute("error", "Please enter a valid bid amount.");
            return "redirect:/auctions/" + id;
        }
        try {
            auctionService.placeBid(id, userId, amount);
            redirectAttributes.addFlashAttribute("success", "Bid placed successfully for $" + amount + "!");
        } catch (ResponseStatusException e) {
            redirectAttributes.addFlashAttribute("error",
                    e.getReason() != null ? e.getReason() : "Unable to place bid.");
        }
        return "redirect:/auctions/" + id;
    }

    private void addStorefrontModelAttributes(HttpSession session, Model model) {
        CartDto cart = shoppingCartService.resolveWebCart(session);
        String username = (String) session.getAttribute("username");
        model.addAttribute("categories", categoryRepository.findAll());
        model.addAttribute("cart", cart);
        model.addAttribute("cartCount", cart.getTotalQuantity());
        model.addAttribute("username", username);
        model.addAttribute("profileImageUrl", AuthSessionSupport.resolveProfileImageUrl(session, userService));
        model.addAttribute("isAdmin", userService.isAdmin(username));
    }

    private Map<Long, String> resolveDisplayNames(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userRepository.findAllById(userIds)) {
            String displayName = user.getFullName() != null && !user.getFullName().isBlank()
                    ? user.getFullName() + " (@" + user.getUsername() + ")"
                    : "@" + user.getUsername();
            names.put(user.getId(), displayName);
        }
        return names;
    }

    private AuctionCardView toCardView(
            Auction auction,
            Product product,
            AuctionWinner winner,
            Map<Long, String> winnerNames,
            LocalDateTime now) {
        String status = effectiveStatus(auction, now);
        int bidCount = auctionService.getBids(auction.getId()).size();
        return new AuctionCardView(
                auction.getId(),
                auction.getProductId(),
                product != null ? product.getName() : "Product #" + auction.getProductId(),
                product != null ? product.getImageUrl() : null,
                product != null ? product.getCategory() : "General",
                product != null ? product.getPrice() : null,
                auction.getStartingPrice(),
                auction.getCurrentPrice(),
                auction.getStartsAt(),
                auction.getEndsAt(),
                status,
                bidCount,
                winner != null ? winnerNames.getOrDefault(winner.getUserId(), "User #" + winner.getUserId()) : null,
                winner != null ? winner.getAmount() : null,
                computeRemainingSeconds(status, auction, now)
        );
    }

    private long computeRemainingSeconds(String status, Auction auction, LocalDateTime now) {
        if ("ACTIVE".equals(status) && auction.getEndsAt() != null) {
            return Math.max(0L, Duration.between(now, auction.getEndsAt()).getSeconds());
        }
        if ("SCHEDULED".equals(status) && auction.getStartsAt() != null) {
            return Math.max(0L, Duration.between(now, auction.getStartsAt()).getSeconds());
        }
        return 0L;
    }

    private String effectiveStatus(Auction auction, LocalDateTime now) {
        if ("ENDED".equalsIgnoreCase(auction.getStatus()) || !now.isBefore(auction.getEndsAt())) {
            return "ENDED";
        }
        if (now.isBefore(auction.getStartsAt())) {
            return "SCHEDULED";
        }
        return "ACTIVE";
    }

    public record AuctionCardView(
            Long id,
            Long productId,
            String productName,
            String productImage,
            String productCategory,
            BigDecimal retailPrice,
            BigDecimal startingPrice,
            BigDecimal currentPrice,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            String status,
            int bidCount,
            String winnerName,
            BigDecimal winningAmount,
            long remainingSeconds) {
    }

    public record BidHistoryView(
            Long id,
            String bidderName,
            BigDecimal amount,
            LocalDateTime createdAt) {
    }
}
