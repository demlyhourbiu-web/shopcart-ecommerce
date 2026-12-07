package com.example.myproject.twd.controller;

import com.example.myproject.twd.service.DashboardDataService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequestMapping("/dashboard")
public class FinotiveDashboardController {

    private final DashboardDataService dashboardDataService;

    public FinotiveDashboardController(DashboardDataService dashboardDataService) {
        this.dashboardDataService = dashboardDataService;
    }

    @GetMapping
    public String dashboard(
            @RequestParam(required = false, defaultValue = "dashboard") String tab,
            HttpSession session,
            Model model) {

        String sessionUsername = (String) session.getAttribute("username");
        if (sessionUsername == null) {
            return "redirect:/login";
        }
        if (!dashboardDataService.populate(sessionUsername, model, tab)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        return "dashboard";
    }
}
