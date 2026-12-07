package com.example.myproject.twd;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class CookieController {

    @GetMapping("/cookie/set-location")
    @ResponseBody
    public String setLocationCookie(@RequestParam(defaultValue = "") String location,
                                    HttpServletResponse response) {
        String safeLocation = location == null ? "" : location.replaceAll("[\\r\\n]", "").trim();
        Cookie cookie = new Cookie("location", safeLocation);
        cookie.setMaxAge(30 * 24 * 60 * 60);
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        response.addCookie(cookie);
        return "Location saved";
    }
}
