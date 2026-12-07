package com.example.myproject.twd.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public class CartDto {
    private List<CartItemDto> items = new ArrayList<>();

    public CartDto() {
    }

    public List<CartItemDto> getItems() {
        return items;
    }

    public void setItems(List<CartItemDto> items) {
        this.items = items;
    }

    public void addItem(CartItemDto newItem) {
        for (CartItemDto item : items) {
            if (item.getProductId().equals(newItem.getProductId())) {
                item.setQuantity(item.getQuantity() + newItem.getQuantity());
                return;
            }
        }
        items.add(newItem);
    }

    public void updateQuantity(Long productId, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            removeItem(productId);
            return;
        }
        for (CartItemDto item : items) {
            if (item.getProductId().equals(productId)) {
                item.setQuantity(quantity);
                return;
            }
        }
    }

    public void removeItem(Long productId) {
        items.removeIf(item -> item.getProductId().equals(productId));
    }

    public void decreaseQuantity(Long productId, int quantity) {
        if (quantity <= 0) {
            return;
        }
        for (CartItemDto item : items) {
            if (item.getProductId().equals(productId)) {
                if (item.getQuantity() <= quantity) {
                    removeItem(productId);
                } else {
                    item.setQuantity(item.getQuantity() - quantity);
                }
                return;
            }
        }
    }

    public void clear() {
        items.clear();
    }

    public int getTotalQuantity() {
        return items.stream().mapToInt(CartItemDto::getQuantity).sum();
    }

    public BigDecimal getSubtotal() {
        return items.stream()
                .map(CartItemDto::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getShipping() {
        return items.isEmpty() ? BigDecimal.ZERO : new BigDecimal("0.00"); // Free shipping
    }

    public BigDecimal getTotal() {
        return getSubtotal().add(getShipping());
    }
}
