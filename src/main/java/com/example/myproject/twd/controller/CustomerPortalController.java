package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Controller
public class CustomerPortalController {

    private static final String AVATAR_URL_PREFIX = "/uploads/avatars/";

    private final UserService userService;
    private final OrderRepository orderRepository;
    private final ShoppingCartService shoppingCartService;
    private final Path avatarDirectory;

    public CustomerPortalController(
            UserService userService,
            OrderRepository orderRepository,
            ShoppingCartService shoppingCartService,
            @Value("${app.upload-dir:${user.dir}/uploads}") String uploadDirectory) {
        this.userService = userService;
        this.orderRepository = orderRepository;
        this.shoppingCartService = shoppingCartService;
        this.avatarDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize().resolve("avatars");
    }

    @GetMapping("/account")
    public String accountPage(HttpSession session, Model model) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        session.setAttribute("profileImageUrl", user.getProfileImageUrl());
        CartDto cart = shoppingCartService.resolveWebCart(session);
        List<Order> orders = orderRepository.findCustomerOrders(user.getId(), user.getEmail());

        model.addAttribute("accountUser", user);
        model.addAttribute("username", user.getUsername());
        model.addAttribute("profileImageUrl", user.getProfileImageUrl());
        model.addAttribute("hasPassword", user.isHasPassword());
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
            @RequestParam(required = false) MultipartFile image,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        try {
            User updated = userService.updateProfile(user.getId(), fullName, email, phoneNumber);
            if (image != null && !image.isEmpty()) {
                String previousImage = updated.getProfileImageUrl();
                String savedAvatarUrl = saveAvatarImage(image);
                updated = userService.updateProfileImage(user.getId(), savedAvatarUrl);
                deleteLocalAvatarIfOwned(previousImage);
            }
            session.setAttribute("user", updated);
            session.setAttribute("profileImageUrl", updated.getProfileImageUrl());
            redirectAttributes.addFlashAttribute("profileSuccess", "Profile updated successfully.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("profileError", e.getMessage());
        }
        return "redirect:/account";
    }

    @PostMapping("/account/avatar/delete")
    public String deleteAvatar(
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        String previousImage = user.getProfileImageUrl();
        User updated = userService.removeProfileImage(user.getId());
        deleteLocalAvatarIfOwned(previousImage);
        session.setAttribute("user", updated);
        session.setAttribute("profileImageUrl", null);
        redirectAttributes.addFlashAttribute("profileSuccess", "Profile image removed successfully.");
        return "redirect:/account";
    }

    @PostMapping("/account/set-password")
    public String setPassword(
            @RequestParam String newPassword,
            @RequestParam String confirmPassword,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        User user = resolveSessionUser(session);
        if (user == null) {
            return "redirect:/login";
        }
        try {
            User updated = userService.setPassword(user.getId(), newPassword, confirmPassword);
            session.setAttribute("user", updated);
            redirectAttributes.addFlashAttribute(
                    "passwordSuccess",
                    "Password set successfully! You can now sign in with your email and password.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("passwordError", e.getMessage());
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
            userService.findById(user.getId()).ifPresent(updated -> session.setAttribute("user", updated));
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
        model.addAttribute("profileImageUrl", user.getProfileImageUrl());
        model.addAttribute("isAdmin", userService.isAdmin(user.getUsername()));
        model.addAttribute("cartCount", cart.getTotalQuantity());
        return "my-orders";
    }

    private User resolveSessionUser(HttpSession session) {
        Long userId = AuthSessionSupport.extractUserId(session);
        if (userId == null) {
            return null;
        }
        return userService.findById(userId).orElse(null);
    }

    private String saveAvatarImage(MultipartFile image) {
        if (image.getSize() > 5 * 1024 * 1024) {
            throw new IllegalArgumentException("Profile image must be 5 MB or smaller.");
        }
        String contentType = image.getContentType() != null
                ? image.getContentType().toLowerCase(Locale.ROOT)
                : "";
        String extension = switch (contentType) {
            case "image/jpeg", "image/jpg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            default -> throw new IllegalArgumentException("Only JPEG, PNG, WebP, or GIF images are allowed.");
        };

        String fileName = UUID.randomUUID() + extension;
        try {
            Files.createDirectories(avatarDirectory);
            image.transferTo(avatarDirectory.resolve(fileName));
        } catch (IOException e) {
            throw new IllegalArgumentException("Unable to save profile image.");
        }
        return AVATAR_URL_PREFIX + fileName;
    }

    private void deleteLocalAvatarIfOwned(String imageUrl) {
        if (imageUrl == null || !imageUrl.startsWith(AVATAR_URL_PREFIX)) {
            return;
        }
        String relativeName = imageUrl.substring(AVATAR_URL_PREFIX.length());
        if (relativeName.isBlank() || relativeName.contains("/") || relativeName.contains("\\") || relativeName.contains("..")) {
            return;
        }
        Path target = avatarDirectory.resolve(relativeName).normalize();
        if (target.startsWith(avatarDirectory)) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
            }
        }
    }
}
