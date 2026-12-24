package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.Payment;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.service.ApiAccess;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/payments")
public class PaymentApiController {

    private static final Set<String> PAYMENT_STATUSES =
            Set.of("PENDING", "PAID", "DELIVERED", "FAILED", "REFUNDED", "CANCELLED", "EXPIRED", "UNPAID");

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final ApiAccess apiAccess;

    public PaymentApiController(
            PaymentRepository paymentRepository,
            OrderRepository orderRepository,
            ApiAccess apiAccess) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.apiAccess = apiAccess;
    }

    @GetMapping
    public List<Payment> getAll(HttpSession session) {
        apiAccess.requireAdmin(session);
        return paymentRepository.findAllByOrderByCreatedAtDesc();
    }

    @GetMapping("/{id}")
    public Payment getById(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        return findPayment(id);
    }

    @GetMapping("/order/{orderId}")
    public List<Payment> getForOrder(@PathVariable Long orderId, HttpSession session) {
        apiAccess.requireAdmin(session);
        if (!orderRepository.existsById(orderId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
        return paymentRepository.findByOrderIdOrderByCreatedAtDesc(orderId);
    }

    @PostMapping
    @Transactional
    public ResponseEntity<Payment> create(
            @Valid @RequestBody PaymentRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        Order order = findOrder(request.orderId());
        if (order.getTotalAmount().compareTo(request.amount()) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment amount must match the order total");
        }
        String provider = request.provider().trim().toUpperCase();
        if (!provider.equalsIgnoreCase(order.getPaymentProvider())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment provider does not match the order");
        }
        String status = normalizeStatus(request.status());
        if ("CANCELLED".equals(order.getStatus()) && ("PAID".equals(status) || "DELIVERED".equals(status))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cancelled orders cannot receive payments");
        }
        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId())
                .orElseGet(Payment::new);
        boolean alreadyRecorded = payment.getId() != null;
        payment.setOrderId(order.getId());
        payment.setProvider(provider);
        payment.setReference(request.reference());
        payment.setAmount(request.amount());
        payment.setStatus(status);
        Payment saved = paymentRepository.save(payment);
        applyOrderStateFromPaymentStatus(order, status);
        orderRepository.save(order);
        return ResponseEntity.status(alreadyRecorded ? HttpStatus.OK : HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/{id}/status")
    @Transactional
    public Payment updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody PaymentStatusRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        Payment payment = findPayment(id);
        Order order = findOrder(payment.getOrderId());
        String status = normalizeStatus(request.status());
        if ("CANCELLED".equals(order.getStatus()) && ("PAID".equals(status) || "DELIVERED".equals(status))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cancelled orders cannot be marked paid or delivered");
        }
        payment.setStatus(status);
        applyOrderStateFromPaymentStatus(order, status);
        orderRepository.save(order);
        return paymentRepository.save(payment);
    }

    private void applyOrderStateFromPaymentStatus(Order order, String status) {
        switch (status) {
            case "DELIVERED" -> {
                order.setPaymentStatus("PAID");
                if (!"CANCELLED".equalsIgnoreCase(order.getStatus())) {
                    order.setStatus("COMPLETED");
                }
            }
            case "PAID" -> {
                order.setPaymentStatus("PAID");
                if ("PAYMENT_PENDING".equalsIgnoreCase(order.getStatus())
                        || "PLACED".equalsIgnoreCase(order.getStatus())) {
                    order.setStatus("PROCESSING");
                }
            }
            case "CANCELLED" -> {
                order.setPaymentStatus("CANCELLED");
                if (!"CANCELLED".equalsIgnoreCase(order.getStatus())) {
                    order.setStatus("CANCELLED");
                }
            }
            case "REFUNDED", "FAILED", "PENDING", "EXPIRED", "UNPAID" -> order.setPaymentStatus(status);
            default -> {
            }
        }
    }

    private Payment findPayment(Long id) {
        return paymentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));
    }

    private Order findOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }

    private String normalizeStatus(String status) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!PAYMENT_STATUSES.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment status");
        }
        return normalized;
    }

    public record PaymentRequest(
            @NotNull Long orderId,
            @NotBlank @Size(max = 30) String provider,
            @Size(max = 100) String reference,
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @NotBlank String status) {
    }

    public record PaymentStatusRequest(@NotBlank String status) {
    }
}
