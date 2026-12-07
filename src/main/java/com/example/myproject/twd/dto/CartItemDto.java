package com.example.myproject.twd.dto;

import com.example.myproject.twd.entity.Product;
import java.math.BigDecimal;

public class CartItemDto {
    private Long productId;
    private String productName;
    private String imageUrl;
    private BigDecimal price;
    private Integer quantity;
    private String color;
    private Integer stock;
    private Long auctionId;

    public CartItemDto() {
    }

    public CartItemDto(Product product, Integer quantity, String color) {
        this.productId = product.getId();
        this.productName = product.getName();
        this.imageUrl = product.getImageUrl();
        this.price = product.getPrice();
        this.quantity = quantity != null && quantity > 0 ? quantity : 1;
        this.color = color != null ? color : "Default";
        this.stock = product.getStock();
    }

    public BigDecimal getSubtotal() {
        if (price == null || quantity == null) return BigDecimal.ZERO;
        return price.multiply(BigDecimal.valueOf(quantity));
    }

    public Long getProductId() {
        return productId;
    }

    public void setProductId(Long productId) {
        this.productId = productId;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public Integer getStock() {
        return stock;
    }

    public void setStock(Integer stock) {
        this.stock = stock;
    }

    public Long getAuctionId() {
        return auctionId;
    }

    public void setAuctionId(Long auctionId) {
        this.auctionId = auctionId;
    }
}
