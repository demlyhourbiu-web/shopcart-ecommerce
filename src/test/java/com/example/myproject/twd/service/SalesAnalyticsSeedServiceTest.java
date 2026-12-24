package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.repository.ProductRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SalesAnalyticsSeedServiceTest {

    @Test
    void seedsMultipleProductsPerCategoryAndHistoricalOrders() {
        CategoryRepository catRepo = mock(CategoryRepository.class);
        ProductRepository prodRepo = mock(ProductRepository.class);
        OrderRepository orderRepo = mock(OrderRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);

        List<Category> categories = new ArrayList<>(List.of(
                new Category("Furniture", "0 Items", "bi-lamp"),
                new Category("Headphone", "0 Items", "bi-headphones"),
                new Category("Shoe", "0 Items", "bi-bag-dash"),
                new Category("Bag", "0 Items", "bi-handbag"),
                new Category("Laptop", "0 Items", "bi-laptop"),
                new Category("Book", "0 Items", "bi-book")
        ));
        for (int i = 0; i < categories.size(); i++) {
            categories.get(i).setId((long) (i + 1));
        }

        List<Product> products = new ArrayList<>();
        List<Order> orders = new ArrayList<>();
        AtomicLong prodIdSeq = new AtomicLong(10);
        AtomicLong orderIdSeq = new AtomicLong(1);

        when(catRepo.findAll()).thenReturn(categories);
        when(catRepo.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(prodRepo.findAll()).thenAnswer(inv -> products);
        when(prodRepo.saveAll(anyList())).thenAnswer(inv -> {
            List<Product> saved = inv.getArgument(0);
            for (Product p : saved) {
                if (p.getId() == null) {
                    p.setId(prodIdSeq.getAndIncrement());
                }
            }
            products.addAll(saved);
            return saved;
        });
        when(orderRepo.findAll()).thenAnswer(inv -> orders);
        when(orderRepo.saveAll(anyList())).thenAnswer(inv -> {
            List<Order> saved = inv.getArgument(0);
            for (Order o : saved) {
                if (o.getId() == null) {
                    o.setId(orderIdSeq.getAndIncrement());
                }
            }
            orders.addAll(saved);
            return saved;
        });
        when(payRepo.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        SalesAnalyticsSeedService seedService = new SalesAnalyticsSeedService(catRepo, prodRepo, orderRepo, payRepo);
        SalesAnalyticsSeedService.SeedSummary summary = seedService.ensureCatalogAndHistoricalSales();

        assertEquals(40, summary.productsAdded());
        assertTrue(summary.ordersAdded() >= 200, "Should seed 24 months of historical orders");

        Map<String, Long> countPerCategory = products.stream()
                .collect(Collectors.groupingBy(Product::getCategory, Collectors.counting()));
        assertEquals(8L, countPerCategory.get("Furniture"));
        assertEquals(8L, countPerCategory.get("Shoe"));
        assertEquals(8L, countPerCategory.get("Bag"));
        assertEquals(8L, countPerCategory.get("Laptop"));
        assertEquals(8L, countPerCategory.get("Book"));

        // Running a second time is idempotent
        SalesAnalyticsSeedService.SeedSummary secondRun = seedService.ensureCatalogAndHistoricalSales();
        assertEquals(0, secondRun.productsAdded());
        assertEquals(0, secondRun.ordersAdded());
    }
}
