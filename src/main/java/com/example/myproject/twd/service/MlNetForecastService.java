package com.example.myproject.twd.service;

import com.example.myproject.twd.dto.MlForecastDtos.*;
import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.YearMonth;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Service
public class MlNetForecastService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ObjectMapper objectMapper;
    private final String configuredServiceUrl;
    private final String configuredDllPath;
    private final RestClient restClient;

    public MlNetForecastService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ObjectMapper objectMapper,
            String configuredDllPath) {
        this(orderRepository, productRepository, categoryRepository, objectMapper, "", configuredDllPath, 5000, 30000);
    }

    @Autowired
    public MlNetForecastService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ObjectMapper objectMapper,
            @Value("${app.mlnet.service-url:}") String configuredServiceUrl,
            @Value("${app.mlnet.dll-path:../ml-forecaster/bin/Release/net10.0/Shopcart.MlForecaster.dll}") String configuredDllPath,
            @Value("${app.mlnet.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${app.mlnet.read-timeout-ms:30000}") int readTimeoutMs) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.objectMapper = objectMapper;
        this.configuredServiceUrl = configuredServiceUrl == null ? "" : configuredServiceUrl.trim();
        this.configuredDllPath = configuredDllPath == null ? "" : configuredDllPath.trim();

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Math.max(1000, connectTimeoutMs));
        requestFactory.setReadTimeout(Math.max(2000, readTimeoutMs));
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    @Transactional(readOnly = true)
    public SalesForecastReport generateForecast(SalesFilterRequest rawFilter) {
        SalesFilterRequest filter = normalizeFilter(rawFilter);

        List<Category> allCategories = categoryRepository.findAll();
        List<Product> allProducts = productRepository.findAll();
        List<Order> allOrders = orderRepository.findAllByOrderByCreatedAtDesc();

        Map<Long, Product> productById = new HashMap<>();
        Map<String, Product> productByName = new HashMap<>();
        for (Product p : allProducts) {
            if (p.getId() != null) {
                productById.put(p.getId(), p);
            }
            if (p.getName() != null) {
                productByName.put(p.getName().trim().toLowerCase(Locale.ROOT), p);
            }
        }

        AvailableFilters availableFilters = buildAvailableFilters(allCategories, allProducts, allOrders);

        String categoryFilter = blankToNull(filter.category());
        Long productIdFilter = filter.productId();
        Integer yearFilter = filter.year();
        Integer monthFilter = filter.month();
        String statusFilter = filter.status();

        // Accumulators
        TreeMap<YearMonth, MonthlyBucket> overallMonthly = new TreeMap<>();
        Map<String, TreeMap<YearMonth, MonthlyBucket>> categoryMonthly = new LinkedHashMap<>();
        Map<Long, TreeMap<YearMonth, MonthlyBucket>> productMonthly = new LinkedHashMap<>();
        Map<String, BreakdownAcc> paymentAcc = new LinkedHashMap<>();
        Map<String, BreakdownAcc> statusAcc = new LinkedHashMap<>();

        double totalRevenue = 0.0;
        long totalOrders = 0L;
        long totalUnits = 0L;
        long totalItemRows = 0L;

        for (Order order : allOrders) {
            if (order.getCreatedAt() == null) {
                continue;
            }
            // Forecast base uses completed/paid (realized) orders only; unpaid placed and cancelled/expired are excluded.
            String orderStatus = order.getStatus() == null ? "" : order.getStatus().trim().toUpperCase(Locale.ROOT);
            String paymentStatus = order.getPaymentStatus() == null ? "" : order.getPaymentStatus().trim().toUpperCase(Locale.ROOT);
            boolean realized = !"CANCELLED".equals(orderStatus) && !"EXPIRED".equals(orderStatus)
                    && ("COMPLETED".equals(orderStatus) || "PAID".equals(paymentStatus));
            if (!realized) {
                continue;
            }
            if (!matchesStatus(order.getStatus(), statusFilter)) {
                continue;
            }
            int orderYear = order.getCreatedAt().getYear();
            int orderMonth = order.getCreatedAt().getMonthValue();
            if (yearFilter != null && orderYear != yearFilter) {
                continue;
            }
            if (monthFilter != null && orderMonth != monthFilter) {
                continue;
            }

            List<OrderItem> items = order.getItems() != null ? order.getItems() : List.of();
            double orderFilteredRevenue = 0.0;
            long orderFilteredUnits = 0L;
            boolean orderMatched = false;

            YearMonth ym = YearMonth.from(order.getCreatedAt());

            if (items.isEmpty() && categoryFilter == null && productIdFilter == null) {
                double rev = toDouble(order.getTotalAmount());
                orderFilteredRevenue = rev;
                orderFilteredUnits = 1L;
                orderMatched = true;
            } else {
                Set<String> orderCatsSeen = new HashSet<>();
                Set<Long> orderProdsSeen = new HashSet<>();

                for (OrderItem item : items) {
                    Product product = resolveProduct(item, productById, productByName);
                    String itemCategory = resolveCategoryName(product, item);
                    Long resolvedProductId = product != null ? product.getId() : item.getProductId();

                    if (categoryFilter != null && !categoryFilter.equalsIgnoreCase(itemCategory)) {
                        continue;
                    }
                    if (productIdFilter != null && !Objects.equals(productIdFilter, resolvedProductId)) {
                        continue;
                    }

                    double itemRevenue = item.getSubtotal() != null
                            ? toDouble(item.getSubtotal())
                            : toDouble(item.getPrice()) * (item.getQuantity() != null ? item.getQuantity() : 1);
                    long itemUnits = item.getQuantity() != null ? item.getQuantity() : 1L;

                    orderFilteredRevenue += itemRevenue;
                    orderFilteredUnits += itemUnits;
                    totalItemRows++;
                    orderMatched = true;

                    // Category series accumulation
                    MonthlyBucket catBucket = categoryMonthly
                            .computeIfAbsent(itemCategory, k -> new TreeMap<>())
                            .computeIfAbsent(ym, k -> new MonthlyBucket());
                    catBucket.revenue += itemRevenue;
                    catBucket.units += itemUnits;
                    if (orderCatsSeen.add(itemCategory)) {
                        catBucket.orders += 1;
                    }

                    // Product series accumulation
                    if (resolvedProductId != null) {
                        MonthlyBucket prodBucket = productMonthly
                                .computeIfAbsent(resolvedProductId, k -> new TreeMap<>())
                                .computeIfAbsent(ym, k -> new MonthlyBucket());
                        prodBucket.revenue += itemRevenue;
                        prodBucket.units += itemUnits;
                        if (orderProdsSeen.add(resolvedProductId)) {
                            prodBucket.orders += 1;
                        }
                    }
                }
            }

            if (!orderMatched) {
                continue;
            }

            totalRevenue += orderFilteredRevenue;
            totalOrders += 1;
            totalUnits += orderFilteredUnits;

            MonthlyBucket overallBucket = overallMonthly.computeIfAbsent(ym, k -> new MonthlyBucket());
            overallBucket.revenue += orderFilteredRevenue;
            overallBucket.units += orderFilteredUnits;
            overallBucket.orders += 1;

            String provider = order.getPaymentProvider() != null && !order.getPaymentProvider().isBlank()
                    ? order.getPaymentProvider().toUpperCase(Locale.ROOT)
                    : (order.getPaymentMethod() != null ? order.getPaymentMethod() : "OTHER");
            paymentAcc.computeIfAbsent(provider, k -> new BreakdownAcc())
                    .add(orderFilteredRevenue, 1, orderFilteredUnits);

            String st = order.getStatus() != null ? order.getStatus().toUpperCase(Locale.ROOT) : "UNKNOWN";
            statusAcc.computeIfAbsent(st, k -> new BreakdownAcc())
                    .add(orderFilteredRevenue, 1, orderFilteredUnits);
        }

        // Fill continuous monthly timeline when not filtering by a single month-of-year
        List<YearMonth> timeline = buildTimeline(overallMonthly, monthFilter);
        List<MonthlySalesInput> monthlyHistory = toMonthlyInputs(overallMonthly, timeline);

        List<CategorySalesInput> categoryInputs = new ArrayList<>();
        for (Map.Entry<String, TreeMap<YearMonth, MonthlyBucket>> entry : categoryMonthly.entrySet()) {
            categoryInputs.add(new CategorySalesInput(
                    entry.getKey(),
                    toMonthlyInputs(entry.getValue(), timeline)
            ));
        }

        List<ProductSalesInput> productInputs = new ArrayList<>();
        for (Map.Entry<Long, TreeMap<YearMonth, MonthlyBucket>> entry : productMonthly.entrySet()) {
            Product product = productById.get(entry.getKey());
            if (product == null) {
                continue;
            }
            productInputs.add(new ProductSalesInput(
                    product.getId(),
                    product.getName(),
                    product.getCategory() != null ? product.getCategory() : "Uncategorized",
                    toDouble(product.getPrice()),
                    product.getStock() != null ? product.getStock() : 0,
                    toMonthlyInputs(entry.getValue(), timeline)
            ));
        }

        MlEngineRequest engineRequest = new MlEngineRequest(
                filter.horizonMonths(),
                filter.confidenceLevel(),
                monthlyHistory,
                categoryInputs,
                productInputs
        );

        MlEngineResponse mlResponse;
        boolean engineAvailable = true;
        String engineMessage = null;
        try {
            mlResponse = invokeMlNetEngine(engineRequest);
        } catch (MlNetUnavailableException ex) {
            engineAvailable = false;
            engineMessage = ex.getMessage();
            mlResponse = buildOfflineResponse(monthlyHistory);
        }

        double avgOrderValue = totalOrders > 0 ? round2(totalRevenue / totalOrders) : 0.0;
        SalesSummary summary = new SalesSummary(
                round2(totalRevenue),
                totalOrders,
                totalUnits,
                avgOrderValue,
                (int) allProducts.stream().filter(p -> !Boolean.FALSE.equals(p.getStatus())).count(),
                allCategories.size()
        );

        List<BreakdownItem> paymentBreakdown = paymentAcc.entrySet().stream()
                .map(e -> new BreakdownItem(e.getKey(), round2(e.getValue().revenue), e.getValue().orders, e.getValue().units))
                .sorted(Comparator.comparingDouble(BreakdownItem::revenue).reversed())
                .toList();

        List<BreakdownItem> statusBreakdown = statusAcc.entrySet().stream()
                .map(e -> new BreakdownItem(e.getKey(), round2(e.getValue().revenue), e.getValue().orders, e.getValue().units))
                .sorted(Comparator.comparingDouble(BreakdownItem::revenue).reversed())
                .toList();

        PipelineFlowStats pipelineFlow = new PipelineFlowStats(
                allOrders.size(),
                totalOrders,
                totalItemRows,
                monthlyHistory.size(),
                categoryInputs.size(),
                productInputs.size(),
                filter.horizonMonths(),
                mlResponse.engine()
        );

        return new SalesForecastReport(
                mlResponse,
                summary,
                filter,
                availableFilters,
                paymentBreakdown,
                statusBreakdown,
                pipelineFlow,
                engineAvailable,
                engineMessage
        );
    }

    protected MlEngineResponse invokeMlNetEngine(MlEngineRequest request) {
        String normalizedBaseUrl = normalizeServiceUrl(configuredServiceUrl);
        Path dllPath = resolveMlNetDllPath();

        if (!normalizedBaseUrl.isEmpty()) {
            try {
                return invokeRemoteService(normalizedBaseUrl, request);
            } catch (MlNetUnavailableException remoteFailure) {
                if (isLocalLoopbackUrl(normalizedBaseUrl)
                        && !(remoteFailure.getCause() instanceof RestClientResponseException)
                        && dllPath != null) {
                    return invokeLocalDll(dllPath, request);
                }
                throw remoteFailure;
            }
        }

        if (dllPath != null) {
            return invokeLocalDll(dllPath, request);
        }

        throw new MlNetUnavailableException(
                "ML.NET forecast service is not configured or offline. Set MLNET_SERVICE_URL in Railway Variables to your deployed ml-forecaster service URL.");
    }

    private MlEngineResponse invokeRemoteService(String baseUrl, MlEngineRequest request) {
        String endpoint = baseUrl + "/api/forecast";
        try {
            MlEngineResponse response = restClient.post()
                    .uri(endpoint)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(MlEngineResponse.class);
            if (response == null) {
                throw new MlNetUnavailableException(
                        "ML.NET forecast service returned an empty response from " + baseUrl + ". Showing historical metrics only.");
            }
            return response;
        } catch (RestClientResponseException ex) {
            throw new MlNetUnavailableException(
                    "ML.NET forecast service returned HTTP " + ex.getStatusCode().value() + ". Showing historical metrics only.",
                    ex);
        } catch (RestClientException ex) {
            throw new MlNetUnavailableException(
                    "ML.NET forecast service is currently unreachable (" + baseUrl + "). Please verify the ml-forecaster service is running.",
                    ex);
        }
    }

    private MlEngineResponse invokeLocalDll(Path dllPath, MlEngineRequest request) {
        try {
            String requestJson = objectMapper.writeValueAsString(request);
            ProcessBuilder pb = new ProcessBuilder("dotnet", dllPath.toString(), "--cli");
            pb.redirectErrorStream(false);
            Process process = pb.start();

            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(requestJson.getBytes(StandardCharsets.UTF_8));
                stdin.flush();
            }

            ByteArrayOutputStream stdoutBuf = new ByteArrayOutputStream();
            ByteArrayOutputStream stderrBuf = new ByteArrayOutputStream();

            Thread outReader = new Thread(() -> {
                try {
                    process.getInputStream().transferTo(stdoutBuf);
                } catch (IOException ignored) {
                }
            });
            Thread errReader = new Thread(() -> {
                try {
                    process.getErrorStream().transferTo(stderrBuf);
                } catch (IOException ignored) {
                }
            });
            outReader.start();
            errReader.start();

            boolean finished = process.waitFor(60, TimeUnit.SECONDS);
            outReader.join(2000);
            errReader.join(2000);

            if (!finished) {
                process.destroyForcibly();
                throw new MlNetUnavailableException("ML.NET forecasting timed out after 60s. Showing historical metrics only.");
            }

            String stdout = stdoutBuf.toString(StandardCharsets.UTF_8).trim();
            String stderr = stderrBuf.toString(StandardCharsets.UTF_8).trim();

            if (process.exitValue() != 0 || stdout.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "ML.NET engine execution failed: " + (stderr.isEmpty() ? "exit code " + process.exitValue() : stderr));
            }

            return objectMapper.readValue(stdout, MlEngineResponse.class);
        } catch (ResponseStatusException | MlNetUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new MlNetUnavailableException(
                    "Unable to run local ML.NET forecast engine: " + e.getMessage(),
                    e);
        }
    }

    private static MlEngineResponse buildOfflineResponse(List<MonthlySalesInput> monthlyHistory) {
        List<MonthlyForecastPoint> points = monthlyHistory.stream()
                .map(m -> new MonthlyForecastPoint(
                        m.month(),
                        m.revenue(),
                        null,
                        null,
                        null,
                        m.units(),
                        null,
                        m.orders(),
                        false,
                        false))
                .toList();
        return new MlEngineResponse(
                "Unavailable",
                "ML.NET Service Offline",
                Instant.now().toString(),
                new NextMonthSummary("--", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
                new NextYearSummary("--", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
                new EvaluationMetrics(0.0, 0.0, 0.0, 0.0, monthlyHistory.size(), monthlyHistory.size(), "Offline"),
                points,
                List.of(),
                List.of()
        );
    }

    private static String normalizeServiceUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static boolean isLocalLoopbackUrl(String baseUrl) {
        try {
            String host = URI.create(baseUrl).getHost();
            return host != null && ("localhost".equalsIgnoreCase(host)
                    || "127.0.0.1".equals(host)
                    || "::1".equals(host));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static final class MlNetUnavailableException extends RuntimeException {
        MlNetUnavailableException(String message) {
            super(message);
        }

        MlNetUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private Path resolveMlNetDllPath() {
        List<Path> candidates = new ArrayList<>();
        if (configuredDllPath != null && !configuredDllPath.isBlank()) {
            candidates.add(Path.of(configuredDllPath).toAbsolutePath().normalize());
        }
        candidates.add(Path.of("ml-forecaster/bin/Release/net10.0/Shopcart.MlForecaster.dll").toAbsolutePath().normalize());
        candidates.add(Path.of("../ml-forecaster/bin/Release/net10.0/Shopcart.MlForecaster.dll").toAbsolutePath().normalize());
        candidates.add(Path.of("b:/SpringProject/JAVA_PROGRAMMING_II/JAVA_PROGRAMMING_II/ml-forecaster/bin/Release/net10.0/Shopcart.MlForecaster.dll"));
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static SalesFilterRequest normalizeFilter(SalesFilterRequest raw) {
        if (raw == null) {
            return new SalesFilterRequest(null, null, null, null, "ALL_ACTIVE", 12, 0.95);
        }
        String cat = blankToNull(raw.category());
        String status = raw.status() == null || raw.status().isBlank()
                ? "ALL_ACTIVE"
                : raw.status().trim().toUpperCase(Locale.ROOT);
        int horizon = raw.horizonMonths() == null ? 12 : Math.max(1, Math.min(24, raw.horizonMonths()));
        double conf = raw.confidenceLevel() == null ? 0.95 : Math.max(0.50, Math.min(0.99, raw.confidenceLevel()));
        Integer month = raw.month() != null && (raw.month() < 1 || raw.month() > 12) ? null : raw.month();
        return new SalesFilterRequest(cat, raw.productId(), raw.year(), month, status, horizon, conf);
    }

    private static AvailableFilters buildAvailableFilters(
            List<Category> categories,
            List<Product> products,
            List<Order> orders) {
        List<String> categoryNames = categories.stream()
                .map(Category::getName)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .sorted()
                .toList();

        List<Integer> years = orders.stream()
                .map(Order::getCreatedAt)
                .filter(Objects::nonNull)
                .map(dt -> dt.getYear())
                .distinct()
                .sorted(Comparator.reverseOrder())
                .toList();

        List<String> statuses = List.of("ALL_ACTIVE", "ALL", "COMPLETED", "SHIPPED", "PROCESSING", "PLACED", "CANCELLED");

        List<ProductOption> productOptions = products.stream()
                .sorted(Comparator.comparing(Product::getCategory, Comparator.nullsLast(String::compareToIgnoreCase))
                        .thenComparing(Product::getName, Comparator.nullsLast(String::compareToIgnoreCase)))
                .map(p -> new ProductOption(
                        p.getId(),
                        p.getName(),
                        p.getCategory() != null ? p.getCategory() : "Uncategorized",
                        toDouble(p.getPrice()),
                        p.getStock() != null ? p.getStock() : 0))
                .toList();

        return new AvailableFilters(categoryNames, years, statuses, productOptions);
    }

    private static boolean matchesStatus(String orderStatus, String filterStatus) {
        String normalized = orderStatus != null ? orderStatus.trim().toUpperCase(Locale.ROOT) : "";
        if ("ALL".equals(filterStatus)) {
            return true;
        }
        if ("ALL_ACTIVE".equals(filterStatus)) {
            return !"CANCELLED".equals(normalized) && !"EXPIRED".equals(normalized);
        }
        return filterStatus.equals(normalized);
    }

    private static Product resolveProduct(
            OrderItem item,
            Map<Long, Product> productById,
            Map<String, Product> productByName) {
        if (item.getProductId() != null && productById.containsKey(item.getProductId())) {
            return productById.get(item.getProductId());
        }
        if (item.getProductName() != null) {
            return productByName.get(item.getProductName().trim().toLowerCase(Locale.ROOT));
        }
        return null;
    }

    private static String resolveCategoryName(Product product, OrderItem item) {
        if (product != null && product.getCategory() != null && !product.getCategory().isBlank()) {
            return product.getCategory().trim();
        }
        return "Uncategorized";
    }

    private static List<YearMonth> buildTimeline(TreeMap<YearMonth, MonthlyBucket> overallMonthly, Integer monthFilter) {
        if (overallMonthly.isEmpty()) {
            return List.of();
        }
        if (monthFilter != null) {
            return new ArrayList<>(overallMonthly.keySet());
        }
        List<YearMonth> timeline = new ArrayList<>();
        YearMonth cur = overallMonthly.firstKey();
        YearMonth last = overallMonthly.lastKey();
        while (!cur.isAfter(last)) {
            timeline.add(cur);
            cur = cur.plusMonths(1);
        }
        return timeline;
    }

    private static List<MonthlySalesInput> toMonthlyInputs(
            TreeMap<YearMonth, MonthlyBucket> buckets,
            List<YearMonth> timeline) {
        List<MonthlySalesInput> list = new ArrayList<>(timeline.size());
        for (YearMonth ym : timeline) {
            MonthlyBucket b = buckets.get(ym);
            list.add(new MonthlySalesInput(
                    ym.toString(),
                    b != null ? round2(b.revenue) : 0.0,
                    b != null ? round2(b.units) : 0.0,
                    b != null ? b.orders : 0.0
            ));
        }
        return list;
    }

    private static String blankToNull(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }

    private static double toDouble(BigDecimal val) {
        return val != null ? val.doubleValue() : 0.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static final class MonthlyBucket {
        double revenue;
        long units;
        long orders;
    }

    private static final class BreakdownAcc {
        double revenue;
        long orders;
        long units;

        void add(double rev, long ord, long u) {
            this.revenue += rev;
            this.orders += ord;
            this.units += u;
        }
    }
}
