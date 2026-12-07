package com.example.myproject.twd.service;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.dto.CartItemDto;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.OrderItem;
import com.example.myproject.twd.entity.Payment;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.AuctionWinnerRepository;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.PaymentRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderLifecycleServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private AuctionWinnerRepository auctionWinnerRepository;

    @InjectMocks
    private OrderLifecycleService orderLifecycleService;

    @Test
    void createsOrderUsingCurrentProductPriceAndReservesStock() {
        Product product = product(1L, 5);
        CartDto cart = cart(product, 2, new BigDecimal("1.00"));
        when(productRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(5L);
            return order;
        });

        Order order = orderLifecycleService.createOrder(
                cart, "Buyer", "buyer@example.com", "123", "Street", "City", "1000", "COD");

        assertEquals(new BigDecimal("40.00"), order.getTotalAmount());
        assertEquals(3, product.getStock());
        assertEquals("PLACED", order.getStatus());
        assertEquals("UNPAID", order.getPaymentStatus());
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void rejectsQuantityAboveStockWithoutSavingAnOrder() {
        Product product = product(1L, 1);
        when(productRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(product));

        assertThrows(ResponseStatusException.class, () -> orderLifecycleService.createOrder(
                cart(product, 2, new BigDecimal("40.00")),
                "Buyer", "buyer@example.com", "123", "Street", "City", "1000", "COD"));

        assertEquals(1, product.getStock());
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void recordsRevenueOnlyOnceForRepeatedVerifiedPayment() {
        Order order = new Order();
        order.setId(10L);
        order.setOrderNumber("ORD-10");
        order.setPaymentProvider("STRIPE");
        order.setPaymentReference("cs_test_123");
        order.setStatus("PAYMENT_PENDING");
        order.setTotalAmount(new BigDecimal("40.00"));
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        orderLifecycleService.markPaid(10L, "cs_test_123");
        orderLifecycleService.markPaid(10L, "cs_test_123");

        assertEquals("COMPLETED", order.getStatus());
        assertEquals("PAID", order.getPaymentStatus());
        verify(transactionRepository).save(any());
    }

    @Test
    void cancellingPlacedOrderRestoresReservedStock() {
        Product product = product(1L, 3);
        Order order = new Order();
        order.setId(10L);
        order.setStatus("PLACED");
        order.setPaymentStatus("UNPAID");
        order.setPaymentProvider("COD");
        order.addItem(new OrderItem(1L, "Headphones", null,
                new BigDecimal("20.00"), 2));
        when(orderRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(order));
        when(productRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Order cancelled = orderLifecycleService.updateOrderStatus(10L, "CANCELLED");

        assertEquals("CANCELLED", cancelled.getStatus());
        assertEquals("CANCELLED", cancelled.getPaymentStatus());
        assertEquals(5, product.getStock());
    }

    @Test
    void createsOrderUsingWinningBidAmountForWonAuctionItem() {
        Product product = product(1L, 3);
        CartDto cart = cart(product, 1, new BigDecimal("20.00"));
        cart.getItems().get(0).setAuctionId(99L);

        AuctionWinner winner = new AuctionWinner();
        winner.setAuctionId(99L);
        winner.setUserId(42L);
        winner.setAmount(new BigDecimal("14.50"));

        when(productRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(product));
        when(auctionWinnerRepository.findByAuctionId(99L)).thenReturn(Optional.of(winner));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(8L);
            return order;
        });

        Order order = orderLifecycleService.createOrder(
                cart, "Winner", "winner@example.com", "123", "Street", "City", "1000", "COD", 42L);

        assertEquals(42L, order.getUserId());
        assertEquals(new BigDecimal("14.50"), order.getTotalAmount());
        assertEquals(2, product.getStock());
    }

    private static Product product(Long id, int stock) {
        Product product = new Product("Headphones", "Description", new BigDecimal("20.00"), stock);
        product.setId(id);
        return product;
    }

    private static CartDto cart(Product product, int quantity, BigDecimal stalePrice) {
        CartItemDto item = new CartItemDto(product, quantity, "Black");
        item.setPrice(stalePrice);
        CartDto cart = new CartDto();
        cart.addItem(item);
        return cart;
    }
}
