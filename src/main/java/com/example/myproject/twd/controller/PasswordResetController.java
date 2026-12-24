package com.example.myproject.twd.controller;

import com.example.myproject.twd.service.PasswordResetService;
import com.example.myproject.twd.service.PasswordResetService.ResetApplyResult;
import com.example.myproject.twd.service.PasswordResetService.ResetCheckResult;
import com.example.myproject.twd.service.PasswordResetService.ResetCheckStatus;
import com.example.myproject.twd.service.PasswordResetService.ResetRequestResult;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Public password-recovery flow: request OTP -> verify OTP -> reset password.
 * Every step is CSRF-protected and responses are account-existence neutral.
 */
@Controller
public class PasswordResetController {

    private static final String RESET_TOKEN_SESSION_KEY = "PASSWORD_RESET_TOKEN";
    private static final String RESET_SALT_SESSION_KEY = "PASSWORD_RESET_SALT";
    private static final String RESET_EMAIL_SESSION_KEY = "PASSWORD_RESET_EMAIL";
    private static final String INVALID_RESET_MESSAGE =
            "Invalid or expired reset link. Please request a new code.";
    private static final String NEUTRAL_SUCCESS =
            "If that email is registered, we have sent a 6-digit code to your inbox.";

    private final PasswordResetService passwordResetService;

    public PasswordResetController(PasswordResetService passwordResetService) {
        this.passwordResetService = passwordResetService;
    }

