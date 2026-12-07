package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.ui.Model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class DashboardDataService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final UserService userService;

    public DashboardDataService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            UserService userService) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.userService = userService;
    }

    public boolean populate(String username, Model model, String activePage) {
        if (username == null) {
            return false;
        }

        User user = userService.findByUsername(username).orElse(null);
        if (user == null || !userService.isAdmin(username)) {
            return false;
        }

        List<Order> recentOrders = orderRepository.findAllByOrderByCreatedAtDesc();
        List<Product> products = productRepository.findAll();
        Map<String, Long> categoryCounts = products.stream()
                .filter(product -> product.getCategory() != null)
                .collect(Collectors.groupingBy(Product::getCategory, Collectors.counting()));
        BigDecimal totalSalesRevenue = recentOrders.stream()
                .filter(order -> "COMPLETED".equalsIgnoreCase(order.getStatus()))
                .map(Order::getTotalAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        model.addAttribute("user", user);
        model.addAttribute("recentOrders", recentOrders);
        model.addAttribute("products", products);
        model.addAttribute("categories", categoryRepository.findAll());
        model.addAttribute("categoryCounts", categoryCounts);
        model.addAttribute("totalSalesRevenue", totalSalesRevenue);
        model.addAttribute("totalOrdersCount", recentOrders.size());
        model.addAttribute("totalProductsCount", products.size());
        model.addAttribute("totalCategoriesCount", categoryRepository.count());
        model.addAttribute("activePage", activePage != null ? activePage : "dashboard");

        return true;
    }

    public boolean isAdmin(String username) {
        return userService.isAdmin(username);
    }
}
