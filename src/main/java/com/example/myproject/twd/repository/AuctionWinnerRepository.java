package com.example.myproject.twd.repository;

import com.example.myproject.twd.entity.AuctionWinner;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AuctionWinnerRepository extends JpaRepository<AuctionWinner, Long> {
    Optional<AuctionWinner> findByAuctionId(Long auctionId);
}
