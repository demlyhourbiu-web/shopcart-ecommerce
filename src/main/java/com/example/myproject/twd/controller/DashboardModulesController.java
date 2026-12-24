package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Bid;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.BidRepository;
import com.example.myproject.twd.repository.CustomerRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.repository.UserRepository;
import com.example.myproject.twd.service.AuctionService;
import com.example.myproject.twd.service.DashboardDataService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin/modules")
public class DashboardModulesController {

    private static final Set<String> MODULES =
            Set.of("customers", "payments", "auctions", "winners", "rest-api");

    private final DashboardDataService dashboardDataService;
    private final CustomerRepository customerRepository;
    private final PaymentRepository paymentRepository;
    private final AuctionService auctionService;
    private final BidRepository bidRepository;
    private final UserRepository userRepository;

    public DashboardModulesController(
            DashboardDataService dashboardDataService,
            CustomerRepository customerRepository,
            PaymentRepository paymentRepository,
            AuctionService auctionService,
            BidRepository bidRepository,
            UserRepository userRepository) {
        this.dashboardDataService = dashboardDataService;
        this.customerRepository = customerRepository;
        this.paymentRepository = paymentRepository;
        this.auctionService = auctionService;
        this.bidRepository = bidRepository;
        this.userRepository = userRepository;
    }

    @GetMapping({"", "/"})
    public String defaultModule(HttpSession session) {
        Object rawUsername = session.getAttribute("username");
        if (!(rawUsername instanceof String username)) {
            return "redirect:/login";
        }
        if (!dashboardDataService.isAdmin(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return "redirect:/admin/modules/customers";
    }

    @GetMapping("/{module}")
    public String module(
            @PathVariable String module,
            HttpSession session,
            Model model) {
        if (!MODULES.contains(module)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dashboard module not found");
        }
        String username = (String) session.getAttribute("username");
        if (username == null) {
            return "redirect:/login";
        }
        if (!dashboardDataService.populate(username, model, module)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        switch (module) {
            case "customers" -> {
                model.addAttribute("managedCustomers", customerRepository.findAll());
                model.addAttribute("registeredUsers", userRepository.findAll());
                model.addAttribute("currentAdminId", AuthSessionSupport.extractUserId(session));
                model.addAttribute("currentAdminUsername", username);
            }
            case "payments" -> {
                model.addAttribute("managedPayments", paymentRepository.findAllByOrderByCreatedAtDesc());
                model.addAttribute("ordersById", buildOrdersMap(model));
                model.addAttribute("paymentStatuses",
                        List.of("PENDING", "PAID", "DELIVERED", "FAILED", "REFUNDED", "CANCELLED", "EXPIRED", "UNPAID"));
            }
            case "auctions" -> {
                auctionService.closeExpiredAuctions();
                List<Auction> managedAuctions = auctionService.getAuctions();
                List<Bid> allBids = bidRepository.findAllByOrderByCreatedAtDesc();
                Map<Long, String> userDisplayNames = buildUserDisplayNamesMap(userRepository.findAll());
                Map<Long, Integer> bidCountByAuctionId = new HashMap<>();
                Map<Long, String> highestBidderByAuctionId = new HashMap<>();
                Map<Long, Bid> topBidByAuctionId = new HashMap<>();
                for (Bid bid : allBids) {
                    if (bid.getAuctionId() == null) continue;
                    bidCountByAuctionId.merge(bid.getAuctionId(), 1, Integer::sum);
                    topBidByAuctionId.merge(bid.getAuctionId(), bid, (existing, candidate) ->
                            candidate.getAmount() != null && (existing.getAmount() == null
                                    || candidate.getAmount().compareTo(existing.getAmount()) > 0)
                                    ? candidate : existing);
                }
                for (Map.Entry<Long, Bid> entry : topBidByAuctionId.entrySet()) {
                    Long uid = entry.getValue().getUserId();
                    highestBidderByAuctionId.put(entry.getKey(),
                            userDisplayNames.getOrDefault(uid, "User #" + uid));
                }
                model.addAttribute("managedAuctions", managedAuctions);
                model.addAttribute("productNamesById", buildProductNamesMap(model));
                model.addAttribute("productImagesById", buildProductImagesMap(model));
                model.addAttribute("bidCountByAuctionId", bidCountByAuctionId);
                model.addAttribute("highestBidderByAuctionId", highestBidderByAuctionId);
                model.addAttribute("serverNowIso",
                        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")));
                model.addAttribute("serverZoneId", ZoneId.systemDefault().getId());
            }
            case "winners" -> {
                auctionService.closeExpiredAuctions();
                List<AuctionWinner> winners = auctionService.getWinners();
                Map<Long, User> winnerUsersById = userRepository.findAll().stream()
                        .filter(u -> u.getId() != null)
                        .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
                Map<Long, Auction> winnerAuctionsById = auctionService.getAuctions().stream()
                        .filter(a -> a.getId() != null)
                        .collect(Collectors.toMap(Auction::getId, a -> a, (a, b) -> a));
                model.addAttribute("managedWinners", winners);
                model.addAttribute("winnerUsersById", winnerUsersById);
                model.addAttribute("winnerAuctionsById", winnerAuctionsById);
                model.addAttribute("winnerProductsById", buildProductsMap(model));
            }
            case "rest-api" -> model.addAttribute("apiBaseUrl", "/api");
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dashboard module not found");
        }
        model.addAttribute("module", module);
        return "dashboard-modules";
    }

    private Map<Long, String> buildProductNamesMap(Model model) {
        Map<Long, String> names = new HashMap<>();
        for (Product product : buildProductsMap(model).values()) {
            names.put(product.getId(), product.getName());
        }
        return names;
    }

    private Map<Long, String> buildProductImagesMap(Model model) {
        Map<Long, String> images = new HashMap<>();
        for (Product product : buildProductsMap(model).values()) {
            if (product.getImageUrl() != null) {
                images.put(product.getId(), product.getImageUrl());
            }
        }
        return images;
    }

    private Map<Long, Product> buildProductsMap(Model model) {
        Object rawProducts = model.getAttribute("products");
        if (!(rawProducts instanceof List<?> list)) {
            return Map.of();
        }
        Map<Long, Product> map = new HashMap<>();
        for (Object item : list) {
            if (item instanceof Product product && product.getId() != null) {
                map.put(product.getId(), product);
            }
        }
        return map;
    }

    private Map<Long, Order> buildOrdersMap(Model model) {
        Object rawOrders = model.getAttribute("recentOrders");
        if (!(rawOrders instanceof List<?> list)) {
            return Map.of();
        }
        Map<Long, Order> map = new HashMap<>();
        for (Object item : list) {
            if (item instanceof Order order && order.getId() != null) {
                map.put(order.getId(), order);
            }
        }
        return map;
    }

    private Map<Long, String> buildUserDisplayNamesMap(List<User> users) {
        Map<Long, String> map = new HashMap<>();
        for (User u : users) {
            if (u.getId() == null) continue;
            String label = u.getFullName() != null && !u.getFullName().isBlank()
                    ? u.getFullName() + " (@" + u.getUsername() + ")"
                    : "@" + u.getUsername();
            map.put(u.getId(), label);
        }
        return map;
    }
}
