package com.example.myproject.twd.controller;

import com.example.myproject.twd.service.EmailOtpAuthService;
import com.example.myproject.twd.service.EmailOtpAuthService.SendOtpStatus;
import com.example.myproject.twd.service.EmailOtpAuthService.VerifyOtpOutcome;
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

/**
 * Passwordless Email OTP registration and login endpoints (Form B).
 */
@Controller
@RequestMapping("/auth/email")
public class EmailOtpAuthController {

    static final String SESSION_EMAIL_OTP_EMAIL = "EMAIL_OTP_AUTH_EMAIL";
    static final String SESSION_EMAIL_OTP_NAME = "EMAIL_OTP_AUTH_NAME";
    static final String SESSION_EMAIL_OTP_SOURCE = "EMAIL_OTP_AUTH_SOURCE";

    private final EmailOtpAuthService emailOtpAuthService;

    public EmailOtpAuthController(EmailOtpAuthService emailOtpAuthService) {
        this.emailOtpAuthService = emailOtpAuthService;
    }

    @PostMapping("/send-otp")
    public String sendOtp(
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String fullName,
            @RequestParam(defaultValue = "login") String source,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        String normalizedSource = "register".equalsIgnoreCase(source) ? "register" : "login";
        String fallbackPath = "redirect:/" + normalizedSource;
        String normalizedEmail = emailOtpAuthService.normalizeEmail(email);

        SendOtpStatus status;
        try {
            status = emailOtpAuthService.sendLoginOrRegisterOtp(normalizedEmail, fullName);
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", "Unable to send verification code right now. Please try again.");
            redirectAttributes.addFlashAttribute("email", email);
            return fallbackPath;
        }

        return switch (status) {
            case INVALID_EMAIL -> {
                redirectAttributes.addFlashAttribute("error", "Please enter a valid email address.");
                redirectAttributes.addFlashAttribute("email", email);
                yield fallbackPath;
            }
            case MAIL_UNAVAILABLE -> {
                redirectAttributes.addFlashAttribute(
                        "error",
                        "Email OTP service is not configured yet. Configure Gmail SMTP credentials and try again.");
                yield fallbackPath;
            }
            case COOLDOWN -> {
                savePendingSession(session, normalizedEmail, fullName, normalizedSource);
                redirectAttributes.addFlashAttribute(
                        "info",
                        "Please wait " + Math.max(1, emailOtpAuthService.getRemainingCooldownSeconds(normalizedEmail))
                                + " seconds before requesting another code.");
                yield "redirect:/auth/email/verify";
            }
            case SENT -> {
                savePendingSession(session, normalizedEmail, fullName, normalizedSource);
                redirectAttributes.addFlashAttribute(
                        "success",
                        "We sent a 6-digit verification code to " + emailOtpAuthService.maskEmail(normalizedEmail) + ".");
                yield "redirect:/auth/email/verify";
            }
        };
    }

    @GetMapping("/verify")
    public String verifyPage(HttpSession session, Model model, RedirectAttributes redirectAttributes) {
        String email = sessionString(session, SESSION_EMAIL_OTP_EMAIL);
        if (email == null || email.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Please enter your email address first.");
            return "redirect:/login";
        }
        populateModel(model, email, sessionString(session, SESSION_EMAIL_OTP_SOURCE));
        return "email-otp-verify";
    }

