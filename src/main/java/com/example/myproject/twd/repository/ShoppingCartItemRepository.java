package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.ShoppingCartItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShoppingCartItemRepository extends JpaRepository<ShoppingCartItem, Long> {
    List<ShoppingCartItem> findByCartId(Long cartId);
    Optional<ShoppingCartItem> findByCartIdAndProductId(Long cartId, Long productId);
    boolean existsByProductId(Long productId);
    void deleteByCartId(Long cartId);
}
