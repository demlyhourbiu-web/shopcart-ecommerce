package com.example.myproject.twd.service;

import com.example.myproject.twd.dto.CartDto;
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
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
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
    void resolveWebCartReturnsDatabaseCartForLoggedInUserWithoutMergingGuestCart() {
        Product product = new Product("Wireless Earbuds", "Audio", new BigDecimal("89.00"), 10, "Headphone");
        product.setId(1L);
        product.setImageUrl("/uploads/earbuds.png");

        MockHttpSession session = new MockHttpSession();
        session.setAttribute("cart", new CartDto());
        session.setAttribute("userId", 5L);

        ShoppingCart dbCart = new ShoppingCart();
        dbCart.setId(9L);
        dbCart.setUserId(5L);

        ShoppingCartItem savedItem = new ShoppingCartItem();
        savedItem.setId(12L);
        savedItem.setCartId(9L);
        savedItem.setProductId(1L);
        savedItem.setQuantity(2);

        when(cartRepository.findByUserId(5L)).thenReturn(Optional.of(dbCart));
        when(itemRepository.findByCartId(9L)).thenReturn(List.of(savedItem));
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));

        CartDto resolved = shoppingCartService.resolveWebCart(session);

        assertEquals(2, resolved.getTotalQuantity());
        assertEquals(1, resolved.getItems().size());
        assertEquals("/uploads/earbuds.png", resolved.getItems().get(0).getImageUrl());
        assertNotNull(session.getAttribute("cart"));
        verify(itemRepository, never()).save(any(ShoppingCartItem.class));
    }

    @Test
    void guestCannotAddToCartWithoutLogin() {
        MockHttpSession session = new MockHttpSession();

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> shoppingCartService.addWebItem(session, 1L, 3, "Black"));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        verifyNoInteractions(cartRepository, itemRepository, productRepository);
    }

    @Test
    void clearWebCartClearsDatabaseAndSessionForLoggedInUser() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 5L);
        session.setAttribute("cart", new CartDto());

        ShoppingCart dbCart = new ShoppingCart();
        dbCart.setId(9L);
        dbCart.setUserId(5L);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.of(dbCart));

        shoppingCartService.clearWebCart(session);

        verify(itemRepository).deleteByCartId(9L);
        assertNull(session.getAttribute("cart"));
    }

    @Test
    void resolveWebCartReturnsEmptyCartForGuestWithoutThrowing() {
        MockHttpSession session = new MockHttpSession();

        CartDto resolved = shoppingCartService.resolveWebCart(session);

        assertEquals(0, resolved.getTotalQuantity());
        assertTrue(resolved.getItems().isEmpty());
        verifyNoInteractions(cartRepository, itemRepository, productRepository);
    }
}