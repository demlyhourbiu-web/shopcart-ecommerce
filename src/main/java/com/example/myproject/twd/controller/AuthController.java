package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Controller
public class AuthController {

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    // Register Page
    @GetMapping("/register")
    public String registerPage(Model model) {
        return "register";
    }

    // Save Register
    @PostMapping("/register")
    public String register(
            @RequestParam String username,
            @RequestParam String email,
            @RequestParam String password,
            @RequestParam(required = false) String confirmPassword,
            @RequestParam(required = false) String fullName,
            @RequestParam(required = false) String phoneNumber,
            Model model,
            RedirectAttributes redirectAttributes) {

        String trimmedUsername = username != null ? username.trim() : "";
        String normalizedEmail = email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
        String trimmedFullName = fullName != null ? fullName.trim() : null;
        String trimmedPhone = phoneNumber != null ? phoneNumber.trim() : null;

        if (trimmedUsername.isEmpty() || normalizedEmail.isEmpty()) {
            return registerError(model, "Username and email are required!",
                    username, email, fullName, phoneNumber);
        }

        // Challenge: Confirm Password Validation
        if (confirmPassword == null || confirmPassword.isBlank() || !password.equals(confirmPassword)) {
            return registerError(model, "Passwords do not match!",
                    username, email, fullName, phoneNumber);
        }

        if (password.length() < 8) {
            return registerError(model, "Password must be at least 8 characters!",
                    username, email, fullName, phoneNumber);
        }

        User user = new User();
        user.setUsername(trimmedUsername);
        user.setEmail(normalizedEmail);
        user.setPassword(password);
        user.setFullName(trimmedFullName);
        user.setPhoneNumber(trimmedPhone);

        String result = userService.register(user);
        if (!"success".equals(result)) {
            return registerError(model, result, username, email, fullName, phoneNumber);
        }

        redirectAttributes.addFlashAttribute("success", "Registration successful! Please login.");
        return "redirect:/login";
    }

    private String registerError(
            Model model,
            String errorMessage,
            String username,
            String email,
            String fullName,
            String phoneNumber) {
        model.addAttribute("error", errorMessage);
        model.addAttribute("username", username);
        model.addAttribute("email", email);
        model.addAttribute("fullName", fullName);
        model.addAttribute("phoneNumber", phoneNumber);
        return "register";
    }

    // Login Page
    @GetMapping("/login")
    public String loginPage(HttpServletRequest request, Model model) {
        String rememberedUsername = "";
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if ("rememberUsername".equals(cookie.getName())) {
                    rememberedUsername = URLDecoder.decode(cookie.getValue(), StandardCharsets.UTF_8);
                    break;
                }
            }
        }
        model.addAttribute("rememberedUsername", rememberedUsername);
        return "login";
    }

    // Login Process
    @PostMapping("/login")
    public String login(
            @RequestParam String username,
            @RequestParam String password,
            @RequestParam(required = false) String rememberMe,
            HttpServletRequest request,
            HttpSession session,
            HttpServletResponse response,
            Model model) {

        User user = userService.login(username.trim(), password);
        if (user == null) {
            model.addAttribute("error", "Invalid username or password!");
            model.addAttribute("rememberedUsername", username);
            return "login";
        }

        return AuthSessionSupport.establishLoginSession(
                request, session, response, user, "on".equals(rememberMe));
    }

    // Old dashboard redirected to dedicated FinotiveDashboardController


    // Privacy Policy Page
    @GetMapping("/privacy")
    public String privacyPage() {
        return "privacy";
    }

    // Terms of Service Page
    @GetMapping("/terms")
    public String termsPage() {
        return "terms";
    }

    // Logout (supports both GET and POST)
    @RequestMapping(value = "/logout", method = {RequestMethod.GET, RequestMethod.POST})
    public String logout(HttpSession session, HttpServletResponse response) {
        // Destroy Session
        session.invalidate();

        // Delete Remember Username Cookie
        Cookie cookie = new Cookie("rememberUsername", "");
        cookie.setPath("/");
        cookie.setMaxAge(0);
        cookie.setHttpOnly(true);
        response.addCookie(cookie);

        return "redirect:/login?logout";
    }
}
