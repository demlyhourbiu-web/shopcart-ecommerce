package com.example.myproject.twd.service;

import com.example.myproject.twd.dto.MlForecastDtos.SalesFilterRequest;
import com.example.myproject.twd.dto.MlForecastDtos.SalesForecastReport;
import com.example.myproject.twd.entity.Category;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.CategoryRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MlNetForecastServiceTest {

    @Test
    void runsRealMlNetForecastEngineAcrossFilteredHistory() {
        OrderRepository orderRepo = mock(OrderRepository.class);
        ProductRepository productRepo = mock(ProductRepository.class);
        CategoryRepository categoryRepo = mock(CategoryRepository.class);

        Category laptopCat = new Category("Laptop", "8 Items", "bi-laptop");
        laptopCat.setId(5L);
        Category phoneCat = new Category("Headphone", "8 Items", "bi-headphones");
        phoneCat.setId(2L);
        when(categoryRepo.findAll()).thenReturn(List.of(laptopCat, phoneCat));

        Product laptop = new Product("ProBook Ultra 14", "OLED Laptop", new BigDecimal("1200.00"), 15, "Laptop");
        laptop.setId(101L);
        Product headphone = new Product("AirPods Max", "ANC Headphones", new BigDecimal("550.00"), 25, "Headphone");
        headphone.setId(102L);
        when(productRepo.findAll()).thenReturn(List.of(laptop, headphone));

        List<Order> orders = new ArrayList<>();
        LocalDateTime base = LocalDateTime.of(2025, 1, 15, 10, 0);
        for (int i = 0; i < 18; i++) {
            LocalDateTime dt = base.plusMonths(i);
            Order o = new Order();
            o.setId((long) (i + 1));
            o.setOrderNumber("HIST-TEST-" + i);
            o.setStatus("COMPLETED");
            o.setPaymentProvider("STRIPE");
            o.setCreatedAt(dt);

            int laptopQty = (i % 3 == 0) ? 2 : 1;
            OrderItem li = new OrderItem(101L, laptop.getName(), null, laptop.getPrice(), laptopQty);
            OrderItem hi = new OrderItem(102L, headphone.getName(), null, headphone.getPrice(), 2);
            o.addItem(li);
            o.addItem(hi);
            o.setSubtotal(li.getSubtotal().add(hi.getSubtotal()));
            o.setTotalAmount(o.getSubtotal());
            orders.add(o);
        }
        when(orderRepo.findAllByOrderByCreatedAtDesc()).thenReturn(orders);

        MlNetForecastService service = new MlNetForecastService(
                orderRepo,
                productRepo,
                categoryRepo,
                new ObjectMapper(),
                "../ml-forecaster/bin/Release/net10.0/Shopcart.MlForecaster.dll"
        );

        SalesForecastReport report = service.generateForecast(
                new SalesFilterRequest("Laptop", null, null, null, "COMPLETED", 12, 0.95));

        assertNotNull(report.mlForecast());
        assertTrue(report.mlForecast().engine().contains("ML.NET"));
        assertTrue(report.mlForecast().nextMonth().predictedRevenue() > 0);
        assertTrue(report.mlForecast().nextYear().predictedRevenue() > 0);
        assertEquals(18, report.pipelineFlow().monthlyTimeBuckets());
        assertEquals(1, report.mlForecast().categoryForecasts().size());
        assertEquals("Laptop", report.mlForecast().categoryForecasts().get(0).categoryName());
        assertEquals(30, report.mlForecast().monthlyPoints().size()); // 18 hist + 12 forecast
    }
}
