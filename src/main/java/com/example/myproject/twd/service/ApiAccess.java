package com.example.myproject.twd.service;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ApiAccess {

    private final DashboardDataService dashboardDataService;

    public ApiAccess(DashboardDataService dashboardDataService) {
        this.dashboardDataService = dashboardDataService;
    }

    public Long requireUserId(HttpSession session) {
        Object userId = session.getAttribute("userId");
        if (!(userId instanceof Long id)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        }
        return id;
    }

    public void requireAdmin(HttpSession session) {
        Object username = session.getAttribute("username");
        if (!(username instanceof String value)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        }
        if (!dashboardDataService.isAdmin(value)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access required");
        }
    }
}
