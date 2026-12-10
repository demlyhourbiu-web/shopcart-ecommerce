package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.service.AuctionService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.List;

@RestController
@RequestMapping("/api/auction-winners")
public class AuctionWinnerApiController {

    private final AuctionService auctionService;

    public AuctionWinnerApiController(AuctionService auctionService) {
        this.auctionService = auctionService;
    }

    @GetMapping
    public List<AuctionWinner> getAll() {
        auctionService.closeExpiredAuctions();
        return auctionService.getWinners();
    }

    @GetMapping("/{auctionId}")
    public AuctionWinner getForAuction(@PathVariable Long auctionId) {
        auctionService.closeExpiredAuctions();
        return auctionService.getWinner(auctionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction winner not found"));
    }
}
