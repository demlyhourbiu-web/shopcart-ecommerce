package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    Optional<Order> findByOrderNumber(String orderNumber);
    Optional<Order> findByPaymentReference(String paymentReference);
    List<Order> findAllByOrderByCreatedAtDesc();
    List<Order> findAllByEmailIgnoreCaseOrderByCreatedAtDesc(String email);

    @Query("select o from Order o where (:userId is not null and o.userId = :userId) or lower(o.email) = lower(:email) order by o.createdAt desc")
    List<Order> findCustomerOrders(@Param("userId") Long userId, @Param("email") String email);

    List<Order> findAllByStatusAndCreatedAtBefore(String status, LocalDateTime createdAt);
}
