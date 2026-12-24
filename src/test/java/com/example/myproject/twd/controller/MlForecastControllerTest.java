package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.MlForecastDtos.*;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.DashboardDataService;
import com.example.myproject.twd.service.MlNetForecastService;
import com.example.myproject.twd.service.SalesAnalyticsSeedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.ui.Model;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({MlForecastController.class, MlForecastApiController.class})
@Import(ApiAccess.class)
class MlForecastControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardDataService dashboardDataService;

    @MockitoBean
    private MlNetForecastService forecastService;

    @MockitoBean
    private SalesAnalyticsSeedService seedService;

    private SalesForecastReport sampleReport;

    @BeforeEach
    void setUp() {
        when(dashboardDataService.isAdmin("admin")).thenReturn(true);
        when(dashboardDataService.isAdmin("buyer")).thenReturn(false);

        doAnswer(invocation -> {
            String username = invocation.getArgument(0);
            if (!"admin".equals(username)) {
                return false;
            }
            Model model = invocation.getArgument(1);
            model.addAttribute("user", new User("admin", "admin@example.com", "encoded"));
            model.addAttribute("activePage", "ml-forecast");
            return true;
        }).when(dashboardDataService).populate(anyString(), any(Model.class), anyString());

        MlEngineResponse ml = new MlEngineResponse(
                "ML.NET 4.0.2",
                "ForecastBySsa + SDCA",
                "2026-12-17T03:00:00Z",
                new NextMonthSummary("2027-01", 8450.0, 7200.0, 9700.0, 42.0, 21.0, 5.4),
                new NextYearSummary("2027-01 to 2027-12", 104500.0, 88000.0, 121000.0, 520.0, 260.0, 18.2),
                new EvaluationMetrics(210.5, 265.2, 4.1, 0.91, 24, 24, "SSA + SDCA"),
                List.of(),
                List.of(),
                List.of()
        );
        sampleReport = new SalesForecastReport(
                ml,
                new SalesSummary(88400.0, 320, 490, 276.25, 48, 6),
                new SalesFilterRequest(null, null, null, null, "ALL_ACTIVE", 12, 0.95),
                new AvailableFilters(List.of("Laptop", "Headphone"), List.of(2026, 2025), List.of("ALL_ACTIVE"), List.of()),
                List.of(),
                List.of(),
                new PipelineFlowStats(340, 320, 490, 24, 6, 48, 12, "ML.NET 4.0.2")
        );
        when(forecastService.generateForecast(any())).thenReturn(sampleReport);
    }

    @Test
    void pageRedirectsWhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/admin/ml-forecast"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void pageForbidsNonAdminUser() throws Exception {
        MockHttpSession userSession = new MockHttpSession();
        userSession.setAttribute("username", "buyer");
        userSession.setAttribute("userId", 2L);

        mockMvc.perform(get("/admin/ml-forecast").session(userSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void pageRendersForAdmin() throws Exception {
        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("username", "admin");
        adminSession.setAttribute("userId", 1L);

        mockMvc.perform(get("/admin/ml-forecast").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(view().name("ml-forecast"))
                .andExpect(model().attribute("activePage", "ml-forecast"))
                .andExpect(content().string(containsString("Profit / Loss Outlook")))
                .andExpect(content().string(containsString("Model Details")))
                .andExpect(content().string(containsString("Actual vs. ML.NET Forecast")))
                .andExpect(content().string(containsString("id=\"cylinderChart\"")))
                .andExpect(content().string(containsString("Variance (Actual - Forecast)")))
                .andExpect(content().string(containsString("vs. Forecast")))
                .andExpect(content().string(not(containsString("/admin/modules/bids"))))
                .andExpect(content().string(not(containsString("Step 1"))));
    }

    @Test
    void apiRequiresAdminAccess() throws Exception {
        mockMvc.perform(get("/api/admin/ml-forecast"))
                .andExpect(status().isUnauthorized());

        MockHttpSession userSession = new MockHttpSession();
        userSession.setAttribute("username", "buyer");
        userSession.setAttribute("userId", 2L);

        mockMvc.perform(get("/api/admin/ml-forecast").session(userSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/ml-forecast/predict")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"Laptop\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void apiReturnsForecastForAdmin() throws Exception {
        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("username", "admin");
        adminSession.setAttribute("userId", 1L);

        mockMvc.perform(get("/api/admin/ml-forecast").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.engineAvailable").value(true))
                .andExpect(jsonPath("$.mlForecast.nextMonth.predictedRevenue").value(8450.0))
                .andExpect(jsonPath("$.mlForecast.nextYear.predictedRevenue").value(104500.0))
                .andExpect(jsonPath("$.pipelineFlow.filteredOrders").value(320));
    }

    @Test
    void apiReturnsGracefulOfflineStatusInsteadOf503WhenMlServiceOffline() throws Exception {
        SalesForecastReport offlineReport = new SalesForecastReport(
                new MlEngineResponse(
                        "Unavailable",
                        "ML.NET Service Offline",
                        "2026-12-24T02:00:00Z",
                        new NextMonthSummary("--", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
                        new NextYearSummary("--", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
                        new EvaluationMetrics(0.0, 0.0, 0.0, 0.0, 12, 12, "Offline"),
                        List.of(),
                        List.of(),
                        List.of()
                ),
                sampleReport.summary(),
                sampleReport.appliedFilters(),
                sampleReport.availableFilters(),
                List.of(),
                List.of(),
                new PipelineFlowStats(340, 320, 490, 12, 6, 48, 12, "Unavailable"),
                false,
                "ML.NET forecast service is not configured or offline. Set MLNET_SERVICE_URL."
        );
        when(forecastService.generateForecast(any())).thenReturn(offlineReport);

        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("username", "admin");
        adminSession.setAttribute("userId", 1L);

        mockMvc.perform(get("/api/admin/ml-forecast").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.engineAvailable").value(false))
                .andExpect(jsonPath("$.engineMessage").value("ML.NET forecast service is not configured or offline. Set MLNET_SERVICE_URL."))
                .andExpect(jsonPath("$.summary.historicalRevenue").value(88400.0));
    }
}
