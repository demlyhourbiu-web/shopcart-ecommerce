package com.example.myproject.twd.service;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.dto.CartItemDto;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.ShoppingCart;
import com.example.myproject.twd.entity.ShoppingCartItem;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ShoppingCartItemRepository;
import com.example.myproject.twd.repository.ShoppingCartRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShoppingCartServiceTest {

    @Mock
    private ShoppingCartRepository cartRepository;

    @Mock
    private ShoppingCartItemRepository itemRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ShoppingCartService shoppingCartService;

    @Test
    void resolveWebCartMergesGuestSessionItemsIntoDatabaseCartForLoggedInUser() {
        Product product = new Product("Wireless Earbuds", "Audio", new BigDecimal("89.00"), 10, "Headphone");
        product.setId(1L);
        product.setImageUrl("/uploads/earbuds.png");

        MockHttpSession session = new MockHttpSession();
        CartDto guestCart = new CartDto();
        guestCart.addItem(new CartItemDto(product, 2, "Default"));
        session.setAttribute("cart", guestCart);
        session.setAttribute("userId", 5L);

        ShoppingCart dbCart = new ShoppingCart();
        dbCart.setId(9L);
        dbCart.setUserId(5L);

        ShoppingCartItem savedItem = new ShoppingCartItem();
        savedItem.setId(12L);
        savedItem.setCartId(9L);
        savedItem.setProductId(1L);
        savedItem.setQuantity(2);

        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.of(dbCart));
        when(itemRepository.findByCartIdAndProductId(9L, 1L)).thenReturn(Optional.empty());
        when(itemRepository.save(any(ShoppingCartItem.class))).thenReturn(savedItem);
        when(cartRepository.save(any(ShoppingCart.class))).thenReturn(dbCart);
        when(itemRepository.findByCartId(9L)).thenReturn(List.of(savedItem));

        CartDto resolved = shoppingCartService.resolveWebCart(session);

        assertEquals(2, resolved.getTotalQuantity());
        assertEquals(1, resolved.getItems().size());
        assertEquals("/uploads/earbuds.png", resolved.getItems().get(0).getImageUrl());
        assertEquals(5L, session.getAttribute("cartSyncedUserId"));
        verify(itemRepository).save(any(ShoppingCartItem.class));
    }

    @Test
    void guestCartRemainsInSessionWithoutDatabaseCalls() {
        Product product = new Product("Wireless Earbuds", "Audio", new BigDecimal("89.00"), 10, "Headphone");
        product.setId(1L);
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));

        MockHttpSession session = new MockHttpSession();
        CartDto cart = shoppingCartService.addWebItem(session, 1L, 3, "Black");

        assertEquals(3, cart.getTotalQuantity());
        assertEquals(new BigDecimal("267.00"), cart.getSubtotal());
        verifyNoInteractions(cartRepository, itemRepository);
    }

    @Test
    void clearWebCartClearsDatabaseAndSessionForLoggedInUser() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 5L);

        ShoppingCart dbCart = new ShoppingCart();
        dbCart.setId(9L);
        dbCart.setUserId(5L);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.of(dbCart));

        shoppingCartService.clearWebCart(session);

        verify(itemRepository).deleteByCartId(9L);
        assertEquals(5L, session.getAttribute("cartSyncedUserId"));
    }
}
