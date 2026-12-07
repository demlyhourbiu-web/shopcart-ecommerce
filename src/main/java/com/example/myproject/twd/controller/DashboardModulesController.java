package com.example.myproject.twd.controller;

import com.example.myproject.twd.repository.BidRepository;
import com.example.myproject.twd.repository.CustomerRepository;
import com.example.myproject.twd.repository.PaymentRepository;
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

import java.util.Set;
import java.util.List;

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

    public DashboardModulesController(
            DashboardDataService dashboardDataService,
            CustomerRepository customerRepository,
            PaymentRepository paymentRepository,
            AuctionService auctionService,
            BidRepository bidRepository) {
        this.dashboardDataService = dashboardDataService;
        this.customerRepository = customerRepository;
        this.paymentRepository = paymentRepository;
        this.auctionService = auctionService;
        this.bidRepository = bidRepository;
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
            case "customers" -> model.addAttribute("managedCustomers", customerRepository.findAll());
            case "payments" -> {
                model.addAttribute("managedPayments", paymentRepository.findAllByOrderByCreatedAtDesc());
                model.addAttribute("paymentStatuses",
                        List.of("PENDING", "PAID", "FAILED", "REFUNDED", "CANCELLED", "EXPIRED", "UNPAID"));
            }
            case "auctions" -> model.addAttribute("managedAuctions", auctionService.getAuctions());
            case "bids" -> {
                model.addAttribute("managedBids", bidRepository.findAllByOrderByCreatedAtDesc());
                model.addAttribute("managedAuctions", auctionService.getAuctions());
            }
            case "winners" -> model.addAttribute("managedWinners", auctionService.getWinners());
            case "rest-api" -> model.addAttribute("apiBaseUrl", "/api");
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dashboard module not found");
        }
        model.addAttribute("module", module);
        return "dashboard-modules";
    }
}
