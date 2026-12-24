package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Bid;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.User;
import com.example.myproject.twd.repository.AuctionRepository;
import com.example.myproject.twd.repository.AuctionWinnerRepository;
import com.example.myproject.twd.repository.BidRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AuctionRealtimeService {

    private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L;

    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final AuctionWinnerRepository winnerRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> auctionEmitters = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<SseEmitter> listEmitters = new CopyOnWriteArrayList<>();

    public AuctionRealtimeService(
            AuctionRepository auctionRepository,
            BidRepository bidRepository,
            AuctionWinnerRepository winnerRepository,
            ProductRepository productRepository,
            UserRepository userRepository) {
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.winnerRepository = winnerRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    public SseEmitter subscribeAuction(Long auctionId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> emitters =
                auctionEmitters.computeIfAbsent(auctionId, ignored -> new CopyOnWriteArrayList<>());
        emitters.add(emitter);
        Runnable cleanup = () -> emitters.remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ignored -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().name("snapshot").data(buildAuctionSnapshot(auctionId)));
        } catch (Exception ex) {
            cleanup.run();
        }
        return emitter;
    }

    public SseEmitter subscribeAll() {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        listEmitters.add(emitter);
        Runnable cleanup = () -> listEmitters.remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ignored -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().name("snapshot").data(buildAllSnapshots()));
        } catch (Exception ex) {
            cleanup.run();
        }
        return emitter;
    }

    public void broadcastAuctionUpdate(Long auctionId) {
        if (auctionId != null) {
            CopyOnWriteArrayList<SseEmitter> emitters = auctionEmitters.get(auctionId);
            if (emitters != null && !emitters.isEmpty()) {
                try {
                    AuctionLiveSnapshot snapshot = buildAuctionSnapshot(auctionId);
                    sendToEmitters(emitters, "auction-update", snapshot);
                } catch (Exception ignored) {
                }
            }
        }
        if (!listEmitters.isEmpty()) {
            try {
                List<AuctionSummaryItem> all = buildAllSnapshots();
                sendToEmitters(listEmitters, "auctions-update", all);
            } catch (Exception ignored) {
            }
        }
    }

    private void sendToEmitters(CopyOnWriteArrayList<SseEmitter> emitters, String eventName, Object payload) {
        List<SseEmitter> dead = new ArrayList<>();
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (IOException | IllegalStateException ex) {
                dead.add(emitter);
            }
        }
        if (!dead.isEmpty()) {
            emitters.removeAll(dead);
        }
    }

    @Transactional(readOnly = true)
    public AuctionLiveSnapshot buildAuctionSnapshot(Long auctionId) {
        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new IllegalArgumentException("Auction not found: " + auctionId));
        Product product = productRepository.findById(auction.getProductId()).orElse(null);
        List<Bid> bids = bidRepository.findByAuctionIdOrderByAmountDescCreatedAtAsc(auctionId);
        AuctionWinner winner = winnerRepository.findByAuctionId(auctionId).orElse(null);

        Set<Long> userIds = bids.stream().map(Bid::getUserId).collect(Collectors.toSet());
        if (winner != null) {
            userIds.add(winner.getUserId());
        }
        Map<Long, String> names = resolveDisplayNames(userIds);

        List<LiveBidItem> bidItems = bids.stream()
                .map(b -> new LiveBidItem(
                        b.getId(),
                        b.getUserId(),
                        names.getOrDefault(b.getUserId(), "User #" + b.getUserId()),
                        b.getAmount(),
                        b.getCreatedAt()))
                .toList();

        String highestBidderName = bidItems.isEmpty() ? null : bidItems.get(0).bidderName();
        String winnerName = winner != null ? names.getOrDefault(winner.getUserId(), "User #" + winner.getUserId()) : null;

        LocalDateTime now = LocalDateTime.now();
        String effectiveStatus = resolveEffectiveStatus(auction, now);
        long remainingSeconds = computeRemainingSeconds(effectiveStatus, auction, now);

        return new AuctionLiveSnapshot(
                auction.getId(),
                auction.getProductId(),
                product != null ? product.getName() : "Product #" + auction.getProductId(),
                product != null ? product.getImageUrl() : null,
                auction.getStatus(),
                effectiveStatus,
                auction.getStartingPrice(),
                auction.getCurrentPrice(),
                auction.getCurrentPrice().add(BigDecimal.ONE),
                bidItems.size(),
                highestBidderName,
                winner != null ? winner.getUserId() : null,
                winnerName,
                winner != null ? winner.getAmount() : null,
                winner != null ? winner.getAwardedAt() : null,
                auction.getStartsAt(),
                auction.getEndsAt(),
                remainingSeconds,
                bidItems
        );
    }

    @Transactional(readOnly = true)
    public List<AuctionSummaryItem> buildAllSnapshots() {
        LocalDateTime now = LocalDateTime.now();
        List<Auction> auctions = auctionRepository.findAll();
        Map<Long, Product> productsById = productRepository.findAll().stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (a, b) -> a));
        Map<Long, AuctionWinner> winnersByAuction = winnerRepository.findAll().stream()
                .collect(Collectors.toMap(AuctionWinner::getAuctionId, Function.identity(), (a, b) -> a));
        List<Bid> allBids = bidRepository.findAllByOrderByCreatedAtDesc();

        Map<Long, List<Bid>> bidsByAuction = allBids.stream()
                .collect(Collectors.groupingBy(Bid::getAuctionId));
        Set<Long> userIds = new HashSet<>();
        allBids.forEach(b -> userIds.add(b.getUserId()));
        winnersByAuction.values().forEach(w -> userIds.add(w.getUserId()));
        Map<Long, String> names = resolveDisplayNames(userIds);

        List<AuctionSummaryItem> items = new ArrayList<>();
        for (Auction auction : auctions) {
            Product product = productsById.get(auction.getProductId());
            List<Bid> auctionBids = bidsByAuction.getOrDefault(auction.getId(), List.of());
            Bid topBid = auctionBids.stream()
                    .max(Comparator.comparing(Bid::getAmount)
                            .thenComparing(Bid::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                    .orElse(null);
            AuctionWinner winner = winnersByAuction.get(auction.getId());
            String status = resolveEffectiveStatus(auction, now);

            items.add(new AuctionSummaryItem(
                    auction.getId(),
                    auction.getProductId(),
                    product != null ? product.getName() : "Product #" + auction.getProductId(),
                    product != null ? product.getImageUrl() : null,
                    status,
                    auction.getStartingPrice(),
                    auction.getCurrentPrice(),
                    auctionBids.size(),
                    topBid != null ? names.getOrDefault(topBid.getUserId(), "User #" + topBid.getUserId()) : null,
                    winner != null ? names.getOrDefault(winner.getUserId(), "User #" + winner.getUserId()) : null,
                    winner != null ? winner.getAmount() : null,
                    computeRemainingSeconds(status, auction, now)
            ));
        }
        return items;
    }

    private Map<Long, String> resolveDisplayNames(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userRepository.findAllById(userIds)) {
            String displayName = user.getFullName() != null && !user.getFullName().isBlank()
                    ? user.getFullName() + " (@" + user.getUsername() + ")"
                    : "@" + user.getUsername();
            names.put(user.getId(), displayName);
        }
        return names;
    }

    private String resolveEffectiveStatus(Auction auction, LocalDateTime now) {
        if ("ENDED".equalsIgnoreCase(auction.getStatus()) || !now.isBefore(auction.getEndsAt())) {
            return "ENDED";
        }
        if (now.isBefore(auction.getStartsAt())) {
            return "SCHEDULED";
        }
        return "ACTIVE";
    }

    private long computeRemainingSeconds(String status, Auction auction, LocalDateTime now) {
        if ("ACTIVE".equals(status) && auction.getEndsAt() != null) {
            return Math.max(0L, Duration.between(now, auction.getEndsAt()).getSeconds());
        }
        if ("SCHEDULED".equals(status) && auction.getStartsAt() != null) {
            return Math.max(0L, Duration.between(now, auction.getStartsAt()).getSeconds());
        }
        return 0L;
    }

    public record LiveBidItem(
            Long id,
            Long userId,
            String bidderName,
            BigDecimal amount,
            LocalDateTime createdAt) {
    }

    public record AuctionLiveSnapshot(
            Long auctionId,
            Long productId,
            String productName,
            String productImage,
            String status,
            String effectiveStatus,
            BigDecimal startingPrice,
            BigDecimal currentPrice,
            BigDecimal suggestedBid,
            int totalBids,
            String highestBidderName,
            Long winnerUserId,
            String winnerName,
            BigDecimal winningAmount,
            LocalDateTime winnerAwardedAt,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            long remainingSeconds,
            List<LiveBidItem> bids) {
    }

    public record AuctionSummaryItem(
            Long id,
            Long productId,
            String productName,
            String productImage,
            String status,
            BigDecimal startingPrice,
            BigDecimal currentPrice,
            int totalBids,
            String highestBidderName,
            String winnerName,
            BigDecimal winningAmount,
            long remainingSeconds) {
    }
}
