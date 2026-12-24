package com.example.myproject.twd.controller;

import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Bid;
import com.example.myproject.twd.service.ApiAccess;
import com.example.myproject.twd.service.AuctionRealtimeService;
import com.example.myproject.twd.service.AuctionService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/auctions")
public class AuctionApiController {

    private final AuctionService auctionService;
    private final ApiAccess apiAccess;

    @Autowired(required = false)
    private AuctionRealtimeService auctionRealtimeService;

    public AuctionApiController(AuctionService auctionService, ApiAccess apiAccess) {
        this.auctionService = auctionService;
        this.apiAccess = apiAccess;
    }

    @GetMapping
    public List<Auction> getAll() {
        auctionService.closeExpiredAuctions();
        return auctionService.getAuctions();
    }

    @GetMapping("/{id}")
    public Auction getById(@PathVariable Long id) {
        auctionService.closeExpiredAuctions();
        return auctionService.getAuction(id);
    }

    @PostMapping
    public ResponseEntity<Auction> create(
            @Valid @RequestBody AuctionRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        Long sellerId = apiAccess.requireUserId(session);
        Auction auction = auctionService.createAuction(sellerId, request.productId(),
                request.startingPrice(), request.startsAt(), request.endsAt());
        return ResponseEntity.status(HttpStatus.CREATED).body(auction);
    }

    @PutMapping("/{id}")
    public Auction update(
            @PathVariable Long id,
            @Valid @RequestBody AuctionRequest request,
            HttpSession session) {
        apiAccess.requireAdmin(session);
        return auctionService.updateAuction(id, request.productId(),
                request.startingPrice(), request.startsAt(), request.endsAt());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        auctionService.deleteAuction(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/publish")
    public Auction publish(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        return auctionService.publishAuction(id);
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<AuctionWinner> close(@PathVariable Long id, HttpSession session) {
        apiAccess.requireAdmin(session);
        return auctionService.closeAuctionManually(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}/bids")
    public List<Bid> getBids(@PathVariable Long id) {
        auctionService.closeExpiredAuctions();
        return auctionService.getBids(id);
    }

    @GetMapping("/live")
    public List<AuctionRealtimeService.AuctionSummaryItem> getAllLive() {
        auctionService.closeExpiredAuctions();
        if (auctionRealtimeService == null) {
            return List.of();
        }
        return auctionRealtimeService.buildAllSnapshots();
    }

    @GetMapping("/{id}/live")
    public AuctionRealtimeService.AuctionLiveSnapshot getLive(@PathVariable Long id) {
        auctionService.closeExpiredAuctions();
        auctionService.getAuction(id);
        if (auctionRealtimeService == null) {
            throw new IllegalStateException("Realtime service unavailable");
        }
        return auctionRealtimeService.buildAuctionSnapshot(id);
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAll() {
        auctionService.closeExpiredAuctions();
        if (auctionRealtimeService == null) {
            SseEmitter empty = new SseEmitter(1_000L);
            empty.complete();
            return empty;
        }
        return auctionRealtimeService.subscribeAll();
    }

    @GetMapping(value = "/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAuction(@PathVariable Long id) {
        auctionService.closeExpiredAuctions();
        auctionService.getAuction(id);
        if (auctionRealtimeService == null) {
            SseEmitter empty = new SseEmitter(1_000L);
            empty.complete();
            return empty;
        }
        return auctionRealtimeService.subscribeAuction(id);
    }

    @PostMapping("/{id}/bids")
    public ResponseEntity<Bid> placeBid(
            @PathVariable Long id,
            @Valid @RequestBody BidRequest request,
            HttpSession session) {
        Bid bid = auctionService.placeBid(id, apiAccess.requireUserId(session), request.amount());
        return ResponseEntity.status(HttpStatus.CREATED).body(bid);
    }

    public record AuctionRequest(
            @NotNull Long productId,
            @NotNull @DecimalMin("0.01") BigDecimal startingPrice,
            @NotNull LocalDateTime startsAt,
            @NotNull LocalDateTime endsAt) {
    }

    public record BidRequest(@NotNull @DecimalMin("0.01") BigDecimal amount) {
    }
}
