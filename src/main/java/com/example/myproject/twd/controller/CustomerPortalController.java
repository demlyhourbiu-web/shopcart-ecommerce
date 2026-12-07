package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
public class CustomerPortalController {

    private final UserService userService;
    private final OrderRepository orderRepository;
    private final ShoppingCartService shoppingCartService;

    public CustomerPortalController(
            UserService userService,
            OrderRepository orderRepository,
            ShoppingCartService shoppingCartService) {
        this.userService = userService;
        this.orderRepository = orderRepository;
        this.shoppingCartService = shoppingCartService;
    }

    @GetMapping("/account")
    public String accountPage(HttpSession session, Model model) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        CartDto cart = shoppingCartService.resolveWebCart(session);
        List<Order> orders = orderRepository.findCustomerOrders(user.getId(), user.getEmail());

        model.addAttribute("accountUser", user);
        model.addAttribute("username", user.getUsername());
        model.addAttribute("isAdmin", userService.isAdmin(user.getUsername()));
        model.addAttribute("cartCount", cart.getTotalQuantity());
        model.addAttribute("ordersCount", orders.size());
        return "account";
    }

    @PostMapping("/account/profile")
    public String updateProfile(
            @RequestParam(required = false) String fullName,
            @RequestParam String email,
            @RequestParam(required = false) String phoneNumber,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        try {
            User updated = userService.updateProfile(user.getId(), fullName, email, phoneNumber);
            session.setAttribute("user", updated);
            redirectAttributes.addFlashAttribute("profileSuccess", "Profile updated successfully.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("profileError", e.getMessage());
        }
        return "redirect:/account";
    }

    @PostMapping("/account/password")
    public String updatePassword(
            @RequestParam String currentPassword,
            @RequestParam String newPassword,
            @RequestParam String confirmPassword,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        try {
            userService.changePassword(user.getId(), currentPassword, newPassword, confirmPassword);
            redirectAttributes.addFlashAttribute("passwordSuccess", "Password changed successfully.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("passwordError", e.getMessage());
        }
        return "redirect:/account";
    }

    @GetMapping("/my-orders")
    @Transactional(readOnly = true)
    public String myOrders(HttpSession session, Model model) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        CartDto cart = shoppingCartService.resolveWebCart(session);
        List<Order> orders = orderRepository.findCustomerOrders(user.getId(), user.getEmail());

        model.addAttribute("accountUser", user);
        model.addAttribute("orders", orders);
        model.addAttribute("username", user.getUsername());
        model.addAttribute("isAdmin", userService.isAdmin(user.getUsername()));
        model.addAttribute("cartCount", cart.getTotalQuantity());
        return "my-orders";
    }

    private User resolveSessionUser(HttpSession session) {
        Object rawUserId = session.getAttribute("userId");
        if (!(rawUserId instanceof Long userId)) {
            return null;
        }
        return userService.findById(userId).orElse(null);
    }
}
