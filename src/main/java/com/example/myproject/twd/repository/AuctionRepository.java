package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.Auction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AuctionRepository extends JpaRepository<Auction, Long> {
    boolean existsByProductId(Long productId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Auction a where a.id = :id")
    Optional<Auction> findByIdForUpdate(@Param("id") Long id);

    List<Auction> findByStatusAndEndsAtLessThanEqual(String status, LocalDateTime time);
    List<Auction> findByStatusInAndEndsAtLessThanEqual(List<String> statuses, LocalDateTime time);
    List<Auction> findByStatusAndStartsAtLessThanEqual(String status, LocalDateTime time);
}
