package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.User;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class AuthSessionSupport {

    private AuthSessionSupport() {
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
        session.setAttribute("user", user);

        Cookie cookie = new Cookie("rememberUsername",
                URLEncoder.encode(user.getUsername(), StandardCharsets.UTF_8));
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setMaxAge(rememberUsername ? 60 * 60 * 24 * 30 : 0);
        response.addCookie(cookie);

        return "ROLE_ADMIN".equals(user.getRole()) ? "redirect:/dashboard" : "redirect:/shop";
    }
}
