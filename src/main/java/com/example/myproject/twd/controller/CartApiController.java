package com.example.myproject.twd.controller;

import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.ShoppingCartService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
public class CartApiController {

    private final ApiAccess apiAccess;
    private final ShoppingCartService cartService;

    public CartApiController(ApiAccess apiAccess, ShoppingCartService cartService) {
        this.apiAccess = apiAccess;
        this.cartService = cartService;
    }

    @GetMapping
    public ShoppingCartService.CartView getCart(HttpSession session) {
        return cartService.getCart(apiAccess.requireUserId(session));
    }

    @PostMapping("/items")
    public ShoppingCartService.CartView addItem(
            @Valid @RequestBody CartItemRequest request,
            HttpSession session) {
        return cartService.add(apiAccess.requireUserId(session), request.productId(), request.quantity());
    }

    @PutMapping("/items/{productId}")
    public ShoppingCartService.CartView updateItem(
            @PathVariable Long productId,
            @Valid @RequestBody QuantityRequest request,
            HttpSession session) {
        return cartService.update(apiAccess.requireUserId(session), productId, request.quantity());
    }

    @DeleteMapping("/items/{productId}")
    public ShoppingCartService.CartView removeItem(@PathVariable Long productId, HttpSession session) {
        return cartService.remove(apiAccess.requireUserId(session), productId);
    }

    @DeleteMapping
    public ShoppingCartService.CartView clear(HttpSession session) {
        return cartService.clear(apiAccess.requireUserId(session));
    }

    public record CartItemRequest(@NotNull Long productId, @NotNull @Min(1) Integer quantity) {
    }

    public record QuantityRequest(@NotNull @Min(1) Integer quantity) {
    }
}
