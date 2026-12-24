package com.example.myproject.twd.config;

import com.example.myproject.twd.entity.*;
import com.example.myproject.twd.repository.*;
import com.example.myproject.twd.service.SalesAnalyticsSeedService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Configuration
public class DataInitializer {

    @Value("${app.bootstrap-admin.username:}")
    private String bootstrapAdminUsername;

    @Value("${app.bootstrap-admin.password:}")
    private String bootstrapAdminPassword;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CommandLineRunner initData(
            ProductRepository productRepo,
            CategoryRepository categoryRepo,
            BankCardRepository cardRepo,
            TransactionRepository transactionRepo,
            UserRepository userRepo,
            CustomerRepository customerRepo,
            PasswordEncoder passwordEncoder,
            SalesAnalyticsSeedService salesAnalyticsSeedService) {
        return args -> {
            // Seed Categories from Image 2
            if (categoryRepo.count() == 0) {
                categoryRepo.saveAll(List.of(
                        new Category("Furniture", "0 Items", "bi-lamp"),
                        new Category("Headphone", "0 Items", "bi-headphones"),
                        new Category("Shoe", "0 Items", "bi-bag-dash"),
                        new Category("Bag", "0 Items", "bi-handbag"),
                        new Category("Laptop", "0 Items", "bi-laptop"),
                        new Category("Book", "0 Items", "bi-book")
                ));
            }

            // Seed Products from Image 2
            if (productRepo.count() == 0) {
                productRepo.saveAll(List.of(
                        new Product(
                                "Wireless Earbuds, IPX8",
                                "Compact wireless earbuds with an IPX8 water-resistant design and a portable charging case.",
                                new BigDecimal("89.00"),
                                new BigDecimal("149.00"),
                                45, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1590658268037-6bf12165a8df?w=600&auto=format&fit=crop&q=80",
                                "Midnight Black", "Popular", "In-Ear", "Waterproof IPX8"
                        ),
                        new Product(
                                "AirPods Max",
                                "A perfect balance of high-fidelity audio and the effortless magic of AirPods with active noise cancellation.",
                                new BigDecimal("559.00"),
                                new BigDecimal("699.00"),
                                30, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1546435770-a3e426bf472b?w=600&auto=format&fit=crop&q=80",
                                "Pink", "Best Seller", "Over-Ear", "Anodized Aluminum"
                        ),
                        new Product(
                                "Bose BT Earphones",
                                "Wireless headphones with deep bass and a comfortable over-ear fit.",
                                new BigDecimal("289.00"),
                                new BigDecimal("349.00"),
                                25, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=600&auto=format&fit=crop&q=80",
                                "Matte Black", "Hot Deal", "Wireless", "Memory Foam"
                        ),
                        new Product(
                                "VIVEFOX Headphones",
                                "Wired Stereo Headsets With Mic for high-clarity voice calls and gaming.",
                                new BigDecimal("39.00"),
                                new BigDecimal("79.00"),
                                70, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1583394838336-acd977736f90?w=600&auto=format&fit=crop&q=80",
                                "Fire Red", "50% Off", "Wired", "Breathable Mesh"
                        ),
                        new Product(
                                "JBL TUNE 600BTNC",
                                "Wireless noise-cancelling headphones designed for comfortable everyday listening.",
                                new BigDecimal("59.00"),
                                new BigDecimal("119.00"),
                                50, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1484704849700-f032a568e944?w=600&auto=format&fit=crop&q=80",
                                "Graphite", "Sale", "Noise Canceling", "Titanium Frame"
                        ),
                        new Product(
                                "TAGRY Bluetooth",
                                "Wireless earbuds with a dual LED charging case and a digital battery display.",
                                new BigDecimal("109.00"),
                                new BigDecimal("199.00"),
                                60, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1606220588913-b3aacb4d2f46?w=600&auto=format&fit=crop&q=80",
                                "Cyberpunk Black", "Trending", "In-Ear", "Composite Diaphragm"
                        ),
                        new Product(
                                "Monster MNFLEX",
                                "Flex Active Noise Canceling Bluetooth with flexible neckband and magnetic earbuds.",
                                new BigDecimal("89.75"),
                                new BigDecimal("159.00"),
                                40, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1577174881658-0f30ed549adc?w=600&auto=format&fit=crop&q=80",
                                "Obsidian", "Featured", "Neckband", "Liquid Silicone"
                        ),
                        new Product(
                                "Mpow CH6",
                                "Kids Headphones with safe 85dB volume limiter and durable tangle-free wire.",
                                new BigDecimal("569.00"),
                                new BigDecimal("699.00"),
                                15, 0.0, 0, "Headphone",
                                "https://images.unsplash.com/photo-1545127398-14699f92334b?w=600&auto=format&fit=crop&q=80",
                                "Sky Blue", "Premium", "Kids", "Eco-friendly Polymer"
                        )
                ));
            }

            Map<String, String> correctedDescriptions = Map.of(
                    "Wireless Earbuds, IPX8",
                    "Compact wireless earbuds with an IPX8 water-resistant design and a portable charging case.",
                    "Bose BT Earphones",
                    "Wireless headphones with deep bass and a comfortable over-ear fit.",
                    "JBL TUNE 600BTNC",
                    "Wireless noise-cancelling headphones designed for comfortable everyday listening.",
                    "TAGRY Bluetooth",
                    "Wireless earbuds with a dual LED charging case and a digital battery display."
            );
            Map<String, String> oldDescriptions = Map.of(
                    "Wireless Earbuds, IPX8",
                    "Organic Cotton, fairtrade certified ergonomic earbuds with waterproof nano-coating.",
                    "Bose BT Earphones",
                    "Table with air purifier, stained venner/black acoustics with signature deep bass.",
                    "JBL TUNE 600BTNC",
                    "Premium Bone Conduction Open Ear Bluetooth with lightweight comfortable fit.",
                    "TAGRY Bluetooth",
                    "256, 8 core GPU, 8 GB digital power display with dual LED charging case."
            );
            Map<String, Long> categoryIdsByName = categoryRepo.findAll().stream()
                    .filter(category -> category.getName() != null)
                    .collect(Collectors.toMap(
                            category -> category.getName().trim().toLowerCase(Locale.ROOT),
                            Category::getId,
                            (existing, duplicate) -> existing));

            productRepo.findAll().forEach(product -> {
                boolean updated = false;
                if (oldDescriptions.get(product.getName()) != null
                        && oldDescriptions.get(product.getName()).equals(product.getDescription())) {
                    product.setDescription(correctedDescriptions.get(product.getName()));
                    updated = true;
                }
                if (Double.valueOf(5.0).equals(product.getRating())
                        && Integer.valueOf(121).equals(product.getReviewsCount())) {
                    product.setRating(0.0);
                    product.setReviewsCount(0);
                    updated = true;
                }
                if (product.getCategoryId() == null && product.getCategory() != null) {
                    Long matchedId = categoryIdsByName.get(product.getCategory().trim().toLowerCase(Locale.ROOT));
                    if (matchedId != null) {
                        product.setCategoryId(matchedId);
                        updated = true;
                    }
                }
                if (updated) {
                    productRepo.save(product);
                }
            });

            cardRepo.findAll().stream()
                    .filter(card -> "Lucia Esperanza".equals(card.getCardHolder())
                            && "3892 7835".equals(card.getCardNumber()))
                    .forEach(cardRepo::delete);

            transactionRepo.deleteAllByTitleAndAccountMaskedAndDateTextAndAmountAndTypeAndProvider(
                    "Paypal", "******870932", "18 September, 2025",
                    new BigDecimal("89.00"), "INCOME", "paypal");
            transactionRepo.deleteAllByTitleAndAccountMaskedAndDateTextAndAmountAndTypeAndProvider(
                    "Wise", "******870932", "17 September, 2025",
                    new BigDecimal("30.00"), "INCOME", "wise");
            transactionRepo.deleteAllByTitleAndAccountMaskedAndDateTextAndAmountAndTypeAndProvider(
                    "Dropbox", "******870932", "12 September, 2025",
                    new BigDecimal("75.00"), "EXPENSE", "dropbox");

            userRepo.findByUsername("albert").ifPresent(albert -> {
                if (passwordEncoder.matches("admin123", albert.getPassword())) {
                    albert.setRole("ROLE_USER");
                    userRepo.save(albert);
                }
            });

            if (bootstrapAdminUsername.isBlank() != bootstrapAdminPassword.isBlank()) {
                throw new IllegalStateException(
                        "Set both APP_BOOTSTRAP_ADMIN_USERNAME and APP_BOOTSTRAP_ADMIN_PASSWORD to bootstrap an administrator");
            }
            if (!bootstrapAdminUsername.isBlank()) {
                if (bootstrapAdminPassword.length() < 16) {
                    throw new IllegalStateException("Bootstrap administrator password must be at least 16 characters");
                }
                String username = bootstrapAdminUsername.trim();
                User admin = userRepo.findByUsername(username).orElseGet(User::new);
                admin.setUsername(username);
                if (admin.getEmail() == null || admin.getEmail().isBlank()) {
                    admin.setEmail("admin+" + username + "@localhost.invalid");
                }
                admin.setPassword(passwordEncoder.encode(bootstrapAdminPassword));
                admin.setRole("ROLE_ADMIN");
                if (admin.getCreatedAt() == null) {
                    admin.setCreatedAt(LocalDateTime.now());
                }
                userRepo.save(admin);
            }

            userRepo.findAll().forEach(existingUser -> {
                if (existingUser.getHasPassword() == null) {
                    boolean resolvedHasPassword = !("GOOGLE".equalsIgnoreCase(existingUser.getAuthProvider())
                            || "EMAIL_OTP".equalsIgnoreCase(existingUser.getAuthProvider()))
                            && existingUser.getPassword() != null && !existingUser.getPassword().isBlank();
                    existingUser.setHasPassword(resolvedHasPassword);
                    userRepo.save(existingUser);
                }
            });

            if (customerRepo.count() == 0) {
                userRepo.findAll().forEach(user -> {
                    if (user.getEmail() != null && !user.getEmail().isBlank()
                            && !customerRepo.existsByEmailIgnoreCase(user.getEmail().trim())) {
                        Customer customer = new Customer();
                        String displayName = user.getFullName() != null && !user.getFullName().isBlank()
                                ? user.getFullName().trim()
                                : user.getUsername();
                        customer.setFullName(displayName);
                        customer.setEmail(user.getEmail().trim().toLowerCase(Locale.ROOT));
                        customer.setPhoneNumber(user.getPhoneNumber());
                        customerRepo.save(customer);
                    }
                });
            }

            salesAnalyticsSeedService.ensureCatalogAndHistoricalSales();
        };
    }
}
