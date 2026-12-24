package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.MlForecastDtos.SalesFilterRequest;
import com.example.myproject.twd.dto.MlForecastDtos.SalesForecastReport;
import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.MlNetForecastService;
import com.example.myproject.twd.service.SalesAnalyticsSeedService;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/ml-forecast")
public class MlForecastApiController {

    private final MlNetForecastService forecastService;
    private final SalesAnalyticsSeedService seedService;
    private final ApiAccess apiAccess;

    public MlForecastApiController(
            MlNetForecastService forecastService,
            SalesAnalyticsSeedService seedService,
            ApiAccess apiAccess) {
        this.forecastService = forecastService;
        this.seedService = seedService;
        this.apiAccess = apiAccess;
    }

    @GetMapping
    public SalesForecastReport getForecast(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false, defaultValue = "ALL_ACTIVE") String status,
            @RequestParam(required = false, defaultValue = "12") Integer horizonMonths,
            @RequestParam(required = false, defaultValue = "0.95") Double confidenceLevel,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        SalesFilterRequest filter = new SalesFilterRequest(
                category, productId, year, month, status, horizonMonths, confidenceLevel);
        return forecastService.generateForecast(filter);
    }

    @PostMapping("/predict")
    public SalesForecastReport predict(
            @RequestBody(required = false) SalesFilterRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        return forecastService.generateForecast(request);
    }

    @PostMapping("/seed")
    public SalesAnalyticsSeedService.SeedSummary seedSampleData(HttpSession session) {
        apiAccess.requireAdmin(session);
        return seedService.ensureCatalogAndHistoricalSales();
    }
}