    @GetMapping("/forgot-password")
    public String forgotPasswordPage(Model model) {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgotPassword(
            @RequestParam(required = false) String email,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {

        String normalizedEmail = PasswordResetService.normalizeEmailForView(email);
        if (normalizedEmail.isEmpty() || !normalizedEmail.contains("@")) {
            model.addAttribute("error", "Please enter a valid email address.");
            model.addAttribute("email", email);
            return "forgot-password";
        }

        resetSession(session);
        session.setAttribute(RESET_EMAIL_SESSION_KEY, normalizedEmail);

        ResetRequestResult result = passwordResetService.requestOtp(normalizedEmail);
        switch (result) {
            case COOLDOWN -> {
                model.addAttribute("info", INFO_COOLDOWN_MESSAGE);
                model.addAttribute("email", email);
                return "forgot-password";
            }
            case GOOGLE_ONLY -> {
                redirectAttributes.addFlashAttribute(
                        "info",
                        "This account was created with Google Sign-In, so it has no local password. "
                                + "Please sign in with Google instead.");
                return "redirect:/login";
            }
            case SENT, NEUTRAL -> {
                redirectAttributes.addFlashAttribute("success", NEUTRAL_SUCCESS);
                return "redirect:/verify-otp";
            }
            case MAIL_UNAVAILABLE -> {
                model.addAttribute("error", "Email OTP delivery is temporarily unavailable. Please verify mail settings and try again.");
                model.addAttribute("email", email);
                return "forgot-password";
            }
            default -> {
                model.addAttribute("error", "Unable to process the request right now. Please try again.");
                model.addAttribute("email", email);
                return "forgot-password";
            }
        }
    }

    @PostMapping("/resend-otp")
    public String resendOtp(
            @RequestParam(required = false) String email,
            HttpSession session,
            RedirectAttributes redirectAttributes) {

        String normalizedEmail = PasswordResetService.normalizeEmailForView(email);
        if (normalizedEmail.isEmpty()) {
            return "redirect:/forgot-password";
        }
        session.setAttribute(RESET_EMAIL_SESSION_KEY, normalizedEmail);

        ResetRequestResult result = passwordResetService.requestOtp(normalizedEmail);
        switch (result) {
            case SENT, NEUTRAL -> redirectAttributes.addFlashAttribute("success", NEUTRAL_SUCCESS);
            case COOLDOWN -> redirectAttributes.addFlashAttribute(
                    "error",
                    "Please wait " + Math.max(1, passwordResetService.getRemainingCooldownSeconds(normalizedEmail))
                            + " seconds before requesting another code.");
            case GOOGLE_ONLY -> {
                redirectAttributes.addFlashAttribute(
                        "error",
                        "This account was created with Google Sign-In and has no local password. "
                                + "Please sign in with Google.");
                return "redirect:/login";
            }
            case MAIL_UNAVAILABLE -> redirectAttributes.addFlashAttribute(
                    "error",
                    "Email OTP delivery is temporarily unavailable. Please try again shortly.");
            default -> redirectAttributes.addFlashAttribute("error", "Please try again.");
        }
        return "redirect:/verify-otp";
    }

    @GetMapping("/verify-otp")
    public String verifyOtpPage(HttpSession session, Model model) {
        String email = (String) session.getAttribute(RESET_EMAIL_SESSION_KEY);
        if (email == null || email.isBlank()) {
            return "redirect:/forgot-password";
        }
        renderVerifyForm(model, email);
        return "forgot-password-otp";
    }

    @PostMapping("/verify-otp")
    public String verifyOtp(
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String otp,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {

        String normalizedEmail = PasswordResetService.normalizeEmailForView(email);
        if (normalizedEmail.isEmpty()) {
            normalizedEmail = PasswordResetService.normalizeEmailForView(sessionString(session, RESET_EMAIL_SESSION_KEY));
        }
        if (normalizedEmail.isEmpty()) {
            return "redirect:/forgot-password";
        }
        session.setAttribute(RESET_EMAIL_SESSION_KEY, normalizedEmail);

        ResetCheckResult result = passwordResetService.verifyOtp(normalizedEmail, otp);
        switch (result.status()) {
            case VERIFIED -> {
                session.setAttribute(RESET_TOKEN_SESSION_KEY, result.resetToken());
                session.setAttribute(RESET_SALT_SESSION_KEY, result.resetSalt());
                redirectAttributes.addFlashAttribute("success", "Code verified. Choose a new password below.");
                return "redirect:/reset-password";
            }
            case EXPIRED -> {
                model.addAttribute("error", "This code has expired. Please request a new one.");
                renderVerifyForm(model, normalizedEmail);
                return "forgot-password-otp";
            }
            case LOCKED -> {
                resetSession(session);
                redirectAttributes.addFlashAttribute(
                        "error", "Too many incorrect attempts. Please request a new code.");
                return "redirect:/forgot-password";
            }
            default -> {
                model.addAttribute("error", "Invalid 6-digit code. Please try again.");
                renderVerifyForm(model, normalizedEmail);
                return "forgot-password-otp";
            }
        }
    }

    @GetMapping("/reset-password")
    public String resetPasswordPage(HttpSession session, Model model) {
        String token = sessionString(session, RESET_TOKEN_SESSION_KEY);
        String salt = sessionString(session, RESET_SALT_SESSION_KEY);
        if (token == null || token.isBlank() || salt == null || salt.isBlank()) {
            return "redirect:/forgot-password";
        }
        model.addAttribute("token", token);
        model.addAttribute("salt", salt);
        return "reset-password";
    }

    @PostMapping("/reset-password")
    public String resetPassword(
            @RequestParam(required = false) String token,
            @RequestParam(required = false) String salt,
            @RequestParam(required = false) String newPassword,
            @RequestParam(required = false) String confirmPassword,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {

        String submittedToken = isBlank(token) ? sessionString(session, RESET_TOKEN_SESSION_KEY) : token;
        String submittedSalt = isBlank(salt) ? sessionString(session, RESET_SALT_SESSION_KEY) : salt;

        if (isBlank(submittedToken) || isBlank(submittedSalt)) {
            resetSession(session);
            redirectAttributes.addFlashAttribute("error", "Your reset session has expired. Please request a new code.");
            return "redirect:/forgot-password";
        }

        if (isBlank(newPassword) || isBlank(confirmPassword) || !newPassword.equals(confirmPassword)) {
            model.addAttribute("error", "Passwords do not match!");
            model.addAttribute("token", submittedToken);
            model.addAttribute("salt", submittedSalt);
            return "reset-password";
        }

        ResetApplyResult result = passwordResetService.applyReset(submittedToken, submittedSalt, newPassword);
        switch (result.status()) {
            case SUCCESS -> {
                resetSession(session);
                redirectAttributes.addFlashAttribute("success", result.message());
                return "redirect:/login";
            }
            case SAME_PASSWORD -> model.addAttribute("error", result.message());
            case INVALID -> {
                if (INVALID_RESET_MESSAGE.equals(result.message())) {
                    resetSession(session);
                    redirectAttributes.addFlashAttribute("error", result.message());
                    return "redirect:/forgot-password";
                }
                model.addAttribute("error", result.message());
            }
        }
        model.addAttribute("token", submittedToken);
        model.addAttribute("salt", submittedSalt);
        return "reset-password";
    }

    private void renderVerifyForm(Model model, String email) {
        model.addAttribute("email", email);
        model.addAttribute("maskedEmail", passwordResetService.maskEmailForView(email));
        model.addAttribute("cooldownSeconds", passwordResetService.getRemainingCooldownSeconds(email));
    }

    private void resetSession(HttpSession session) {
        session.removeAttribute(RESET_TOKEN_SESSION_KEY);
        session.removeAttribute(RESET_SALT_SESSION_KEY);
        session.removeAttribute(RESET_EMAIL_SESSION_KEY);
    }

    private static String sessionString(HttpSession session, String key) {
        return session.getAttribute(key) instanceof String value ? value : null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static final String INFO_COOLDOWN_MESSAGE =
            "Please wait a moment before requesting another code. Check your inbox for the latest one.";
}