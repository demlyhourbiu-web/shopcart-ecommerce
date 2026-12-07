package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.dto.CartItemDto;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.OrderLifecycleService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/orders")
public class OrderApiController {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final OrderLifecycleService orderLifecycleService;
    private final ApiAccess apiAccess;

    public OrderApiController(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            OrderLifecycleService orderLifecycleService,
            ApiAccess apiAccess) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.orderLifecycleService = orderLifecycleService;
        this.apiAccess = apiAccess;
    }

    @GetMapping
    public List<OrderResponse> getAll(HttpSession session) {
        apiAccess.requireAdmin(session);
        return orderRepository.findAllByOrderByCreatedAtDesc().stream().map(OrderResponse::from).toList();
    }

    @GetMapping("/{id}")
    public OrderResponse getById(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        return OrderResponse.from(findOrder(id));
    }

    @PostMapping
    public ResponseEntity<OrderResponse> create(
            @Valid @RequestBody CreateOrderRequest request,
            HttpSession session) {
        apiAccess.requireUserId(session);
        CartDto cart = new CartDto();
        for (OrderItemRequest item : request.items()) {
            Product product = productRepository.findById(item.productId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Product " + item.productId() + " not found"));
            cart.addItem(new CartItemDto(product, item.quantity(), "Default"));
        }
        Order order = orderLifecycleService.createOrder(
                cart, request.customerName(), request.email(), request.phoneNumber(),
                request.address(), request.city(), request.zipCode(), "COD");
        return ResponseEntity.status(HttpStatus.CREATED).body(OrderResponse.from(order));
    }

    @PutMapping("/{id}/status")
    public OrderResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody StatusRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        return OrderResponse.from(orderLifecycleService.updateOrderStatus(id, request.status()));
    }

    private Order findOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }

    public record OrderItemRequest(@NotNull Long productId, @NotNull @Min(1) Integer quantity) {
    }

    public record CreateOrderRequest(
            @NotBlank @Size(max = 150) String customerName,
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Size(max = 50) String phoneNumber,
            @NotBlank @Size(max = 255) String address,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 30) String zipCode,
            @NotEmpty List<@Valid OrderItemRequest> items) {
    }

    public record StatusRequest(@NotBlank String status) {
    }

    public record OrderItemResponse(
            Long productId, String productName, String productImage, BigDecimal price,
            Integer quantity, BigDecimal subtotal) {
        private static OrderItemResponse from(OrderItem item) {
            return new OrderItemResponse(item.getProductId(), item.getProductName(),
                    item.getProductImage(), item.getPrice(), item.getQuantity(), item.getSubtotal());
        }
    }

    public record OrderResponse(
            Long id, String orderNumber, String customerName, String email,
            String phoneNumber, String address, String city, String zipCode,
            String paymentMethod, String status, String paymentStatus,
            BigDecimal subtotal, BigDecimal shippingFee, BigDecimal totalAmount,
            LocalDateTime createdAt, List<OrderItemResponse> items) {
        private static OrderResponse from(Order order) {
            return new OrderResponse(order.getId(), order.getOrderNumber(), order.getCustomerName(),
                    order.getEmail(), order.getPhoneNumber(), order.getAddress(), order.getCity(),
                    order.getZipCode(), order.getPaymentMethod(), order.getStatus(), order.getPaymentStatus(),
                    order.getSubtotal(), order.getShippingFee(), order.getTotalAmount(), order.getCreatedAt(),
                    order.getItems().stream().map(OrderItemResponse::from).toList());
        }
    }
}
