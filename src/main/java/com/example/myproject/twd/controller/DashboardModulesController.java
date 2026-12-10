package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Product;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Controller
@RequestMapping("/admin/modules")
public class DashboardModulesController {

    private static final Set<String> MODULES =
            Set.of("customers", "payments", "auctions", "bids", "winners", "rest-api");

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
                model.addAttribute("paymentStatuses",
                        List.of("PENDING", "PAID", "FAILED", "REFUNDED", "CANCELLED", "EXPIRED", "UNPAID"));
            }
            case "auctions" -> {
                auctionService.closeExpiredAuctions();
                model.addAttribute("managedAuctions", auctionService.getAuctions());
                model.addAttribute("productNamesById", buildProductNamesMap(model));
                model.addAttribute("serverNowIso",
                        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")));
                model.addAttribute("serverZoneId", ZoneId.systemDefault().getId());
            }
            case "bids" -> {
                auctionService.closeExpiredAuctions();
                model.addAttribute("managedBids", bidRepository.findAllByOrderByCreatedAtDesc());
                model.addAttribute("managedAuctions", auctionService.getAuctions());
            }
            case "winners" -> {
                auctionService.closeExpiredAuctions();
                model.addAttribute("managedWinners", auctionService.getWinners());
            }
            case "rest-api" -> model.addAttribute("apiBaseUrl", "/api");
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dashboard module not found");
        }
        model.addAttribute("module", module);
        return "dashboard-modules";
    }

    @SuppressWarnings("unchecked")
    private Map<Long, String> buildProductNamesMap(Model model) {
        Object rawProducts = model.getAttribute("products");
        if (!(rawProducts instanceof List<?> list)) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (Object item : list) {
            if (item instanceof Product product && product.getId() != null) {
                names.put(product.getId(), product.getName());
            }
        }
        return names;
    }
}
