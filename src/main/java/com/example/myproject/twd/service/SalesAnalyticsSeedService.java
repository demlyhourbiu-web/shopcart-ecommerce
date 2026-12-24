package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Payment;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SalesAnalyticsSeedService {

    private static final String HISTORICAL_ORDER_PREFIX = "HIST-";

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;

    public SalesAnalyticsSeedService(
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public SeedSummary ensureCatalogAndHistoricalSales() {
        int productsAdded = seedProductsPerCategory();
        syncCategoryItemCounts();
        int ordersAdded = seedHistoricalOrdersIfNeeded();
        return new SeedSummary(productsAdded, ordersAdded);
    }

    @Transactional
    public int seedProductsPerCategory() {
        Map<String, Category> categoriesByLower = categoryRepository.findAll().stream()
                .filter(c -> c.getName() != null)
                .collect(Collectors.toMap(
                        c -> c.getName().trim().toLowerCase(Locale.ROOT),
                        c -> c,
                        (a, b) -> a));

        Set<String> existingProductNames = productRepository.findAll().stream()
                .map(Product::getName)
                .filter(Objects::nonNull)
                .map(n -> n.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        List<ProductSeed> seeds = buildCatalogSeeds();
        List<Product> toSave = new ArrayList<>();
        LocalDateTime createdBase = LocalDateTime.of(2025, 1, 1, 9, 0);

        for (int i = 0; i < seeds.size(); i++) {
            ProductSeed s = seeds.get(i);
            if (existingProductNames.contains(s.name().toLowerCase(Locale.ROOT))) {
                continue;
            }
            Category category = categoriesByLower.get(s.category().toLowerCase(Locale.ROOT));
            if (category == null) {
                category = categoryRepository.save(new Category(s.category(), "0 Items", "bi-tag"));
                categoriesByLower.put(s.category().toLowerCase(Locale.ROOT), category);
            }

            Product p = new Product(
                    s.name(),
                    s.description(),
                    s.price(),
                    s.originalPrice(),
                    s.stock(),
                    s.rating(),
                    s.reviewsCount(),
                    category.getName(),
                    s.imageUrl(),
                    s.color(),
                    s.badge(),
                    s.type(),
                    s.material()
            );
            p.setCategoryId(category.getId());
            p.setStatus(true);
            p.setCreatedAt(createdBase.plusDays(i % 15));
            toSave.add(p);
            existingProductNames.add(s.name().toLowerCase(Locale.ROOT));
        }

        if (!toSave.isEmpty()) {
            productRepository.saveAll(toSave);
        }
        return toSave.size();
    }

    @Transactional
    public void syncCategoryItemCounts() {
        List<Product> products = productRepository.findAll();
        Map<String, Long> countByCategory = products.stream()
                .filter(p -> p.getCategory() != null)
                .collect(Collectors.groupingBy(
                        p -> p.getCategory().trim().toLowerCase(Locale.ROOT),
                        Collectors.counting()));

        List<Category> categories = categoryRepository.findAll();
        for (Category cat : categories) {
            long count = cat.getName() == null ? 0L
                    : countByCategory.getOrDefault(cat.getName().trim().toLowerCase(Locale.ROOT), 0L);
            cat.setItemCount(count + " Items");
        }
        categoryRepository.saveAll(categories);
    }

    @Transactional
    public int seedHistoricalOrdersIfNeeded() {
        boolean alreadySeeded = orderRepository.findAll().stream()
                .anyMatch(o -> o.getOrderNumber() != null && o.getOrderNumber().startsWith(HISTORICAL_ORDER_PREFIX));
        if (alreadySeeded) {
            return 0;
        }

        List<Product> products = productRepository.findAll().stream()
                .filter(p -> !Boolean.FALSE.equals(p.getStatus()))
                .toList();
        if (products.isEmpty()) {
            return 0;
        }

        Map<String, List<Product>> byCategory = products.stream()
                .collect(Collectors.groupingBy(p -> p.getCategory() != null ? p.getCategory() : "General"));

        Random random = new Random(20261217L);
        LocalDateTime now = LocalDateTime.now();
        YearMonth endMonth = YearMonth.from(now);
        YearMonth startMonth = endMonth.minusMonths(23); // 24 months of historical sales

        List<String[]> customers = List.of(
                new String[]{"Sokha Chan", "sokha.chan@example.com", "012884210", "14 Monivong Blvd", "Phnom Penh", "120101"},
                new String[]{"Dara Vong", "dara.vong@example.com", "017552901", "88 Street 271", "Phnom Penh", "120402"},
                new String[]{"Maly Keo", "maly.keo@example.com", "096331845", "22 Sivutha Blvd", "Siem Reap", "17252"},
                new String[]{"Rithy Lim", "rithy.lim@example.com", "077910324", "45 Street 1", "Battambang", "021401"},
                new String[]{"Bopha Meas", "bopha.meas@example.com", "015648230", "109 Ekareach St", "Sihanoukville", "18000"},
                new String[]{"Visal Nhem", "visal.nhem@example.com", "092441782", "72 Riverside Rd", "Kampot", "07000"},
                new String[]{"Nadia Kheng", "nadia.kheng@example.com", "089220514", "310 Mao Tse Toung", "Phnom Penh", "120308"},
                new String[]{"Kosal Chea", "kosal.chea@example.com", "010773190", "19 Charles De Gaulle", "Siem Reap", "17259"}
        );

        List<String> providers = List.of("STRIPE", "PAYPAL", "PAYWAY", "COD");
        List<Order> savedOrders = new ArrayList<>();
        int monthIndex = 0;

        for (YearMonth ym = startMonth; !ym.isAfter(endMonth); ym = ym.plusMonths(1), monthIndex++) {
            double growthFactor = Math.pow(1.022, monthIndex); // ~2.2% monthly growth
            double seasonalMultiplier = monthlySeasonality(ym.getMonthValue());
            int ordersThisMonth = (int) Math.round((11.0 * growthFactor * seasonalMultiplier) + random.nextInt(4));
            ordersThisMonth = Math.max(8, Math.min(ordersThisMonth, 28));

            int maxDay = ym.equals(endMonth) ? Math.max(1, now.getDayOfMonth() - 1) : ym.lengthOfMonth();

            for (int seq = 1; seq <= ordersThisMonth; seq++) {
                int day = 1 + random.nextInt(maxDay);
                int hour = 8 + random.nextInt(13);
                int minute = random.nextInt(60);
                LocalDateTime orderDate = ym.atDay(day).atTime(hour, minute);
                if (!orderDate.isBefore(now)) {
                    orderDate = now.minusHours(2 + random.nextInt(24));
                }

                String[] cust = customers.get(random.nextInt(customers.size()));
                String provider = providers.get(random.nextInt(providers.size()));
                String[] statusPair = pickOrderAndPaymentStatus(random, provider);

                Order order = new Order();
                order.setOrderNumber(String.format("%s%04d%02d-%03d",
                        HISTORICAL_ORDER_PREFIX, ym.getYear(), ym.getMonthValue(), seq));
                order.setCustomerName(cust[0]);
                order.setEmail(cust[1]);
                order.setPhoneNumber(cust[2]);
                order.setAddress(cust[3]);
                order.setCity(cust[4]);
                order.setZipCode(cust[5]);
                order.setPaymentProvider(provider);
                order.setPaymentMethod(paymentMethodLabel(provider));
                order.setPaymentReference("PAY-" + order.getOrderNumber());
                order.setStatus(statusPair[0]);
                order.setPaymentStatus(statusPair[1]);
                order.setCreatedAt(orderDate);
                order.setShippingFee(BigDecimal.ZERO);

                int itemCount = 1 + random.nextInt(3);
                Set<Long> usedProducts = new HashSet<>();
                BigDecimal subtotal = BigDecimal.ZERO;

                for (int k = 0; k < itemCount; k++) {
                    Product picked = pickWeightedProduct(byCategory, products, ym.getMonthValue(), random);
                    if (!usedProducts.add(picked.getId())) {
                        continue;
                    }
                    int qty = pickQuantityForCategory(picked.getCategory(), ym.getMonthValue(), random);
                    OrderItem item = new OrderItem(
                            picked.getId(),
                            picked.getName(),
                            picked.getImageUrl(),
                            picked.getPrice(),
                            qty
                    );
                    order.addItem(item);
                    subtotal = subtotal.add(item.getSubtotal());
                }

                if (order.getItems().isEmpty()) {
                    Product fallback = products.get(random.nextInt(products.size()));
                    OrderItem item = new OrderItem(
                            fallback.getId(),
                            fallback.getName(),
                            fallback.getImageUrl(),
                            fallback.getPrice(),
                            1
                    );
                    order.addItem(item);
                    subtotal = item.getSubtotal();
                }

                order.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
                order.setTotalAmount(subtotal.setScale(2, RoundingMode.HALF_UP));
                savedOrders.add(order);
            }
        }

        List<Order> persisted = orderRepository.saveAll(savedOrders);
        List<Payment> payments = new ArrayList<>(persisted.size());
        for (Order o : persisted) {
            Payment payment = new Payment();
            payment.setOrderId(o.getId());
            payment.setProvider(o.getPaymentProvider());
            payment.setReference(o.getPaymentReference());
            payment.setAmount(o.getTotalAmount());
            payment.setStatus(o.getPaymentStatus());
            payment.setCreatedAt(o.getCreatedAt());
            payments.add(payment);
        }
        paymentRepository.saveAll(payments);
        return persisted.size();
    }

    private static double monthlySeasonality(int month) {
        return switch (month) {
            case 1 -> 0.94;
            case 2 -> 0.88;
            case 3 -> 0.96;
            case 4 -> 1.02;
            case 5 -> 1.10;
            case 6 -> 1.15;
            case 7 -> 1.05;
            case 8 -> 1.18;
            case 9 -> 1.22;
            case 10 -> 1.12;
            case 11 -> 1.36;
            case 12 -> 1.50;
            default -> 1.0;
        };
    }

    private static Product pickWeightedProduct(
            Map<String, List<Product>> byCategory,
            List<Product> allProducts,
            int month,
            Random random) {
        // Seasonal category affinities so category forecasts show distinct patterns
        List<String> weightedCategories = new ArrayList<>();
        weightedCategories.add("Headphone");
        weightedCategories.add("Headphone");
        weightedCategories.add("Laptop");
        weightedCategories.add("Furniture");
        weightedCategories.add("Shoe");
        weightedCategories.add("Bag");
        weightedCategories.add("Book");

        if (month == 8 || month == 9) {
            weightedCategories.add("Laptop");
            weightedCategories.add("Book");
            weightedCategories.add("Bag");
        } else if (month == 11 || month == 12) {
            weightedCategories.add("Laptop");
            weightedCategories.add("Headphone");
            weightedCategories.add("Furniture");
        } else if (month >= 4 && month <= 7) {
            weightedCategories.add("Shoe");
            weightedCategories.add("Bag");
        }

        String chosenCat = weightedCategories.get(random.nextInt(weightedCategories.size()));
        List<Product> pool = byCategory.get(chosenCat);
        if (pool == null || pool.isEmpty()) {
            return allProducts.get(random.nextInt(allProducts.size()));
        }
        return pool.get(random.nextInt(pool.size()));
    }

    private static int pickQuantityForCategory(String category, int month, Random random) {
        int base = 1 + (random.nextDouble() < 0.30 ? 1 : 0) + (random.nextDouble() < 0.10 ? 1 : 0);
        if ("Book".equalsIgnoreCase(category) || "Headphone".equalsIgnoreCase(category)) {
            if (month == 11 || month == 12 || month == 8 || month == 9) {
                base += random.nextInt(2);
            }
        }
        if ("Laptop".equalsIgnoreCase(category) || "Furniture".equalsIgnoreCase(category)) {
            return random.nextDouble() < 0.22 ? 2 : 1;
        }
        return Math.min(4, base);
    }

    private static String[] pickOrderAndPaymentStatus(Random random, String provider) {
        double r = random.nextDouble();
        if (r < 0.82) {
            return new String[]{"COMPLETED", "PAID"};
        }
        if (r < 0.89) {
            return new String[]{"SHIPPED", "PAID"};
        }
        if (r < 0.94) {
            return new String[]{"PROCESSING", "PAID"};
        }
        if (r < 0.97) {
            return new String[]{"PLACED", "COD".equals(provider) ? "UNPAID" : "PENDING"};
        }
        return new String[]{"CANCELLED", "CANCELLED"};
    }

    private static String paymentMethodLabel(String provider) {
        return switch (provider) {
            case "STRIPE" -> "Stripe Card";
            case "PAYPAL" -> "PayPal";
            case "PAYWAY" -> "ABA PayWay";
            default -> "Cash on Delivery";
        };
    }

    private List<ProductSeed> buildCatalogSeeds() {
        return List.of(
                // Furniture (8 products)
                new ProductSeed("ErgoPro Mesh Office Chair", "Breathable lumbar-support ergonomic chair with 4D armrests and tilt lock.",
                        new BigDecimal("329.00"), new BigDecimal("419.00"), 34, 4.9, 64, "Furniture",
                        "https://images.unsplash.com/photo-1580480055273-228ff5388ef8?w=600&auto=format&fit=crop&q=80",
                        "Charcoal", "Best Seller", "Office Chair", "Breathable Mesh"),
                new ProductSeed("Nordic Oak Standing Desk", "Dual-motor height-adjustable standing desk with solid European oak top.",
                        new BigDecimal("589.00"), new BigDecimal("720.00"), 18, 4.9, 51, "Furniture",
                        "https://images.unsplash.com/photo-1518455027359-f3f8164ba6bd?w=600&auto=format&fit=crop&q=80",
                        "Natural Oak", "Popular", "Desk", "Solid Oak & Steel"),
                new ProductSeed("Velvet Lounge Accent Sofa", "Deep-cushioned two-seater accent sofa built for modern living spaces.",
                        new BigDecimal("749.00"), new BigDecimal("899.00"), 12, 4.8, 39, "Furniture",
                        "https://images.unsplash.com/photo-1555041469-a586c61ea9bc?w=600&auto=format&fit=crop&q=80",
                        "Emerald Green", "Featured", "Sofa", "Velvet & Kiln-Dried Wood"),
                new ProductSeed("Minimalist Ladder Bookshelf", "Five-tier vertical bookshelf with matte steel frame and walnut shelves.",
                        new BigDecimal("189.00"), new BigDecimal("249.00"), 40, 4.7, 45, "Furniture",
                        "https://images.unsplash.com/photo-1594620302200-9a762244a156?w=600&auto=format&fit=crop&q=80",
                        "Walnut", "Trending", "Storage", "Walnut Veneer"),
                new ProductSeed("Studio Acoustic Side Table", "Compact round side table with concealed cable channel for home studios.",
                        new BigDecimal("145.00"), new BigDecimal("195.00"), 55, 4.6, 28, "Furniture",
                        "https://images.unsplash.com/photo-1532372320572-cda25653a26d?w=600&auto=format&fit=crop&q=80",
                        "Espresso", "Sale", "Table", "Ash Wood"),
                new ProductSeed("Dual Monitor Bamboo Riser", "Wide desk shelf with built-in organizer tray for dual monitor setups.",
                        new BigDecimal("79.00"), new BigDecimal("109.00"), 80, 4.8, 72, "Furniture",
                        "https://images.unsplash.com/photo-1524758631624-e2822e304c36?w=600&auto=format&fit=crop&q=80",
                        "Bamboo", "Hot Deal", "Desk Accessory", "Natural Bamboo"),
                new ProductSeed("Halo Arc Floor Lamp", "Dimmable warm-LED arc floor lamp with heavy marble base.",
                        new BigDecimal("129.00"), new BigDecimal("169.00"), 36, 4.8, 33, "Furniture",
                        "https://images.unsplash.com/photo-1507473885765-e6ed057f782c?w=600&auto=format&fit=crop&q=80",
                        "Brushed Brass", "New", "Lighting", "Brass & Marble"),
                new ProductSeed("Modular Storage Ottoman", "Upholstered storage bench with soft-close lid and solid legs.",
                        new BigDecimal("95.00"), new BigDecimal("135.00"), 48, 4.7, 29, "Furniture",
                        "https://images.unsplash.com/photo-1586023492125-27b2c045efd7?w=600&auto=format&fit=crop&q=80",
                        "Warm Grey", "Popular", "Seating", "Woven Linen"),

                // Shoe (8 products)
                new ProductSeed("AirStride Carbon Runners", "Lightweight responsive running shoes engineered for daily road mileage.",
                        new BigDecimal("139.00"), new BigDecimal("179.00"), 65, 4.9, 98, "Shoe",
                        "https://images.unsplash.com/photo-1542291026-7eec264c27ff?w=600&auto=format&fit=crop&q=80",
                        "Crimson Red", "Best Seller", "Running", "Engineered Knit"),
                new ProductSeed("Urban Leather Chelsea Boots", "Full-grain leather slip-on boots with Goodyear welt rubber sole.",
                        new BigDecimal("179.00"), new BigDecimal("229.00"), 35, 4.8, 57, "Shoe",
                        "https://images.unsplash.com/photo-1638247025967-b4e38f787b76?w=600&auto=format&fit=crop&q=80",
                        "Cognac Brown", "Featured", "Boots", "Full-Grain Leather"),
                new ProductSeed("CloudWalk Knit Slip-Ons", "Breathable everyday slip-on sneakers with memory foam insole.",
                        new BigDecimal("89.00"), new BigDecimal("119.00"), 90, 4.7, 84, "Shoe",
                        "https://images.unsplash.com/photo-1560769629-975ec94e6a86?w=600&auto=format&fit=crop&q=80",
                        "Mint White", "Popular", "Casual", "Recycled Knit"),
                new ProductSeed("TrailBlaze Waterproof Hikers", "All-terrain hiking boots with Vibram grip and waterproof membrane.",
                        new BigDecimal("165.00"), new BigDecimal("215.00"), 42, 4.9, 61, "Shoe",
                        "https://images.unsplash.com/photo-1520639888713-7851133b1ed0?w=600&auto=format&fit=crop&q=80",
                        "Olive Black", "Trending", "Outdoor", "Nubuck & Gore-Tex"),
                new ProductSeed("Classic Canvas Court Low", "Timeless low-top court sneakers with cushioned cupsole.",
                        new BigDecimal("69.00"), new BigDecimal("89.00"), 110, 4.6, 112, "Shoe",
                        "https://images.unsplash.com/photo-1525966222134-fcfa99b8ae77?w=600&auto=format&fit=crop&q=80",
                        "Optic White", "Hot Deal", "Lifestyle", "Organic Canvas"),
                new ProductSeed("Velocity Marathon Trainers", "Pebax-foam race-day shoes with full-length propulsion plate.",
                        new BigDecimal("199.00"), new BigDecimal("249.00"), 28, 4.9, 49, "Shoe",
                        "https://images.unsplash.com/photo-1606107557195-0e29a4b5b4aa?w=600&auto=format&fit=crop&q=80",
                        "Neon Volt", "Premium", "Running", "Carbon & Pebax"),
                new ProductSeed("Suede Studio Loafers", "Hand-stitched suede penny loafers tailored for smart-casual wear.",
                        new BigDecimal("125.00"), new BigDecimal("165.00"), 46, 4.7, 36, "Shoe",
                        "https://images.unsplash.com/photo-1533867617858-e7b97e060509?w=600&auto=format&fit=crop&q=80",
                        "Sand Suede", "New", "Formal", "Italian Suede"),
                new ProductSeed("Apex CrossFit Trainers", "Flat-heel stability trainers built for gym lifting and HIIT.",
                        new BigDecimal("149.00"), new BigDecimal("189.00"), 54, 4.8, 73, "Shoe",
                        "https://images.unsplash.com/photo-1595950653106-6c9ebd614d3a?w=600&auto=format&fit=crop&q=80",
                        "Slate Blue", "Sale", "Training", "Ballistic Mesh"),

                // Bag (8 products)
                new ProductSeed("Nomad Tech Backpack 28L", "Water-resistant commuter backpack with suspended 16-inch laptop sleeve.",
                        new BigDecimal("129.00"), new BigDecimal("169.00"), 60, 4.9, 104, "Bag",
                        "https://images.unsplash.com/photo-1553062407-98eeb64c6a62?w=600&auto=format&fit=crop&q=80",
                        "Obsidian", "Best Seller", "Backpack", "Cordura Ballistic"),
                new ProductSeed("Heritage Leather Messenger", "Vegetable-tanned leather crossbody satchel with brass hardware.",
                        new BigDecimal("219.00"), new BigDecimal("279.00"), 26, 4.9, 48, "Bag",
                        "https://images.unsplash.com/photo-1548036328-c9fa89d128fa?w=600&auto=format&fit=crop&q=80",
                        "Saddle Tan", "Premium", "Messenger", "Full-Grain Leather"),
                new ProductSeed("AeroLite Weekender Duffel", "Carry-on compliant travel duffel with dedicated shoe compartment.",
                        new BigDecimal("159.00"), new BigDecimal("199.00"), 38, 4.8, 62, "Bag",
                        "https://images.unsplash.com/photo-1553062407-98eeb64c6a62?w=600&auto=format&fit=crop&q=80",
                        "Navy", "Popular", "Duffel", "Recycled Ripstop"),
                new ProductSeed("Minimalist Crossbody Sling", "Compact 5L everyday sling bag with magnetic quick-release buckle.",
                        new BigDecimal("59.00"), new BigDecimal("79.00"), 95, 4.7, 89, "Bag",
                        "https://images.unsplash.com/photo-1590874103328-eac38a683ce7?w=600&auto=format&fit=crop&q=80",
                        "Matte Black", "Trending", "Sling", "Waterproof Nylon"),
                new ProductSeed("Executive 16 Briefcase", "Structured business briefcase with luggage pass-through and RFID pocket.",
                        new BigDecimal("185.00"), new BigDecimal("235.00"), 32, 4.8, 41, "Bag",
                        "https://images.unsplash.com/photo-1547949003-9792a18a2601?w=600&auto=format&fit=crop&q=80",
                        "Graphite", "Featured", "Briefcase", "Saffiano Leather"),
                new ProductSeed("Heavyweight Canvas Tote", "18oz organic canvas tote with interior bottle sleeve and zip top.",
                        new BigDecimal("45.00"), new BigDecimal("65.00"), 120, 4.6, 77, "Bag",
                        "https://images.unsplash.com/photo-1591561954557-26941169b49e?w=600&auto=format&fit=crop&q=80",
                        "Natural Cream", "Hot Deal", "Tote", "Organic Cotton Canvas"),
                new ProductSeed("StormShield Rolltop Pack", "Seam-sealed cycling backpack designed for heavy monsoon commutes.",
                        new BigDecimal("139.00"), new BigDecimal("179.00"), 44, 4.8, 53, "Bag",
                        "https://images.unsplash.com/photo-1622560480605-d83c853bc5c3?w=600&auto=format&fit=crop&q=80",
                        "Forest Green", "New", "Backpack", "TPU Tarpaulin"),
                new ProductSeed("Voyager Camera Backpack", "Modular padded camera & drone pack with quick side-access hatch.",
                        new BigDecimal("175.00"), new BigDecimal("219.00"), 29, 4.9, 44, "Bag",
                        "https://images.unsplash.com/photo-1581605405669-fcdf81165afa?w=600&auto=format&fit=crop&q=80",
                        "Ash Slate", "Sale", "Camera Bag", "Weatherproof Nylon"),

                // Laptop (8 products)
                new ProductSeed("ProBook Ultra 14 OLED", "14-inch 2.8K OLED ultrabook with 32GB RAM, 1TB NVMe SSD, and 16-hour battery.",
                        new BigDecimal("1199.00"), new BigDecimal("1399.00"), 22, 4.9, 86, "Laptop",
                        "https://images.unsplash.com/photo-1496181133206-80ce9b88a853?w=600&auto=format&fit=crop&q=80",
                        "Space Silver", "Best Seller", "Ultrabook", "CNC Aluminum"),
                new ProductSeed("Creator Studio 16 RTX", "16-inch color-calibrated workstation laptop for 4K editing and 3D rendering.",
                        new BigDecimal("1899.00"), new BigDecimal("2199.00"), 14, 4.9, 54, "Laptop",
                        "https://images.unsplash.com/photo-1517336714731-489689fd1ca8?w=600&auto=format&fit=crop&q=80",
                        "Space Black", "Premium", "Workstation", "Unibody Aluminum"),
                new ProductSeed("AirSlim M-Series 13", "Fanless featherweight 13.6-inch laptop with all-day battery life.",
                        new BigDecimal("1099.00"), new BigDecimal("1249.00"), 30, 4.9, 118, "Laptop",
                        "https://images.unsplash.com/photo-1611186871348-b1ce696e52c9?w=600&auto=format&fit=crop&q=80",
                        "Starlight", "Popular", "Ultrabook", "Recycled Aluminum"),
                new ProductSeed("DevStation 15 Workstation", "Developer-focused Linux-ready laptop with 64GB ECC memory support.",
                        new BigDecimal("1499.00"), new BigDecimal("1749.00"), 19, 4.8, 43, "Laptop",
                        "https://images.unsplash.com/photo-1525547719571-a2d4ac8945e2?w=600&auto=format&fit=crop&q=80",
                        "Matte Carbon", "Featured", "Developer", "Magnesium Alloy"),
                new ProductSeed("FlexConvert 2-in-1 Touch", "360-degree convertible touchscreen laptop with included active stylus.",
                        new BigDecimal("949.00"), new BigDecimal("1149.00"), 27, 4.7, 52, "Laptop",
                        "https://images.unsplash.com/photo-1588872657578-7efd1f1555ed?w=600&auto=format&fit=crop&q=80",
                        "Platinum", "Trending", "2-in-1", "Brushed Aluminum"),
                new ProductSeed("NitroBlade Gaming 16", "240Hz QHD gaming laptop with vapor-chamber cooling and mechanical keyboard.",
                        new BigDecimal("1649.00"), new BigDecimal("1899.00"), 16, 4.8, 69, "Laptop",
                        "https://images.unsplash.com/photo-1603302576837-37561b2e2302?w=600&auto=format&fit=crop&q=80",
                        "Eclipse Black", "Hot Deal", "Gaming", "Anodized Alloy"),
                new ProductSeed("SwiftLite EduBook 14", "Durable everyday student laptop with fast USB-C charging and anti-glare IPS.",
                        new BigDecimal("499.00"), new BigDecimal("629.00"), 55, 4.6, 91, "Laptop",
                        "https://images.unsplash.com/photo-1531297484001-80022131f5a1?w=600&auto=format&fit=crop&q=80",
                        "Glacier Blue", "Sale", "Student", "Reinforced Polycarbonate"),
                new ProductSeed("ZenCore Carbon 14", "Sub-1kg enterprise ultrabook with hardware privacy shutter and LTE.",
                        new BigDecimal("1349.00"), new BigDecimal("1599.00"), 20, 4.8, 37, "Laptop",
                        "https://images.unsplash.com/photo-1541807084-5c52b6b3adef?w=600&auto=format&fit=crop&q=80",
                        "Carbon Black", "New", "Business", "Carbon Fiber"),

                // Book (8 products)
                new ProductSeed("Designing Data Systems", "Comprehensive guide to scalable distributed storage, streams, and reliability.",
                        new BigDecimal("48.00"), new BigDecimal("59.00"), 95, 4.9, 134, "Book",
                        "https://images.unsplash.com/photo-1544716278-ca5e3f4abd8c?w=600&auto=format&fit=crop&q=80",
                        "Hardcover", "Best Seller", "Engineering", "Archival Paper"),
                new ProductSeed("Clean Architecture Patterns", "Practical software design patterns for maintainable enterprise applications.",
                        new BigDecimal("42.00"), new BigDecimal("54.00"), 85, 4.8, 92, "Book",
                        "https://images.unsplash.com/photo-1512820790803-83ca734da794?w=600&auto=format&fit=crop&q=80",
                        "Paperback", "Popular", "Software", "Matte Cover"),
                new ProductSeed("Practical ML.NET Engineering", "Hands-on machine learning, SSA forecasting, and regression pipelines in .NET.",
                        new BigDecimal("54.00"), new BigDecimal("68.00"), 70, 4.9, 61, "Book",
                        "https://images.unsplash.com/photo-1532012197267-da84d127e765?w=600&auto=format&fit=crop&q=80",
                        "Hardcover", "Featured", "AI & ML", "Hardbound Edition"),
                new ProductSeed("Spring Boot in Production", "Building resilient REST APIs, JPA persistence, and cloud-ready Java services.",
                        new BigDecimal("46.00"), new BigDecimal("58.00"), 80, 4.9, 78, "Book",
                        "https://images.unsplash.com/photo-1495446815901-a7297e633e8d?w=600&auto=format&fit=crop&q=80",
                        "Paperback", "Trending", "Java", "Satin Finish"),
                new ProductSeed("Modern UI/UX Design Craft", "Visual hierarchy, typography systems, and interactive prototyping principles.",
                        new BigDecimal("39.00"), new BigDecimal("49.00"), 65, 4.7, 54, "Book",
                        "https://images.unsplash.com/photo-1524995997946-a1c2e315a42f?w=600&auto=format&fit=crop&q=80",
                        "Hardcover", "New", "Design", "Coated Art Paper"),
                new ProductSeed("Quantitative Retail Analytics", "Demand forecasting, pricing elasticity, and inventory optimization.",
                        new BigDecimal("52.00"), new BigDecimal("65.00"), 55, 4.8, 42, "Book",
                        "https://images.unsplash.com/photo-1456513080510-7bf3a84b82f8?w=600&auto=format&fit=crop&q=80",
                        "Hardcover", "Premium", "Business", "Archival Paper"),
                new ProductSeed("Algorithms & Scale Handbook", "Illustrated guide to graph algorithms, caching, and system trade-offs.",
                        new BigDecimal("44.00"), new BigDecimal("55.00"), 75, 4.8, 81, "Book",
                        "https://images.unsplash.com/photo-1519682337058-a94d519337bc?w=600&auto=format&fit=crop&q=80",
                        "Paperback", "Hot Deal", "Computer Science", "Matte Cover"),
                new ProductSeed("Product Strategy Playbook", "Customer discovery, roadmap prioritization, and SaaS metrics frameworks.",
                        new BigDecimal("35.00"), new BigDecimal("45.00"), 90, 4.7, 49, "Book",
                        "https://images.unsplash.com/photo-1507842217343-583bb7270b66?w=600&auto=format&fit=crop&q=80",
                        "Paperback", "Sale", "Management", "Recycled Stock")
        );
    }

    public record SeedSummary(int productsAdded, int ordersAdded) {
    }

    private record ProductSeed(
            String name,
            String description,
            BigDecimal price,
            BigDecimal originalPrice,
            int stock,
            double rating,
            int reviewsCount,
            String category,
            String imageUrl,
            String color,
            String badge,
            String type,
            String material) {
    }
}
