package com.example.myproject.twd.controller;

import com.example.myproject.twd.service.DashboardDataService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequestMapping("/admin/ml-forecast")
public class MlForecastController {

    private final DashboardDataService dashboardDataService;

    public MlForecastController(DashboardDataService dashboardDataService) {
        this.dashboardDataService = dashboardDataService;
    }

    @GetMapping
    public String mlForecastPage(HttpSession session, Model model) {
        Object rawUsername = session.getAttribute("username");
        if (!(rawUsername instanceof String username)) {
            return AuthSessionSupport.redirectToLogin(session, "/admin/ml-forecast");
        }
        if (!dashboardDataService.populate(username, model, "ml-forecast")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return "ml-forecast";
    }
}
