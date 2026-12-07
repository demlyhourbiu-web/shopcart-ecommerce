package com.example.myproject.twd.controller;

import com.example.myproject.twd.service.DashboardDataService;
import com.example.myproject.twd.service.OrderLifecycleService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/orders")
public class OrderController {

    private final DashboardDataService dashboardDataService;
    private final OrderLifecycleService orderLifecycleService;

    public OrderController(
            DashboardDataService dashboardDataService,
            OrderLifecycleService orderLifecycleService) {
        this.dashboardDataService = dashboardDataService;
        this.orderLifecycleService = orderLifecycleService;
    }

    @GetMapping
    public String listOrders(HttpSession session, Model model) {
        String username = (String) session.getAttribute("username");
        if (username == null) {
            return "redirect:/login";
        }
        if (!dashboardDataService.populate(username, model, "orders")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return "dashboard";
    }

    @PostMapping("/{id}/status")
    public String updateStatus(
            @PathVariable Long id,
            @RequestParam String status,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        requireAdmin(session);
        try {
            var updated = orderLifecycleService.updateOrderStatus(id, status);
            redirectAttributes.addFlashAttribute("success",
                    "Order " + updated.getOrderNumber() + " status updated to " + updated.getStatus() + ".");
        } catch (ResponseStatusException e) {
            redirectAttributes.addFlashAttribute("error",
                    e.getReason() != null ? e.getReason() : "Unable to update order status.");
        }
        return "redirect:/orders";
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
