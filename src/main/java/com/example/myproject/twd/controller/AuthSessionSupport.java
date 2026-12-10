package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class AuthSessionSupport {

    static final String REDIRECT_AFTER_LOGIN_ATTR = "redirectAfterLogin";

    private AuthSessionSupport() {
    }

    static boolean isAuthenticated(HttpSession session) {
        if (session == null) {
            return false;
        }
        return extractUserId(session) != null && session.getAttribute("username") != null;
    }

    static Long extractUserId(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId instanceof Long id) {
            return id;
        }
        if (rawUserId instanceof Integer intId) {
            return intId.longValue();
        }
        if (rawUserId instanceof String strId) {
            try {
                return Long.parseLong(strId.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    static String redirectToLogin(HttpSession session, String targetPath) {
        if (session != null && targetPath != null && targetPath.startsWith("/") && !targetPath.startsWith("//")) {
            session.setAttribute(REDIRECT_AFTER_LOGIN_ATTR, targetPath);
        }
        return "redirect:/login";
    }

    static String establishLoginSession(
            HttpServletRequest request,
            HttpSession session,
            HttpServletResponse response,
            User user,
            boolean rememberUsername) {
        try {
            request.changeSessionId();
        } catch (Exception ignored) {
        }

        session.setMaxInactiveInterval(15 * 60);
        session.setAttribute("userId", user.getId());
        session.setAttribute("username", user.getUsername());
        session.setAttribute("userRole", user.getRole());
        session.setAttribute("profileImageUrl", user.getProfileImageUrl());
        session.setAttribute("user", user);

        Cookie cookie = new Cookie("rememberUsername",
                URLEncoder.encode(user.getUsername(), StandardCharsets.UTF_8));
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setMaxAge(rememberUsername ? 60 * 60 * 24 * 30 : 0);
        response.addCookie(cookie);

        Object redirectTarget = session.getAttribute(REDIRECT_AFTER_LOGIN_ATTR);
        if (redirectTarget instanceof String path && path.startsWith("/") && !path.startsWith("//")) {
            session.removeAttribute(REDIRECT_AFTER_LOGIN_ATTR);
            return "redirect:" + path;
        }

        return UserService.hasAdminRole(user.getRole()) ? "redirect:/dashboard" : "redirect:/shop";
    }

    static String resolveProfileImageUrl(HttpSession session, UserService userService) {
        if (session == null) {
            return null;
        }
        Object cached = session.getAttribute("profileImageUrl");
        if (cached instanceof String url && !url.isBlank()) {
            return url;
        }
        Object rawUser = session.getAttribute("user");
        if (rawUser instanceof User sessionUser) {
            String url = sessionUser.getProfileImageUrl();
            if (url != null && !url.isBlank()) {
                session.setAttribute("profileImageUrl", url);
                return url;
            }
        }
        Long userId = extractUserId(session);
        if (userId != null && userService != null) {
            String dbUrl = userService.findById(userId)
                    .map(User::getProfileImageUrl)
                    .filter(url -> !url.isBlank())
                    .orElse(null);
            if (dbUrl != null) {
                session.setAttribute("profileImageUrl", dbUrl);
                return dbUrl;
            }
        }
        return null;
    }
}