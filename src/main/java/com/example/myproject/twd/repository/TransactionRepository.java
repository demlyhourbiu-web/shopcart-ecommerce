package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {
    List<Transaction> findAllByOrderByCreatedAtDesc();
    List<Transaction> findTop10ByOrderByCreatedAtDesc();
    @Transactional
    void deleteAllByTitleAndAccountMaskedAndDateTextAndAmountAndTypeAndProvider(
            String title,
            String accountMasked,
            String dateText,
            BigDecimal amount,
            String type,
            String provider);
}
