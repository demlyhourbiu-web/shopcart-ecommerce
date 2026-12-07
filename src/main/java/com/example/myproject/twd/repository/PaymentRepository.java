package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    List<Payment> findAllByOrderByCreatedAtDesc();
    List<Payment> findByOrderIdOrderByCreatedAtDesc(Long orderId);
    java.util.Optional<Payment> findFirstByOrderIdOrderByCreatedAtDesc(Long orderId);
}
