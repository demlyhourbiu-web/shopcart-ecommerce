package com.example.myproject.twd.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String title; // Paypal, Wise, Dropbox, Shopcart Order

    @Column(name = "account_masked", length = 50)
    private String accountMasked; // ******870932

    @Column(name = "date_text", length = 50)
    private String dateText; // 18 September,2025

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount; // 89.00, 30.00, 75.00

    @Column(length = 20)
    private String type = "INCOME"; // INCOME or EXPENSE

    @Column(length = 20)
    private String status = "COMPLETED"; // COMPLETED, PENDING, FAILED

    @Column(length = 50)
    private String provider; // paypal, wise, dropbox, shopcart, default

    @Column(length = 10)
    private String currency = "USD";

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    public Transaction() {
    }

    public Transaction(String title, String accountMasked, String dateText, BigDecimal amount, String type, String provider) {
        this.title = title;
        this.accountMasked = accountMasked;
        this.dateText = dateText;
        this.amount = amount;
        this.type = type;
        this.provider = provider;
        this.status = "COMPLETED";
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getAccountMasked() {
        return accountMasked;
    }

    public void setAccountMasked(String accountMasked) {
        this.accountMasked = accountMasked;
    }

    public String getDateText() {
        return dateText;
    }

    public void setDateText(String dateText) {
        this.dateText = dateText;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
