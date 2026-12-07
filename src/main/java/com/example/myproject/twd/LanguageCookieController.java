package com.example.myproject.twd;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class LanguageCookieController {

    @GetMapping("/cookie/set-language")
    @ResponseBody
    public String setLanguageCookie(@RequestParam(defaultValue = "English") String lang, HttpServletResponse response) {
        String safeLang = "Khmer".equalsIgnoreCase(lang) ? "Khmer" : "English";
        Cookie cookie = new Cookie("language", safeLang);
        cookie.setMaxAge(2 * 60 * 60);
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        response.addCookie(cookie);
        return "Language saved";
    }
}
