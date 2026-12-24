package com.example.myproject.twd.service;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.dto.CartItemDto;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Payment;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.Transaction;
import com.example.myproject.twd.repository.AuctionWinnerRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.TransactionRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.UUID;

@Service
public class OrderLifecycleService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final TransactionRepository transactionRepository;
    private final PaymentRepository paymentRepository;
    private final AuctionWinnerRepository auctionWinnerRepository;

    public OrderLifecycleService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            TransactionRepository transactionRepository,
            PaymentRepository paymentRepository,
            AuctionWinnerRepository auctionWinnerRepository) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.transactionRepository = transactionRepository;
        this.paymentRepository = paymentRepository;
        this.auctionWinnerRepository = auctionWinnerRepository;
    }

    @Transactional
    public Order createOrder(
            CartDto cart,
            String customerName,
            String email,
            String phoneNumber,
            String address,
            String city,
            String zipCode,
            String provider) {
        return createOrder(cart, customerName, email, phoneNumber, address, city, zipCode, provider, null);
    }

    @Transactional
    public Order createOrder(
            CartDto cart,
            String customerName,
            String email,
            String phoneNumber,
            String address,
            String city,
            String zipCode,
            String provider,
            Long userId) {
        if (cart.getItems().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The cart is empty");
        }

        Order order = new Order();
        order.setOrderNumber("ORD-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase());
        order.setUserId(userId);
        order.setCustomerName(requiredValue(customerName, "Name"));
        order.setEmail(requiredValue(email, "Email"));
        order.setPhoneNumber(requiredValue(phoneNumber, "Phone number"));
        order.setAddress(requiredValue(address, "Address"));
        order.setCity(requiredValue(city, "City"));
        order.setZipCode(requiredValue(zipCode, "ZIP code"));
        order.setPaymentProvider(provider);
        order.setPaymentCancelToken(UUID.randomUUID().toString());
        order.setPaymentMethod(paymentMethodName(provider));
        order.setStatus("COD".equals(provider) ? "PLACED" : "PAYMENT_PENDING");
        order.setPaymentStatus("COD".equals(provider) ? "UNPAID" : "PENDING");
        order.setCreatedAt(LocalDateTime.now());
        order.setShippingFee(BigDecimal.ZERO);

        BigDecimal subtotal = BigDecimal.ZERO;
        for (CartItemDto cartItem : cart.getItems()) {
            if (cartItem.getQuantity() == null || cartItem.getQuantity() < 1 || cartItem.getQuantity() > 99) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be between 1 and 99");
            }
            Product product = productRepository.findByIdForUpdate(cartItem.getProductId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "A product is no longer available"));
            if (Boolean.FALSE.equals(product.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Product is unavailable: " + product.getName());
            }
            if (product.getStock() == null || cartItem.getQuantity() > product.getStock()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough stock for " + product.getName());
            }

            BigDecimal unitPrice = product.getPrice();
            if (cartItem.getAuctionId() != null) {
                AuctionWinner winner = auctionWinnerRepository != null
                        ? auctionWinnerRepository.findByAuctionId(cartItem.getAuctionId()).orElse(null)
                        : null;
                if (winner == null) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Auction winner record was not found");
                }
                if (userId == null || !userId.equals(winner.getUserId())) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the winning bidder can checkout this auction item");
                }
                if (cartItem.getQuantity() != 1) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Auction winner quantity must be 1");
                }
                unitPrice = winner.getAmount();
            }

            OrderItem item = new OrderItem(
                    product.getId(),
                    product.getName(),
                    product.getImageUrl(),
                    unitPrice,
                    cartItem.getQuantity());
            order.addItem(item);
            subtotal = subtotal.add(item.getSubtotal());
            product.setStock(product.getStock() - cartItem.getQuantity());
        }

        order.setSubtotal(subtotal);
        order.setTotalAmount(subtotal);
        Order savedOrder = orderRepository.save(order);
        Payment payment = new Payment();
        payment.setOrderId(savedOrder.getId());
        payment.setProvider(provider);
        payment.setAmount(savedOrder.getTotalAmount());
        payment.setStatus("PENDING");
        paymentRepository.save(payment);
        return savedOrder;
    }

    @Transactional
    public Order markPaid(Long orderId, String verifiedReference) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if ("COMPLETED".equals(order.getStatus())) {
            if (Objects.equals(verifiedReference, order.getPaymentReference())) {
                return order;
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment reference does not match the order");
        }
        if (!"PAYMENT_PENDING".equals(order.getStatus())
                || order.getPaymentReference() == null
                || !order.getPaymentReference().equals(verifiedReference)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment does not match a pending order");
        }

        order.setStatus("COMPLETED");
        order.setPaymentStatus("PAID");
        orderRepository.save(order);
        updatePayment(orderId, "PAID", verifiedReference);

        String formattedDate = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd MMMM, yyyy"));
        transactionRepository.save(new Transaction(
                "Shopcart #" + order.getOrderNumber(),
                null,
                formattedDate,
                order.getTotalAmount(),
                "INCOME",
                order.getPaymentProvider().toLowerCase()));
        return order;
    }

    @Transactional
    public void cancelPendingPayment(Long orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!"PAYMENT_PENDING".equals(order.getStatus())) {
            return;
        }
        releaseStock(order);
        order.setStatus("CANCELLED");
        order.setPaymentStatus("CANCELLED");
        orderRepository.save(order);
        updatePayment(orderId, "CANCELLED", null);
    }

    @Transactional
    public void recordPaymentReference(Long orderId, String reference) {
        paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId).ifPresent(payment -> {
            payment.setReference(reference);
            paymentRepository.save(payment);
        });
    }

    @Transactional
    public Order updateOrderStatus(Long orderId, String requestedStatus) {
        String rawTarget = requestedStatus == null ? "" : requestedStatus.trim().toUpperCase();
        String target = "DELIVERED".equals(rawTarget) ? "COMPLETED" : rawTarget;
        if (!java.util.Set.of("PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED").contains(target)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported order status");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        String current = order.getStatus();
        if (target.equals(current)) {
            return order;
        }
        if ("CANCELLED".equals(target)) {
            if (!"PLACED".equals(current) || "PAID".equals(order.getPaymentStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This order cannot be cancelled");
            }
            releaseStock(order);
            order.setPaymentStatus("CANCELLED");
            updatePayment(orderId, "CANCELLED", null);
        } else {
            boolean validTransition = ("PLACED".equals(current) && "PROCESSING".equals(target))
                    || ("PROCESSING".equals(current) && ("SHIPPED".equals(target) || "COMPLETED".equals(target)))
                    || ("SHIPPED".equals(current) && "COMPLETED".equals(target));
            if (!validTransition) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid order status transition");
            }
            if ("COMPLETED".equals(target) && "COD".equals(order.getPaymentProvider())) {
                order.setPaymentStatus("PAID");
                updatePayment(orderId, "PAID", null);
            }
        }
        order.setStatus(target);
        return orderRepository.save(order);
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void cancelExpiredPaymentOrders() {
        LocalDateTime expiry = LocalDateTime.now().minusMinutes(31);
        orderRepository.findAllByStatusAndCreatedAtBefore("PAYMENT_PENDING", expiry)
                .forEach(candidate -> orderRepository.findByIdForUpdate(candidate.getId())
                        .filter(order -> "PAYMENT_PENDING".equals(order.getStatus())
                                && order.getCreatedAt().isBefore(expiry))
                        .ifPresent(order -> {
                            releaseStock(order);
                            order.setStatus("CANCELLED");
                            order.setPaymentStatus("EXPIRED");
                            orderRepository.save(order);
                            updatePayment(order.getId(), "EXPIRED", null);
                        }));
    }

    private void releaseStock(Order order) {
        for (OrderItem item : order.getItems()) {
            productRepository.findByIdForUpdate(item.getProductId()).ifPresent(product -> {
                product.setStock(product.getStock() + item.getQuantity());
            });
        }
    }

    private void updatePayment(Long orderId, String status, String reference) {
        paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId).ifPresent(payment -> {
            payment.setStatus(status);
            if (reference != null) payment.setReference(reference);
            paymentRepository.save(payment);
        });
    }

    private String paymentMethodName(String provider) {
        return switch (provider) {
            case "COD" -> "Cash on Delivery";
            case "PAYWAY" -> "ABA PayWay";
            case "STRIPE" -> "Stripe";
            case "PAYPAL" -> "PayPal";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment method");
        };
    }

    private String requiredValue(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is required");
        }
        return value.trim();
    }
}
