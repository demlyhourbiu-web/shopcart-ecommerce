package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.Bid;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BidRepository extends JpaRepository<Bid, Long> {
    List<Bid> findAllByOrderByCreatedAtDesc();
    Optional<Bid> findFirstByAuctionIdOrderByAmountDescCreatedAtAsc(Long auctionId);
    List<Bid> findByAuctionIdOrderByAmountDescCreatedAtAsc(Long auctionId);
}
