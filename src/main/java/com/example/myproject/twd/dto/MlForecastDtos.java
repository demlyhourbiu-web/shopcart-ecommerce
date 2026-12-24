package com.example.myproject.twd.dto;

import java.util.List;

public final class MlForecastDtos {

    private MlForecastDtos() {
    }

    public record SalesFilterRequest(
            String category,
            Long productId,
            Integer year,
            Integer month,
            String status,
            Integer horizonMonths,
            Double confidenceLevel) {
    }

    public record MonthlySalesInput(
            String month,
            double revenue,
            double units,
            double orders) {
    }

    public record CategorySalesInput(
            String categoryName,
            List<MonthlySalesInput> monthly) {
    }

    public record ProductSalesInput(
            Long productId,
            String productName,
            String categoryName,
            double price,
            int stock,
            List<MonthlySalesInput> monthly) {
    }

    public record MlEngineRequest(
            int horizonMonths,
            double confidenceLevel,
            List<MonthlySalesInput> monthlyHistory,
            List<CategorySalesInput> categorySeries,
            List<ProductSalesInput> productSeries) {
    }

    public record NextMonthSummary(
            String month,
            double predictedRevenue,
            double lowerBound,
            double upperBound,
            double predictedUnits,
            double predictedOrders,
            double momGrowthPercent) {
    }

    public record NextYearSummary(
            String periodLabel,
            double predictedRevenue,
            double lowerBound,
            double upperBound,
            double predictedUnits,
            double predictedOrders,
            double yoyGrowthPercent) {
    }

    public record EvaluationMetrics(
            double mae,
            double rmse,
            double mape,
            double r2,
            int trainingMonths,
            int dataPoints,
            String modelUsed) {
    }

    public record MonthlyForecastPoint(
            String month,
            Double actualRevenue,
            Double predictedRevenue,
            Double lowerBound,
            Double upperBound,
            Double actualUnits,
            Double predictedUnits,
            Double orders,
            boolean isForecast,
            boolean isNextMonth) {
    }

    public record CategoryForecastOutput(
            String categoryName,
            double historicalRevenue,
            double historicalUnits,
            double nextMonthRevenue,
            double nextMonthUnits,
            double nextYearRevenue,
            double nextYearUnits,
            double growthPercent,
            double sharePercent) {
    }

    public record ProductForecastOutput(
            Long productId,
            String productName,
            String categoryName,
            double price,
            int stock,
            double historicalRevenue,
            double historicalUnits,
            double nextMonthRevenue,
            double nextMonthUnits,
            double nextYearRevenue,
            double nextYearUnits,
            double growthPercent) {
    }

    public record MlEngineResponse(
            String engine,
            String algorithm,
            String executedAt,
            NextMonthSummary nextMonth,
            NextYearSummary nextYear,
            EvaluationMetrics metrics,
            List<MonthlyForecastPoint> monthlyPoints,
            List<CategoryForecastOutput> categoryForecasts,
            List<ProductForecastOutput> productForecasts) {
    }

    public record SalesSummary(
            double historicalRevenue,
            long historicalOrders,
            long historicalUnits,
            double averageOrderValue,
            int activeProductsCount,
            int categoriesCount) {
    }

    public record BreakdownItem(
            String label,
            double revenue,
            long orders,
            long units) {
    }

    public record ProductOption(
            Long id,
            String name,
            String category,
            double price,
            int stock) {
    }

    public record AvailableFilters(
            List<String> categories,
            List<Integer> years,
            List<String> statuses,
            List<ProductOption> products) {
    }

    public record PipelineFlowStats(
            long totalDatabaseOrders,
            long filteredOrders,
            long filteredOrderItems,
            int monthlyTimeBuckets,
            int categoriesAnalyzed,
            int productsAnalyzed,
            int forecastHorizonMonths,
            String mlRuntime) {
    }

    public record SalesForecastReport(
            MlEngineResponse mlForecast,
            SalesSummary summary,
            SalesFilterRequest appliedFilters,
            AvailableFilters availableFilters,
            List<BreakdownItem> paymentBreakdown,
            List<BreakdownItem> statusBreakdown,
            PipelineFlowStats pipelineFlow,
            boolean engineAvailable,
            String engineMessage) {
        public SalesForecastReport(
                MlEngineResponse mlForecast,
                SalesSummary summary,
                SalesFilterRequest appliedFilters,
                AvailableFilters availableFilters,
                List<BreakdownItem> paymentBreakdown,
                List<BreakdownItem> statusBreakdown,
                PipelineFlowStats pipelineFlow) {
            this(mlForecast, summary, appliedFilters, availableFilters, paymentBreakdown, statusBreakdown, pipelineFlow, true, null);
        }
    }
}
