package com.example.myproject.twd.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "bank_cards")
public class BankCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "card_holder", nullable = false, length = 100)
    private String cardHolder;

    @Column(name = "card_number", nullable = false, length = 30)
    private String cardNumber;

    @Column(name = "valid_thru", length = 10)
    private String validThru;

    @Column(name = "card_type", length = 30)
    private String cardType;

    @Column(length = 50)
    private String theme;

    @Column(precision = 12, scale = 2)
    private BigDecimal balance;

    @Column(name = "is_primary")
    private Boolean isPrimary;

    public BankCard() {
    }

    public BankCard(String cardHolder, String cardNumber, String validThru, String cardType, BigDecimal balance) {
        this.cardHolder = cardHolder;
        this.cardNumber = cardNumber;
        this.validThru = validThru;
        this.cardType = cardType;
        this.balance = balance;
        this.isPrimary = true;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCardHolder() {
        return cardHolder;
    }

    public void setCardHolder(String cardHolder) {
        this.cardHolder = cardHolder;
    }

    public String getCardNumber() {
        return cardNumber;
    }

    public void setCardNumber(String cardNumber) {
        this.cardNumber = cardNumber;
    }

    public String getValidThru() {
        return validThru;
    }

    public void setValidThru(String validThru) {
        this.validThru = validThru;
    }

    public String getCardType() {
        return cardType;
    }

    public void setCardType(String cardType) {
        this.cardType = cardType;
    }

    public String getTheme() {
        return theme;
    }

    public void setTheme(String theme) {
        this.theme = theme;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public Boolean getIsPrimary() {
        return isPrimary;
    }

    public void setIsPrimary(Boolean primary) {
        isPrimary = primary;
    }
}
