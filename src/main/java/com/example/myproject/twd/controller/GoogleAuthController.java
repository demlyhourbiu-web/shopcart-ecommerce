package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.GoogleAuthService;
import com.example.myproject.twd.service.GoogleAuthService.GoogleUserProfile;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Handles direct Google OAuth 2.0 sign-in and account linking without an extra OTP challenge.
 */
@Controller
@RequestMapping("/auth/google")
public class GoogleAuthController {

    static final String SESSION_OAUTH_STATE = "GOOGLE_OAUTH_STATE";
    static final String SESSION_OAUTH_SOURCE = "GOOGLE_OAUTH_SOURCE";

    private final GoogleAuthService googleAuthService;
    private final UserService userService;

    @Autowired
    public GoogleAuthController(
            GoogleAuthService googleAuthService,
            UserService userService) {
        this.googleAuthService = googleAuthService;
        this.userService = userService;
    }

    @GetMapping
    public String startGoogleAuth(
            @RequestParam(defaultValue = "login") String source,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        String normalizedSource = "register".equalsIgnoreCase(source) ? "register" : "login";
        String returnPath = "redirect:/" + normalizedSource;

        if (!googleAuthService.isConfigured()) {
            redirectAttributes.addFlashAttribute(
                    "error",
                    "Google Sign-In is not configured yet. Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET.");
            return returnPath;
        }

        String state = googleAuthService.generateStateToken();
        session.setAttribute(SESSION_OAUTH_STATE, state);
        session.setAttribute(SESSION_OAUTH_SOURCE, normalizedSource);
        return "redirect:" + googleAuthService.buildAuthorizationUrl(state);
    }

    @GetMapping("/callback")
    public String handleGoogleCallback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            HttpServletRequest request,
            HttpSession session,
            HttpServletResponse response,
            RedirectAttributes redirectAttributes) {
        String expectedState = (String) session.getAttribute(SESSION_OAUTH_STATE);
        String source = (String) session.getAttribute(SESSION_OAUTH_SOURCE);
        session.removeAttribute(SESSION_OAUTH_STATE);
        session.removeAttribute(SESSION_OAUTH_SOURCE);

        String returnPath = "register".equals(source) ? "redirect:/register" : "redirect:/login";

        if (error != null && !error.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Google sign-in was cancelled or denied.");
            return returnPath;
        }
        if (!isMatchingState(expectedState, state)) {
            redirectAttributes.addFlashAttribute("error", "Invalid Google sign-in session. Please try again.");
            return returnPath;
        }

        try {
            GoogleUserProfile profile = googleAuthService.fetchGoogleUserProfile(code);
            User user = (profile.pictureUrl() != null && !profile.pictureUrl().isBlank())
                    ? userService.findOrCreateGoogleUser(
                            profile.sub(),
                            profile.email(),
                            profile.fullName(),
                            profile.pictureUrl())
                    : userService.findOrCreateGoogleUser(
                            profile.sub(),
                            profile.email(),
                            profile.fullName());
            return AuthSessionSupport.establishLoginSession(request, session, response, user, true);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return returnPath;
        }
    }

    @GetMapping("/cancel")
    public String cancelGoogleAuth(HttpSession session) {
        session.removeAttribute(SESSION_OAUTH_STATE);
        session.removeAttribute(SESSION_OAUTH_SOURCE);
        return "redirect:/login";
    }

    private boolean isMatchingState(String expected, String actual) {
        if (expected == null || expected.isBlank() || actual == null || actual.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
