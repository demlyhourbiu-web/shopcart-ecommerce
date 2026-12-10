package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.GoogleAuthService;
import com.example.myproject.twd.service.GoogleAuthService.GoogleUserProfile;
import com.example.myproject.twd.service.OtpVerificationService;
import com.example.myproject.twd.service.OtpVerificationService.OtpCheckResult;
import com.example.myproject.twd.service.OtpVerificationService.PendingGoogleOtp;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Handles Google OAuth 2.0 sign-in/registration followed by email OTP verification.
 */
@Controller
@RequestMapping("/auth/google")
public class GoogleAuthController {

    static final String SESSION_OAUTH_STATE = "GOOGLE_OAUTH_STATE";
    static final String SESSION_OAUTH_SOURCE = "GOOGLE_OAUTH_SOURCE";
    static final String SESSION_PENDING_OTP = "PENDING_GOOGLE_OTP";

    private final GoogleAuthService googleAuthService;
    private final OtpVerificationService otpVerificationService;
    private final UserService userService;

    public GoogleAuthController(
            GoogleAuthService googleAuthService,
            OtpVerificationService otpVerificationService,
            UserService userService) {
        this.googleAuthService = googleAuthService;
        this.otpVerificationService = otpVerificationService;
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
        if (!otpVerificationService.isMailConfigured()) {
            redirectAttributes.addFlashAttribute(
                    "error",
                    "Email OTP service is not configured yet. Set MAIL_USERNAME and MAIL_PASSWORD (Gmail App Password).");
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
            HttpSession session,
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
            String resolvedSource = source != null ? source : "login";
            PendingGoogleOtp pending = (profile.pictureUrl() != null && !profile.pictureUrl().isBlank())
                    ? otpVerificationService.createAndSendGoogleOtp(
                            profile.sub(),
                            profile.email(),
                            profile.fullName(),
                            profile.pictureUrl(),
                            resolvedSource)
                    : otpVerificationService.createAndSendGoogleOtp(
                            profile.sub(),
                            profile.email(),
                            profile.fullName(),
                            resolvedSource);
            session.setAttribute(SESSION_PENDING_OTP, pending);
            redirectAttributes.addFlashAttribute(
                    "success",
                    "Google account verified! Enter the 6-digit OTP code sent to "
                            + otpVerificationService.maskEmail(pending.getEmail()) + ".");
            return "redirect:/auth/google/verify-otp";
        } catch (IllegalStateException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return returnPath;
        }
    }

    @GetMapping("/verify-otp")
    public String verifyOtpPage(HttpSession session, Model model, RedirectAttributes redirectAttributes) {
        PendingGoogleOtp pending = (PendingGoogleOtp) session.getAttribute(SESSION_PENDING_OTP);
        if (pending == null) {
            redirectAttributes.addFlashAttribute("error", "No pending Google verification found. Please continue with Google.");
            return "redirect:/login";
        }
        populateOtpModel(model, pending);
        return "verify-otp";
    }

    @PostMapping("/verify-otp")
    public String verifyOtp(
            @RequestParam(required = false) String otp,
            HttpServletRequest request,
            HttpSession session,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {
        PendingGoogleOtp pending = (PendingGoogleOtp) session.getAttribute(SESSION_PENDING_OTP);
        if (pending == null) {
            redirectAttributes.addFlashAttribute("error", "Your verification session expired. Please continue with Google again.");
            return "redirect:/login";
        }

        OtpCheckResult result = otpVerificationService.verifyOtp(pending, otp);
        return switch (result) {
            case VERIFIED -> {
                session.removeAttribute(SESSION_PENDING_OTP);
                User user = (pending.getPictureUrl() != null && !pending.getPictureUrl().isBlank())
                        ? userService.findOrCreateGoogleUser(
                                pending.getGoogleSub(),
                                pending.getEmail(),
                                pending.getFullName(),
                                pending.getPictureUrl())
                        : userService.findOrCreateGoogleUser(
                                pending.getGoogleSub(),
                                pending.getEmail(),
                                pending.getFullName());
                yield AuthSessionSupport.establishLoginSession(request, session, response, user, true);
            }
            case EXPIRED -> {
                model.addAttribute("error", "This OTP code has expired. Please request a new code.");
                populateOtpModel(model, pending);
                yield "verify-otp";
            }
            case LOCKED -> {
                session.removeAttribute(SESSION_PENDING_OTP);
                redirectAttributes.addFlashAttribute(
                        "error",
                        "Too many incorrect OTP attempts. Please sign in with Google again.");
                yield "redirect:/login";
            }
            case INVALID -> {
                model.addAttribute(
                        "error",
                        "Invalid 6-digit OTP code. " + pending.getAttemptsLeft() + " attempt(s) remaining.");
                populateOtpModel(model, pending);
                yield "verify-otp";
            }
            case MISSING -> "redirect:/login";
        };
    }

    @PostMapping("/resend-otp")
    public String resendOtp(HttpSession session, RedirectAttributes redirectAttributes) {
        PendingGoogleOtp pending = (PendingGoogleOtp) session.getAttribute(SESSION_PENDING_OTP);
        if (pending == null) {
            redirectAttributes.addFlashAttribute("error", "Your verification session expired. Please continue with Google again.");
            return "redirect:/login";
        }

        long cooldown = otpVerificationService.getRemainingResendSeconds(pending);
        if (cooldown > 0) {
            redirectAttributes.addFlashAttribute(
                    "error",
                    "Please wait " + cooldown + " seconds before requesting another OTP code.");
            return "redirect:/auth/google/verify-otp";
        }

        try {
            PendingGoogleOtp refreshed = (pending.getPictureUrl() != null && !pending.getPictureUrl().isBlank())
                    ? otpVerificationService.createAndSendGoogleOtp(
                            pending.getGoogleSub(),
                            pending.getEmail(),
                            pending.getFullName(),
                            pending.getPictureUrl(),
                            pending.getSource())
                    : otpVerificationService.createAndSendGoogleOtp(
                            pending.getGoogleSub(),
                            pending.getEmail(),
                            pending.getFullName(),
                            pending.getSource());
            session.setAttribute(SESSION_PENDING_OTP, refreshed);
            redirectAttributes.addFlashAttribute(
                    "success",
                    "A new 6-digit OTP code has been sent to "
                            + otpVerificationService.maskEmail(refreshed.getEmail()) + ".");
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/auth/google/verify-otp";
    }

    @GetMapping("/cancel")
    public String cancelGoogleAuth(HttpSession session) {
        session.removeAttribute(SESSION_PENDING_OTP);
        session.removeAttribute(SESSION_OAUTH_STATE);
        session.removeAttribute(SESSION_OAUTH_SOURCE);
        return "redirect:/login";
    }

    private void populateOtpModel(Model model, PendingGoogleOtp pending) {
        model.addAttribute("maskedEmail", otpVerificationService.maskEmail(pending.getEmail()));
        model.addAttribute("googleEmail", pending.getEmail());
        model.addAttribute("fullName", pending.getFullName());
        model.addAttribute("attemptsLeft", pending.getAttemptsLeft());
        model.addAttribute("cooldownSeconds", otpVerificationService.getRemainingResendSeconds(pending));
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