    @PostMapping("/verify")
    public String verifyOtp(
            @RequestParam(required = false) String otp,
            HttpServletRequest request,
            HttpSession session,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {
        String email = sessionString(session, SESSION_EMAIL_OTP_EMAIL);
        String fullName = sessionString(session, SESSION_EMAIL_OTP_NAME);
        String source = sessionString(session, SESSION_EMAIL_OTP_SOURCE);

        if (email == null || email.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Your verification session expired. Please request a new code.");
            return "redirect:/login";
        }

        VerifyOtpOutcome outcome = emailOtpAuthService.verifyAndAuthenticate(email, otp, fullName);
        return switch (outcome.status()) {
            case VERIFIED -> {
                clearPendingSession(session);
                yield AuthSessionSupport.establishLoginSession(request, session, response, outcome.user(), true);
            }
            case EXPIRED -> {
                model.addAttribute("error", "This code has expired. Please request a new code.");
                populateModel(model, email, source);
                yield "email-otp-verify";
            }
            case LOCKED -> {
                clearPendingSession(session);
                redirectAttributes.addFlashAttribute("error", "Too many incorrect attempts. Please request a new code.");
                yield "register".equals(source) ? "redirect:/register" : "redirect:/login";
            }
            case INVALID -> {
                String remainNote = outcome.attemptsLeft() > 0
                        ? " (" + outcome.attemptsLeft() + " attempt(s) remaining)"
                        : "";
                model.addAttribute("error", "Invalid 6-digit code." + remainNote);
                populateModel(model, email, source);
                yield "email-otp-verify";
            }
        };
    }

    @PostMapping("/resend")
    public String resendOtp(HttpSession session, RedirectAttributes redirectAttributes) {
        String email = sessionString(session, SESSION_EMAIL_OTP_EMAIL);
        String fullName = sessionString(session, SESSION_EMAIL_OTP_NAME);
        if (email == null || email.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Your verification session expired. Please request a new code.");
            return "redirect:/login";
        }

        try {
            SendOtpStatus status = emailOtpAuthService.sendLoginOrRegisterOtp(email, fullName);
            switch (status) {
                case SENT -> redirectAttributes.addFlashAttribute(
                        "success",
                        "A new 6-digit verification code was sent to " + emailOtpAuthService.maskEmail(email) + ".");
                case COOLDOWN -> redirectAttributes.addFlashAttribute(
                        "error",
                        "Please wait " + Math.max(1, emailOtpAuthService.getRemainingCooldownSeconds(email))
                                + " seconds before requesting another code.");
                case MAIL_UNAVAILABLE -> redirectAttributes.addFlashAttribute(
                        "error",
                        "Email OTP service is temporarily unavailable.");
                default -> redirectAttributes.addFlashAttribute("error", "Could not resend code. Please try again.");
            }
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", "Unable to send verification code right now.");
        }
        return "redirect:/auth/email/verify";
    }

    @GetMapping("/cancel")
    public String cancel(HttpSession session) {
        String source = sessionString(session, SESSION_EMAIL_OTP_SOURCE);
        clearPendingSession(session);
        return "register".equals(source) ? "redirect:/register" : "redirect:/login";
    }

    private void populateModel(Model model, String email, String source) {
        model.addAttribute("maskedEmail", emailOtpAuthService.maskEmail(email));
        model.addAttribute("email", email);
        model.addAttribute("source", source != null ? source : "login");
        model.addAttribute("cooldownSeconds", emailOtpAuthService.getRemainingCooldownSeconds(email));
    }

    private void savePendingSession(HttpSession session, String email, String fullName, String source) {
        session.setAttribute(SESSION_EMAIL_OTP_EMAIL, email);
        if (fullName != null && !fullName.isBlank()) {
            session.setAttribute(SESSION_EMAIL_OTP_NAME, fullName.trim());
        } else {
            session.removeAttribute(SESSION_EMAIL_OTP_NAME);
        }
        session.setAttribute(SESSION_EMAIL_OTP_SOURCE, source);
    }

    private void clearPendingSession(HttpSession session) {
        session.removeAttribute(SESSION_EMAIL_OTP_EMAIL);
        session.removeAttribute(SESSION_EMAIL_OTP_NAME);
        session.removeAttribute(SESSION_EMAIL_OTP_SOURCE);
    }

    private static String sessionString(HttpSession session, String key) {
        return session.getAttribute(key) instanceof String val ? val : null;
    }
}
